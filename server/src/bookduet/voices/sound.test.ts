import ffmpeg from '@ffmpeg-installer/ffmpeg';

import { packed, RATE, samplesOf, silence, trimmed } from './sound';
import { tone, wavOf } from '../../../test/bookduet/wav';

describe('The sound of a voice', () => {
  it('is read from a WAV file, whatever else is in it', () => {
    const samples = tone(50);
    expect(samplesOf(wavOf(samples))).toEqual(samples);
    const note = Buffer.from('LIST\x03\0\0\0abc\0', 'latin1');
    const wav = wavOf(samples);
    expect(samplesOf(Buffer.concat([wav.subarray(0, 12), note, wav.subarray(12)]))).toEqual(samples);
  });

  it('is refused when it is no WAV file, or of another kind', () => {
    expect(() => samplesOf(Buffer.from('{"error":"no"}'))).toThrow('no WAV');
    expect(() => samplesOf(wavOf(tone(50), 48_000))).toThrow('another kind');
  });

  it('keeps a tenth of a second of the silence around it', () => {
    const made = trimmed(Buffer.concat([silence(300), tone(200), silence(700)]));
    expect(made.length).toBeCloseTo((RATE * 2 * 400) / 1000, -2);
    expect(trimmed(tone(200))).toHaveLength(tone(200).length);
    expect(trimmed(silence(200))).toHaveLength(0);
  });

  it('becomes an Ogg file', async () => {
    const ogg = await packed(Buffer.concat([tone(1000), silence(500)]), ffmpeg.path);
    expect(ogg.toString('latin1', 0, 4)).toBe('OggS');
    expect(ogg.includes('OpusHead')).toBe(true);
    expect(ogg.length).toBeLessThan((RATE * 2 * 1.5) / 5);
  });

  it('is a problem, and not the end of the server, when ffmpeg stops', async () => {
    await expect(packed(tone(20_000), 'false')).rejects.toThrow('ffmpeg ended with 1');
    await expect(packed(tone(50), 'no-such-program')).rejects.toThrow('ENOENT');
  });
});
