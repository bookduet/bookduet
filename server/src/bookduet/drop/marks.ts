import type { Found } from './folders';

// What a report in the table of drops is known by.

/** A file nothing more is done about. If it changes, it is another one. */
export const markOf = ({ path, size, changed }: Pick<Found, 'path' | 'size' | 'changed'>) => `${size} ${Math.round(changed)} ${path}`;

/** A file that is tried again, whatever changes about it meanwhile. */
export const whileFailing = (path: string) => `failed ${path}`;

export const pathOf = (mark: string) => /^(?:\d+ \d+|failed) (.+)$/s.exec(mark)?.[1] ?? '';
