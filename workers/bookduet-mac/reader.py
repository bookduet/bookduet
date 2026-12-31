"""VoxCPM2 in MLX-Audio, reading several texts at once.

MLX-Audio reads one text at a time. Here each text is a row of a group: rows of different lengths stand flush right, and
nobody looks at the empty places to the left of the shorter ones. A row can join or leave after every step.
"""

import hashlib
import io
import math
import tempfile
import wave
from collections import OrderedDict
from dataclasses import dataclass, field

import mlx.core as mx
import mlx.nn as nn
import numpy as np
from huggingface_hub import snapshot_download
from mlx_audio.tts import load_model

from turns import CannotRead

MODEL, REVISION = "mlx-community/VoxCPM2-bf16", "a7fb80d9056983135a54ca3f71fcc5a637ccddf5"

# As in OpenBMB's own program.
FLOW_STEPS, GUIDANCE, LEAST = 10, 2.0, 2
# The end of the recording that the first sound follows on from.
BEFORE = 3
# Somebody who says so much more than there is to say is babbling. Then it is tried again.
MOST_PER_TOKEN, MOST_MORE, TRIES = 6, 10, 3
# One patch is 0.16 seconds, so this is over ten minutes with the recording.
POSITIONS = 4096
SAMPLES_KEPT = 16
# Memory that MLX keeps to use again. Without a limit the peak is 18 GB instead of 12, and it is no faster.
MOST_KEPT = 3 * 2**30


def fetch() -> str:
    """Where the model is. The first time it is downloaded."""
    return snapshot_download(MODEL, revision=REVISION)


@dataclass(eq=False)
class Row:
    prefix: tuple
    most: int
    seed: int
    tries: int = 1
    key: mx.array | None = None
    patches: list = field(default_factory=list)


class Reader:
    def __init__(self):
        self.model = None
        self._samples: OrderedDict[str, tuple] = OrderedDict()

    def load(self) -> None:
        mx.set_cache_limit(MOST_KEPT)
        self.model = load_model(fetch())
        self._cos, self._sin = self.model.base_lm.rope(mx.arange(POSITIONS))
        times = mx.linspace(1, 0, FLOW_STEPS + 1)
        self._times = (times + mx.cos(math.pi / 2 * times) - 1 + times).astype(self._type)

    def unload(self) -> None:
        self.model = None
        self._samples.clear()
        mx.clear_cache()

    @property
    def _type(self) -> mx.Dtype:
        return self.model.base_lm.norm.weight.dtype

    def begin(self, text: str, sample: bytes, said: str, seed: int) -> Row:
        """[text] as whoever has [said] something in the [sample], as if it went on from there."""
        model = self.model
        as_voice, as_start = self._sample(sample)
        tokens = model._tokenize(said + text)
        words = mx.array([*tokens, model.audio_start_token], dtype=mx.int32)
        start = as_start.shape[0]
        voice, voice_feats, voice_is_text, voice_is_sound = model._make_ref_prefix(as_voice)
        no_sound = mx.zeros((len(words), model.patch_size, model.audio_vae.latent_dim))
        prefix = (
            mx.concatenate([voice, words, mx.zeros(start, dtype=mx.int32)]),
            mx.concatenate([voice_feats, no_sound, as_start]),
            mx.concatenate([voice_is_text, mx.ones(len(words)), mx.zeros(start)]),
            mx.concatenate([voice_is_sound, mx.zeros(len(words)), mx.ones(start)]),
        )
        most = len(model._tokenize(text)) * MOST_PER_TOKEN + MOST_MORE
        if len(prefix[0]) + most > POSITIONS:
            raise CannotRead("The text is too long")
        return Row(prefix, most, seed)

    def group(self) -> "Group":
        return Group(self)

    def sound(self, row: Row) -> bytes:
        if len(row.patches) >= row.most:
            raise CannotRead("It goes on and on")
        model = self.model
        before = row.prefix[1][-BEFORE:]
        patches = mx.concatenate([before, *row.patches]).reshape(1, -1, model.feat_dim)
        sound = model.audio_vae.decode(patches).flatten()[BEFORE * model.patch_size * model.audio_vae.decode_chunk_size :]
        samples = np.array(mx.clip(sound.astype(mx.float32), -1, 1) * 32767).astype("<i2")
        mx.clear_cache()
        with io.BytesIO() as file:
            with wave.open(file, "wb") as out:
                out.setparams((1, 2, model.sample_rate, 0, "NONE", ""))
                out.writeframes(samples.tobytes())
            return file.getvalue()

    def _sample(self, sample: bytes) -> tuple[mx.array, mx.array]:
        """The same recordings come again and again, and take as long as a short sentence."""
        name = hashlib.sha256(sample).hexdigest()
        if name not in self._samples:
            with tempfile.NamedTemporaryFile(suffix=".wav") as file:
                file.write(sample)
                file.flush()
                try:
                    found = tuple(self.model._encode_wav(file.name, padding_mode=side) for side in ("right", "left"))
                except Exception as problem:
                    raise CannotRead("The recording can't be read") from problem
            mx.eval(found)
            self._samples[name] = found
        self._samples.move_to_end(name)
        while len(self._samples) > SAMPLES_KEPT:
            self._samples.popitem(last=False)
        return self._samples[name]


