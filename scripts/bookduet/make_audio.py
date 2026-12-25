#!/usr/bin/env python3
"""Writes the silent audio files the app's tests play, in every format, with chapters: android/bookduet/test-resources/audio.

They are written byte by byte, so that nobody needs an encoder: what matters is the container, not the sound.
"""

import struct
from pathlib import Path

OUT = Path(__file__).resolve().parents[2] / "android/bookduet/test-resources/audio"

# One frame of silence, as the format's own encoders write it.
AAC_FRAME = bytes([0x00, 0xC8, 0x00, 0x80, 0x23, 0x80])
OPUS_FRAME = bytes([0xF8, 0xFF, 0xFE])
AAC_RATE, AAC_SAMPLES = 8000, 1024
MP3_RATE, MP3_SAMPLES, MP3_BYTES = 44100, 1152, 104

SHORT = [("Начало", 0), ("Середина", 10_000), ("Конец", 20_000)]
SHORT_MS = 30_000


def box(kind: str, *parts: bytes) -> bytes:
    body = b"".join(parts)
    return struct.pack(">I", len(body) + 8) + kind.encode("latin-1") + body


def full(kind: str, *parts: bytes, version: int = 0, flags: int = 0) -> bytes:
    return box(kind, struct.pack(">I", version << 24 | flags), *parts)


def numbers(*values: int) -> bytes:
    return struct.pack(f">{len(values)}I", *values)


MATRIX = numbers(0x10000, 0, 0, 0, 0x10000, 0, 0, 0, 0x40000000)


def track(number: int, ms: int, scale: int, handler: str, header: bytes, table: bytes, refers: bytes = b"") -> bytes:
    length = ms * scale // 1000
    shown = full("tkhd", numbers(0, 0, number, 0, ms, 0, 0, 0, 0x01000000 if handler == "soun" else 0), MATRIX, numbers(0, 0), flags=7 if handler == "soun" else 0)
    data = box("dinf", full("dref", numbers(1), full("url ", flags=1)))
    media = box(
        "mdia",
        full("mdhd", numbers(0, 0, scale, length), struct.pack(">HH", 0x55C4, 0)),
        full("hdlr", numbers(0), handler.encode(), numbers(0, 0, 0), b"\0"),
        box("minf", header, data, table),
    )
    return box("trak", shown, refers, media)


