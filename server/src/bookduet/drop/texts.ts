import { open, type FileHandle } from 'node:fs/promises';
import * as unzipper from 'unzipper';

/** These only scramble the letters' pictures. */
const OF_FONTS = new Set(['http://www.idpf.org/2008/embedding', 'http://ns.adobe.com/pdf/enc#RC']);
const EDGE = 64 * 1024;
/** RAR, 7z and zip: comics often have the name of another one. */
const ARCHIVES = ['Rar!', '7z\xbc\xaf', 'PK'];

/** Why a text can't be read: it is encrypted for whoever bought it, or a copy that broke off. */
export async function whyUseless(path: string, format: string): Promise<'locked' | 'broken' | null> {
  const file = await open(path, 'r');
  try {
    const { size } = await file.stat();
    if (size === 0) return 'broken';
    if (['epub', 'kepub', 'cbz'].includes(format)) return await ofZip(path, format !== 'cbz');
    if (['mobi', 'azw3', 'azw'].includes(format)) return await ofKindle(file, size);
    const [start, end] = [await part(file, 0), await part(file, Math.max(0, size - EDGE))].map((bytes) =>
      bytes.toString('latin1').replaceAll('\0', ''),
    );
    if (['cbr', 'cb7'].includes(format)) return ARCHIVES.some((archive) => start.startsWith(archive)) ? null : 'broken';
    if (format === 'pdf') return start.includes('%PDF-') && /%%EOF|startxref/.test(end) ? null : 'broken';
    if (format === 'fb2') return start.includes('<FictionBook') && end.includes('</FictionBook') ? null : 'broken';
    return null;
  } finally {
    await file.close();
  }
}

/** The list of what is in a zip is at its end, so one that broke off has none. */
async function ofZip(path: string, isBook: boolean): Promise<'locked' | 'broken' | null> {
  try {
    const { files } = await unzipper.Open.file(path);
    if (!isBook) return files.length > 0 ? null : 'broken';
    const named = (name: string) => files.find((file) => file.path.toLowerCase() === name);
    const said = (await named('meta-inf/encryption.xml')?.buffer())?.toString('utf8') ?? '';
    const ways = [...said.matchAll(/<(?:\w+:)?EncryptionMethod[^>]*Algorithm=["']([^"']+)/g)].map(([, way]) => way);
    if (ways.some((way) => !OF_FONTS.has(way))) return 'locked';
    return named('meta-inf/container.xml') && files.some((file) => /\.opf$/i.test(file.path)) ? null : 'broken';
  } catch (error) {
    // The disk is at fault, and not the book.
    if (typeof (error as NodeJS.ErrnoException).syscall === 'string') throw error;
    return 'broken';
  }
}

/** A list of records with their places, and the first of them says whether the rest is encrypted. */
async function ofKindle(file: FileHandle, size: number): Promise<'locked' | 'broken' | null> {
  const start = await part(file, 0);
  if (start.includes('DRMION')) return 'locked';
  const count = start.length > 78 ? start.readUInt16BE(76) : 0;
  const last = 78 + (count - 1) * 8;
  const place = await part(file, last, 4);
  if (start.toString('latin1', 60, 68) !== 'BOOKMOBI' || count === 0) return isOther(start) ? null : 'broken';
  if (place.length < 4 || place.readUInt32BE(0) >= size) return 'broken';
  const first = await part(file, start.readUInt32BE(78), 16);
  return first.length < 14 ? 'broken' : first.readUInt16BE(12) === 0 ? null : 'locked';
}

/** Rarer things that Kindles had: Topaz, KFX, and plain Palm texts. */
const isOther = (start: Buffer) => /^(?:TPZ|CONT)/.test(start.toString('latin1', 0, 4)) || start.toString('latin1', 60, 68) === 'TEXtREAd';

async function part(file: FileHandle, at: number, length = EDGE): Promise<Buffer> {
  const { buffer, bytesRead } = await file.read(Buffer.alloc(length), 0, length, at);
  return buffer.subarray(0, bytesRead);
}
