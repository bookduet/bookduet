"""Makes the small books the tests read, into the folder given. The text is our own and free for any use.

Run it with calibre, which has all it needs: calibre-debug make.py ../../test-resources/samples
The files are kept in the repository, so that no test needs calibre.
"""
import io
import random
import subprocess
import sys
import zipfile
from pathlib import Path

from PIL import Image, ImageDraw

out = Path(sys.argv[-1])
out.mkdir(parents=True, exist_ok=True)
Dated = (2026, 1, 1, 0, 0, 0)

Russian = (
    "Вечером город затих, и только фонарщик шёл по длинной улице.|Снег ложился на крыши, на мосты и на старые часы.|"
    "В окне напротив горела лампа, и кто-то читал вслух.|Мальчик спросил, далеко ли до реки, и никто не ответил.|"
    "Утром пришёл почтальон и принёс письмо без адреса.|На площади продавали горячий хлеб и синие яблоки.|"
    "Старая собака знала дорогу лучше всех.|Дождь перестал так же внезапно, как начался."
).split("|")
English = (
    "In the evening the town grew quiet, and only the lamplighter walked down the long street.|"
    "Snow settled on the roofs, on the bridges and on the old clock.|"
    "A lamp burned in the window opposite, and somebody was reading aloud.|"
    "The boy asked how far it was to the river, and nobody answered.|"
    "In the morning the postman brought a letter without an address.|The old dog knew the way better than anyone."
).split("|")
Hebrew = (
    "בערב נעשתה העיר שקטה, ורק מדליק הפנסים הלך ברחוב הארוך.|השלג ירד על הגגות, על הגשרים ועל השעון הישן.|"
    "בחלון ממול דלקה מנורה, ומישהו קרא בקול.|הילד שאל כמה רחוק הנהר, ואיש לא ענה."
).split("|")


def paragraphs(sentences, count, seed):
    chance = random.Random(seed)
    return [" ".join(chance.choices(sentences, k=chance.randint(3, 7))) for _ in range(count)]


