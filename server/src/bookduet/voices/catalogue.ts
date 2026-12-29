import type { ServerVoice } from '@bookorbit/types';

import { englishPieces } from './english';
import type { Piece } from './piece';
import { russianPieces } from './russian';

/** A voice, and how the engine is asked for it. */
export interface Speaker extends ServerVoice {
  /** Offered until the owner of the server chooses. */
  isUsual: boolean;
  request: { model: string; voice: string; language: string; speed?: number };
  pieces(text: string): Piece[];
  /** What one hears before choosing it. */
  sample: string;
}

const english = (id: string, name: string, about: string, voice: string, language = 'en-gb'): Speaker => ({
  id,
  name,
  about,
  language: 'en',
  request: { model: 'kokoro', voice, language },
  pieces: englishPieces,
  sample: 'The door was open, and there was a light in the hall. “Come in,” said the old man. “I have been waiting for you.”',
  isUsual: true,
});

const russian = (id: string, name: string, about: string, voice: string): Speaker => ({
  id,
  name,
  about,
  language: 'ru',
  // At its own speed it reads as if in a hurry.
  request: { model: 'gigaedge', voice, language: 'ru', speed: 0.92 },
  pieces: russianPieces,
  sample: 'Дверь была открыта, и в передней горел свет. — Входите, — сказал старик. — Я давно вас жду.',
  isUsual: true,
});

const more = (speaker: Speaker): Speaker => ({ ...speaker, isUsual: false });

/** An app keeps a voice by its [id]: never change one. */
export const SPEAKERS: Speaker[] = [
  english('arthur', 'Arthur', 'British, deep, calm', 'bm_george'),
  english('eleanor', 'Eleanor', 'British, warm', 'bf_emma'),
  english('sam', 'Sam', 'American, lively', 'am_puck', 'en-us'),
  more(english('grace', 'Grace', 'American, clear', 'af_heart', 'en-us')),
  more(english('nora', 'Nora', 'American, low, slow', 'af_nicole', 'en-us')),
  more(english('henry', 'Henry', 'American, calm', 'am_michael', 'en-us')),
  more(english('jack', 'Jack', 'American, quick', 'am_fenrir', 'en-us')),
  more(english('alice', 'Alice', 'British, high, calm', 'bf_isabella')),
  more(english('oliver', 'Oliver', 'British, very deep, slow', 'bm_lewis')),
  russian('anna', 'Анна', 'Calm', 'voice_1'),
  russian('dmitry', 'Дмитрий', 'Deep', 'voice_2'),
];
