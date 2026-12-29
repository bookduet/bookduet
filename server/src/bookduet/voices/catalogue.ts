import { englishPieces } from './english';
import type { Piece } from './piece';
import { russianPieces } from './russian';

export interface Voice {
  id: string;
  name: string;
  language: string;
  about: string;
}

/** A voice, and how the engine is asked for it. */
export interface Speaker extends Voice {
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
});

/** An app keeps a voice by its [id]: never change one. */
export const SPEAKERS: Speaker[] = [
  english('arthur', 'Arthur', 'British, deep, calm', 'bm_george'),
  english('eleanor', 'Eleanor', 'British, warm', 'bf_emma'),
  english('sam', 'Sam', 'American, lively', 'am_puck', 'en-us'),
  russian('anna', 'Анна', 'Calm', 'voice_1'),
  russian('dmitry', 'Дмитрий', 'Calm', 'voice_2'),
];
