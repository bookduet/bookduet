import type { Ask } from '../../info/info-source';
import type { FoundPast } from '../files/found';

/** A site that tells what a reader read there. It is asked through the source of `info` with the same id, at its pace. */
export interface HistoryAccount {
  id: string;
  /** Whether a public profile is enough. Otherwise the reader gives the site's key in `info`. */
  isPublic: boolean;
  /** Who has this name, or this address of a profile. Null when nobody has. */
  find?(name: string, ask: Ask): Promise<Profile | null>;
  /** All books of this reader. The one whose key it is, when the profile isn't public. */
  read(ask: Ask, id: string): Promise<FoundPast[]>;
}

export interface Profile {
  id: string;
  name: string;
  /** How many books they rated. */
  books: number;
}
