#!/usr/bin/env python3
"""Writes the sample books of the app's tests into android/bookduet/test-resources/samples.

They are in git, so this runs only to change them. It needs calibre's ebook-convert for the two Kindle formats.
"""

import base64
import struct
import subprocess
import sys
import zipfile
import zlib
from pathlib import Path

HERE = Path(__file__).resolve().parents[2] / "android/bookduet/test-resources/samples"
WHEN = (2026, 12, 25, 0, 0, 0)

ALICE = [
    ("Down the Rabbit-Hole", "Alice was beginning to get very tired of sitting by her sister on the bank, and of having "
     "nothing to do: once or twice she had peeped into the book her sister was reading, but it had no pictures or "
     "conversations in it, “and what is the use of a book,” thought Alice “without pictures or conversations?”"),
    ("The Pool of Tears", "“Curiouser and curiouser!” cried Alice (she was so much surprised, that for the moment she "
     "quite forgot how to speak good English); “now I’m opening out like the largest telescope that ever was! Good-bye, "
     "feet!”"),
    ("A Caucus-Race and a Long Tale", "They were indeed a queer-looking party that assembled on the bank: the birds with "
     "draggled feathers, the animals with their fur clinging close to them, and all dripping wet, cross, and "
     "uncomfortable."),
]
KASHTANKA = [
    ("Дурное поведение", "Молодая рыжая собака — помесь такса с дворняжкой — очень похожая мордой на лисицу, бегала взад "
     "и вперед по тротуару и беспокойно оглядывалась по сторонам."),
    ("Таинственный незнакомец", "Когда она опомнилась, музыка уже не играла и на улице не было ни души."),
]


def picture(width=60, height=90, colour=(0x2A, 0x5A, 0x7A)):
    """A PNG of one colour."""
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    rows = b"".join(b"\0" + bytes(colour) * width for _ in range(height))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b""))


def zipped(path, entries):
    with zipfile.ZipFile(path, "w") as out:
        for name, data in entries:
            how = zipfile.ZIP_STORED if name == "mimetype" else zipfile.ZIP_DEFLATED
            out.writestr(zipfile.ZipInfo(name, WHEN), data, how)


# Text ------------------------------------------------------------------------

def epub(path):
    head = '<?xml version="1.0" encoding="utf-8"?>\n'
    pages = [(f"c{n}.xhtml", f'{head}<html xmlns="http://www.w3.org/1999/xhtml"><head><title>{title}</title></head><body>'
              f"<h1>{title}</h1><p>{text}</p></body></html>") for n, (title, text) in enumerate(ALICE, 1)]
    items = "".join(f'<item id="c{n}" href="{name}" media-type="application/xhtml+xml"/>' for n, (name, _) in enumerate(pages, 1))
    order = "".join(f'<itemref idref="c{n}"/>' for n in range(1, len(pages) + 1))
    package = f'''{head}<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id">
<metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
<dc:identifier id="id">urn:isbn:9780000000002</dc:identifier>
<dc:title>Alice's Adventures in Wonderland</dc:title>
<dc:creator id="author">Lewis Carroll</dc:creator><meta refines="#author" property="role">aut</meta>
<dc:creator id="artist">John Tenniel</dc:creator><meta refines="#artist" property="role">ill</meta>
<dc:language>en-GB</dc:language><dc:date>1865-11-26</dc:date>
<dc:description>&lt;p&gt;A girl follows a &lt;b&gt;white rabbit&lt;/b&gt;.&lt;/p&gt;</dc:description>
<dc:subject>Fantasy</dc:subject><dc:subject>Children's books</dc:subject>
<meta property="belongs-to-collection" id="series">Alice</meta><meta refines="#series" property="group-position">1</meta>
<meta property="dcterms:modified">2026-12-25T00:00:00Z</meta><meta name="cover" content="cover"/>
</metadata>
<manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
<item id="cover" href="cover.png" media-type="image/png" properties="cover-image"/>{items}</manifest>
<spine>{order}</spine></package>'''
    links = "".join(f'<li><a href="c{n}.xhtml">{title}</a></li>' for n, (title, _) in enumerate(ALICE, 1))
    nav = (f'{head}<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Contents'
           f'</title></head><body><nav epub:type="toc"><ol>{links}</ol></nav></body></html>')
    container = (f'{head}<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles>'
                 '<rootfile full-path="OPS/book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>')
    zipped(path, [("mimetype", "application/epub+zip"), ("META-INF/container.xml", container), ("OPS/book.opf", package),
                  ("OPS/nav.xhtml", nav), ("OPS/cover.png", picture())] + [(f"OPS/{name}", text) for name, text in pages])


