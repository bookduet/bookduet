import { ZipArchive } from 'archiver';
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { extname, join } from 'node:path';
import { buffer } from 'node:stream/consumers';

import { whyUseless } from './texts';

const SAMPLES = join(__dirname, '../../../../android/bookduet/test-resources/samples');
const encryption = (way: string) => `<encryption><enc:EncryptionMethod Algorithm="${way}"/></encryption>`;
const EPUB = { 'META-INF/container.xml': '<container/>', 'OEBPS/content.opf': '<package/>' };

describe('Whether a text can be read', () => {
  let root: string;
  const put = async (name: string, content: string | Buffer) => {
    await writeFile(join(root, name), content);
    return whyUseless(join(root, name), extname(name).slice(1));
  };
  const zip = async (files: Record<string, string>) => {
    const archive = new ZipArchive();
    for (const [name, content] of Object.entries(files)) archive.append(content, { name });
    const [bytes] = await Promise.all([buffer(archive), archive.finalize()]);
    return bytes;
  };

  beforeEach(async () => {
    root = await mkdtemp(join(tmpdir(), 'bookduet-texts-'));
  });
  afterEach(() => rm(root, { recursive: true, force: true }));

  it.each(['town.epub', 'town.fb2', 'town.pdf', 'town.cbz', 'town.mobi', 'town.azw3'])('takes %s, but not the first half of it', async (name) => {
    const whole = await readFile(join(SAMPLES, name));
    expect(await put(name, whole)).toBeNull();
    expect(await put(name, whole.subarray(0, whole.length / 2))).toBe('broken');
    expect(await put(name, '')).toBe('broken');
  });

  it('knows an EPUB that is locked from one that only hides its fonts', async () => {
    const withLock = (way: string) => zip({ ...EPUB, 'META-INF/encryption.xml': encryption(way) });
    expect(await put('bought.epub', await withLock('http://www.w3.org/2001/04/xmlenc#aes128-cbc'))).toBe('locked');
    expect(await put('fonts.epub', await withLock('http://www.idpf.org/2008/embedding'))).toBeNull();
  });

  it('takes no other zip for an EPUB', async () => {
    expect(await put('photos.epub', await zip({ 'photo.jpg': 'x' }))).toBe('broken');
  });

  it('knows a Kindle book that is locked', async () => {
    const locked = await readFile(join(SAMPLES, 'town.mobi'));
    locked.writeUInt16BE(2, locked.readUInt32BE(78) + 12);
    expect(await put('bought.mobi', locked)).toBe('locked');
    expect(await put('bought.azw', '\xeaDRMION\xee and so on')).toBe('locked');
  });

  it('leaves the rarer things of Kindles to BookOrbit', async () => {
    expect(await put('topaz.azw', 'TPZ0 and so on')).toBeNull();
    expect(await put('palm.mobi', `${'x'.repeat(60)}TEXtREAd and so on, for long enough`)).toBeNull();
    expect(await put('letter.mobi', 'Dear Ann, '.repeat(20))).toBe('broken');
  });

  it('takes a comic by what it is, whatever its name says', async () => {
    expect(await put('a.cbr', 'Rar!\x1a\x07')).toBeNull();
    expect(await put('b.cbr', await zip({ '1.jpg': 'x' }))).toBeNull();
    expect(await put('c.cb7', 'no comic')).toBe('broken');
  });

  it('reads an FB2 in two bytes a letter', async () => {
    expect(await put('wide.fb2', Buffer.from('\ufeff<FictionBook>...</FictionBook>', 'utf16le'))).toBeNull();
  });

  it('says nothing of what it does not know', async () => {
    expect(await put('notes.txt', 'x')).toBeNull();
  });
});
