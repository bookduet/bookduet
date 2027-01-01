export interface ServerVoice {
  id: string;
  name: string;
  language: string;
  about: string;
}

/** What the owner of the server chooses about its AI voices. */
export interface VoiceChoice {
  isOn: boolean;
  /** Whole books are made at night only. What somebody listens to now is always made at once. */
  onlyAtNight: boolean;
  /** So much sound is kept. What nobody heard for longest goes first. */
  gigabytes: number;
}

export interface VoiceSettings extends VoiceChoice {
  /** False when no engine runs beside the server. */
  isSetUp: boolean;
  usedBytes: number;
  /** All there are. The usual ones are offered until the owner chooses. */
  voices: (ServerVoice & {
    isUsual: boolean;
    isOffered: boolean;
    /** Why it can't be heard on this server, whatever was chosen: it needs a graphics card, or a model that isn't there. */
    missing?: "card" | "model";
  })[];
}

export interface VoiceSettingsUpdate extends VoiceChoice {
  /** The ids of those that are offered. */
  voices: string[];
}

/** A whole book that a voice reads ahead for one reader. */
export interface MadeBook {
  /** The app makes it from the text and the voice. */
  key: string;
  title: string;
  author: string;
  /** The id of a voice. */
  voice: string;
  /** It waits for the night, and it is not night. */
  atNight: boolean;
  /** Of all that wait on this server it comes first. Only the website looks at this. */
  isNext?: true;
  /** It is Russian, and the server settles the words with two readings. Only the website looks at this too. */
  hasWords?: true;
  state: "Waiting" | "Making" | "Stopped" | "Ready";
  chapters: { title?: string; sentences: number; made: number }[];
}

/** Why no voice can read a book of the library: another format than EPUB, FB2 and those of Kindle, or what is wrong with its file. */
export type WhyNotMade = "format" | "locked" | "damaged" | "pictures";

/** One chapter of a book that is made. */
export interface MadeText {
  /** The app's name for the book, for the words that are corrected in it. */
  book?: string;
  sentences: string[];
  /** How many of them each paragraph has. */
  paragraphs?: number[];
}

/** A made book for programs that don't have its text: each chapter is one sound. */
export interface MadeIndex {
  key: string;
  title: string;
  author: string;
  voice: string;
  /** Such as "en". */
  language: string;
  state: MadeBook["state"];
  chapters: MadeChapter[];
}

/** Its sound can be fetched only when all of it is made. */
export type MadeChapter = {
  /** Counted from 0. */
  number: number;
  title?: string;
  /** Where in the book it begins, from 0 to 1, by the length of its text. */
  fraction: number;
} & (
  | { isWhole: false }
  | {
      isWhole: true;
      /** How long it is: 0 when there is nothing to hear. */ ms: number;
      /** Another one when it sounds otherwise. */ version: string;
    }
);

/** Where each sentence of a chapter is. One that nobody can say begins where the next one does. */
export interface MadeTimes {
  version: string;
  ms: number;
  sentences: {
    /** The place, as the places of a book have it. Only the app knows what it means. */
    at: string;
    /** When it begins in the sound of the chapter. */
    ms: number;
    /** Where in the book it is, as a chapter's. */
    fraction: number;
  }[];
}

/** Russian words with two readings that nobody is sure about, in the order of the book. */
export interface WordsToCheck {
  /** The name that the reader's corrections for this book go by. */
  book?: string;
  /** So many were settled by what they mean. */
  settled: number;
  words: {
    /** Both counted from 0. */
    chapter: number;
    sentence: number;
    /** The sentence, and where in it the word begins. */
    text: string;
    at: number;
    word: string;
    /** An acute accent after a vowel is the stress. */
    readings: string[];
    /** What a reader chose. Until then the voice settles it by itself. */
    said?: string;
  }[];
}

/** A word that this reader wants to hear said otherwise. */
export interface WordCorrection {
  id: number;
  word: string;
  /** In Russian an acute accent after a vowel is the stress. */
  said: string;
  /** The app's name for the one book that it is for. None when it is for all. */
  book?: string;
  /** The title of that book. */
  title?: string;
}
