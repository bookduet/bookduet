import { titleKey } from '../works/names';
import { nextParts, type ReadPart as Part } from './next';

const place = (name: string, number: number) => ({ key: titleKey(name), name, number });
const part = (id: string, series: string, number: number | null, more: Partial<Part> = {}): Part => ({
  ...{ id, title: id, author: 'Roger Zelazny', at: 0, in: number === null ? [] : [place(series, number)] },
  ...more,
});
const next = (read: Part[], waiting: Part[]) =>
  nextParts(read, waiting).map(({ part: { id }, after, series, number }) => [id, after, series, number]);

describe('The next part of a series', () => {
  it('follows the furthest one that was read', () => {
    const read = [part('Amber 2', 'Amber', 2, { at: 1 }), part('Amber 1', 'Amber', 1, { at: 2 })];
    expect(next(read, [part('Amber 4', 'Amber', 4), part('Amber 3', 'Amber', 3)])).toEqual([['Amber 3', 'Amber 2', 'Amber', 3]]);
  });

  it('is nothing when the very next one is missing', () => {
    expect(next([part('Watch 1', 'Watch', 1)], [part('Watch 3', 'Watch', 3)])).toEqual([]);
    expect(next([], [part('Watch 1', 'Watch', 1)])).toEqual([]);
    expect(next([part('Watch 1', 'Watch', 1)], [part('Watch 1', 'Watch', 1)])).toEqual([]);
  });

  it('may be a story between two volumes', () => {
    expect(next([part('Watch 1', 'Watch', 1)], [part('Watch 2', 'Watch', 2), part('A story', 'Watch', 1.5)])).toEqual([
      ['A story', 'Watch 1', 'Watch', 1.5],
    ]);
  });

  it('is of the same author, whatever the series is called', () => {
    const read = [part('One', 'The Foundation', 1), part('Uno', 'Foundation', 1, { author: 'Somebody Else' })];
    expect(next(read, [part('Two', 'Foundation', 2, { author: 'Zelazny, Roger' })])).toEqual([['Two', 'One', 'Foundation', 2]]);
    expect(next([read[1]], [part('Two', 'Foundation', 2)])).toEqual([]);
  });

  it('is of the same author, whatever alphabet the name is in, when a site knows them', () => {
    const [read, russian] = [part('One', 'Amber', 1, { authorId: 21 }), { author: 'Роджер Желязны' }];
    expect(next([read], [part('Два', 'Amber', 2, { ...russian, authorId: 21 })])).toEqual([['Два', 'One', 'Amber', 2]]);
    expect(next([read], [part('Два', 'Amber', 2, { ...russian, authorId: 22 })])).toEqual([]);
    expect(next([part('One', 'Amber', 1)], [part('Два', 'Amber', 2, russian)])).toEqual([]);
  });

  it('has the series read last first, and a book of two series once', () => {
    const read = [
      part('A 1', 'A', 1, { at: 5 }),
      part('B 1', 'B', 1, { at: 9 }),
      part('C 1', 'C', 1, { at: 1, in: [place('C', 1), place('All of C', 7)] }),
    ];
    const waiting = [part('A 2', 'A', 2), part('B 2', 'B', 2), part('C 2', 'C', 2, { in: [place('C', 2), place('All of C', 8)] })];
    expect(next(read, waiting).map(([id]) => id)).toEqual(['B 2', 'A 2', 'C 2']);
  });
});
