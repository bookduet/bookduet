"""Shared pieces of the BookDuet wireframes: icons, colours, helpers."""
from base64 import b64encode
from pathlib import Path

D = Path(__file__).parent
# The books in the drawings, by the name they are drawn with.
COVERS = {"guard": ("Белая гвардия", "#7a2f2a"), "pi": ("Жизнь Пи", "#2a5a7a"), "avalon": ("The Guns of Avalon", "#5a4a2a"), "ampir": ("Ампир «В»", "#7a1f3a"),
          "anan": ("Ананасная вода", "#7a6a1f"), "magh": ("Черный маг", "#33335a"), "courts": ("The Courts of Chaos", "#3a5a4a")}


def ic(name, cls=""):
    return f'<svg class="{cls}"><use href="#{name}"/></svg>'



def logo():
    data = b64encode((D / "../../../client/public/pwa-64x64.png").read_bytes()).decode()
    return f'<img width="44" height="44" alt="" src="data:image/png;base64,{data}">'


def cov(name, w=62, h=94, badge=""):
    b = f'<span class="badge">{ic("hp")}</span>' if badge else ""
    title, hue = COVERS[name]
    return tcov(title, w, h, hue).removesuffix("</div>") + b + "</div>"


def nav(on):
    items = [("ho", "Home"), ("li", "Library"), ("co", "Discover")]
    return '<div class="nav">' + "".join(
        f'<div class="{"on" if n == on else ""}">{ic(i)}{n}</div>' for i, n in items) + "</div>"


def li(icon, title, sub="", right="", last=False):
    s = f'<span class="s">{sub}</span>' if sub else ""
    return (f'<div class="li{" last" if last else ""}">{ic(icon, "go") if icon else ""}'
            f"<div><b>{title}</b>{s}</div>{right}</div>")


def point(icon, title, sub=""):
    """A row that only tells something."""
    return li(icon, title, sub).replace('class="li', 'class="li pt', 1)


def head(title, right=""):
    return f'<div class="hd">{ic("bk")}<b>{title}</b>{right}</div>'


def sec(title, *figs):
    return f'<section class="set"><h2>{title}</h2><div class="row">{"".join(figs)}</div></section>'


def offer(title, text, *answers):
    """Something the app could do. The last answer is the one that does it."""
    links = "".join(f'<span class="lk{"" if a == answers[-1] else " q"}">{a}</span>' for a in answers)
    return f'<div class="ask"><b>{title}</b><div class="s">{text}</div><div class="go2">{links}</div></div>'


CH = ic("ch", "s1")
star = ic("st", "fill star")