class Group:
    def __init__(self, reader: Reader):
        self.reader = reader
        self.rows: list[Row] = []
        # Of each row: how far it is, what the two language models made of it, its last patch, and what they remember.
        self.lengths: list[int] = []
        self.state: list[mx.array] = []
        self.memory: list[list[tuple[mx.array, mx.array]]] = []

    def add(self, row: Row) -> None:
        length, state, memory = self._read(row)
        if self.rows:
            width = max(length, self.memory[0][0][0].shape[1])
            self.state = [mx.concatenate(both) for both in zip(self.state, state)]
            self.memory = [
                [tuple(mx.concatenate([widened(a, width), widened(b, width)]) for a, b in zip(ours, new)) for ours, new in zip(*of)]
                for of in zip(self.memory, memory)
            ]
        else:
            self.state, self.memory = state, memory
        self.rows.append(row)
        self.lengths.append(length)

    def leave(self, row: Row) -> None:
        self._keep([at for at, each in enumerate(self.rows) if each is not row])

    def step(self) -> list[Row]:
        """Reads each row one patch further, and gives back those that are at their end."""
        model = self.reader.model
        hidden, residual, before = self.state
        noise = []
        for row in self.rows:
            row.key, now = mx.random.split(row.key)
            noise.append(mx.random.normal((1, model.feat_decoder.in_channels, model.patch_size), key=now))
        patch = model.feat_decoder.solve_euler(
            mx.concatenate(noise).astype(hidden.dtype),
            self.reader._times,
            mx.concatenate([model.lm_to_dit_proj(hidden), model.res_to_dit_proj(residual)], axis=-1),
            before.transpose(0, 2, 1),
            cfg_value=GUIDANCE,
        ).transpose(0, 2, 1)
        stops = mx.argmax(model.stop_head(nn.silu(model.stop_proj(hidden))), axis=-1)
        read = model.enc_to_lm_proj(model.feat_encoder(patch[:, None].astype(hidden.dtype)))
        hidden = model.fsq_layer(self._further(model.base_lm, 0, read)[:, -1])
        both = model.fusion_concat_proj(mx.concatenate([hidden[:, None], read], axis=-1))
        self.state = [hidden, self._further(model.residual_lm, 1, both)[:, -1], patch]
        self.lengths = [length + 1 for length in self.lengths]
        mx.async_eval(self.state, self.memory)
        ended, again = [], []
        for at, (row, stop) in enumerate(zip(list(self.rows), stops.tolist())):
            row.patches.append(patch[at : at + 1])
            if len(row.patches) >= row.most and row.tries < TRIES:
                again.append(row)
            elif len(row.patches) >= row.most or (stop == 1 and len(row.patches) > LEAST + 1):
                ended.append(row)
        if ended or again:
            self._keep([at for at, row in enumerate(self.rows) if row not in ended and row not in again])
        for row in again:
            row.tries, row.seed, row.patches = row.tries + 1, row.seed + 1, []
            self.add(row)
        return ended

    def _read(self, row: Row) -> tuple[int, list[mx.array], list]:
        """What there is of [row] before its first sound: the voice, the words, and the recording."""
        model, (tokens, feats, is_text, is_sound) = self.reader.model, row.prefix
        row.key = mx.random.key(row.seed)
        scale = model.args.lm_config.scale_emb if model.args.lm_config.use_mup else 1.0
        words = model.base_lm.embed_tokens(tokens[None]) * scale
        is_text, is_sound = (each[None, :, None].astype(words.dtype) for each in (is_text, is_sound))
        heard = model.enc_to_lm_proj(model.feat_encoder(feats[None].astype(words.dtype)))
        out, base = model.base_lm(is_text * words + is_sound * heard)
        out = model.fsq_layer(out) * is_sound + out * is_text
        rest, residual = model.residual_lm(model.fusion_concat_proj(mx.concatenate([out, is_sound * heard], axis=-1)))
        return len(tokens), [out[:, -1], rest[:, -1], feats[None, -1]], [base, residual]

    def _further(self, language, which: int, x: mx.array) -> mx.array:
        """One place further in one of the two language models, each row from where it is."""
        memory = self.memory[which]
        width = memory[0][0].shape[1]
        cos = sin = mask = None
        if language.rope is not None:
            at = mx.array(self.lengths)
            cos, sin = self.reader._cos[at][:, None], self.reader._sin[at][:, None]
        if min(self.lengths) < width:
            empty = width - mx.array(self.lengths)
            mask = (mx.arange(width + 1)[None] >= empty[:, None])[:, None, None]
        for at, layer in enumerate(language.layers):
            x, memory[at] = layer(x, cos, sin, mask=mask, cache=memory[at])
        return language.norm(x)

    def _keep(self, rows: list[int]) -> None:
        self.rows, self.lengths = [self.rows[at] for at in rows], [self.lengths[at] for at in rows]
        if not rows:
            self.state, self.memory = [], []
            return
        those, width = mx.array(rows), max(self.lengths)
        self.state = [each[those] for each in self.state]
        self.memory = [[tuple(each[those, -width:] for each in layer) for layer in of] for of in self.memory]


def widened(memory: mx.array, width: int) -> mx.array:
    return mx.pad(memory, ((0, 0), (width - memory.shape[1], 0), (0, 0), (0, 0)))
