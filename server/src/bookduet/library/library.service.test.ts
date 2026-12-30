import type { Ahead } from '../info/info.service';
import { LibraryService } from './library.service';

/** Books by number, and how it goes with each. The newest come first, as in the database. */
function library(...books: number[]) {
  const done: number[] = [];
  const asked: number[] = [];
  const goes = new Map<number, Ahead>();
  const service = new LibraryService(
    {
      isOn: () => Promise.resolve(true),
      next: () => Promise.resolve(books.filter((id) => !done.includes(id)).map((id) => ({ id, book: { title: `${id}`, author: '' } }))),
      done: (ids: number[]) => Promise.resolve(void done.push(...ids)),
    } as never,
    { of: (all: { title: string }[]) => Promise.resolve(all.map(({ title }) => ({ id: Number(title) }))) } as never,
    {
      usedByOwner: () => Promise.resolve([]),
      ahead: ({ id }: { id: number }) => {
        asked.push(id);
        return Promise.resolve(goes.get(id) ?? 'asked');
      },
    } as never,
  );
  const go = (id: number, how: Ahead) => goes.set(id, how);
  return { service, books, done, asked, go };
}

describe('Looking up the library', () => {
  it('forgets no book because the site was down', async () => {
    const { service, books, done, go } = library(3, 2, 1);
    for (const id of books) go(id, 'failed');
    await service.everyMinute();
    // It is back, and they still wait for their hour when a new one comes.
    for (const id of books) go(id, 'waits');
    books.unshift(4);
    await service.everyMinute();
    expect(done).toEqual([4]);
    for (const id of books) go(id, 'asked');
    await service.everyMinute();
    expect(done).toEqual([4, 3, 2, 1]);
  });

  it('forgets none when the site breaks down between two of them', async () => {
    const { service, done, go } = library(3, 2, 1);
    go(2, 'failed');
    go(1, 'failed');
    for (let hour = 0; hour < 3; hour++) await service.everyMinute();
    expect(done).toEqual([3]);
  });

  it('passes a book by that the site breaks over while it answers others', async () => {
    const { service, books, done, go } = library(9, 1);
    go(9, 'failed');
    await service.everyMinute();
    expect(done).toEqual([1]);
    books.push(2);
    await service.everyMinute();
    expect(done).toEqual([1, 9, 2]);
  });

  it('gives up on the last book after a day', async () => {
    const { service, done, asked, go } = library(9);
    go(9, 'failed');
    for (let hour = 0; hour < 50; hour++) await service.everyMinute();
    expect(asked).toHaveLength(24);
    expect(done).toEqual([9]);
  });

  it('stops for the day when the site has had enough', async () => {
    const { service, done, asked, go } = library(2, 1);
    go(2, 'closed');
    await service.everyMinute();
    expect({ done, asked }).toEqual({ done: [], asked: [2] });
  });
});
