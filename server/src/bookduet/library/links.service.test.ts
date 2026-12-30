import { LinksService } from './links.service';

/** A library in which `count` books have no work yet. */
function library(count: number) {
  let left = count;
  const linked: { bookId: number; workId: number | null }[] = [];
  const repository = {
    unlinked: vi.fn((most: number) => {
      const some = Math.min(most, left);
      left -= some;
      return Promise.resolve(
        Array.from({ length: some }, (_, at) => ({ id: left + at + 1, called: 'x', book: { title: `${left + at + 1}`, author: '' } })),
      );
    }),
    link: vi.fn((links: typeof linked) => Promise.resolve(void linked.push(...links))),
    unlinkRenamed: vi.fn().mockResolvedValue(undefined),
  };
  // A title of one figure says nothing here.
  const works = {
    of: vi.fn((books: { title: string }[]) => Promise.resolve(books.map(({ title }) => (title.length > 1 ? { id: Number(title) } : null)))),
  };
  return { service: new LinksService(repository as never, works as never), repository, works, linked };
}

describe('Linking the books of a library to works', () => {
  it('goes on until every book has one', async () => {
    const { service, repository, linked } = library(450);
    await service.everyMinute();
    expect(linked).toHaveLength(450);
    expect(repository.unlinked).toHaveBeenCalledTimes(3);
    expect(linked.find(({ bookId }) => bookId === 10)!.workId).toBe(10);
    // It is written down that nobody can find this one, so that it isn't looked at every minute.
    expect(linked.find(({ bookId }) => bookId === 9)!.workId).toBeNull();
  });

  it('does not begin twice at once, and goes on after a failure', async () => {
    const { service, repository, works, linked } = library(5);
    works.of.mockRejectedValueOnce(new Error('the database is away'));
    await Promise.all([service.everyMinute(), service.everyMinute()]);
    expect(repository.unlinked).toHaveBeenCalledOnce();
    expect(linked).toEqual([]);
    await service.everyMinute();
    expect(repository.unlinked).toHaveBeenCalledTimes(2);
  });

  it('looks every night for books that were renamed', async () => {
    const { service, repository } = library(0);
    await service.everyNight();
    expect(repository.unlinkRenamed).toHaveBeenCalledOnce();
  });
});