CSS = '''
*{box-sizing:border-box}body{margin:0;font-family:var(--font-sans,system-ui,sans-serif)}
.set{margin:0 0 30px}.set>h2{font-size:15px;font-weight:600;margin:0 0 12px}.row{display:flex;flex-wrap:wrap;gap:20px 18px}
figure{margin:0;width:224px}figcaption{font-size:13px;line-height:1.4;margin-top:9px}figcaption b{display:block;font-weight:600}figcaption span{color:var(--muted-foreground,#666)}
.ph{--ink:#17201f;--soft:#5f6a68;--line:#e4e8e7;--accent:#17635d;--on:#fff;--tint:#e3f0ee;--page:#fff;--fld:#f1f4f3;--now:#cfe7e3;--trk:#dfe5e4;--star:#b7791f;--bad:#a63d2f;--badbg:#fbeae7;
position:relative;width:224px;height:480px;border-radius:24px;background:var(--page);color:var(--ink);overflow:hidden;border:1px solid var(--border,#ccc);font-size:11.5px;line-height:1.35}
.ph.dk{--ink:#e4e9e7;--soft:#98a4a1;--line:#2a3231;--accent:#7cc7bd;--on:#0e2422;--tint:#1d3330;--page:#121716;--fld:#1f2625;--now:#214742;--trk:#333d3b;--star:#e0b15c;--bad:#f0a294;--badbg:#3a211d}
.ph svg{width:17px;height:17px;fill:none;stroke:currentColor;stroke-width:1.8;stroke-linecap:round;stroke-linejoin:round;flex:none;display:block}.ph .fill{fill:currentColor;stroke:none}.ph .s1{width:14px;height:14px;color:var(--soft)}
.pad{padding:19px 14px 0}.tb{display:flex;gap:9px;align-items:center}.me{color:var(--soft)}
.search{flex:1;display:flex;align-items:center;gap:7px;background:var(--fld);border-radius:11px;padding:9px 10px;color:var(--soft)}
.h{font-weight:600;font-size:12.5px;margin:14px 0 8px;display:flex;justify-content:space-between;align-items:center}.h i{color:var(--soft)}
.cov{display:block;border-radius:4px;object-fit:cover;box-shadow:0 1px 4px #0004}.cv{position:relative;flex:none;width:max-content}
.cont{display:flex;gap:11px;align-items:center}.fx{flex:1;min-width:0}.t{font-weight:600;font-size:13.5px}.b{font-weight:600;display:block}.s{color:var(--soft);font-size:10.5px}.mt{margin-top:8px}.ce{text-align:center;margin-top:12px}
.bar{height:3px;border-radius:2px;background:var(--trk);overflow:hidden;margin:7px 0 8px}.bar i{display:block;height:100%;background:var(--accent)}
.acts{display:flex;gap:5px}.acts .pill{padding:5px 7px;font-size:10.5px}.pill{display:flex;align-items:center;gap:3px;border:1px solid var(--line);border-radius:99px;padding:5px 10px;font-weight:600;font-size:11px}.pill svg{width:11px;height:11px}.pill.on{background:var(--accent);border-color:var(--accent);color:var(--on)}
.shelf{display:flex;gap:9px;margin-right:-14px;overflow:hidden}.badge{position:absolute;right:4px;bottom:4px;background:#fff;color:#17635d;border-radius:50%;width:19px;height:19px;display:grid;place-items:center}.badge svg{width:11px;height:11px;stroke-width:2.2}
.cap{display:flex;justify-content:space-between;align-items:center;margin-top:5px;font-size:10.5px}.cap.l{justify-content:flex-start;gap:7px;margin-top:2px}em{font-style:normal;color:var(--soft);font-size:10.5px}em.get{color:var(--accent);font-weight:600}
.rt{background:var(--tint);color:var(--accent);border-radius:5px;padding:1px 5px;font-weight:600}.star{color:var(--star)}
.nav{position:absolute;left:0;right:0;bottom:0;background:var(--page);border-top:1px solid var(--line);display:flex;justify-content:space-around;padding:8px 0 13px;color:var(--soft);font-size:10px}.nav div{display:grid;justify-items:center;gap:2px}.nav .on{color:var(--accent);font-weight:600}
.seg{display:flex;background:var(--fld);border-radius:10px;padding:3px;margin-top:11px}.seg span{flex:1;text-align:center;padding:5px 0;border-radius:8px;color:var(--soft)}.seg .on{background:var(--page);color:var(--ink);font-weight:600;box-shadow:0 1px 2px #0002}
.chips{display:flex;gap:6px;margin-right:-14px;overflow:hidden}.chips.top{margin:13px -14px 7px 0}.chips.wrap{flex-wrap:wrap;margin-right:0}.chips span{display:flex;align-items:center;gap:3px;border:1px solid var(--line);border-radius:99px;padding:5px 9px;white-space:nowrap;font-size:11px}.chips svg{width:11px;height:11px}.chips .on{background:var(--tint);border-color:var(--tint);color:var(--accent);font-weight:600}.chips .off{color:var(--soft);opacity:.55}.chips .no{background:var(--badbg);border-color:var(--badbg);color:var(--bad);font-weight:600}
.li{display:flex;align-items:center;gap:10px;padding:9px 0;border-bottom:1px solid var(--line)}.li.last{border:0}.li>div{flex:1;min-width:0}.li b{font-weight:600;display:block}.go,.lk{color:var(--accent)}.lk{font-weight:600;font-size:10.5px}
.hd{display:flex;gap:11px;align-items:center;font-size:14px}.hd b{font-weight:600}
.btn{display:flex;align-items:center;justify-content:center;gap:7px;background:var(--accent);color:var(--on);border-radius:12px;padding:11px;font-weight:600;font-size:12.5px}.btn.sf{background:var(--tint);color:var(--accent);margin-top:9px}
.rk{display:flex;align-items:center;gap:9px;padding:9px 0;border-bottom:1px solid var(--line)}.rk>i{font-style:normal;color:var(--soft);width:9px}.note{color:var(--soft);font-size:10.5px;margin-top:11px}
.big{display:flex;align-items:center;gap:8px;margin-top:15px}.big>svg{width:26px;height:26px}.big>b{font-size:24px;font-weight:600;line-height:1;background:var(--tint);color:var(--accent);border-radius:11px;padding:11px 12px}
.src{display:grid;grid-template-columns:70px 1fr 22px 40px;gap:7px;align-items:center;padding:4px 0}.src .bar{margin:0}.src b{font-weight:600;text-align:right}.src small{color:var(--soft);font-size:9px;line-height:1.1}
.stars{display:flex;gap:4px}.stars svg{width:21px;height:21px}
.dim{position:absolute;inset:0;background:#0007}.sheet{position:absolute;left:0;right:0;bottom:0;background:var(--page);border-radius:18px 18px 0 0;padding:16px 14px 12px}
.why{background:var(--tint);border-radius:11px;padding:10px 11px;margin:12px 0 4px}.why b{display:block;font-weight:600;color:var(--accent);margin-bottom:2px}
.box{border:1px solid var(--line);border-radius:11px;padding:10px;background:var(--fld)}
.thm{display:flex;gap:9px;margin-bottom:6px}.thm div{flex:1;text-align:center;font-size:10.5px;color:var(--soft)}.thm i{display:block;height:44px;border-radius:10px;border:1px solid var(--line);margin-bottom:5px}.thm .on{color:var(--accent);font-weight:600}.thm .on i{outline:2px solid var(--accent);outline-offset:1px}.t1{background:#fff}.t2{background:#121716}.t3{background:linear-gradient(115deg,#fff 50%,#121716 50%)}
.tg{width:30px;height:18px;border-radius:9px;background:var(--trk);position:relative;flex:none}.tg i{position:absolute;top:2px;left:2px;width:14px;height:14px;border-radius:50%;background:#fff}.tg.on{background:var(--accent)}.tg.on i{left:14px}
.fld{display:flex;align-items:center;background:var(--fld);border:1.5px solid var(--fld);border-radius:11px;padding:10px;font-size:12.5px;min-height:41px;margin-top:4px}.fld.foc{border-color:var(--accent)}.fld u{width:1.5px;height:15px;background:var(--accent);margin-left:1px}.fld svg{margin-left:auto;color:var(--soft)}.pw{letter-spacing:1px}.pw b{font-weight:400}.pw.plain{letter-spacing:0;font-family:var(--font-mono,monospace);font-size:10.5px}
label{display:block;margin-top:12px;color:var(--soft);font-size:10.5px}label .fld{color:var(--ink)}
.ok,.bad{display:flex;gap:9px;align-items:center;border-radius:11px;padding:10px;margin-top:14px;background:var(--tint)}.ok>svg{color:var(--accent)}.ok div,.bad div{flex:1;min-width:0}.ok .lk{flex:none;margin-left:0}.ok b,.bad b{display:block;font-weight:600}.bad{background:var(--badbg);align-items:flex-start}.bad>svg,.bad b{color:var(--bad)}
.or{text-align:center;color:var(--soft);font-size:10.5px;margin:14px 0 3px}
.read{position:absolute;inset:0;padding:34px 19px 0;font-family:Literata,"Noto Serif","PT Serif",Georgia,serif;font-size:12.6px;line-height:1.62}.read p{margin:0;text-indent:1.4em}.read h3{font-size:14px;text-align:center;margin:4px 0 13px;font-weight:600}.now{background:var(--now);box-shadow:0 0 0 2px var(--now)}
.bot{position:absolute;left:0;right:0;bottom:0;background:var(--page);border-top:1px solid var(--line);padding:11px 14px 16px}.pb{width:36px;height:36px;border-radius:50%;background:var(--accent);color:var(--on);display:grid;place-items:center}.ctl{display:flex;align-items:center;justify-content:space-between}.ctl .x{font-weight:600;font-size:12px}
@media(max-width:480px){figure{margin-inline:auto}}
'''

