/** What became of a dropped book. Locked, broken and second copies ("there") stay in the drop folder. */
export type DropHow = "joined" | "there" | "asked" | "own" | "locked" | "broken" | "failed";

/** Why nothing is taken: no library is chosen, it can't be written to, the drop folder and one that BookOrbit watches overlap, or the library is just being read. */
export type DropProblem = "library" | "locked" | "inside" | "reading";

/** Why a book couldn't be filed yet: an M4B of the same name is beside an MP4, its file may not be read, or its book has a file of that name. */
export type DropReason = "beside" | "unreadable" | "taken";

export interface DropBook {
  id: number;
  title: string;
  authors: string[];
  formats: string[];
}

/** Whether a recording and a book are the same. */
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
  /** What lies in the drop folder and couldn't be filed. */
  problems: DropReport[];
  /** What became of the others. */
  recent: DropReport[];
}