def picture(words, size=(360, 220)):
    image = Image.new("P", size, 0)
    image.putpalette([240, 235, 225, 60, 80, 110, 190, 90, 60])
    draw = ImageDraw.Draw(image)
    draw.rectangle([20, size[1] // 2, size[0] - 20, size[1] - 20], fill=1)
    draw.ellipse([size[0] - 100, 20, size[0] - 40, 80], fill=2)
    draw.text((24, 24), words, fill=1)
    to = io.BytesIO()
    image.save(to, "PNG", optimize=True)
    return to.getvalue()


def pack(name, files, stored=()):
    with zipfile.ZipFile(out / name, "w", zipfile.ZIP_DEFLATED) as to:
        for path, content in files.items():
            entry = zipfile.ZipInfo(path, Dated)
            entry.compress_type = zipfile.ZIP_STORED if path in stored else zipfile.ZIP_DEFLATED
            to.writestr(entry, content)


Container = (
    '<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">'
    '<rootfiles><rootfile full-path="OEBPS/book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>'
)


def xhtml(title, body, lang, head="", attributes=""):
    return (
        f'<?xml version="1.0" encoding="utf-8"?><html xmlns="http://www.w3.org/1999/xhtml" '
        f'xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="{lang}" lang="{lang}" {attributes}>'
        f"<head><title>{title}</title>{head}</head><body>{body}</body></html>"
    )


def epub(name, title, chapters, extra=None, lang="ru"):
    """[chapters] are (file, title, content)."""
    extra = extra or {}
    kinds = {"png": "image/png", "css": "text/css", "js": "text/javascript", "svg": "image/svg+xml"}
    items = "".join(
        f'<item id="c{n}" href="{file}" media-type="application/xhtml+xml"/>' for n, (file, _, _) in enumerate(chapters)
    ) + "".join(
        f'<item id="x{n}" href="{file}" media-type="{kinds[file.split(".")[-1]]}"/>' for n, file in enumerate(extra)
    )
    spine = "".join(f'<itemref idref="c{n}"/>' for n in range(len(chapters)))
    toc = "".join(f'<li><a href="{file}">{title}</a></li>' for file, title, _ in chapters)
    opf = (
        '<?xml version="1.0" encoding="utf-8"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0" '
        'unique-identifier="id"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">'
        f'<dc:identifier id="id">bookduet-{name}</dc:identifier><dc:title>{title}</dc:title>'
        f"<dc:creator>BookDuet</dc:creator><dc:language>{lang}</dc:language>"
        '<meta property="dcterms:modified">2026-01-01T00:00:00Z</meta></metadata><manifest>'
        f'<item id="nav" href="nav.xhtml" properties="nav" media-type="application/xhtml+xml"/>{items}</manifest>'
        f"<spine>{spine}</spine></package>"
    )
    nav = xhtml("Contents", f'<nav epub:type="toc"><ol>{toc}</ol></nav>', lang)
    files = {"mimetype": "application/epub+zip", "META-INF/container.xml": Container, "OEBPS/book.opf": opf}
    files["OEBPS/nav.xhtml"] = nav
    files |= {f"OEBPS/{file}": content for file, _, content in chapters}
    files |= {f"OEBPS/{file}": content for file, content in extra.items()}
    pack(name, files, stored=("mimetype",))


def html(texts):
    return "".join(f"<p>{text}</p>" for text in texts)


def town():
    first = (
        '<h1>Глава 1</h1><p>Фонарщик зажёг первый фонарь<a epub:type="noteref" href="#n1">1</a> и пошёл дальше.</p>'
        '<p><img src="town.png" alt="Город под снегом"/></p>' + html(paragraphs(Russian, 60, 1))
        + '<p><a href="two.xhtml">Дальше по-английски</a>, а <a href="https://example.org/town">карта</a> в сети.</p>'
        + '<aside epub:type="footnote" id="n1"><p>Фонари в этом городе газовые.</p></aside>'
    )
    epub(
        "town.epub",
        "Город под снегом",
        [
            ("one.xhtml", "Глава 1", xhtml("Глава 1", first, "ru")),
            ("two.xhtml", "Chapter 2", xhtml("Chapter 2", "<h1>Chapter 2</h1>" + html(paragraphs(English, 60, 2)), "en")),
            (
                "three.xhtml",
                "פרק 3",
                xhtml("פרק 3", "<h1>פרק 3</h1>" + html(paragraphs(Hebrew, 60, 3)), "he", attributes='dir="rtl"'),
            ),
        ],
        {"town.png": picture("town")},
    )
    for ending in ("azw3", "mobi"):
        subprocess.run(["ebook-convert", out / "town.epub", out / f"town.{ending}"], check=True, stdout=subprocess.DEVNULL)


def fiction():
    import base64

    image = base64.b64encode(picture("town")).decode()
    chapters = "".join(
        f"<section><title><p>Глава {n}</p></title>"
        + (
            '<p>Фонарщик зажёг первый фонарь<a l:href="#n1" type="note">[1]</a> и пошёл дальше.</p>'
            '<image l:href="#town.png"/>'
            if n == 1
            else ""
        )
        + html(paragraphs(Russian, 40, 10 + n))
        + "</section>"
        for n in range(1, 4)
    )
    text = (
        '<?xml version="1.0" encoding="{}"?><FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" '
        'xmlns:l="http://www.w3.org/1999/xlink"><description><title-info><genre>prose</genre><author>'
        "<first-name>Book</first-name><last-name>Duet</last-name></author><book-title>Город под снегом</book-title>"
        f"<lang>ru</lang></title-info></description><body>{chapters}</body>"
        '<body name="notes"><section id="n1"><title><p>1</p></title><p>Фонари в этом городе газовые.</p></section></body>'
        f'<binary id="town.png" content-type="image/png">{image}</binary></FictionBook>'
    )
    (out / "town.fb2").write_bytes(text.format("windows-1251").encode("cp1251"))
    pack("town.fb2.zip", {"town.fb2": text.format("utf-8").encode()})


def plain():
    texts = [f"Глава {n}\r\n\r\n" + "\r\n\r\n".join(paragraphs(Russian, 30, 20 + n)) for n in range(1, 4)]
    (out / "town.txt").write_bytes("\r\n\r\n\r\n".join(texts).encode("cp1251"))


def pictures():
    pages = [picture(f"page {n}", (480, 720)) for n in range(1, 5)]
    pack("town.cbz", {f"page{n:02}.png": page for n, page in enumerate(pages, 1)})
    first, *rest = [Image.open(io.BytesIO(page)).convert("RGB") for page in pages]
    first.save(out / "town.pdf", save_all=True, append_images=rest, resolution=100)


def hostile():
    """Tries what a book must not: to run scripts and to tell somebody that it is being read."""
    there = "https://hostile.example"
    head = (
        f'<script>document.documentElement.dataset.ran="inline"</script><script src="bad.js"></script>'
        f'<script src="{there}/bad.js"></script><link rel="stylesheet" href="{there}/bad.css"/>'
        f'<link rel="stylesheet" href="bad.css"/><meta http-equiv="refresh" content="1;url={there}/refresh"/>'
        f'<base href="{there}/"/>'
    )
    body = (
        "<h1>Глава 1</h1><p id=\"start\">Эта книга хочет больше, чем ей можно.</p>"
        f'<img src="{there}/seen.png" onerror="document.documentElement.dataset.ran=\'onerror\'" alt=""/>'
        '<img src="nothing.png" onerror="document.documentElement.dataset.ran=\'onerror\'" alt=""/>'
        f'<iframe src="{there}/frame"></iframe><iframe srcdoc="&lt;script&gt;top.document.title=\'ran\'&lt;/script&gt;">'
        f'</iframe><object data="{there}/object"></object><video src="{there}/video" autoplay="autoplay"></video>'
        f'<form action="{there}/form"><input name="a"/><button>Send</button></form>'
        '<svg xmlns="http://www.w3.org/2000/svg" width="10" height="10">'
        "<script>document.documentElement.dataset.ran=\"svg\"</script></svg>"
        "<p><a href=\"javascript:document.documentElement.dataset.ran='link'\">Нажми сюда</a></p>"
        + html(paragraphs(Russian, 20, 30))
    )
    epub(
        "hostile.epub",
        "Недобрая книга",
        [("one.xhtml", "Глава 1", xhtml("Глава 1", body, "ru", head))],
        {
            "bad.js": 'document.documentElement.dataset.ran = "file"',
            "bad.css": f'@import url("{there}/import.css"); body {{ background: url("{there}/background.png") }}',
        },
    )


town()
fiction()
plain()
pictures()
hostile()