S = {
    "se": '<circle cx="11" cy="11" r="7"/><path d="m20 20-4-4"/>',
    "hp": '<path d="M4 15v-3a8 8 0 0 1 16 0v3"/><rect x="3" y="14" width="5" height="7" rx="2"/><rect x="16" y="14" width="5" height="7" rx="2"/>',
    "ho": '<path d="m4 11 8-7 8 7v9H4z"/>', "li": '<path d="M5 4v16M10 4v16M15 4l4 16"/>',
    "co": '<circle cx="12" cy="12" r="9"/><path d="m15.500 8.500-2 5-5 2 2-5z"/>', "bk": '<path d="M15 5l-7 7 7 7"/>',
    "ch": '<path d="m9 5 7 7-7 7"/>', "dn": '<path d="m5 9 7 7 7-7"/>',
    "mo": '<path d="M5.500 12h.01M12 12h.01M18.500 12h.01" stroke-width="3"/>',
    "pl": '<path d="M8 5v14l11-7z"/>', "pa": '<path d="M7 5h4v14H7zM14 5h4v14h-4z"/>',
    "do": '<path d="M12 4v11M7.500 11l4.500 4.500L16.500 11M5 20h14"/>', "ck": '<path d="m5 12.500 4.500 4.500L19 7.500"/>',
    "sl": '<path d="M19 14A8 8 0 1 1 10 5a6.500 6.500 0 0 0 9 9z"/>', "ph": '<rect x="7" y="3" width="10" height="18" rx="2"/>',
    "ge": '<path d="M4 7h9M18 7h2M4 17h2M11 17h9"/><circle cx="15.500" cy="7" r="2.500"/><circle cx="8.500" cy="17" r="2.500"/>',
    "st": '<path d="m12 3 2.700 5.800 6.300.800-4.600 4.300 1.200 6.200L12 17l-5.600 3.100 1.200-6.200L3 9.600l6.300-.800z"/>',
    "up": '<path d="M12 19V6M6 12l6-6 6 6"/>', "xx": '<path d="m6 6 12 12M18 6 6 18"/>',
    "us": '<circle cx="12" cy="8" r="4"/><path d="M4 20c1-4 4-6 8-6s7 2 8 6"/>', "im": '<path d="M4 13v6h16v-6M12 4v10M8 10l4 4 4-4"/>',
    "fi": '<path d="M7 3h7l4 4v14H7zM14 3v5h4"/>', "ke": '<circle cx="8" cy="15" r="4"/><path d="m11 12 8-8M16 7l3 3"/>',
    "fo": '<path d="M3 6h6l2 2h10v11H3z"/>', "pt": '<path d="M12 3s6 6.500 6 11a6 6 0 0 1-12 0c0-4.500 6-11 6-11z"/>',
    "aa2": '<path d="M4 18 9 6l5 12M6 14h6M17 18V9M14.500 9h5"/>', "in": '<circle cx="12" cy="12" r="9"/><path d="M12 11v5M12 8h.01"/>',
    "bo": '<path d="M12 6c-2-1.500-5-2-8-2v14c3 0 6 .500 8 2 2-1.500 5-2 8-2V4c-3 0-6 .500-8 2zM12 6v14"/>',
    "ba": '<path d="M5 8h14l-1 12H6zM9 8a3 3 0 0 1 6 0"/>', "pp": '<path d="M12 5v14M5 12h14"/>',
    "ey": '<path d="M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12z"/><circle cx="12" cy="12" r="3"/>',
    "eo": '<path d="M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12zM4 4l16 16"/><circle cx="12" cy="12" r="3"/>',
    "gl": '<circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18"/>',
    "al": '<path d="M12 4 2.500 20h19zM12 10v5M12 17.500h.01"/>',
}

