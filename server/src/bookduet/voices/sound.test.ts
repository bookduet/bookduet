import ffmpeg from '@ffmpeg-installer/ffmpeg';

import { packed, partOf, secondsOf, silence, type Sound, soundIn, throughFfmpeg, trimmed } from './sound';
import { tone, wavOf } from '../../../test/bookduet/wav';

const RATE = 24_000;
const sound = (...samples: Buffer[]): Sound => ({ samples: Buffer.concat(samples), rate: RATE });

describe('The sound of a voice', () => {
  it('is read from a WAV file, whatever else is in it', () => {
    const samples = tone(50);
    expect(soundIn(wavOf(samples))).toEqual({ samples, rate: RATE });
    expect(soundIn(wavOf(samples, 48_000)).rate).toBe(48_000);
    const note = Buffer.from('LIST\x03\0\0\0abc\0', 'latin1');
    const wav = wavOf(samples);
    expect(soundIn(Buffer.concat([wav.subarray(0, 12), note, wav.subarray(12)])).samples).toEqual(samples);
  });

  it('is refused when it is no WAV file, or of another kind', () => {
    expect(() => soundIn(Buffer.from('{"error":"no"}'))).toThrow('no WAV');
    const stereo = wavOf(tone(50));
    stereo.writeUInt16LE(2, 22);
    expect(() => soundIn(stereo)).toThrow('another kind');
    expect(() => soundIn(wavOf(tone(50)).subarray(0, 36))).toThrow('without sound');
  });

  it('keeps a tenth of a second of the silence around it', () => {
    const made = trimmed(sound(silence(300, RATE), tone(200), silence(700, RATE)));
    expect(secondsOf(made)).toBeCloseTo(0.4, 2);
    expect(trimmed(sound(tone(200))).samples).toHaveLength(tone(200).length);
    expect(trimmed(sound(silence(200, RATE))).samples).toHaveLength(0);
  });

  it('can be cut out of something longer', () => {
    const [first, second] = [silence(300, RATE), tone(200)];
    expect(partOf(sound(first, second, first), 0.3, 0.2)).toEqual(sound(second));
  });

  it('becomes an Ogg file', async () => {
    const ogg = await packed(sound(tone(1000), silence(500, RATE)), ffmpeg.path);
    expect(ogg.toString('latin1', 0, 4)).toBe('OggS');
    expect(ogg.includes('OpusHead')).toBe(true);
    expect(ogg.length).toBeLessThan((RATE * 2 * 1.5) / 5);
  });

  it.each([44_100, 48_000])('is as long as it was, and as loud as it is to be, at %d a second', async (rate) => {
    // A slow wave: the fastest ones are lost in packing.
    const wave = Buffer.alloc(rate * 2);
    for (let at = 0; at < rate; at++) wave.writeInt16LE(Math.round(4000 * Math.sin((at * 2 * Math.PI * 200) / rate)), at * 2);
    const loudest = async (gain?: number) => {
      const ogg = await packed({ samples: wave, rate }, ffmpeg.path, gain);
      const back = await throughFfmpeg(ffmpeg.path, ['-i', 'pipe:0', '-f', 's16le', '-ar', String(rate), 'pipe:1'], ogg);
      expect(secondsOf({ samples: back, rate })).toBeCloseTo(1, 1);
      let most = 0;
      for (let at = rate / 2; at < rate; at += 2) most = Math.max(most, back.readInt16LE(at * 2 - (rate % 2)));
      return most;
    };
    const plain = await loudest();
    expect(plain).toBeCloseTo(4000, -3);
    expect((await loudest(6)) / plain).toBeCloseTo(2, 0);
    // Never so loud that it breaks.
    expect(await loudest(30)).toBeLessThan(32_700);
  });

  it('is a problem, and not the end of the server, when ffmpeg stops', async () => {
    await expect(packed(sound(tone(20_000)), 'false')).rejects.toThrow('ffmpeg ended with 1');
    await expect(packed(sound(tone(50)), 'no-such-program')).rejects.toThrow('ENOENT');
  });
});
