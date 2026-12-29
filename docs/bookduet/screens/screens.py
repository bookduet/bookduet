"""Definitions of the first 62 BookDuet screens. Scores, counts, prices and dates are examples."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from kit import CH, D, cov, fig, head, ic, li, logo, nav, page, radio, rate, sec, tcov, tick, tog, under  # noqa: E402

P = '<div class="pad">'
E = "</div>"
R1 = "Велик был год и страшен год по рождестве Христовом 1918, от начала же революции второй."
R2 = "Был он обилен летом солнцем, а зимою снегом, и особенно высоко в небе стояли две звезды: звезда пастушеская — вечерняя Венера и красный, дрожащий Марс."
R3 = "Но дни и в мирные и в кровавые годы летят как стрела, и молодые Турбины не заметили, как в крепком морозе наступил белый, мохнатый декабрь."


def btn(text, soft=False, icon=""):
    return f'<div class="btn{" sf" if soft else ""}">{ic(icon) if icon else ""}{text}</div>'


def fld(label, value, focus=False, icon="", hint=""):
    i = ic(icon) if icon else ""
    h = f'<div class="s" style="margin-top:5px">{hint}</div>' if hint else ""
    return f'<label>{label}<div class="fld{" foc" if focus else ""}">{value}{"<u></u>" if focus else ""}{i}</div>{h}</label>'


def pw(shown="k"):
    return f'<span class="pw">••••••••••••{shown}</span>'


def h(text, right=""):
    return f'<div class="h">{text}{right}</div>'


def row2(a, b):
    return f'<div class="row2"><span>{a}</span><b>{b}</b></div>'


def read(*paras, extra=""):
    return f'<div class="read" lang="ru"><h3>1</h3>{"".join(f"<p>{p}</p>" for p in paras)}{extra}</div>'


def addr(server, port, path):
    return f'<div class="addr"><span>Server</span><b>{server}</b><span>Port</span><b>{port}</b><span>Path</span><b>{path}</b></div>'


# A. First start -----------------------------------------------------------------
a1 = f'''{P}<div class="hero" style="margin-top:36px">{logo()}<div class="t">BookDuet</div><div class="s" style="margin-top:4px">Read and listen in one place.</div></div>
<div style="height:22px"></div>{li("ph","Books on this phone","Pick a folder",CH)}{li("li","My server","BookDuet, Calibre and others",CH)}{li("co","Free books","LibriVox, Gutenberg",CH,True)}</div>
<div class="ab">{btn("Look around first",True)}<div class="s ce">No account needed.</div></div>'''
a2 = f'''{P}{head("Books on this phone")}{h("Folders")}{li("fo","Books","",'<span class="lk">Remove</span>')}{li("fo","Download","",'<span class="lk">Remove</span>')}{li("pp","Add a folder","","",True)}
<div class="card" style="margin-top:8px"><b style="font-weight:600">214 books found</b><div class="s">120 FB2, 71 EPUB, 9 AZW3, 14 audiobooks</div></div>
{li("lo","3 can't be opened","Protected by Amazon. Read them in Kindle.",CH,True)}</div><div class="ab">{btn("Done")}</div>'''



def rated(*books):
    return '<div class="shelf">' + "".join(f"<div>{cov(c, badge=b)}{under(v, n)}</div>" for c, v, n, b in books) + "</div>"


# B. Home and library -------------------------------------------------------------
SEARCH = f'<div class="tb"><div class="search">{ic("se")}Search everything</div></div>'


def onhome(*also):
    """The book to go on with and this week, as Home has them with and without a connection."""
    small = "".join(cov(c, 24, 36) for c in also)
    dots = "".join(f'<i class="{"on" if read else ""}"></i>' for read in (1, 0, 1, 1, 0, 1, 1))
    return f'''{h("Continue")}<div class="cont">{cov("pi",66,103)}<div class="fx"><div class="t">Жизнь Пи</div><div class="s">Янн Мартел</div><div class="bar"><i style="width:34%"></i></div><div class="acts"><span class="pill on">{ic("pl","fill")}Listen</span><span class="pill">Read</span></div></div></div>
<div class="also">Also open {small}</div>
<div class="two" style="margin-top:12px"><div class="card"><b>2 h 10 min</b><span class="s">This week</span><div class="wk">{dots}</div></div><div class="card"><b>9 of 24 books</b><span class="s">Goal for 2026</span><div class="bar"><i style="width:38%"></i></div></div></div>'''


def allof(title):
    return h(title, f'<span class="lk" aria-label="See all, {title}" style="margin-left:auto;font-weight:400;white-space:nowrap;padding-left:8px">See all</span>')


ARRANGE = '<div style="text-align:center;margin-top:16px"><span class="lk">Arrange Home</span></div>'
PICK = f'''{h("Picked for you")}<div class="card"><div class="cont" style="margin-top:0">{cov("guard",54,82)}<div class="fx"><b class="b">Белая гвардия</b><div class="meta">{rate("4.3","48K")}</div><div class="s">You liked other books by Михаил Булгаков.</div></div></div><div class="acts" style="margin-top:9px"><span class="pill on">Read</span><span class="pill">Another</span></div></div>'''
LOVED = allof("Loved in your genres") + rated(("anan","4.1","31K",""),("ampir","4.0","44K",1))
SELLING = f'''{allof("Bestsellers")}<div class="shelf"><div>{cov("avalon")}{under("4.3","62K")}</div><div>{cov("courts")}{under("4.2","49K")}</div><div>{tcov("Bestseller one")}{under("4.2","9K")}</div></div>'''
home = f'''{P}{SEARCH}{onhome("ampir")}
{PICK}
{h("Next in your series")}<div class="cont">{cov("avalon",42,64)}<div class="fx"><b class="b">The Guns of Avalon</b><div class="s">Amber 2, after Nine Princes in Amber</div><div class="meta">{rate("4.3","62K")}</div></div></div>
{allof("Because you are reading Жизнь Пи")}{rated(("anan","4.1","31K",""),("ampir","4.0","44K",1),("magh","4.3","210",""))}
{LOVED}{SELLING}
{h("Just added")}<div class="shelf"><div>{tcov("The Academy")}</div></div>{ARRANGE}</div>''' + nav("Home")
firstday = f'''{P}{SEARCH}{PICK}
{allof("Because you finished Жизнь Пи")}{rated(("anan","4.1","31K",""),("ampir","4.0","44K",1),("magh","4.3","210",""))}
{LOVED}{SELLING}{ARRANGE}</div>''' + nav("Home")


def part(icon, name, about="", on=True):
    """One part of Home, there or to be added."""
    s = f'<span class="s">{about}</span>' if about else ""
    act = f'<span aria-label="Take away {name}">{ic("xx")}</span>' if on else f'<span aria-label="Add {name}">{ic("pp", "go")}</span>'
    return f'<div class="ed">{ic("me") if on else ""}{ic(icon, "go")}<div>{name}{s}</div>{act}</div>'


arrange = f'''{P}{head("Arrange Home", '<span class="lk" style="margin-left:auto">Done</span>')}<div class="s" style="margin-top:9px">Drag to move, ✕ to take away.</div>
{part("bo","Continue")}{part("cl","This week and goal")}{part("st","Picked for you")}{part("li","Next in your series")}{part("no","Because you read …","Up to 3 rows")}{part("tr","Loved by many, in your library")}{part("ba2","Bestsellers")}{part("do","Just added")}
{h("Add to Home")}{part("no","Want to read","Books you put on that list",False)}{part("us","Your authors","Unread books by those you read most",False)}{part("sl","Short, for one evening","Under 200 pages, or 5 hours to listen",False)}{part("hp","Yours, now as audiobooks","Books you read or own",False)}{part("pe","A passage you marked","Another one each day",False)}{part("ph","Saved on this phone","What works without a connection",False)}{part("gl","Free books others love","From open libraries",False)}
<div style="text-align:center;margin-top:16px"><span class="lk">Back to how it was</span></div></div>'''
lib = f'''{P}<div class="tb"><div class="search">{ic("se")}Search my books</div><span class="me">{ic("ge")}</span></div>
<div class="tabs"><span class="on">Books</span><span>Series</span><span>Authors</span><span>Lists</span></div>
<div class="chips" style="margin-top:10px"><span class="on">All</span><span>On this phone</span><span>Audiobooks</span><span>Unread</span></div>
<div class="grid">{"".join(f'<div>{cov(c,60,91,b)}{under(v,t)}</div>' for c,v,t,b in [("guard","4.3","2%",1),("pi","4.2","34%",1),("avalon","4.3","",""),("ampir","4.0","",1),("anan","4.1",ic("ck","go"),""),("magh","","","")])}</div></div>''' + nav("Library")
series = f'''{P}{head("Chronicles of Amber")}<div class="s mt">Roger Zelazny. You have 2 of 10.</div>
<div class="rk"><i>1</i><div class="fx"><b class="b">Nine Princes in Amber</b><div class="s">Finished 14 December</div></div>{ic("ck","go")}</div>
<div class="rk"><i>2</i>{cov("avalon",34,52)}<div class="fx"><b class="b">The Guns of Avalon</b><div class="meta">{rate("4.3","62K")}</div></div><span class="lk">Read</span></div>
<div class="rk"><i>3</i><div class="fx"><b class="b">Sign of the Unicorn</b><div class="s">Not in your library</div></div><span class="lk">Find</span></div>
<div class="rk"><i>4</i><div class="fx"><b class="b">The Hand of Oberon</b><div class="s">Not in your library</div></div><span class="lk">Find</span></div>
<div class="rk"><i>5</i>{cov("courts",34,52)}<div class="fx"><b class="b">The Courts of Chaos</b><div class="s">Not in your library</div></div><span class="lk">Find</span></div></div>''' + nav("Library")
select = f'''<div class="tbar">{ic("xx")}<b>2 selected</b><span class="lk">All</span></div><div class="pad" style="padding-top:50px"><div class="grid">{"".join(f'<div>{cov(c,60,91).replace("</div>",tick(o)+"</div>").replace("class=\"cv\"","class=\"cv sel\"" if o else "class=\"cv\"")}</div>' for c,o in [("guard",0),("pi",0),("avalon",1),("ampir",0),("magh",1),("anan",0)])}</div></div>
<div class="sheet" style="border-top:1px solid var(--line)">{li("do","Save to this phone","Books and audio, 640 MB")}{li("no","Add to a list")}{li("ck","Mark as finished")}{li("us","Not my taste","Keep them, but don't suggest from them","",True)}</div>'''


# C. Discover ----------------------------------------------------------------------
def seg(on):
    return '<div class="seg">' + "".join(f'<span class="{"on" if n == on else ""}">{n}</span>' for n in ("Mine", "Free", "Shops", "All")) + "</div>"


def tile(c, v, n, right, audio=""):
    return f'<div>{cov(c,66,100,audio)}<div class="cap" style="justify-content:flex-start;gap:4px">{rate(v,n)}</div>{right}</div>'


GET = '<em class="get">Get</em>'
YOU = "<em>Yours</em>"
disc = f'''{P}<div class="tb"><div class="search">{ic("se")}Title, author, or a mood</div></div>{seg("All")}
{h("Loved in your genres",f"<i>{ic('mo')}</i>")}<div class="shelf">{tile("anan","4.1","31K",YOU)}{tile("ampir","4.0","44K",YOU,1)}{tile("courts","4.2","49K",GET)}</div>
{h("Best rated")}<div class="chips"><span>Bestsellers</span><span>Fantasy</span><span>By author</span><span>By service</span></div>
{h("Yours, now as audiobooks")}<div class="cont">{cov("guard",38,58)}<div class="fx"><b class="b">Белая гвардия</b><div class="s">From 2 places</div></div><span class="lk">See</span></div></div>''' + nav("Discover")
mine = f'''{P}<div class="tb"><div class="search">{ic("se")}Title, author, or a mood</div></div>{seg("Mine")}
<div class="chips" style="margin-top:10px"><span>Bestsellers</span><span>Fantasy</span><span>By author</span><span>By service</span></div>
{h("Pick one for me",f"<i>{ic('mo')}</i>")}<div class="card"><div class="cont">{cov("guard",42,64)}<div class="fx"><b class="b">Белая гвардия</b><div class="meta">{rate("4.3","48K")}</div><div class="s">You liked two other Bulgakov books.</div></div></div><div class="acts" style="margin-top:9px"><span class="pill on">Read</span><span class="pill">Another</span></div></div>
{h("Loved in your genres")}{rated(("anan","4.1","31K",""),("ampir","4.0","44K",1))}
{h("Because you finished Жизнь Пи")}<div class="shelf">{cov("anan",58,88)}{cov("ampir",58,88,1)}{cov("magh",58,88)}{cov("guard",58,88)}</div>
{h("Short, for one evening")}<div class="shelf">{cov("magh",58,88)}{cov("avalon",58,88)}{cov("anan",58,88)}</div></div>''' + nav("Discover")


def ranked(i, c, t, a, v, n, right):
    return f'<div class="rk"><i>{i}</i>{cov(c,38,58)}<div class="fx"><b class="b">{t}</b><div class="s">{a}</div><div class="meta">{rate(v,n)}</div></div>{right}</div>'


best = f'''{P}{head("Best fantasy",f'<span style="margin-left:auto">{ic("ge")}</span>')}<div class="chips top"><span class="on">Loved by many</span><span>Highest rated</span><span>Hidden gems</span></div>
{ranked(1,"avalon","The Guns of Avalon","Roger Zelazny","4.3","62K",YOU)}{ranked(2,"courts","The Courts of Chaos","Roger Zelazny","4.2","49K",GET)}{ranked(3,"magh","Черный маг","Михаил Булгаков","4.3","210",YOU)}
<div class="note">Same score, fewer readers: it ranks lower.</div></div>''' + nav("Discover")
filt = f'''{P}<div class="h" style="margin-top:6px">Best fantasy</div></div><div class="dim"></div><div class="sheet"><div class="t">Filter</div>
{h("Ratings from")}<div class="chips wrap"><span class="on">All combined</span><span>FantLab</span><span>LiveLib</span><span>Hardcover</span></div>
{h("Language")}<div class="chips wrap"><span class="on">Русский</span><span class="on">English</span></div>
{h("Show")}<div class="chips wrap"><span class="on">Unread</span><span>Has audiobook</span><span>Free</span><span>Yours</span></div>
{h("At least this many ratings")}<div class="chips wrap"><span class="on">Any</span><span>100</span><span>1K</span><span>10K</span></div>
<div style="height:13px"></div>{btn("Show 214 books")}</div>'''
search = f'''{P}<div class="tb"><div class="search" style="color:var(--ink)">{ic("se")}пелевин</div></div>{h("Yours")}
<div class="cont">{cov("ampir",34,52)}<div class="fx"><b class="b">Ампир «В»</b><div class="meta">{rate("4.0","44K")}</div></div><em>On phone</em></div>
<div class="cont" style="margin-top:9px">{cov("anan",34,52)}<div class="fx"><b class="b">Ананасная вода</b><div class="meta">{rate("4.1","31K")}</div></div><em>On server</em></div>
{h("Other books")}{li("bo","Омон Ра","Litres, book and audiobook" + rate("4.2","52K"),GET)}{li("bo","Generation «П»","Litres, Yandex Books" + rate("4.1","90K"),GET)}
{h("Authors")}{li("us","Виктор Пелевин","2 yours, 40 more",CH,True)}</div>''' + nav("Discover")
why = f'''{P}<div class="h" style="margin-top:22px">Loved in your genres</div><div class="shelf">{cov("anan",66,100)}{cov("ampir",66,100)}{cov("courts",66,100)}</div></div><div class="dim"></div>
<div class="sheet"><div class="cont">{cov("anan",42,64)}<div class="fx"><b class="b">Ананасная вода для прекрасной дамы</b><div class="meta">{rate("4.1","31K")}</div></div></div>
<div class="why"><b>Why this?</b>You liked Жизнь Пи, also magical realism. 31,000 people rated this one, and most liked it.</div>
{li("up","More like this")}{li("ck","Already read","Rate it")}{li("xx","Not for me","Hides it. You can undo this.","",True)}</div>'''

# D. Book --------------------------------------------------------------------------
own = f'''{P}<div class="hd">{ic("bk")}<b></b><span style="margin-left:auto">{ic("mo")}</span></div><div class="hero">{cov("guard",92,140)}<div class="t">Белая гвардия</div><div class="s">Михаил Булгаков</div><div class="meta">{rate("4.3","48K ratings")}{ic("ch","s1")}</div></div>
<div style="height:11px"></div>{btn("Continue at 2%")}
{li("bo","Book","FB2, on this phone",ic("ck","go"))}{li("hp","Audiobook","12 h 40 min, on your server",f'<span class="lk">310 MB</span>{ic("do","go")}')}{li("in","About this book","","",True)}</div>'''
notown = f'''{P}{head("Not in your library")}<div class="cont" style="margin-top:12px">{cov("courts",56,86)}<div class="fx"><div class="t">The Courts of Chaos</div><div class="s">Roger Zelazny, Amber 5</div><div class="meta">{rate("4.2","49K")}</div></div></div>
{h("Book",'<span class="lk">United Kingdom</span>')}{li("ba","Kobo","Opens here if not protected",'<span class="lk">£4.99</span>')}{li("ba","Amazon","Kindle app only",'<span class="lk">Open</span>',True)}
{h("Audiobook")}{li("ba","Libro.fm","Yours to keep",'<span class="lk">£9.99</span>')}{li("ba","Audible","Audible app only",'<span class="lk">Open</span>',True)}
</div><div class="ab">{btn("Add to my list",True,"no")}</div>'''


def srcrow(name, orig, n, ours):
    return f'<div class="li"><div><b>{name}</b><span class="s">{orig}, {n} ratings</span></div>{rate(ours)}</div>'


ratings = f'''{P}{head("Ratings")}<div class="big"><b>4.3</b><span class="s">48,000 ratings from 4 sources<br>A typical book gets 4.0</span></div>
{srcrow("LiveLib","4.5 of 5","30K","4.4")}{srcrow("Goodreads","4.1 of 5","15K","4.2")}{srcrow("FantLab","8.7 of 10","3K","4.4")}{srcrow("Open Library","4.1 of 5","100","4.1")}
<div class="note">Some sites rate higher than others, so each score is put on the same scale first.</div>
{h("Yours")}<div class="stars">{ic("st","fill star")*4}{ic("st","star e")}</div></div>'''


def who(on, title, text, right="", last=False, below=""):
    return f'<div class="li{" last" if last else ""}">{radio(on)}<div><b>{title}</b><span class="s">{text}</span>{below}</div>{right}</div>'


def lnk(t):
    return f'<span class="lk">{t}</span>'


UK, CHANGE, NOW = lnk("United Kingdom"), lnk("Change"), f'<div class="ab">{btn("Listen now")}</div>'
OFFLINE = "This phone's voice", "Always works offline"
narr = f'''{P}{head("Listen with")}<div class="s mt">Белая гвардия</div>
{who(1,"Первый чтец","12 h 40 min, your server",below=f'<div class="meta">{rate("4.6")}<span class="s">narration, 2K</span></div>',last=True)}
{h("In shops",UK)}<div class="li last">{ic("ba","go")}<div><b>Второй чтец</b><span class="s">11 h 5 min, Litres</span><div class="meta">{rate("3.1")}<span class="s">narration, 90</span></div></div><span class="lk">Buy</span></div>
{h("Or a voice")}{who(0,"AI voice","Анна, your server",CHANGE)}{who(0,*OFFLINE,last=True)}
<div class="note">Narration never changes the book's own score.</div></div>{NOW}'''
done = f'''{P}{head("")}<div class="hero">{cov("pi",84,130)}<div class="t">Finished!</div><div class="s">Жизнь Пи, 12 days, 11 h 20 min</div><div class="stars" style="margin-top:12px">{ic("st","fill star")*4}{ic("st","star e")}</div><div class="s" style="margin-top:6px">How was the book?</div></div>
{h("And the narrator?")}<div class="stars">{ic("st","fill star")*5}</div>
{h("Read next")}<div class="cont">{cov("anan",42,64)}<div class="fx"><b class="b">Ананасная вода</b><div class="meta">{rate("4.1","31K")}</div><div class="s">Also magical realism</div></div><span class="lk">Read</span></div></div>'''

# E. Reading -----------------------------------------------------------------------
TOP = f'<div class="tbar">{ic("bk")}<b>Белая гвардия</b><span class="t" style="font-family:serif;font-weight:400">Aa</span>{ic("se")}{ic("mo")}</div>'
e1 = read(R1 + " " + R2, R3) + '<div class="foot"><span>9 min left in chapter</span><span>2%</span></div>'
e2 = TOP + '<div style="position:absolute;inset:38px 0 0">' + read(R1 + " " + R2) + f'''</div><div class="bot"><div class="ctl s"><span>Chapter 1</span><span>Page 5 of 312</span></div><div class="sld"><i style="width:3%"></i></div>
<div class="ctl" style="justify-content:flex-start;gap:10px;margin-top:11px"><div class="pb">{ic("pl","fill")}</div><div class="fx"><b class="b">Listen</b><div class="s">12 h left</div></div><span class="lk">310 MB</span>{ic("do","go")}</div></div>'''
CTL = f'<div class="ctl"><span class="x">1.0×</span><span class="x">−15</span><div class="pb">{ic("pa","fill")}</div><span class="x">+15</span>{ic("sl")}</div>'
e3 = read(f'{R1} <span class="now">{R2}</span>') + f'<div class="bot">{CTL}<div class="ctl s" style="margin-top:10px"><span>12 min left in chapter</span><span class="lk">Saved</span></div></div>'
e5 = read(R1) + f'''<div class="sheet" style="border-top:1px solid var(--line)"><div class="t">Page</div><div class="sw" style="margin:9px 0"><span><i style="background:#fff;color:#111">Aa</i></span><span><i style="background:#f5ead6;color:#4a3b2a">Aa</i></span><span class="on"><i style="background:#121716;color:#ddd">Aa</i></span><span><i style="background:#000;color:#ccc">Aa</i></span></div>
<div class="chips"><span class="on">Literata</span><span>Sans</span><span>PT Serif</span></div><div style="height:5px"></div>{row2("Text size","− &nbsp;18&nbsp; +")}{row2("Line spacing","− &nbsp;1.5&nbsp; +")}{row2("Margins","− &nbsp;M&nbsp; +")}{row2("When unfolded","Two pages")}<div class="lk" style="padding-top:9px">More page settings</div></div>'''
e6 = f'''{P}{head("Белая гвардия")}<div class="tabs"><span class="on">Contents</span><span>Notes</span><span>Bookmarks</span></div>
{li("","Часть первая","","",False)}{li("","Глава 1","You are here",'<span class="lk">5</span>')}{li("","Глава 2","31 min",'<em>19</em>')}{li("","Глава 3","48 min",'<em>38</em>')}{li("","Глава 4","40 min",'<em>61</em>')}{li("","Глава 5","35 min",'<em>79</em>',True)}</div>'''
e7 = read(f'{R1} Был он обилен летом солнцем, а зимою снегом, и особенно высоко в небе стояли две звезды: звезда <mark>пастушеская</mark> — вечерняя Венера и красный, дрожащий Марс.') + f'''<div class="pop" style="top:168px"><span>Highlight</span><span>Note</span><span>Copy</span><span>Listen</span></div>
<div class="sheet" style="border-top:1px solid var(--line)"><div class="ctl"><div class="t">пастушеская</div><span class="lk">Translate</span></div><div class="s" style="margin-top:5px">«Пастушеская звезда»: old name for Venus, seen at dusk when the herds come home.</div></div>'''
e8 = f'''{P}<div class="hd">{ic("bk")}<b></b><span style="margin-left:auto">{ic("mo")}</span></div><div class="hero">{cov("pi",138,212)}<div class="t">Жизнь Пи</div><div class="s">Глава 31</div></div>
<div class="sld" style="margin-top:17px"><i style="width:42%"></i></div><div class="ctl s"><span>14:05</span><span>−19:32</span></div><div style="height:13px"></div>{CTL}
<div class="ctl s" style="margin-top:19px"><span class="lk">Chapters</span><span class="lk">Bookmark</span><span class="lk">Show text</span></div></div>'''
e9 = read(R1) + f'''<div class="dim"></div><div class="sheet"><div class="t">You were further on the tablet</div><div class="s" style="margin:4px 0 12px">Page 41 there, yesterday at 22:10. Page 5 here.</div>{btn("Go to page 41")}{btn("Stay on page 5",True)}<div class="ce lk">See all devices</div></div>'''

# F. More --------------------------------------------------------------------------
more = f'''{P}<div class="t">More</div><div class="card" style="margin-top:11px"><div class="ctl"><div><div class="s">Last 7 days</div><div class="big2">5 h 40 min</div></div>{CH}</div><div class="s" style="margin-top:5px">12 days in a row</div></div>
{li("no","Notes and highlights","","<em>38</em>"+CH)}{li("ck","Finished books","","<em>17</em>"+CH)}{li("us","Your taste","",CH)}{li("fo","Sources","","<em>2 connected</em>"+CH)}{li("do","Downloads","","<em>2.1 GB</em>"+CH)}{li("ge","Settings","",CH)}{li("in","Help and about","",CH,True)}</div>''' + nav("More")
W = [("F", 20, 40), ("S", 30, 0), ("S", 0, 55), ("M", 25, 35), ("T", 0, 45), ("W", 40, 20), ("T", 15, 15)]
bars = '<div class="bars">' + "".join(
    f'<div>{f"<i class=a style=height:{round(b*.95)}px></i>" if b else ""}{f"<i style=height:{round(a*.95)}px></i>" if a else ""}{d}</div>' for d, a, b in W) + "</div>"
CAL = [0, 1, 2, 0, 1, 1, 2, 0, 0, 1, 2, 2, 1, 2, 3, 1, 1, 2, 1, 2, 2, 2, 3, 1]


def cal():
    # December 2026 starts on a Tuesday.
    cells = "".join(f"<span>{d}</span>" for d in "MTWTFSS") + '<b class="off"></b>'
    for i in range(1, 32):
        lvl = CAL[i - 1] if i <= 24 else 0
        cells += f'<b class="{f"l{lvl}" if lvl else ""}{" now2" if i == 24 else ""}">{i}</b>'
    return f'<div class="cal">{cells}</div>'


stats = f'''{P}{head("Reading stats")}<div class="tabs"><span class="on">Week</span><span>Month</span><span>Year</span><span>All</span></div>
<div class="ctl" style="margin-top:11px"><div class="big2">5 h 40 min</div><span class="s">50 min up</span></div>{bars}<div class="lg"><span>Read 2 h 10</span><span class="a">Listened 3 h 30</span></div>
<div class="two" style="margin-top:13px"><div class="card"><b>12 days</b><span class="s">in a row, best 31</span></div><div class="card"><b>17 of 24</b><span class="s">books this year</span></div><div class="card"><b>42 pages</b><span class="s">an hour</span></div><div class="card"><b>21:00</b><span class="s">your usual time</span></div></div>
{li("bo","By book","",CH,True)}</div>'''
month = f'''{P}{head("Reading stats")}<div class="tabs"><span>Week</span><span class="on">Month</span><span>Year</span><span>All</span></div>{h("December")}{cal()}
{h("Thursday 24")}{li("bo","Белая гвардия","Read 15 min")}{li("hp","Жизнь Пи","Listened 15 min","",True)}</div>'''
year = f'''{P}{head("Reading stats")}<div class="tabs"><span>Week</span><span>Month</span><span class="on">Year</span><span>All</span></div><div class="ctl" style="margin-top:11px"><div class="big2">17 books</div><span class="s">7 to go</span></div><div class="bar" style="height:5px"><i style="width:71%"></i></div>
<div class="s">196 h: 74 read, 122 listened</div>{h("What you read")}
{"".join(f'<div class="src" style="grid-template-columns:84px 1fr 34px"><span>{n}</span><div class="bar"><i style="width:{w}%"></i></div><b>{t}</b></div>' for n,w,t in [("Fantasy",100,"72 h"),("Классика",68,"49 h"),("Проза",50,"36 h"),("Other",54,"39 h")])}
{h("Your best rated")}<div class="shelf">{cov("pi",52,79)}{cov("guard",52,79)}{cov("avalon",52,79)}{cov("anan",52,79)}</div>{li("tr","Awards","9 earned",CH,True)}</div>'''
goals = f'''{P}{head("Goals and streak")}{li("cl","Yearly goal","24 books",tog(1))}{li("cl","Daily goal","Off",tog(0),True)}
{h("Days in a row")}{li("ck","Count my streak","Shown in More and in stats",tog(1))}{row2("A day counts from","5 min")}{row2("Rest days a week","2")}<div class="note">Reading, listening and any book count, even offline. A rest day doesn't break the streak.</div>
{li("al","Remind me","Off",tog(0))}{li("xx","Clear my stats","","",True)}</div>'''
notes = f'''{P}{head("Notes and highlights",f'<span style="margin-left:auto">{ic("im")}</span>')}<div class="tb" style="margin-top:11px"><div class="search">{ic("se")}Search 38 notes</div></div>
{h("Белая гвардия")}<div class="card" style="background:var(--now)">Но дни и в мирные и в кровавые годы летят как стрела…</div><div class="s" style="margin:4px 0 10px">Глава 1, today</div><div class="card" style="background:var(--now)">звезда пастушеская — вечерняя Венера</div><div class="s" style="margin:4px 0 0">Глава 1. Note: ask grandfather about this.</div>
{h("Жизнь Пи")}{li("hp","Bookmark at 5:12:40","Глава 31","<span class=lk>Play</span>",True)}</div>'''
dl = f'''{P}{head("Downloads")}<div class="big2" style="margin-top:12px">2.1 GB</div><div class="s">48 GB free on this phone</div>
{h("Now")}<div class="cont">{cov("guard",34,52)}<div class="fx"><b class="b">Белая гвардия</b><div class="s">Audiobook, 124 of 310 MB</div><div class="bar"><i style="width:40%"></i></div></div>{ic("xx","s1")}</div>
{h("Saved")}{li("hp","Жизнь Пи","Audiobook, 402 MB",ic("mo"))}{li("bo","The Guns of Avalon","Book, 1 MB",ic("mo"))}
{h("Rules")}{li("wf","Wi-Fi only","",tog(1))}{li("xx","Remove when finished","",tog(0),True)}</div>'''

# G. Taste and history ---------------------------------------------------------------
taste = f'''{P}{head("Your taste")}<div class="s mt">Used only for suggestions.</div>
{h("You like")}<div class="chips wrap"><span class="on">Fantasy</span><span class="on">Зелазны</span><span>+ Add</span></div>
{h("Never show")}<div class="chips wrap"><span class="no">Horror</span><span>+ Add</span></div>
{h("In your words")}<div class="box">Умная проза с юмором, без ужасов.</div>
{row2("Prefer popular books","A lot")}<div style="height:4px"></div>{li("im","Bring my history","412 books from Kindle",CH)}{li("us","Not my taste","161 books kept out",CH,True)}</div>'''
imp = f'''{P}{head("Bring my history")}
{li("fi","Kindle and Audible","Amazon's data file, takes days",CH)}{li("fi","Goodreads or StoryGraph","CSV file",CH)}{li("us","LiveLib or FantLab","Your public profile name",CH)}{li("gl","Hardcover","Sign in",CH)}{li("li","From a source I added","Calibre, Audiobookshelf",CH)}{li("fi","Another file","Any CSV",CH,True)}
<div class="why" style="margin-top:12px"><b>No history?</b>Pick 10 books you liked, or describe your taste.</div></div>'''
pick = f'''{P}{head("What is your taste?")}<div class="s mt">412 books from Kindle. Untick what you didn't choose for yourself: it stays out of suggestions and statistics.</div><div class="tabs"><span class="on">Groups</span><span>Authors</span><span>Books</span></div>
<div class="li">{tick(1)}<div><b>Finished or rated</b><span class="s">186 books</span></div>{CH}</div>
<div class="li">{tick(1)}<div><b>Started</b><span class="s">65 books</span></div>{CH}</div>
<div class="li">{tick(0)}<div><b>Look like children's books</b><span class="s">64 books</span></div>{CH}</div>
<div class="li">{tick(0)}<div><b>Bought, never opened</b><span class="s">97 books</span></div>{CH}</div>
</div><div class="ab">{btn("Use 251 books")}</div>'''
pick2 = f'''{P}{head("Authors")}<div class="tb" style="margin-top:11px"><div class="search">{ic("se")}Find an author or book</div></div>
<div class="li">{tick(1)}<div><b>Roger Zelazny</b><span class="s">11 books</span></div>{CH}</div>
<div class="li">{tick(0)}<div><b>Julia Donaldson</b><span class="s">14 books, children's</span></div>{CH}</div>
<div class="li"><span class="ck on">−</span><div><b>Agatha Christie</b><span class="s">3 of 9 books</span></div>{CH}</div>
<div class="li" style="padding-left:22px">{tick(1)}<div><b>And Then There Were None</b></div></div>
<div class="li" style="padding-left:22px">{tick(0)}<div><b>Nemesis</b><span class="s">Not mine</span></div></div>
<div class="li last">{tick(1)}<div><b>Виктор Пелевин</b><span class="s">6 books</span></div>{CH}</div></div><div class="ab">{btn("Use 251 books")}</div>'''
match = f'''{P}{head("Check 7 books")}<div class="s mt">We weren't sure about these.</div>
<div class="card" style="margin-top:12px"><div class="s">From your file</div><b style="font-weight:600">The White Guard, Bulgakov</b></div>
{h("Is it one of these?")}<div class="li">{radio(1)}{cov("guard",34,52)}<div><b>Белая гвардия</b><span class="s">Михаил Булгаков. Yours.</span></div></div><div class="li last">{radio(0)}<div><b>Another book</b><span class="s">Search</span></div></div></div>
<div class="ab">{btn("Yes, next")}{btn("Skip, keep it as it is",True)}</div>'''

# H. Settings ------------------------------------------------------------------------
settings = f'''{P}{head("Settings")}{"".join(li(a,b,"",f"<em>{c}</em>"+CH) for a,b,c in [("sl","Look","Dark"),("ho","Home",""),("aa2","Page","Literata, 18"),("hp","Listening","1.0×"),("do","Downloads","Wi-Fi only"),("cl","Goals and streak","24 books"),("al","Notifications","Off"),("gl","Language and country","UK"),("lo","Privacy","")])}{li("im","Back up and restore","",CH,True)}</div>'''
COL = [("Pine", "#7cc7bd"), ("Ink", "#9db8e8"), ("Plum", "#dca3c6"), ("Clay", "#e6ab8b")]
look = f'''{P}{head("Look")}{h("App")}<div class="thm"><div class="on"><i class="t2"></i>Dark</div><div><i class="t1"></i>Light</div><div><i class="t3"></i>Like phone</div></div>
{li("sl","True black","",tog(0),True)}
{h("Colour")}<div class="sw">{"".join(f'<span class="{"on" if i==0 else ""}"><i style="background:{c}"></i>{n}</span>' for i,(n,c) in enumerate(COL))}</div>
{h("Book page")}{row2("In dark","Same as app")}{row2("In light","Sepia")}</div>'''
pages = f'''{P}{head("Page")}{h("Turning")}{row2("Tap zones","Left, menu, right")}{row2("Volume keys","Off")}
{h("Layout")}{row2("Two pages when unfolded","On")}{row2("Bottom line","Time left, percent")}
{h("Fonts")}{row2("Font","Literata")}{li("pp","Add my own font","","")}{h("Words")}{row2("Dictionary","2 languages")}</div>'''
listen = f'''{P}{head("Listening")}{row2("Speed","1.0×")}{row2("Skip back","15 s")}{row2("Skip forward","15 s")}{row2("Sleep timer","End of chapter")}
{li("cl","Step back after a pause","",tog(1))}
{h("No audiobook? Read aloud with")}<div class="li">{radio(1)}<div><b>AI voice on my server</b><span class="s">Best quality, can be saved</span></div>{ic("pl","fill go")}</div><div class="li">{radio(0)}<div><b>This phone's voice</b><span class="s">Works offline</span></div>{ic("pl","fill go")}</div>{li("sp","Choose voices","Русский, English",CH,True)}</div>'''

# I. Sources and signing in ------------------------------------------------------------
sources = f'''{P}{head("Sources")}{h("Your books")}{li("ph","This phone","2 folders, 214 books",CH)}{li("li","Home server","BookDuet, 189 books",CH,True)}
{h("Places to get books")}{li("ba","Shops and free books","8 on, United Kingdom",CH,True)}
{h("Ratings")}{li("st","3 sources on","",CH,True)}</div><div class="ab">{btn("Add a source",True,"pp")}</div>'''
add = f'''{P}{head("Add a source")}{h("My server")}{li("li","BookDuet","Books and audiobooks. Also BookOrbit",CH)}{li("li","Calibre","Content server",CH)}{li("hp","Audiobookshelf","Audiobooks and podcasts",CH)}{li("bo","Komga or Kavita","Books and comics",CH)}{li("gl","Another catalogue","Any OPDS address",CH,True)}
{h("Without a server")}{li("fo","Folder on this phone","",CH)}{li("ba","Shops and free books","Litres, Kobo, LibriVox…",CH,True)}</div>'''


def signin(kind, icon, address, parts, extra, note=""):
    return f'''{P}{head(kind)}{fld("Server address", address, True)}{addr(*parts)}{extra}{note}</div>'''


bo = signin("BookDuet", "li", "home.example:8444/books", ("home.example", "8444", "/books"),
            fld("Username or email", "reader") + fld("Password", pw(), icon="ey", hint="The last letter shows briefly."),
            f'<div style="height:12px"></div>{btn("Sign in")}{btn("Use the browser",True,"gl")}<div class="ce lk">Connection details</div>')
calb = signin("Calibre", "li", "http://192.168.1.20:8080", ("192.168.1.20", "8080", "none"),
              f'<div class="ban">{ic("wi")}<span>Not encrypted. Fine at home, not over the internet.</span></div>' + fld("Username", "") + fld("Password", "", icon="ey", hint="Leave both empty if your server has no login."),
              f'<div style="height:12px"></div>{btn("Connect")}')
abs_ = f'''{P}{head("Audiobookshelf")}{fld("Server address","home.example/audio",True)}{addr("home.example","443, the usual","/audio")}
<div class="seg" style="margin-top:14px"><span class="on">Password</span><span>Browser</span><span>API key</span></div>{fld("Username","reader")}{fld("Password",'<span class="pw plain">correct-horse-battery-42k</span>',icon="eo")}
<div style="height:14px"></div>{btn("Sign in")}</div>'''
err = f'''{P}{head("BookDuet")}<div class="bad">{ic("al")}<div><b>This is a Calibre server</b><span class="s">The address works, but it isn't BookDuet.</span><div class="lk" style="margin-top:5px;color:var(--bad)">Add it as Calibre</div></div></div>
<div class="bad" style="margin-top:9px">{ic("al")}<div><b>Can't reach this server</b><span class="s">home.example didn't answer on port 8444. Is Tailscale or your VPN on?</span></div></div>
<div class="bad" style="margin-top:9px">{ic("al")}<div><b>Wrong username or password</b><span class="s">The server is fine. Tap the eye to check what you typed.</span></div></div>
<div class="note">One of these at a time, above the form. What you typed stays.</div></div>'''
detail = f'''{P}{head("Home server")}<div class="ok">{ic("ck")}<div><b>Connected</b><span class="s">home.example:8444/books</span></div></div>
{row2("Signed in as","reader")}<div class="row2"><span>Updated 2 min ago</span><b class="lk">Check now</b></div>{row2("Libraries","2 of 2")}
{li("sp","Use for reading aloud","",tog(1))}{li("hp","Keep my place in sync","",tog(1))}{li("ba2","Sync reading stats","",tog(1))}{li("pe","Change address or password","",CH)}{li("xx","Remove this source","Saved books stay on the phone","",True)}</div>'''
rsrc = f'''{P}{head("Ratings")}{li("","Show ratings","",tog(1),True)}
{h("Your server asks")}{li("st","Open Library","",tog(1))}{li("st","FantLab","",tog(1))}{li("st","Hardcover","Signed in",tog(1),True)}
{h("Off until you choose")}{li("st","LiveLib","",tog(0))}{li("st","Goodreads","",tog(0))}{li("st","Amazon","",tog(0))}{li("st","Audible","Also rates narration",tog(0),True)}
{h("Your library")}{li("li","Rate every book","40,000 of 155,212, about 6 days left",tog(1),True)}</div>'''
consent = f'''{P}{head("Ratings")}{li("st","Goodreads","",tog(1))}{li("st","Amazon","",tog(0))}</div><div class="dim"></div><div class="sheet"><div class="t">Turn on Goodreads?</div><div class="s" style="margin:6px 0 4px;font-size:11.5px">Goodreads has no official way for apps to read its ratings, and its terms don't allow automated reading. It may block your server or stop working at any time.</div><div class="li">{radio(1)}<div><b>Books I open</b><span class="s">The site isn't asked about any other</span></div></div><div class="li last">{radio(0)}<div><b>Books in my lists too</b><span class="s">A few hundred a day at most, so it takes a while</span></div></div><div style="height:8px"></div>{btn("Turn on")}{btn("Leave off",True)}</div>'''
hard = f'''{P}{head("Hardcover")}<div class="s mt" style="font-size:11.5px">Adds its scores to yours and can bring in your shelves.</div><div style="height:14px"></div>{btn("Sign in with the browser",icon="gl")}
{h("On another screen?")}<div class="card" style="text-align:center"><div class="s">Open hardcover.app/link and type</div><div class="big2" style="letter-spacing:3px;margin-top:5px">KXPD-42</div></div>
{h("Afterwards")}{li("st","Use its scores","",tog(1))}{li("im","Bring my shelves","You choose which",tog(1))}{li("up","Send my ratings there","",tog(0),True)}</div>'''

# J. When things go wrong ------------------------------------------------------------
off = f'''{P}{SEARCH}<div class="ban">{ic("wi")}<span>Offline. Showing what's on this phone.</span></div>{onhome("guard")}
{h("Saved on this phone")}{rated(("pi","4.2","1.6M",1),("guard","4.3","48K",1),("avalon","4.3","62K",""))}<div class="s" style="margin-top:9px">Your place syncs later.</div>{ARRANGE}</div>''' + nav("Home")
empty = f'''{P}<div class="tb"><div class="search">{ic("se")}Search everything</div></div><div class="hero" style="margin-top:66px"><span class="go">{ic("bo")}</span><div class="t">No books yet</div><div class="s" style="margin:4px 0 16px">Start with your own, or a free one.</div></div>{btn("Choose a folder")}{btn("Connect a server",True)}{btn("Find a free book",True)}</div>''' + nav("Home")
lock = f'''{P}{head("Can't open this book")}<div class="hero" style="margin-top:30px"><span class="go">{ic("lo")}</span><div class="t">Protected by Amazon</div><div class="s" style="margin-top:6px;font-size:11.5px">This AZW file opens only in the Kindle app. AZW and AZW3 files without protection open here.</div></div><div style="height:18px"></div>{btn("Open in Kindle")}{btn("Find it elsewhere",True)}</div>'''

# K. Unfolded -------------------------------------------------------------------------
wide1 = f'''<div class="cols"><div>{read(f'{R1} <span class="now">{R2}</span>')}</div><div><div class="read" lang="ru"><p>{R3} О, елочный дед наш, сверкающий снегом и счастьем!</p><p>Мама, светлая королева, где же ты?</p></div></div></div><div class="bot"><div style="max-width:330px;margin:auto">{CTL}</div></div>'''
wide2 = f'<div class="cols"><div>{lib}</div><div>{own}</div></div>'