S.update({
    "me": '<path d="M4 7h16M4 12h16M4 17h16"/>', "ba2": '<path d="M5 20V11M12 20V5M19 20v-6"/>',
    "no": '<path d="M6 3h12v18l-6-4-6 4z"/>', "pe": '<path d="M4 20l1-4L16 5l3 3L8 19z"/>',
    "cl": '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>', "we": '<circle cx="12" cy="12" r="3"/><path d="M12 3v3M12 18v3M3 12h3M18 12h3M5.600 5.600l2.100 2.100M16.300 16.300l2.100 2.100M5.600 18.400l2.100-2.100M16.300 7.700l2.100-2.100"/>',
    "wi": '<path d="M3 9c5-5 13-5 18 0M6 12.500c3.500-3 8.500-3 12 0M9 16c2-1.500 4-1.500 6 0M12 19h.01M4 3l16 18"/>',
    "tr": '<circle cx="12" cy="8" r="5"/><path d="m9 12-2 9 5-3 5 3-2-9"/>', "sp": '<path d="M12 3v18M7 8v8M17 8v8M2 11v2M22 11v2"/>',
    "wf": '<path d="M3 9c5-5 13-5 18 0M6 12.500c3.500-3 8.500-3 12 0M9 16c2-1.500 4-1.500 6 0M12 19h.01"/>',
    "lo": '<rect x="5" y="11" width="14" height="9" rx="2"/><path d="M8 11V8a4 4 0 0 1 8 0v3"/>',
})