def fictionbook():
    body = "".join(f"<section><title><p>{title}</p></title><p>{text}</p></section>" for title, text in KASHTANKA)
    cover = base64.b64encode(picture(colour=(0x7A, 0x2F, 0x2A))).decode()
    return f'''<?xml version="1.0" encoding="windows-1251"?>
<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
<description><title-info><genre>prose_rus_classic</genre><genre>child_prose</genre>
<author><first-name>Антон</first-name><middle-name>Павлович</middle-name><last-name>Чехов</last-name></author>
<book-title>Каштанка</book-title><annotation><p>Рассказ о собаке,</p><p>которая потерялась.</p></annotation>
<date value="1887-12-25">1887</date><coverpage><image l:href="#cover.png"/></coverpage><lang>ru</lang>
<sequence name="Рассказы" number="2"/></title-info><document-info><id>bookduet-sample</id></document-info></description>
<body>{body}</body>
<binary id="cover.png" content-type="image/png">{cover}</binary>
</FictionBook>'''.encode("windows-1251")


def pdf(path):
    objects = [b"<</Type/Catalog/Pages 2 0 R>>", b"<</Type/Pages/Kids[3 0 R]/Count 1>>",
               b"<</Type/Page/Parent 2 0 R/MediaBox[0 0 200 300]/Contents 4 0 R/Resources<</Font<</F 5 0 R>>>>>>",
               None, b"<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>",
               b"<</Title(The Raven)/Author(Edgar Allan Poe)>>"]
    text = b"BT /F 12 Tf 20 200 Td (Once upon a midnight dreary) Tj ET"
    objects[3] = b"<</Length %d>>stream\n%s\nendstream" % (len(text), text)
    out, places = b"%PDF-1.4\n", []
    for number, body in enumerate(objects, 1):
        places.append(len(out))
        out += b"%d 0 obj%s endobj\n" % (number, body)
    table = b"".join(b"%010d 00000 n \n" % place for place in places)
    path.write_bytes(out + b"xref\n0 %d\n0000000000 65535 f \n%strailer<</Size %d/Root 1 0 R/Info 6 0 R>>\nstartxref\n%d\n%%%%EOF"
                     % (len(places) + 1, table, len(places) + 1, len(out)))


# Sound: all of it silent. ------------------------------------------------------

def id3(tags, cover=None):
    def frame(kind, data):
        return kind + struct.pack(">IH", len(data), 0) + data
    body = b"".join(frame(kind.encode(), b"\1" + text.encode("utf-16")) for kind, text in tags.items())
    if cover:
        body += frame(b"APIC", b"\0image/png\0\3\0" + cover)
    size = len(body)
    return b"ID3\3\0\0" + bytes((size >> shift) & 0x7F for shift in (21, 14, 7, 0)) + body


def mp3(path, seconds, tags, cover=None):
    # MPEG 1 layer III, 32 kbit/s, 44.1 kHz, mono: 104 bytes hold 26 ms. All zeros after the header is silence.
    path.write_bytes(id3(tags, cover) + (b"\xff\xfb\x10\xc4" + bytes(100)) * round(seconds * 44100 / 1152))


SILENT_AAC = bytes([0x00, 0xC8, 0x00, 0x80, 0x23, 0x80])


def aac(path, seconds):
    size = len(SILENT_AAC) + 7
    # ADTS: AAC-LC, 44.1 kHz, mono.
    head = bytes([0xFF, 0xF1, 0x50, 0x40 | size >> 11, size >> 3 & 0xFF, (size & 7) << 5 | 0x1F, 0xFC])
    path.write_bytes((head + SILENT_AAC) * round(seconds * 44100 / 1024))


def box(kind, *parts):
    data = b"".join(parts)
    return struct.pack(">I", len(data) + 8) + kind + data


