import type { ServerVoice } from '@bookorbit/types';

import { englishPieces, voxPieces } from './english';
import type { Piece } from './piece';
import { russianPieces } from './russian';

/** A voice, and how the engine is asked for it. */
export interface Speaker extends ServerVoice {
  /** Offered until the owner of the server chooses. */
  isUsual: boolean;
  request: { model: string; voice?: string; language?: string; speed?: number; reference_text?: string; options?: object };
  /** The file in recordings/ that it sounds like. Without one the model has the voice itself. */
  recording?: string;
  /** In decibels. Without it the imitated voices are not equally loud. */
  gain?: number;
  pieces(text: string): Piece[];
  /** Sentences of a paragraph with so many letters are read in one go: this voice has a melody for all of them. */
  inOneGo?: number;
  /** What one hears before choosing it. */
  sample: string;
}

const ENGLISH_SAMPLE = 'The door was open, and there was a light in the hall. “Come in,” said the old man. “I have been waiting for you.”';

const english = (id: string, name: string, about: string, voice: string, language = 'en-gb'): Speaker => ({
  id,
  name,
  about,
  language: 'en',
  request: { model: 'kokoro', voice, language },
  pieces: englishPieces,
  sample: ENGLISH_SAMPLE,
  isUsual: true,
});

/** What everybody says in the English recordings. */
const IN_RECORDINGS =
  'The door was open, and there was a light in the hall. The old man looked up from his book and smiled. ' +
  'I have been waiting for you, he said, and there is a great deal to tell.';

/** VoxCPM2, on a graphics card. The [id] is also the name of the recording. */
const vox = (id: string, name: string, about: string, gain: number): Speaker => ({
  id,
  name,
  about,
  language: 'en',
  request: { model: 'voxcpm2', reference_text: IN_RECORDINGS, options: { ultimate_clone: true } },
  recording: id,
  gain,
  pieces: voxPieces,
  inOneGo: 400,
  sample: ENGLISH_SAMPLE,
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

/** Read by one of the two Russian voices, and given to the speaker in the recording with the name [id]. */
const turned = (id: string, name: string, about: string, voice: string, gain: number): Speaker => ({
  ...russian(id, name, about, voice),
  recording: id,
  gain,
});

const more = (speaker: Speaker): Speaker => ({ ...speaker, isUsual: false });

/** An app keeps a voice by its [id]: never change one. */
export const SPEAKERS: Speaker[] = [
  vox('edmund', 'Edmund', 'British, warm, deep', 0.1),
  vox('lily', 'Lily', 'British, young, soft', -4.1),
  vox('harriet', 'Harriet', 'British, bright, lively', -2.7),
  vox('ruth', 'Ruth', 'American, low, husky', 2.7),
  vox('toby', 'Toby', 'British, young, friendly', -0.4),
  vox('julian', 'Julian', 'British, clear, even', -5.1),
  vox('walter', 'Walter', 'American, very deep, slow', 5),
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
  turned('sonya', 'Соня', 'Young, soft', 'voice_1', -1.2),
  turned('vera', 'Вера', 'Older, refined', 'voice_1', -3.3),
  turned('maxim', 'Максим', 'Young, friendly', 'voice_2', -6.4),
  turned('nikolai', 'Николай', 'Velvety baritone', 'voice_2', -1.8),
];