def nav(on):
    items = [("ho", "Home"), ("li", "Library"), ("co", "Discover"), ("me", "More")]
    return '<div class="nav">' + "".join(
        f'<div class="{"on" if n == on else ""}">{ic(i)}{n}</div>' for i, n in items) + "</div>"


def rate(v, n=""):
    """Score out of 5, with the number of ratings behind it."""
    return f'<span class="rt">{ic("st", "fill")}{v}</span>' + (f'<span class="s">{n}</span>' if n else "")


def under(score="", end=""):
    """The line below a cover: its rating, and how far the reader is or how many readers rated it."""
    return f'<div class="cp">{rate(score) if score else "<span>Not rated</span>"}<span>{end}</span></div>'


def tick(on):
    return f'<span class="ck{" on" if on else ""}">{ic("ck") if on else ""}</span>'


def tog(on):
    return f'<span class="tg{" on" if on else ""}"><i></i></span>'


def radio(on):
    return f'<span class="rd{" on" if on else ""}"></span>'


def fig(n, title, text, body, dark=True, wide=False):
    c = ("ph" + (" dk" if dark else "") + (" wide" if wide else ""))
    return (f'<figure class="{"w" if wide else ""}"><div class="{c}">{body}</div>'
            f"<figcaption><b>{n} {title}</b><span>{text}</span></figcaption></figure>")