def full(kind, *parts, version=0, flags=0):
    return box(kind, struct.pack(">I", version << 24 | flags), *parts)


MATRIX = struct.pack(">9I", 0x10000, 0, 0, 0, 0x10000, 0, 0, 0, 0x40000000)


def track(number, scale, kind, entry, sizes, spans, offsets, flags, header, extra=b""):
    length = sum(spans)
    total = length * 1000 // scale
    handler = full(b"hdlr", bytes(4), kind, bytes(12), b"\0")
    table = box(b"stbl", full(b"stsd", struct.pack(">I", 1), entry),
                full(b"stts", struct.pack(">I", len(spans)), *(struct.pack(">II", 1, span) for span in spans)),
                full(b"stsc", struct.pack(">I", 1), struct.pack(">III", 1, 1, 1)),
                full(b"stsz", struct.pack(">II", 0, len(sizes)), *(struct.pack(">I", size) for size in sizes)),
                full(b"stco", struct.pack(">I", len(offsets)), *(struct.pack(">I", at) for at in offsets)))
    here = full(b"dref", struct.pack(">I", 1), full(b"url ", flags=1))
    return box(b"trak", full(b"tkhd", struct.pack(">IIIII", 0, 0, number, 0, total), bytes(8), struct.pack(">HHHH", 0, 0, 0x100, 0),
                             MATRIX, bytes(8), flags=flags), extra,
               box(b"mdia", full(b"mdhd", struct.pack(">IIIIHH", 0, 0, scale, length, 0x55C4, 0)), handler,
                   box(b"minf", header, box(b"dinf", here), table)))


def m4b(path, chapters, seconds, tags, cover):
    """An audiobook with its chapters written both ways: as a text track, and as Nero's list."""
    rate, span = 44100, 1024
    count = round(len(chapters) * seconds * rate / span)
    config = bytes([0x03, 25, 0, 1, 0, 0x04, 17, 0x40, 0x15, 0, 0, 0]) + struct.pack(">II", 32000, 32000) + bytes([0x05, 2, 0x12, 0x08, 0x06, 1, 2])
    sound = box(b"mp4a", bytes(6), struct.pack(">H", 1), bytes(8), struct.pack(">HHHHI", 1, 16, 0, 0, rate << 16), full(b"esds", config))
    words = box(b"text", bytes(6), struct.pack(">H", 1), bytes(43))
    texts = [struct.pack(">H", len(name.encode())) + name.encode() for name in chapters]

    def item(kind, data, how):
        return box(kind, box(b"data", struct.pack(">II", how, 0), data))
    listed = box(b"ilst", *(item(kind, text.encode(), 1) for kind, text in tags), item(b"covr", cover, 14))
    meta = full(b"meta", full(b"hdlr", bytes(4), b"mdir", b"appl", bytes(8), b"\0"), listed)
    names = b"".join(struct.pack(">QB", n * seconds * 10_000_000, len(name.encode())) + name.encode() for n, name in enumerate(chapters))
    nero = full(b"chpl", bytes(4), bytes([len(chapters)]), names, version=1)

    def movie(start):
        frames = [start + n * len(SILENT_AAC) for n in range(count)]
        ends = [start + count * len(SILENT_AAC) + sum(map(len, texts[:n])) for n in range(len(texts))]
        audio = track(1, rate, b"soun", sound, [len(SILENT_AAC)] * count, [span] * count, frames, 3, full(b"smhd", bytes(4)),
                      box(b"tref", box(b"chap", struct.pack(">I", 2))))
        text = track(2, 1000, b"text", words, list(map(len, texts)), [seconds * 1000] * len(texts), ends, 0,
                     box(b"gmhd", full(b"gmin", bytes(12)), box(b"text", MATRIX)))
        head = full(b"mvhd", struct.pack(">IIII", 0, 0, 1000, len(chapters) * seconds * 1000), struct.pack(">IH", 0x10000, 0x100), bytes(10),
                    MATRIX, bytes(24), struct.pack(">I", 3))
        return box(b"moov", head, audio, text, box(b"udta", meta, nero))
    kind = box(b"ftyp", b"M4B ", struct.pack(">I", 0), b"M4B mp42isom")
    start = len(kind) + len(movie(0)) + 8
    path.write_bytes(kind + movie(start) + box(b"mdat", SILENT_AAC * count, *texts))


