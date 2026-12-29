import { BadRequestException, ConflictException, ForbiddenException, NotFoundException } from '@nestjs/common';
import { mkdtemp, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

import type { RequestUser } from '../../common/types/request-user';
import type { Target } from './drop.repository';
import { OwnerService } from './owner.service';

const library = (id: number, more: Partial<Target> = {}): Target => ({
  ...{ id, name: `Library ${id}`, readOnly: false, folderId: id, path: `/library/${id}`, allowedFormats: [] },
  ...more,
});
const owner = { id: 1, isSuperuser: true } as RequestUser;
const child = { id: 2, isSuperuser: false } as RequestUser;

describe('What the owner of the server sees and says of the drop folder', () => {
  const drops = { target: vi.fn() };
  const repository = {
    libraries: vi.fn(),
    chosen: vi.fn(),
    choose: vi.fn(),
    questions: vi.fn(),
    reports: vi.fn(),
    problems: vi.fn(),
    reportsOf: vi.fn(),
    question: vi.fn(),
    answer: vi.fn(),
  };
  const merges = { preview: vi.fn(), start: vi.fn(), getJob: vi.fn() };
  let service: OwnerService;

  beforeEach(() => {
    vi.resetAllMocks();
    drops.target.mockResolvedValue(library(4));
    repository.libraries.mockResolvedValue([library(3, { readOnly: true }), library(4), library(5)]);
    repository.chosen.mockResolvedValue(4);
    repository.questions.mockResolvedValue({ questions: [], waiting: 0 });
    repository.reports.mockResolvedValue([]);
    repository.problems.mockResolvedValue([]);
    repository.reportsOf.mockResolvedValue([]);
    repository.question.mockResolvedValue({ id: 7, bookId: 70, otherId: 71 });
    merges.preview.mockResolvedValue({ previewToken: 'token', blockers: [] });
    merges.start.mockResolvedValue({ jobId: 'job' });
    merges.getJob.mockResolvedValue({ status: 'done' });
    service = new OwnerService({ path: '/drop' }, drops as never, repository as never, merges as never);
  });

  it('is for nobody else', async () => {
    await expect(service.get(child)).rejects.toThrow(ForbiddenException);
    await expect(service.choose(child, 4)).rejects.toThrow(ForbiddenException);
    await expect(service.answer(child, 7, false)).rejects.toThrow(ForbiddenException);
    expect(repository.choose).not.toHaveBeenCalled();
    expect(repository.answer).not.toHaveBeenCalled();
  });

  it('names the library, and those that could be chosen instead', async () => {
    expect(await service.get(owner)).toMatchObject({
      path: '/drop',
      problem: null,
      library: { id: 4, name: 'Library 4' },
      libraries: [
        { id: 4, name: 'Library 4' },
        { id: 5, name: 'Library 5' },
      ],
    });
  });

  it('says what keeps books from being filed', async () => {
    drops.target.mockResolvedValue('library');
    repository.chosen.mockResolvedValue(null);
    expect(await service.get(owner)).toMatchObject({ problem: 'library', library: null });
  });

  it('tells of a problem as long as its file is there', async () => {
    const root = await mkdtemp(join(tmpdir(), 'bookduet-owner-'));
    onTestFinished(() => rm(root, { recursive: true }));
    await writeFile(join(root, 'here.epub'), 'x');
    const path = (name: string) => join(root, name);
    repository.problems.mockResolvedValue([
      { id: 3, path: path('here.epub') },
      { id: 2, path: path('gone.epub') },
      // Nobody can tell, so it is told of.
      { id: 1, path: path('x'.repeat(300)) },
    ]);
    repository.reportsOf.mockImplementation((ids: number[]) => Promise.resolve([...ids].reverse().map((id) => ({ id }))));
    expect((await service.get(owner)).problems).toEqual([{ id: 3 }, { id: 1 }]);
  });

  it('takes only a library that books can be put into', async () => {
    await expect(service.choose(owner, 3)).rejects.toThrow(BadRequestException);
    await expect(service.choose(owner, 9)).rejects.toThrow(BadRequestException);
    expect(repository.choose).not.toHaveBeenCalled();
    await service.choose(owner, 5);
    expect(repository.choose).toHaveBeenCalledWith(5);
  });

  it('puts the recording into the book when they are the same', async () => {
    merges.getJob.mockResolvedValueOnce({ status: 'running' });
    await service.answer(owner, 7, true);
    const books = { targetBookId: 71, sourceBookIds: [70] };
    expect(merges.preview).toHaveBeenCalledWith(books, owner);
    expect(merges.start).toHaveBeenCalledWith({ ...books, previewToken: 'token' }, owner);
    expect(merges.getJob).toHaveBeenCalledTimes(2);
    expect(repository.answer).toHaveBeenCalledWith(7, true);
  });

  it('leaves both books alone when they are not', async () => {
    await service.answer(owner, 7, false);
    expect(merges.preview).not.toHaveBeenCalled();
    expect(repository.answer).toHaveBeenCalledWith(7, false);
  });

  it('keeps the question when the books could not be put together', async () => {
    merges.preview.mockResolvedValueOnce({ previewToken: null, blockers: [{ code: 'LIBRARY_BUSY' }] });
    await expect(service.answer(owner, 7, true)).rejects.toMatchObject({ response: { errorCode: 'LIBRARY_BUSY' } });
    for (const status of ['failed', 'rolled_back']) {
      merges.getJob.mockResolvedValueOnce({ status });
      await expect(service.answer(owner, 7, true)).rejects.toThrow(ConflictException);
    }
    expect(repository.answer).not.toHaveBeenCalled();
  });

  it('takes one answer to a question', async () => {
    const first = service.answer(owner, 7, false);
    await expect(service.answer(owner, 7, true)).rejects.toMatchObject({ response: { errorCode: 'MERGE_IN_PROGRESS' } });
    await first;
    repository.question.mockResolvedValue(null);
    await expect(service.answer(owner, 7, true)).rejects.toThrow(NotFoundException);
    expect(merges.start).not.toHaveBeenCalled();
  });
});