CSS += '''
.nav{justify-content:space-around;padding-inline:4px}.rt{display:inline-flex;align-items:center;gap:2px;white-space:nowrap}.ph .rt svg{width:10px;height:10px;color:var(--star)}
.set>h2{font-size:17px}.set>h2 small{display:block;font-weight:400;font-size:13px;color:var(--muted-foreground,#666);margin-top:2px}
.pad{padding-bottom:0}.ck{width:17px;height:17px;border-radius:5px;border:1.5px solid var(--soft);display:grid;place-items:center;flex:none}.ck.on{background:var(--accent);border-color:var(--accent);color:var(--on)}.ph .ck svg{width:12px;height:12px;stroke-width:3}
.rd{width:16px;height:16px;border-radius:50%;border:1.5px solid var(--soft);flex:none}.rd.on{border:5px solid var(--accent)}
.meta{display:flex;align-items:center;gap:6px;margin-top:3px}.cp{display:flex;justify-content:space-between;align-items:center;margin-top:4px;font-size:9.5px;color:var(--soft);white-space:nowrap;gap:2px}.cp .rt{font-size:9.5px;padding:0 3px}.ph .cp svg{width:9px;height:9px}.ph .cp .go{width:12px;height:12px}
.big2{font-size:22px;font-weight:600;line-height:1.1}.card{background:var(--fld);border-radius:13px;padding:11px 12px}
.two{display:grid;grid-template-columns:1fr 1fr;gap:8px}.two .card b{display:block;font-size:14.5px;font-weight:600}
.bars{display:flex;gap:7px;align-items:flex-end;height:74px;margin:10px 0 0}.bars div{flex:1;display:flex;flex-direction:column;justify-content:flex-end;gap:2px;height:100%;font-size:9.5px;color:var(--soft);text-align:center}.bars i{display:block;border-radius:3px;background:var(--accent)}.bars i.a{background:var(--star)}
.lg{display:flex;gap:12px;font-size:10.5px;color:var(--soft);margin-top:7px}.lg span::before{content:"";display:inline-block;width:8px;height:8px;border-radius:2px;background:var(--accent);margin-right:5px}.lg .a::before{background:var(--star)}
.cal{display:grid;grid-template-columns:repeat(7,1fr);gap:3px;text-align:center;font-size:9.5px;color:var(--soft)}.cal b{font-weight:400;height:21px;border-radius:5px;display:grid;place-items:center;background:var(--fld)}.cal b.l1{background:var(--tint);color:var(--ink)}.cal b.l2{background:color-mix(in srgb,var(--accent) 45%,var(--page));color:var(--ink)}.cal b.l3{background:var(--accent);color:var(--on)}.cal b.off{background:none}.cal b.now2{outline:1.5px solid var(--ink)}
.addr{font-size:10.5px;color:var(--soft);margin-top:7px;display:grid;grid-template-columns:auto 1fr;gap:2px 9px}.addr b{font-weight:600;color:var(--ink)}
.tabs{display:flex;gap:15px;border-bottom:1px solid var(--line);margin-top:12px;color:var(--soft);font-weight:600;font-size:11.5px}.tabs span{padding-bottom:7px}.tabs .on{color:var(--accent);box-shadow:0 2px 0 var(--accent)}
.grid{display:grid;grid-template-columns:repeat(3,1fr);gap:11px 9px;margin-top:12px}.grid .s{margin-top:4px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.hero{display:grid;justify-items:center;text-align:center;margin-top:6px}.hero .t{margin-top:9px;font-size:15px}
.cv.sel::after{content:"";position:absolute;inset:0;border:3px solid var(--accent);border-radius:4px}.cv .ck{position:absolute;top:4px;right:4px;background:#fff}.cv .ck.on{background:var(--accent)}
.sld{height:3px;border-radius:2px;background:var(--trk);position:relative;margin:9px 0}.sld i{position:absolute;left:0;top:0;height:3px;background:var(--accent);border-radius:2px}.sld i::after{content:"";position:absolute;right:-5px;top:-4px;width:11px;height:11px;border-radius:50%;background:var(--accent)}
.tbar{position:absolute;left:0;right:0;top:0;background:var(--page);border-bottom:1px solid var(--line);padding:14px;display:flex;align-items:center;gap:12px;z-index:1}.tbar b{flex:1;font-weight:600;font-size:12.5px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.foot{position:absolute;left:19px;right:19px;bottom:12px;display:flex;justify-content:space-between;font-size:9.5px;color:var(--soft)}.ab{position:absolute;left:14px;right:14px;bottom:15px}.ph.sep{--page:#f5ead6;--ink:#4a3b2a;--soft:#806e58;--line:#e4d5ba;--tint:#ead9b9;--fld:#ecdfc5}
.sw{display:flex;gap:8px}.sw span{flex:1;text-align:center;font-size:10px;color:var(--soft)}.sw i{display:block;height:34px;border-radius:9px;margin-bottom:4px;border:1px solid var(--line);font-style:normal;font-size:12px;line-height:32px}.sw .on{color:var(--accent);font-weight:600}.sw .on i{outline:2px solid var(--accent);outline-offset:1px}
.pop{position:absolute;left:18px;right:18px;background:var(--ink);color:var(--page);border-radius:11px;padding:9px 11px;display:flex;justify-content:space-between;font-size:10.5px;font-weight:600}.row2{display:flex;justify-content:space-between;align-items:center;padding:8px 0;border-bottom:1px solid var(--line)}.row2 b{font-weight:600}
.wide{width:706px;height:470px}figure.w{width:706px;max-width:100%}.wide .cols{display:grid;grid-template-columns:1fr 1fr;height:100%}.wide .cols>div{position:relative;overflow:hidden}.wide .cols>div+div{border-left:1px solid var(--line)}
.ban{display:flex;gap:8px;align-items:center;background:var(--fld);border-radius:10px;padding:8px 10px;font-size:10.5px;color:var(--soft);margin-top:11px}mark{background:var(--now);color:inherit}
.li>.cv{flex:none}.hd+.li,.hd+.row2{margin-top:7px}.big2{white-space:nowrap}.pop{gap:8px;white-space:nowrap;font-size:10px}.h{display:flex;justify-content:space-between;align-items:center}
.ph.dk{--sheet:#1e2625;--lift:#3a4644}.dk .sheet{background:var(--sheet);box-shadow:0 -1px 0 #ffffff14,0 -10px 26px #0008;--line:#333e3c;--fld:#2a3432;--tint:#24413d}
.dk .dim{background:#000a}.dk .seg .on{background:var(--lift);box-shadow:none}.dk .tg.on i{background:var(--on)}.dk .tg i{background:#c3cccA}.dk .cv .ck{background:#000a;border-color:#fff}.dk .cv .ck.on{background:var(--accent);border-color:var(--accent)}.dk .cov{box-shadow:0 0 0 1px #ffffff12}
@media(max-width:740px){.wide{width:100%}}
'''


def page(title, sections):
    symbols = "".join(f'<symbol id="{k}" viewBox="0 0 24 24">{v}</symbol>' for k, v in S.items())
    return (f'<!doctype html><html lang="en"><head><meta charset="utf-8"><title>{title}</title><style>{CSS}</style></head>'
            f'<body><svg width="0" height="0" style="position:absolute"><defs>{symbols}</defs></svg>{sections}</body></html>')


# --- Which elements can be tapped, so that every one of them can be checked for a destination ---
from html.parser import HTMLParser  # noqa: E402