def crc(data, bits, poly):
    value = 0
    for byte in data:
        value ^= byte << (bits - 8)
        for _ in range(8):
            value = (value << 1 ^ (poly if value >> (bits - 1) else 0)) & ((1 << bits) - 1)
    return value


def comments(tags):
    each = [f"{name}={text}".encode() for name, text in tags]
    return struct.pack("<I", 8) + b"BookDuet" + struct.pack("<I", len(each)) + b"".join(struct.pack("<I", len(one)) + one for one in each)


def opus(path, seconds, tags):
    def page(packets, at, number, flags):
        head = struct.pack("<4sBBqIII", b"OggS", 0, flags, at, 1, number, 0) + bytes([len(packets)]) + bytes(map(len, packets))
        data = head + b"".join(packets)
        return data[:22] + struct.pack("<I", crc(data, 32, 0x04C11DB7)) + data[26:]
    pages = [page([b"OpusHead" + struct.pack("<BBHIhB", 1, 1, 0, 48000, 0, 0)], 0, 0, 2), page([b"OpusTags" + comments(tags)], 0, 1, 0)]
    for second in range(1, seconds + 1):
        pages.append(page([b"\xf8\xff\xfe"] * 50, second * 48000, second + 1, 4 if second == seconds else 0))
    path.write_bytes(b"".join(pages))


def flac(path, seconds, tags):
    rate, size = 44100, 4096
    count = -(-seconds * rate // size)
    info = struct.pack(">HH", size, size) + bytes(6) + struct.pack(">Q", rate << 44 | 15 << 36 | count * size) + bytes(16)
    out = b"fLaC" + bytes([0]) + struct.pack(">I", len(info))[1:] + info
    words = comments(tags)
    out += bytes([0x84]) + struct.pack(">I", len(words))[1:] + words
    for number in range(count):
        head = b"\xff\xf8\xc9\x08" + chr(number).encode()
        head += bytes([crc(head, 8, 0x07)])
        frame = head + bytes(3)
        out += frame + struct.pack(">H", crc(frame, 16, 0x8005))
    path.write_bytes(out)


def main():
    HERE.mkdir(parents=True, exist_ok=True)
    epub(HERE / "alice.epub")
    for kind in ("azw3", "mobi"):
        subprocess.run(["ebook-convert", HERE / "alice.epub", HERE / f"alice.{kind}"], check=True, stdout=subprocess.DEVNULL)
    (HERE / "kashtanka.fb2").write_bytes(fictionbook())
    zipped(HERE / "kashtanka.fb2.zip", [("kashtanka.fb2", fictionbook())])
    pdf(HERE / "raven.pdf")
    m4b(HERE / "alice.m4b", [title for title, _ in ALICE], 20,
        [(b"\xa9nam", "Alice's Adventures in Wonderland"), (b"\xa9alb", "Alice's Adventures in Wonderland"), (b"\xa9ART", "Lewis Carroll"),
         (b"\xa9wrt", "Nora Reader"), (b"\xa9gen", "Audiobook"), (b"\xa9day", "2024")], picture(60, 60))
    mp3(HERE / "raven.mp3", 65, {"TIT2": "The Raven", "TPE1": "Edgar Allan Poe", "TCOM": "Nora Reader", "TYER": "1845"}, picture(60, 60))
    parts = HERE / "kashtanka"
    parts.mkdir(exist_ok=True)
    for number, (title, _) in enumerate(KASHTANKA, 1):
        mp3(parts / f"{number}.mp3", 30 * number,
            {"TIT2": title, "TALB": "Каштанка", "TPE1": "Антон Чехов", "TPE2": "Антон Чехов", "TCOM": "Иван Чтец", "TRCK": str(number)})
    opus(HERE / "raven.opus", 30, [("TITLE", "The Raven"), ("ARTIST", "Edgar Allan Poe"), ("COMPOSER", "Nora Reader"), ("DATE", "1845")])
    flac(HERE / "raven.flac", 30, [("TITLE", "The Raven"), ("ARTIST", "Edgar Allan Poe")])
    aac(HERE / "raven.aac", 30)


if __name__ == "__main__":
    sys.exit(main())
