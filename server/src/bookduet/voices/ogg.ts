// Sentences are kept as Ogg Opus files of their own. Here they become one without being packed anew: their packets follow
// each other in the pages of a single stream. What they begin and end with is silence, so nobody hears the seams.

/** Opus counts in these, whatever rate the sound had. */
export const A_SECOND = 48_000;

const FIRST = 2;
const LAST = 4;
/** What a page begins with, before the sizes of its parts. */
const HEAD = 27;
const MOST_PARTS = 255;
/** What a part is long unless it is the last one of its packet. */
const FULL = 255;

/** The packets of an Ogg file. The first two tell about it. */
function packetsIn(ogg: Buffer): Buffer[] {
  const packets: Buffer[] = [];
  let begun: Buffer[] = [];
  for (let at = 0; at < ogg.length;) {
    if (ogg.toString('latin1', at, at + 4) !== 'OggS') throw new Error('This is no Ogg file');
    const sizes = ogg.subarray(at + HEAD, at + HEAD + ogg[at + HEAD - 1]);
    at += HEAD + sizes.length;
    let from = at;
    for (const size of sizes) {
      at += size;
      if (size === FULL) continue;
      packets.push(begun.length ? Buffer.concat([...begun, ogg.subarray(from, at)]) : ogg.subarray(from, at));
      begun = [];
      from = at;
    }
    if (from < at) begun.push(ogg.subarray(from, at));
  }
  return packets;
}

/** How long a packet sounds, as its first bytes tell (RFC 6716, 3.1). */
function samplesIn(packet: Buffer): number {
  const kind = packet[0] >> 3;
  const frame = kind < 12 ? [480, 960, 1920, 2880][kind % 4] : kind < 16 ? [480, 960][kind % 2] : [120, 240, 480, 960][kind % 4];
  const many = [1, 2, 2, packet[1] & 63][packet[0] & 3];
  return frame * many;
}

const lengthIn = (packets: Buffer[]): number => packets.slice(2).reduce((sum, packet) => sum + samplesIn(packet), 0);

/** How many samples [ogg] adds to what it is joined to. */
export const lengthOf = (ogg: Buffer): number => lengthIn(packetsIn(ogg));

/** How many samples a player leaves out at the beginning of [ogg]. */
export const skippedIn = (ogg: Buffer): number => packetsIn(ogg)[0].readUInt16LE(10);

/** All of [sounds] one after the other, as one file. */
export function joined(sounds: Buffer[]): Buffer {
  if (!sounds.length) throw new Error('There is nothing to join');
  const all = sounds.map(packetsIn);
  const pages = new Pages();
  const [about, notes] = all[0];
  pages.add([about], 0, FIRST);
  pages.add([notes], 0);
  const packets = all.flatMap((one) => one.slice(2));
  let [page, parts, samples, pageBegan]: [Buffer[], number, number, number] = [[], 0, 0, 0];
  for (const packet of packets) {
    const [more, long] = [partsOf(packet), samplesIn(packet)];
    // A player finds a place by its page, so none is longer than a second.
    if (page.length && (parts + more > MOST_PARTS || samples + long - pageBegan > A_SECOND)) {
      pages.add(page, samples);
      [page, parts, pageBegan] = [[], 0, samples];
    }
    page.push(packet);
    parts += more;
    samples += long;
  }
  pages.add(page, samples, LAST);
  return Buffer.concat(pages.all);
}

const partsOf = (packet: Buffer): number => Math.floor(packet.length / FULL) + 1;

class Pages {
  readonly all: Buffer[] = [];
  private many = 0;

  /** With whole [packets], after which a player has heard so many [samples]. */
  add(packets: Buffer[], samples: number, flags = 0): void {
    const sizes = packets.flatMap((packet) => [...Array<number>(partsOf(packet) - 1).fill(FULL), packet.length % FULL]);
    const head = Buffer.alloc(HEAD);
    head.write('OggS', 0, 'latin1');
    head[5] = flags;
    head.writeBigInt64LE(BigInt(samples), 6);
    // The stream needs a number, and there is only this one.
    head.writeUInt32LE(1, 14);
    head.writeUInt32LE(this.many++, 18);
    head[HEAD - 1] = sizes.length;
    const page = Buffer.concat([head, Buffer.from(sizes), ...packets]);
    page.writeUInt32LE(sumOf(page), 22);
    this.all.push(page);
  }
}

const SUMS = Uint32Array.from({ length: 256 }, (_, byte) => {
  let sum = byte << 24;
  for (let bit = 0; bit < 8; bit++) sum = sum & 0x80000000 ? (sum << 1) ^ 0x04c11db7 : sum << 1;
  return sum >>> 0;
});

/** By which players see that a page is whole. Not the CRC-32 of zlib: Ogg reads the bits the other way round. */
function sumOf(page: Buffer): number {
  let sum = 0;
  for (const byte of page) sum = ((sum << 8) ^ SUMS[(sum >>> 24) ^ byte]) >>> 0;
  return sum;
}
