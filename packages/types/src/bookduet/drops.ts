/** What became of a dropped book. Locked, broken and second copies ("there") stay in the drop folder. */
export type DropHow = "joined" | "there" | "asked" | "own" | "locked" | "broken" | "failed";

/** Why nothing is taken: no library is chosen, it can't be written to, or the drop folder and one that BookOrbit watches overlap. */
export type DropProblem = "library" | "locked" | "inside";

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
  why: string | null;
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
  questions: DropQuestion[];
  recent: DropReport[];
}
