import { execFile } from 'node:child_process';
import { promisify } from 'node:util';

import { mustBeReadable } from './moving';

export interface Tags {
  album: string | null;
  title: string | null;
  author: string | null;
  seconds: number;
}

interface Probe {
  format?: { format_name?: string; duration?: string; tags?: Record<string, string> };
  streams?: {
    codec_type?: string;
    codec_name?: string;
    codec_tag_string?: string;
    tags?: Record<string, string>;
    disposition?: { attached_pic?: number };
  }[];
}

/** Audible's and Apple's encrypted audio. Nothing can play it without the key of whoever bought it. */
const ENCRYPTED = new Set(['aavd', 'drms', 'enca']);

/** What an audio file says about itself, or why it is no use. Fails when that can't be found out now. */
export async function tagsOf(path: string, ffprobe: string): Promise<Tags | 'locked' | 'broken'> {
  if (/\.(?:aa|aaxc)$/i.test(path)) return 'locked';
  await mustBeReadable(path);
  let probe: Probe;
  try {
    const { stdout } = await promisify(execFile)(ffprobe, ['-v', 'quiet', '-print_format', 'json', '-show_format', '-show_streams', path], {
      timeout: 60_000,
      killSignal: 'SIGKILL',
      maxBuffer: 16 * 1024 * 1024,
    });
    probe = JSON.parse(stdout) as Probe;
  } catch (error) {
    // Only when ffprobe looked at the file and gave up is the file at fault.
    if (typeof (error as { code?: unknown }).code === 'number') return /\.aax$/i.test(path) ? 'locked' : 'broken';
    throw error;
  }
  // An M4B may show a picture for each chapter, which looks like a film.
  const isWrapped = /\.(?:mp4|aax)$/i.test(path);
  const audio = probe.streams?.find((stream) => stream.codec_type === 'audio');
  const seconds = Number(probe.format?.duration ?? 0);
  if (!audio || !(seconds > 0) || (isWrapped && probe.streams?.some(isFilm))) return 'broken';
  if (isWrapped && !probe.format?.format_name?.includes('mp4')) return 'broken';
  if (ENCRYPTED.has(audio.codec_tag_string ?? '')) return 'locked';
  const all = new Map(
    [audio.tags, probe.format?.tags].flatMap((tags) => Object.entries(tags ?? {})).map(([name, value]) => [name.toLowerCase(), value.trim()]),
  );
  const tag = (...names: string[]) => names.map((name) => all.get(name)).find(Boolean) ?? null;
  return { album: tag('album'), title: tag('title'), author: tag('album_artist', 'albumartist', 'artist'), seconds };
}

const isFilm = (stream: NonNullable<Probe['streams']>[number]) =>
  stream.codec_type === 'video' && !stream.disposition?.attached_pic && !['mjpeg', 'png'].includes(stream.codec_name ?? '');