class _Node:
    def __init__(self, tag, cls, up, label=""):
        self.tag, self.cls, self.up, self.kids, self.text, self.use, self.label = tag, cls, up, [], "", "", label

    def all(self):
        yield self
        for k in self.kids:
            yield from k.all()

    def words(self):
        return " ".join((self.text + " " + " ".join(k.words() for k in self.kids)).split())

    def said(self):
        """Its words without those on covers."""
        return "" if "cov" in self.cls else " ".join((self.text + " " + " ".join(k.said() for k in self.kids)).split())

    def has(self, *cls):
        return any(set(cls) & set(n.cls) for n in self.all())


class _Tree(HTMLParser):
    def __init__(self):
        super().__init__()
        self.root = self.at = _Node("root", [], None)

    def handle_starttag(self, tag, attrs):
        a = dict(attrs)
        n = _Node(tag, (a.get("class") or "").split(), self.at, a.get("aria-label", ""))
        n.use = a.get("href", "") if tag == "use" else ""
        self.at.kids.append(n)
        if tag not in ("img", "br", "use", "input"):
            self.at = n

    def handle_startendtag(self, tag, attrs):
        n = _Node(tag, [], self.at)
        n.use = dict(attrs).get("href", "")
        self.at.kids.append(n)

    def handle_endtag(self, tag):
        n = self.at
        while n.up and n.tag != tag:
            n = n.up
        self.at = n.up or self.root

    def handle_data(self, data):
        self.at.text += data


ICONS = {"#ge": "[sort icon]", "#mo": "[more menu]", "#im": "[share icon]", "#sl": "[sleep timer]"}


def taps(html):
    """Labels of everything tappable in a screen, except covers, the bottom tabs, back arrows, ticks and switches."""
    t = _Tree()
    t.feed(html)
    out = []

    def inside(n, *cls):
        while n := n.up:
            if set(cls) & set(n.cls):
                return True
        return False

    nodes = list(t.root.all())
    dims = [i for i, n in enumerate(nodes) if "dim" in n.cls]
    for n in nodes[dims[-1]:] if dims else nodes:  # under an open sheet nothing can be tapped
        c = set(n.cls)
        if inside(n, "nav") or "nav" in c:
            continue
        label = n.label  # What a screen reader says for an icon.
        if label:
            pass
        elif "pb" in c:
            label = "[play]" if any(u.use == "#pl" for u in n.all()) else "[pause]"
        elif "x" in c:
            label = n.said()
        elif n.tag == "use" and n.use == "#se" and (inside(n, "tbar")):
            label = "[search]"
        elif "t" in c and inside(n, "tbar"):
            label = "Aa"
        elif "card" in c and inside(n, "two"):
            label = n.said()
        elif "why" in c and "No history" in n.said():
            label = "No history?"
        elif "box" in c:
            label = "[my words]"
        elif n.tag == "use" and n.use == "#ch" and not inside(n, "li", "rk"):
            up = n.up
            while up.up and not {"cont", "meta", "ctl"} & set(up.cls):
                up = up.up
            label = up.said()
        if label:
            if label not in out:
                out.append(label)
            continue
        if "btn" in c or "pill" in c or "search" in c or "lk" in c or "get" in c:
            label = n.said()
        elif n.tag == "span" and n.up and {"chips", "tabs", "seg", "pop"} & set(n.up.cls) and "on" not in c:
            label = n.said()
        elif {"li", "rk"} & c:
            if "pt" in c or n.has("tg", "rd") or (n.has("ck") and not any(k.use == "#ch" for k in n.all())):
                continue
            label = next((b.said() for b in n.all() if b.tag == "b"), "")
        elif "row2" in c:
            label = n.kids[0].said()
        elif n.tag == "use" and n.use in ICONS and not inside(n, "li", "grid", "btn") and (n.use != "#sl" or inside(n, "ctl")):
            label = ICONS[n.use]
        if label and label not in out:
            out.append(label)
    return out


def tcov(title, w=62, h=94, hue="#3f5f7a"):
    """Stand-in cover for a book whose picture we don't have."""
    return (f'<div class="cv"><div class="cov tc" style="width:{w}px;height:{h}px;background:{hue}{";font-size:7px;padding:2px" if w < 45 else ""}"><span>{title}</span></div></div>')