def mp4(ms: int, chapters: list[tuple[str, int]], quicktime: bool) -> bytes:
    """[quicktime] also writes the chapters as a track of text, as Apple's tools do, beside the short list of Nero's."""
    frames = -(-ms * AAC_RATE // (1000 * AAC_SAMPLES))
    in_chunk = min(frames, 1000)
    chunks = -(-frames // in_chunk)
    titles = [struct.pack(">H", len(t.encode())) + t.encode() for t, _ in chapters]
    ends = [start for _, start in chapters[1:]] + [ms]

    def moov(sound: int, text: int) -> bytes:
        config = bytes([0x15, 0x88])
        esds = full("esds", bytes([3, 25, 0, 2, 0, 4, 17, 0x40, 0x15, 0, 0, 0]), numbers(8000, 8000), bytes([5, 2]) + config, bytes([6, 1, 2]))
        entry = box("mp4a", bytes(6), struct.pack(">HIIHHHHI", 1, 0, 0, 1, 16, 0, 0, AAC_RATE << 16), esds)
        last = frames - in_chunk * (chunks - 1)
        # Every chunk is the same silence: the file stays small however long the book is.
        table = box(
            "stbl",
            full("stsd", numbers(1), entry),
            full("stts", numbers(1, frames, AAC_SAMPLES)),
            full("stsc", numbers(1, 1, in_chunk, 1) if last == in_chunk or chunks == 1 else numbers(2, 1, in_chunk, 1, chunks, last, 1)),
            full("stsz", numbers(len(AAC_FRAME), frames)),
            full("stco", numbers(chunks, *[sound] * chunks)),
        )
        tracks = [track(1, ms, AAC_RATE, "soun", full("smhd", numbers(0)), table, box("tref", box("chap", numbers(2))) if quicktime else b"")]
        if quicktime:
            entry = box("text", bytes(6), struct.pack(">H", 1), bytes(43 + 8))
            table = box(
                "stbl",
                full("stsd", numbers(1), entry),
                full("stts", numbers(len(chapters), *[n for (_, start), end in zip(chapters, ends) for n in (1, end - start)])),
                full("stsc", numbers(1, 1, len(chapters), 1)),
                full("stsz", numbers(0, len(titles), *map(len, titles))),
                full("stco", numbers(1, text)),
            )
            tracks.append(track(2, ms, 1000, "text", box("gmhd", full("gmin", bytes(12))), table))
        nero = b"".join(struct.pack(">QB", start * 10_000, len(t.encode())) + t.encode() for t, start in chapters)
        user = box("udta", full("chpl", numbers(0), bytes([len(chapters)]), nero, version=1))
        header = full("mvhd", numbers(0, 0, 1000, ms, 0x10000, 0x01000000, 0, 0), MATRIX, numbers(0, 0, 0, 0, 0, 0, 3))
        return box("moov", header, *tracks, user)

    start = box("ftyp", b"M4B ", numbers(0), b"M4B mp42isom")
    at = len(start) + len(moov(0, 0)) + 8
    sound = AAC_FRAME * in_chunk
    return start + moov(at, at + len(sound)) + box("mdat", sound, *titles)


def adts(ms: int) -> bytes:
    size = len(AAC_FRAME) + 7
    head = bytes([0xFF, 0xF1, 0x40 | 11 << 2, 0x40 | size >> 11, size >> 3 & 0xFF, (size & 7) << 5 | 0x1F, 0xFC])
    return (head + AAC_FRAME) * (ms * AAC_RATE // (1000 * AAC_SAMPLES))


def mp3(ms: int, title: str, chapters: list[tuple[str, int]]) -> bytes:
    def frame(name: str, body: bytes) -> bytes:
        return name.encode() + struct.pack(">IH", len(body), 0) + body

    def text(name: str, words: str) -> bytes:
        return frame(name, b"\x01" + words.encode("utf-16"))

    ends = [start for _, start in chapters[1:]] + [ms]
    tags = text("TIT2", title) + b"".join(
        frame("CHAP", f"c{i}".encode() + b"\0" + numbers(start, end, 0xFFFFFFFF, 0xFFFFFFFF) + text("TIT2", name))
        for i, ((name, start), end) in enumerate(zip(chapters, ends))
    )
    size = len(tags)
    head = b"ID3\x03\x00\x00" + bytes(size >> s & 0x7F for s in (21, 14, 7, 0))
    silence = bytes([0xFF, 0xFB, 0x10, 0xC4]) + bytes(MP3_BYTES - 4)
    return head + tags + silence * (ms * MP3_RATE // (1000 * MP3_SAMPLES))


def comments(chapters: list[tuple[str, int]]) -> bytes:
    lines = []
    for i, (name, start) in enumerate(chapters, 1):
        lines += [f"CHAPTER{i:03}=00:00:{start // 1000:02}.000", f"CHAPTER{i:03}NAME={name}"]
    said = [line.encode() for line in lines]
    return struct.pack("<I", 4) + b"test" + struct.pack("<I", len(said)) + b"".join(struct.pack("<I", len(s)) + s for s in said)


def crc(data: bytes, poly: int, bits: int) -> int:
    value, top, mask = 0, 1 << bits - 1, (1 << bits) - 1
    for byte in data:
        value ^= byte << bits - 8
        for _ in range(8):
            value = (value << 1 ^ poly if value & top else value << 1) & mask
    return value


def opus(ms: int, chapters: list[tuple[str, int]]) -> bytes:
    def page(number: int, granule: int, packets: list[bytes], kind: int) -> bytes:
        laced = b"".join(bytes([255] * (len(p) // 255) + [len(p) % 255]) for p in packets)
        head = b"OggS\0" + struct.pack("<BqII", kind, granule, 1, number)
        rest = bytes([len(laced)]) + laced + b"".join(packets)
        return head + struct.pack("<I", crc(head + bytes(4) + rest, 0x04C11DB7, 32)) + rest

    pages = [page(0, 0, [b"OpusHead" + struct.pack("<BBHIhB", 1, 1, 0, 48000, 0, 0)], 2), page(1, 0, [b"OpusTags" + comments(chapters)], 0)]
    left, granule = ms // 20, 0
    while left:
        packets = min(left, 50)
        left -= packets
        granule += packets * 960
        pages.append(page(len(pages), granule, [OPUS_FRAME] * packets, 0 if left else 4))
    return b"".join(pages)


def flac(ms: int, chapters: list[tuple[str, int]]) -> bytes:
    rate, block = 8000, 4000
    total = ms * rate // 1000
    info = struct.pack(">HH", block, block) + bytes(6) + (rate << 44 | 0 << 41 | 15 << 36 | total).to_bytes(8, "big") + bytes(16)
    said = comments(chapters)
    out = b"fLaC" + bytes([0]) + len(info).to_bytes(3, "big") + info + bytes([0x84]) + len(said).to_bytes(3, "big") + said
    for number in range(total // block):
        # A size of 16 bits at the end of the header, 8 kHz, one channel, 16 bits a sample; then one value for them all.
        head = bytes([0xFF, 0xF8, 0x74, 0x08]) + chr(number).encode() + struct.pack(">H", block - 1)
        frame = head + bytes([crc(head, 0x07, 8)]) + bytes([0, 0, 0])
        out += frame + struct.pack(">H", crc(frame, 0x8005, 16))
    return out


def book() -> bytes:
    """11 h 20 min in 40 chapters, of which the 31st runs from 3:37:07 to 4:10:44."""
    before = [(f"Глава {i + 1}", 13_027_000 * i // 30) for i in range(30)]
    after = [(f"Глава {i + 32}", 15_044_000 + (40_800_000 - 15_044_000) * i // 9) for i in range(9)]
    return mp4(40_800_000, [*before, ("Глава 31", 13_027_000), *after], quicktime=True)


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    made = {
        "book.m4b": book(),
        "short.m4a": mp4(SHORT_MS, SHORT, quicktime=False),
        "short.aac": adts(SHORT_MS),
        "short.mp3": mp3(SHORT_MS, "Короткая", SHORT),
        "short.opus": opus(SHORT_MS, SHORT),
        "short.flac": flac(SHORT_MS, SHORT),
    }
    for name, data in made.items():
        (OUT / name).write_bytes(data)
        print(name, len(data))
