/** What became of a dropped book. Locked, broken and second copies ("there") stay in the drop folder. */
export type DropHow = "joined" | "there" | "asked" | "own" | "locked" | "broken" | "failed";

/** Why nothing is taken: no library is chosen, it can't be written to, the drop folder and one that BookOrbit watches overlap, the library is just being read, or BookOrbit's dock is paused. */
export type DropProblem = "library" | "locked" | "inside" | "reading" | "paused";

/** Why a book couldn't be filed yet: an M4B of the same name is beside an MP4, its file may not be read or moved, its book has a file of that name, or the library takes no such files. */
export type DropReason = "beside" | "unreadable" | "taken" | "format";

export interface DropBook {
  id: number;
  title: string;
  authors: string[];
  formats: string[];
}

/** Whether a dropped book, mostly a recording, and one of the library are the same. */
export interface DropQuestion {
  id: number;
  dropped: DropBook;
  other: DropBook;
}

export interface DropReport {
  id: number;
  at: string;
  title: string;
  author: string;
  how: DropHow;
  /** The book it is in now, if that is still there. */
  bookId: number | null;
  /** Only for those that failed, and only when it is one of these. */
  why: DropReason | null;
}

export interface DropLibrary {
  id: number;
  name: string;
}

export interface Drops {
  path: string;
  problem: DropProblem | null;
  library: DropLibrary | null;
  /** Those that can be chosen. */
  libraries: DropLibrary[];
  /** The first of those that wait for an answer. */
  questions: DropQuestion[];
  /** How many wait. */
  waiting: number;
  /** What still lies in the drop folder: second copies, and what couldn't be filed. */
  problems: DropReport[];
  /** What became of the others. */
  recent: DropReport[];
}