CSS += '''
.wk{display:flex;gap:4px;margin-top:8px}.wk i{flex:1;height:5px;border-radius:3px;background:var(--line)}.wk .on{background:var(--ac)}
.also{display:flex;gap:8px;margin-top:10px;align-items:center;font-size:11px;color:var(--soft)}
.ed{display:flex;align-items:center;gap:10px;background:var(--fld);border-radius:11px;padding:7px 10px;margin-top:6px;font-size:12px}
.ed div{flex:1}.ed .s{display:block;font-size:10.5px}.ed svg{width:16px;height:16px;flex:none;color:var(--soft)}.ed svg.go{color:var(--ac)}
.tc{display:grid!important;place-items:center;color:#fff;font-size:9px;overflow:hidden;line-height:1.2;text-align:center;padding:5px;font-family:Georgia,serif}
figcaption .to{display:block;margin-top:4px;font-size:11.5px;line-height:1.45}figcaption .to b{display:inline;font-weight:600;color:var(--foreground,#111)}
figcaption i{font-style:normal;font-size:10.5px;font-weight:600;background:#17635d;color:#fff;border-radius:4px;padding:1px 5px;margin-left:5px;vertical-align:1px}figcaption i.c{background:#8a5a12}
.step{display:flex;gap:10px;padding:8px 0;border-bottom:1px solid var(--line)}.step>i{font-style:normal;width:19px;height:19px;border-radius:50%;background:var(--tint);color:var(--accent);font-weight:600;font-size:10.5px;display:grid;place-items:center;flex:none}
.zone{display:grid;grid-template-columns:1fr 1.3fr 1fr;height:150px;border:1px solid var(--line);border-radius:12px;overflow:hidden;margin-top:12px;text-align:center;font-size:10.5px;color:var(--soft)}.zone div{display:grid;place-items:center}.zone div+div{border-left:1px dashed var(--line)}.zone .m{background:var(--tint);color:var(--accent);font-weight:600}
'''

CSS += '''
.mini{position:absolute;left:8px;right:8px;bottom:58px;display:flex;align-items:center;gap:9px;background:var(--sheet,#fff);border-radius:12px;padding:6px 9px;box-shadow:0 0 0 1px var(--line),0 4px 14px #0006}.mini .pb{width:28px;height:28px}
.pop .lk{color:#17635d;flex:none;white-space:nowrap;font-size:10px;margin:0;padding:0}.ph:not(.dk) .pop .lk{color:#7cc7bd}
'''


CSS += '''
.ask{background:var(--fld);border-radius:13px;padding:11px 12px;margin-top:11px}.ask b{display:block;font-weight:600;font-size:12.5px;margin-bottom:3px}
.ask .go2{display:flex;justify-content:flex-end;gap:16px;margin-top:9px}.lk.q{color:var(--soft)}
'''


def parts(html):
    """Everything else that can be seen or used on a screen: texts, switches, choices, fields, covers, the bar and the way back."""
    t = _Tree()
    t.feed(html)
    nodes = list(t.root.all())
    dims = [i for i, n in enumerate(nodes) if "dim" in n.cls]
    nodes = nodes[dims[-1]:] if dims else nodes

    def up(n, *cls):
        while n and not set(cls) & set(n.cls):
            n = n.up
        return n

    def name(n):
        row = up(n, "li", "row2", "thm")
        return next((b.words() for b in row.all() if b.tag == "b"), row.words()) if row else ""

    def add(to, what):
        if what not in to:
            to.append(what)

    out = {"texts": [], "switches": [], "choices": [], "fields": [], "covers": [], "tab": None, "back": False, "page": False, "sheet": bool(dims) or any("sheet" in n.cls for n in nodes)}
    for n in nodes:
        c = set(n.cls)
        if "nav" in c:
            out["tab"] = next(d.words() for d in n.kids if "on" in d.cls)
        elif "cov" in c:
            add(out["covers"], n.words())
        elif "tg" in c:
            add(out["switches"], {"label": name(n), "on": "on" in c})
        elif c & {"rd", "ck"}:
            label = name(n) or next((k.words() for k in up(n, "cv").all() if "cov" in k.cls), "") if up(n, "li", "cv") else ""
            if label:
                add(out["choices"], {"label": label, "on": "on" in c})
        elif n.tag == "span" and n.up and {"chips", "tabs", "seg", "sw"} & set(n.up.cls) and n.words() not in ("", "Aa"):
            add(out["choices"], {"label": n.words(), "on": bool({"on", "no"} & c)})
        elif n.tag == "label":
            add(out["fields"], n.text.strip())
        elif n.tag == "use" and n.use in ("#bk", "#xx") and up(n, "hd", "tbar"):
            out["back"] = True
        elif "read" in c:
            out["page"] = True
        text = " ".join(n.text.split())
        if text and not up(n, "nav", "read", "cov", "fld", "pw", "chips", "tabs", "seg", "sw", "cal", "bars"):
            add(out["texts"], text)
    return out
