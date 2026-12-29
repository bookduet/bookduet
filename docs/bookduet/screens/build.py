"""Writes screens.json, what the end-to-end tests check, and with --html a page with every drawing.

Fails if a button has no destination or a screen has no way in.
"""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import screens as s  # noqa: E402
import screens_more as m  # noqa: E402
from kit import D, fig, page, parts, sec, taps  # noqa: E402

# code: (title, caption, body)
T = {
    "A1": ("Start", "Nothing is required. Every choice can wait.", s.a1), "A2": ("Phone folders", "What was found, and what can't open.", s.a2),
    "A3": ("Nothing yet", "Home before the first book.", s.empty), "A4": ("Files that can't open", "Each with its reason.", m.a4),
    "B1": ("Home", "Your own parts, in your order. Pull down to check all sources and devices.", s.home), "B2": ("Library", "Everything from all sources, once.", s.lib),
    "B3": ("Series", "What's next and what's missing.", s.series), "B4": ("Select several", "Long-press a book in the library.", s.select),
    "B5": ("Offline", "Same Home, only saved books.", s.off), "B6": ("Protected file", "Says why and what to do.", s.lock),
    "B7": ("Sort and filter", "Also hides or shows a source.", m.b7), "B8": ("Library: series", "Those with two or more of your books.", m.b8), "B9": ("Library: authors", "Those you read come first.", m.b9),
    "B10": ("Library: lists", "Your own lists, and two that are always there.", m.b10), "B11": ("An author", "Yours first, then the rest.", m.b11),
    "B12": ("Add to a list", "", m.b12), "B13": ("Playing while you browse", "On every tab. Tap it to go back to the book.", m.b13),
    "B14": ("Asked once", "Without a server, the first time there are books.", m.b14),
    "B15": ("Arrange Home", "Counts at once. What isn't there waits below.", s.arrange), "B16": ("Home on the first day", "Nothing opened here yet: the history that was brought fills it.", s.firstday),
    "C1": ("My books", "Discover opens here.", s.mine), "C2": ("Everything", "Scores out of 5, with the number of ratings.", s.disc),
    "C3": ("Best of a genre", "Many happy readers come first.", s.best), "C4": ("Filter", "Pick one source here for its own list.", s.filt),
    "C5": ("Search", "Yours first, then free, then shops.", s.search), "C6": ("Why this book?", "Long-press a suggestion.", s.why),
    "C7": ("Free books", "One search over all the free libraries you keep on.", m.c7), "C8": ("Shops", "For your country only.", m.c8),
    "C9": ("Options for a row", "", m.c9), "C10": ("Bestsellers", "Per shop and country. What many readers love comes first.", m.c10), "C11": ("Best authors", "", m.c11),
    "C12": ("Undo", "The same short message after every hide, finish or remove.", m.c12), "C13": ("Nothing found", "", m.c13),
    "C14": ("Everything, without a server", "What needs one is grey, and leads to what it adds.", m.c14),
    "D1": ("Yours", "Tap the score for details.", s.own), "D2": ("Not yours yet", "Prices for your country. Says what you can really keep.", s.notown),
    "D3": ("Behind the score", "Every source, its own number and ours.", s.ratings), "D4": ("Choose a narrator", "Narration has its own score.", s.narr),
    "D5": ("Finished", "Book and narrator rated separately.", s.done), "D6": ("Book menu", "Checking other devices comes first.", m.d6),
    "D7": ("About this book", "", m.d7), "D8": ("AI voice", "Listen at once, save chapters, or have it all made.", m.d8), "D9": ("A free book", "One tap to read. The source can be changed.", m.d9),
    "D10": ("Back from a shop", "Asked once, when you return.", m.d10), "D11": ("Other editions", "", m.d11),
    "D12": ("A book nobody rated", "The line under the title can be tapped.", m.d12), "D13": ("Why there is no score", "What each site said, and who else to ask.", m.d13),
    "D14": ("Yours, to read", "The Listen row says when shops or free libraries have it as an audiobook.", m.d14), "D15": ("Listen with", "Real audiobooks first, then voices.", m.d15),
    "D16": ("A free audiobook", "Free recordings come before the shops.", m.d16), "D17": ("No voices on the server", "Grey, with the reason.", m.d17),
    "D18": ("The whole book", "Made while you do something else.", m.d18),
    "E1": ("Just the page", "Tap the middle for controls.", s.e1), "E2": ("Tap: play is at the bottom", "Hold play to choose a narrator (D4).", s.e2),
    "E3": ("Playing", "", s.e3), "E4": ("Aa", "", s.e5), "E5": ("Contents", "", s.e6), "E6": ("Selected words", "Copy, highlight and translate happen in place.", s.e7),
    "E7": ("Audio only", "For audiobooks, or with the screen away.", s.e8), "E8": ("Two devices", "Asks by itself when they disagree.", s.e9),
    "E9": ("Check other devices", "Any time, from the book or the reader.", m.e9), "E10": ("Reader menu", "", m.e10), "E11": ("Search in the book", "", m.e11),
    "E12": ("Speed", "", m.e12), "E13": ("Sleep timer", "", m.e13), "E14": ("Write a note", "", m.e14), "E15": ("Notes in this book", "Bookmarks are below.", m.e15), "E16": ("One or two pages", "Now lasts until the book is closed.", m.e16),
    "E17": ("A word said wrong", "While a voice of your server reads.", m.e17), "E18": ("How is it said?", "The voice says it so from then on.", m.e18),
    "F1": ("More", "", s.more), "F2": ("Week", "Reading and listening in one total.", s.stats), "F3": ("Month", "Tap a day to see its books.", s.month),
    "F4": ("Year", "", s.year), "F5": ("Goals and streak", "Forgiving, and all of it can be off.", s.goals), "F6": ("All notes", "Tap one to open its page.", s.notes),
    "F7": ("Downloads", "", s.dl), "F8": ("Finished books", "", m.f8), "F9": ("Time by book", "", m.f9), "F10": ("Awards", "", m.f10),
    "F11": ("Share notes", "", m.f11), "F12": ("Help and about", "", m.f12), "F13": ("All years", "", m.f13),
    "G1": ("Your taste", "What suggestions use. All editable.", s.taste), "G2": ("Bring my history", "", s.imp),
    "G3": ("Choose what counts", "Children's and unopened books start unticked.", s.pick), "G4": ("Down to one book", "", s.pick2), "G5": ("Unsure matches", "Another book opens a search like C5.", s.match),
    "G6": ("Not my taste", "Everything kept out, in one place.", m.g6), "G7": ("Kindle and Audible", "The steps, and a reminder.", m.g7),
    "G8": ("A public profile", "", m.g8), "G9": ("Any other file", "", m.g9), "G10": ("No history", "", m.g10), "G11": ("My genres", "Tap to choose. No writing.", m.g11), "G12": ("Import done", "", m.g12), "G13": ("Find a genre, author or theme", "While something is typed.", m.g13),
    "H1": ("Settings", "", s.settings), "H2": ("Look", "Dark is the default.", s.look), "H3": ("Page", "", s.pages), "H4": ("Listening", "", s.listen),
    "H5": ("Notifications", "Almost all off at first.", m.h5), "H6": ("Language and country", "Your phone's country, until you change it.", m.h6),
    "H7": ("Privacy", "", m.h7), "H8": ("Back up and restore", "", m.h8), "H9": ("Fonts", "", m.h9), "H10": ("Tap zones", "", m.h10),
    "H11": ("Voices", "Separate for each language.", m.h11), "H12": ("Dictionaries", "", m.h12), "H13": ("Any short choice", "Every setting with a few values looks like this.", m.h13),
    "I1": ("Sources", "", s.sources), "I2": ("First choose what it is", "", s.add), "I3": ("BookDuet", "Port and path are shown as understood.", s.bo),
    "I4": ("Calibre", "Login is optional.", s.calb), "I5": ("Audiobookshelf", "The eye is open here.", s.abs_), "I6": ("Three failures", "Each says what to do next.", s.err),
    "I7": ("Hardcover", "Signs in on its own site.", s.hard), "I8": ("Rating sources", "The lower group is off until chosen.", s.rsrc), "I9": ("Turning one on", "", s.consent),
    "I10": ("A connected server", "", s.detail), "I11": ("Shops and free books", "Only what works in your country.", m.i11), "I12": ("One shop", "Its own country, if yours differs.", m.i12),
    "I13": ("Another catalogue", "Any OPDS address you use.", m.i13), "I14": ("Komga or Kavita", "", m.i14), "I15": ("Connection details", "For unusual servers.", m.i15),
    "I16": ("Libraries to show", "", m.i16), "I17": ("Are you sure?", "Only before something that can't be undone.", m.i17),
    "I18": ("Ratings without a server", "What works here, and what doesn't.", m.i18), "I19": ("What a server adds", "One page, opened from every place that needs a server.", m.i19),
}

HERE, WEB, PHONE, UNDO = "here", "browser or other app", "Android's own screen", "at once, with undo (C12)"
# Same label, same place, wherever it appears.
ALL = {"Get": "D2", "Find": "D2", "[sort icon]": "C4", "[more menu]": "D6", "Title, author, or a mood": "C5", "Search everything": "C5",
       "The Guns of Avalon": "D1", "The Academy": "D12", "The Courts of Chaos": "D2", "Черный маг": "D1", "Nine Princes in Amber": "D1", "Ананасная вода": "D1", "Ампир «В»": "D1",
       "Омон Ра": "D2", "Generation «П»": "D2", "Bestseller one": "D2", "Bestseller two": "D2", "Виктор Пелевин": "B11", "Михаил Булгаков": "B11", "Янн Мартел": "B11", "Roger Zelazny": "B11",
       "Terry Pratchett": "B11", "Сергей Лукьяненко": "B11", "−15": HERE, "+15": HERE, "1.0×": "E12", "[sleep timer]": "E13", "[pause]": HERE,
       "Done": HERE, "Save": HERE, "Mine": "C1", "Free": "C7", "Shops": "C8", "All": "C2", "Add to a list": "B12", "Mark as finished": "D5"}
STATS = {"Week": "F2", "Month": "F3", "Year": "F4", "All": "F13"}
TABS = {"Books": "B2", "Series": "B8", "Authors": "B9", "Lists": "B10", "[sort icon]": "B7", "Search my books": HERE}


HOME = {"Listen": "E3", "Read": "E1", "2 h 10 min This week": "F2", "9 of 24 books Goal for 2026": "F5", "Another": HERE, "See all, Bestsellers": "C10", "Arrange Home": "B15",
        **{f"See all, {row}": "C3" for row in ("Because you are reading Жизнь Пи", "Because you finished Жизнь Пи", "Loved in your genres")}}
ON_HOME = "Continue", "This week and goal", "Picked for you", "Next in your series", "Because you read …", "Loved by many, in your library", "Bestsellers", "Just added"
NOT_ON_HOME = "Want to read", "Your authors", "Short, for one evening", "Yours, now as audiobooks", "A passage you marked", "Saved on this phone", "Free books others love"


def here(*names):
    return dict.fromkeys(names, HERE)


SHOP = "browser, then D10"
LISTEN_WITH = {"United Kingdom": "H6", "Change": "D8", "Listen now": "E3"}
IN_SHOPS = {**LISTEN_WITH, "Libro.fm": SHOP, "Look": SHOP, "Apple Books": SHOP, "£12.99": SHOP, "2 more shops": HERE}
GO = {
    "A1": {"Books on this phone": "A2", "My server": "I2", "Free books": "C7", "Look around first": "A3"},
    "A2": {**here("Books", "Download"), "Remove": UNDO, "Add a folder": PHONE, "3 can't be opened": "A4", "Done": "B1"},
    "A3": {"Choose a folder": "A2", "Connect a server": "I2", "Find a free book": "C7"},
    "A4": {"Dune.azw": "B6", "Emma.azw3": "B6", "old-scan.fb2": "B6"},
    "B1": HOME, "B5": HOME, "B13": {**HOME, "[mini player]": "E3"}, "B16": HOME,
    "B15": {**{f"Take away {part}": HERE for part in ON_HOME}, **{f"Add {part}": HERE for part in NOT_ON_HOME}, "Back to how it was": HERE, "Done": "B1"},
    "B2": {**TABS, **here("On this phone", "Audiobooks", "Unread")}, "B7": {**here("Last opened", "Title", "Author", "Added", "3.5", "4.0", "4.3", "Unread", "Finished", "Has audiobook", "Not my taste", "This phone", "Home server"), "Show 403 books": "B2"},
    "B14": {**TABS, **here("On this phone", "Audiobooks", "Unread", "Not now", "Show ratings")},
    "B3": {"Read": "E1", "Sign of the Unicorn": "D2", "The Hand of Oberon": "D2"},
    "B4": {**here("All"), "Save to this phone": "F7", "Mark as finished": UNDO, "Not my taste": UNDO},
    "B6": {"Open in Kindle": WEB, "Find it elsewhere": "D2"},
    "B8": {**TABS, "Chronicles of Amber You have 2 of 10, 1 read": "B3", "Дозоры You have all 6, 3 read": "B3", "Discworld You have all 41, 12 read": "B3"},
    "B9": TABS, "B10": {**TABS, "Want to read": "B2", "Summer holiday": "B2", "Not my taste": "G6", "New list": "B12"},
    "B11": {"Follow": HERE, **here("Yours", "Audiobooks")}, "B12": here("New list"),
    "C1": {"[more menu]": "C9", "Read": "E1", "Another": HERE, "Bestsellers": "C10", "Fantasy": "C3", "By author": "C11", "By service": "C4"}, "C2": {"[more menu]": "C9", "Bestsellers": "C10", "Fantasy": "C3", "By author": "C11", "By service": "C4", "See": "D4"},
    "C3": here("Highest rated", "Hidden gems"), "C4": {**here("FantLab", "LiveLib", "Hardcover", "Has audiobook", "Free", "Yours", "100", "1K", "10K"), "Show 214 books": "C3"},
    "C5": {"пелевин": "C13"}, "C6": {"More like this": "C3", "Already read": "D5", "Not for me": UNDO},
    "C7": {**here("Search free books", "Books", "Audiobooks", "Русский"), "From 4 free libraries": "I11"}, "C8": {"Search shops": "C5", "See": "D2", "Shops in the United Kingdom": "I11"},
    "C9": {"See all": "C3", "Change my genres": "G11", "Hide this row": UNDO},
    "C14": {"All": "C14", **dict.fromkeys(("What a server adds", "Bestsellers", "Fantasy", "By author"), "I19")},
    "C10": {**here("Audible UK", "Litres", "Most sold", "Best loved"), "Change country": "H6"}, "C11": here("Fantasy", "Классика"),
    "C12": {"[more menu]": "C9", "Bestsellers": "C10", "Fantasy": "C3", "By author": "C11", "By service": "C4", "See": "D4", "Hidden from suggestions": HERE, "Undo": HERE},
    "C13": {"пилевен": HERE, "Remember it for later": UNDO, "Search other shops": WEB},
    "D1": {"4.3 48K ratings": "D3", "Continue at 2%": "E1", "Book": "D11", "Audiobook": "D4", "310 MB": "F7", "About this book": "D7"},
    "D2": {**dict.fromkeys(("Kobo", "£4.99", "Amazon", "Open", "Libro.fm", "£9.99", "Audible"), "browser, then D10"), "United Kingdom": "H6", "Add to my list": UNDO},
    "D3": dict.fromkeys(("LiveLib", "Goodreads", "FantLab", "Open Library"), WEB), "D4": {**LISTEN_WITH, "Второй чтец": SHOP, "Buy": SHOP}, "D5": {"Read": "E1"},
    "D6": {"Check other devices": "E9", "My time with this book": "F9", "Other editions": "D11", "Not my taste": UNDO, "Remove from this phone": UNDO},
    "D7": {"Классика": "C3", "Исторический роман": "C3", "Author": "B11", **here("Length", "First published", "Language")},
    "D8": {**here("Stop", "Remove from this phone"), "Listen now": "E3", "Make the whole book": "D18"}, "D18": here("Make it"), "D9": {"Get and read": "E1", "LibriVox audiobook": "D4", "Get": "F7"},
    "D10": {"Choose the file": PHONE, "Not yet": HERE, "I read it in their app": UNDO},
    "D12": {"No ratings yet": "D13", "Read": "E1", "Book": "D11", "Listen": "D17", "About this book": "D7"},
    "D13": {"Hardcover": "I7", "Sign in": "I7", "Goodreads": "I8", "LiveLib": "I8", "Turn on": "I8", "Ask again": HERE},
    "D14": {"4.3 10K ratings": "D3", "Read": "E1", "Book": "D11", "1.1 MB": "F7", "Listen": "D15", "About this book": "D7"},
    "D15": IN_SHOPS, "D16": {**LISTEN_WITH, "LibriVox": HERE, "LibriVox, another": HERE, "Get": HERE, "4 shops": HERE}, "D17": {**IN_SHOPS, "How": WEB},
    "D11": {"FB2, Русский": "E1", "EPUB, Русский": "E1", "Audiobook": "E7", "The White Guard, English": "D2", "Second narrator": "D2"},
    "E2": {"Aa": "E4", "[search]": "E11", "[more menu]": "E10", "[play]": "E3", "310 MB": "F7"}, "E3": {"Saved": "F7"},
    "E4": {**here("Sans", "PT Serif", "Text size", "Line spacing", "Margins"), "When unfolded": "E16", "More page settings": "H3"},
    "E5": {"Notes": "E15", "Bookmarks": "E15", **dict.fromkeys(("Часть первая", "Глава 1", "Глава 2", "Глава 3", "Глава 4", "Глава 5", "5"), "E1")},
    "E6": {**here("Highlight", "Copy", "Translate"), "Note": "E14", "Listen": "E3"},
    "E7": {"[more menu]": "E10", "Chapters": "E5", "Bookmark": UNDO, "Show text": "E3"}, "E8": {"Go to page 41": "E1", "Stay on page 5": "E1", "See all devices": "E9"},
    "E9": {"Check again": HERE, "Go": "E1", "This phone": "E1", "Tablet": "E1", "Audiobook, tablet": "E7", "Web reader": "E1"},
    "E10": {"Contents": "E5", "Bookmark this page": UNDO, "Notes and bookmarks": "E15", "Check other devices": "E9", "Listen with": "D4", "Page settings": "H3", "About this book": "D7"},
    "E12": here("0.8×", "1.2×", "1.5×", "2.0×"), "E13": here("End of chapter", "15 minutes", "30 minutes", "Other time"),
    "E16": here("Now", "All books"), "E17": {**here("Highlight", "Copy", "Translate"), "Note": "E14", "Said wrong": "E18"},
    "E18": {"All my books": HERE, "Save": "E3"},
    "E15": {"Contents": "E5", "Bookmarks": HERE, "Page 38": "E1", "1 h 12 min": "E3", "Share these notes": "F11"},
    "F1": {"Last 7 days 5 h 40 min": "F2", "Notes and highlights": "F6", "Finished books": "F8", "Your taste": "G1", "Sources": "I1", "Downloads": "F7", "Settings": "H1", "Help and about": "F12"},
    "F2": {**STATS, "12 days in a row, best 31": "F5", "17 of 24 books this year": "F8", "42 pages an hour": "F9", "21:00 your usual time": "F3", "By book": "F9"},
    "F3": {**STATS, "Белая гвардия": "F9", "Жизнь Пи": "F9"}, "F4": {**STATS, "Awards": "F10"},
    "F5": {"A day counts from": "H13", "Rest days a week": "H13", "Clear my stats": "I17"}, "F6": {"[share icon]": "F11", "Search 38 notes": HERE, "Bookmark at 5:12:40": "E3", "Play": "E3"},
    "F7": {"Жизнь Пи": "D6", "The Guns of Avalon": "D6"}, "F8": {"[sort icon]": "B7", "Rate": "D5", "Add a book I read elsewhere": "G10"},
    "F9": {"3 h 55 so far": HERE, "9 days since you began": HERE, "Белая гвардия": HERE, "Ананасная вода": HERE, "Nine Princes in Amber": HERE},
    "F10": {"25 books": HERE, "Discworld": "B3"}, "F11": {"One book": HERE, **dict.fromkeys(("Text file", "Markdown", "Table (CSV)"), PHONE)},
    "F12": {"How things work": WEB, "Report a problem": WEB, "Source code": WEB, "Licences": HERE, "Privacy": "H7"}, "F13": STATS,
    "G1": {"[my words]": HERE, "+ Add": "G11", "Horror": UNDO, "Prefer popular books": "H13", "Bring my history": "G2", "Not my taste": "G6"},
    "G2": {"Kindle and Audible": "G7", "Goodreads or StoryGraph": "Android's file picker, then G3", "LiveLib or FantLab": "G8", "Hardcover": "I7", "From a source I added": "G3", "Another file": "Android's file picker, then G9", "No history?": "G10"},
    "G3": {**dict.fromkeys(("Authors", "Books", "Finished or rated", "Started", "Look like children's books", "Bought, never opened"), "G4"), "Use 251 books": "G12"},
    "G4": {**here("Find an author or book", "Roger Zelazny", "Julia Donaldson", "Agatha Christie", "Виктор Пелевин"), "Use 251 books": "G12"}, "G5": here("Yes, next", "Skip, keep it as it is"),
    "G6": {**here("Find a book", "Julia Donaldson", "Bought, never opened"), "Nemesis": "D1", "Bring back": UNDO},
    "G7": {"Your Amazon": "I12", "Open Amazon's page": WEB, "I have the file": "Android's file picker, then G3"}, "G8": {"FantLab": HERE, "Bring 248 books": "G3"},
    "G9": {**dict.fromkeys(("Title", "Author", "My rating", "Finished on", "ISBN"), "H13"), "Looks right": "G3"}, "G10": {"Find a book": HERE, "Describe my taste instead": "G1", "Done": "G1"},
    "G11": {**here("I like", "Never show", "Genre, author or theme", "Science fiction", "Humour", "Adventure", "Biography", "Business", "Children's books", "Classics", "Comics", "Crime", "Essays", "Horror", "Roger Zelazny", "Виктор Пелевин"), "Done": "G1"}, "G13": {**here("I like", "Never show", "дет", "Детская литература", "Dette Example", "Detectives in space"), "Done": "G1"}, "G12": {"In your statistics": "F13", "238 found in our catalogues": HERE, "7 need a look": "G5", "6 not recognised": HERE, "See suggestions": "C1", "Undo this import": "I17"},
    "H1": {"Look": "H2", "Home": "B15", "Page": "H3", "Listening": "H4", "Downloads": "F7", "Goals and streak": "F5", "Notifications": "H5", "Language and country": "H6", "Privacy": "H7", "Back up and restore": "H8"},
    "H2": {"In dark": "H13", "In light": "H13"},
    "H3": {"Tap zones": "H10", **dict.fromkeys(("Volume keys", "Two pages when unfolded", "Bottom line"), "H13"), "Font": "H9", "Add my own font": PHONE, "Dictionary": "H12"},
    "H4": {"Speed": "E12", "Skip back": "H13", "Skip forward": "H13", "Sleep timer": "E13", "Choose voices": "H11"},
    "H6": {"United Kingdom": "H13", "Language": "H13", "Change": "H13", **dict.fromkeys(("Litres", "Amazon", "Audible"), "I12")}, "H7": {"Rating sites": "I8", "Free libraries": "I11", "Shops": "I11", "Hardcover": "G2", "Online dictionary": "H12"},
    "H8": {"Save to a file": PHONE, "Restore from a file": "Android's file picker, then I17"}, "H9": {"Add my own font": PHONE}, "H10": here("Try it here"),
    "H11": {"English": HERE, "More phone voices": PHONE}, "H12": {**here("Русский толковый", "English", "English to Russian", "Deutsch", "Get"), "Remove": UNDO, "Add my own": PHONE, "Translate to": "H13"},
    "I1": {"This phone": "A2", "Home server": "I10", "Shops and free books": "I11", "3 sources on": "I8", "Add a source": "I2"},
    "I2": {"BookDuet": "I3", "Calibre": "I4", "Audiobookshelf": "I5", "Komga or Kavita": "I14", "Another catalogue": "I13", "Folder on this phone": "A2", "Shops and free books": "I11"},
    "I3": {"Sign in": "I10, or I6 if it fails", "Use the browser": "browser, then I10", "Connection details": "I15"}, "I4": {"Connect": "I10, or I6 if it fails"},
    "I5": {"Browser": "browser, then I10", "API key": HERE, "Sign in": "I10, or I6 if it fails"}, "I6": {"Add it as Calibre": "I4"}, "I7": {"Sign in with the browser": "browser, then G3"},
    "I9": {**here("Books I open", "Books in my lists too"), "Turn on": "I8", "Leave off": "I8"},
    "I10": {"Signed in as": "I3", "Updated 2 min ago": HERE, "Check now": HERE, "Libraries": "I16", "Change address or password": "I3", "Remove this source": "I17"},
    "I11": {"Change": "H6", **dict.fromkeys(("Kobo", "Libro.fm", "Amazon and Audible", "Litres"), "I12")}, "I12": {"Amazon": "H13", "Audible": "H13", "Bring my history": "G7", "Use their ratings": "I8"},
    "I13": {"Connect": "I10, or I6 if it fails"}, "I14": {"Kavita": HERE, "Sign in": "I10, or I6 if it fails", "Use an API key": HERE},
    "I15": {"Trust my certificate": PHONE, "Client certificate": PHONE, "X-Access-Id": HERE, "Add a header": HERE}, "I17": here("Remove", "Keep it"),
    "I18": {"Hardcover": "I7", "Sign in": "I7", "Goodreads, LiveLib, Amazon, Audible": "I19", "What a server adds": "I19"}, "I19": {"How to set one up": WEB, "I have one, connect it": "I2"},
}
GO["E11"] = {n: ("E1" if n != "звезда" else HERE) for n in taps(m.e11)}
GO["D8"].update({n: HERE for n in ("Глава 1", "Глава 2", "Глава 3")})
# Ways in that aren't a tap on a listed element.
WAYS = {"A1": "first start", "B1": "the Home tab", "B2": "the Library tab", "C1": "the Discover tab", "F1": "the More tab", "B4": "long-press a book in B2", "B14": "the Library tab without a server", "B5": "Home without a connection", "B16": "Home before a book was opened", "D12": "a book in B2 that nobody rated", "D14": "a book in B2 without a recording", "D16": "Listen in D14, of a book that is free", "D17": "Listen in D14, while the server has no voices",
        "C6": "long-press a suggestion in C1 or C2", "C12": "after any action with undo", "C13": "a search with no result", "C14": "C2 without a server", "E2": "tap the middle of E1", "E6": "long-press a word in E1", "E17": "long-press a word in E3, while a voice reads that can learn", "E8": "opening a book that is further along elsewhere",
        "D9": "a free cover in C7", "B13": "leaving a book that is playing", "I9": "a switch in the lower group of I8", "A3": "Home without books", "G13": "typing in G11", "D10": "coming back from a shop", "I18": "Ratings in I1 without a server", "H13": "any setting with a few values"}

LEADS = {HERE: "here", WEB: "browser", PHONE: "android", UNDO: "undo"}
problems, seen, screens = [], set(WAYS), []
for code, (title, about, body) in T.items():
    go = {**ALL, **GO.get(code, {})}
    if code == "B13":
        body = body.replace('class="mini"', 'class="mini pill"')
    links = []
    for label in taps(body):
        target = go.get(label)
        if code == "B13" and label.startswith("Жизнь Пи"):
            label, target = "[mini player]", "E3"
        if not target:
            problems.append(f"{code}: no destination for '{label}'")
            continue
        to = [w for w in target.replace(",", " ").replace("(", " ").replace(")", " ").split() if w[0] in "ABCDEFGHI" and w[1:].isdigit()]
        problems += [f"{code}: '{label}' leads to {w}, which doesn't exist" for w in to if w not in T]
        seen.update(to)
        how = LEADS.get(target) or ("browser" if target.startswith("browser") else "android" if target.startswith("Android") else "screen")
        links.append({"label": label, "leads": how, "to": [] if target in LEADS else to})
    screens.append({"code": code, "title": title, "about": about, "way": WAYS.get(code), "taps": links, **parts(body)})
problems += [f"{c}: no way in" for c in T if c not in seen]
if problems:
    sys.exit("\n".join(problems))

light = {"J1": s.home, "J2": s.disc, "J3": s.own, "J4": s.e3, "J5": s.stats, "J6": s.bo}
wide = {"K1": s.wide1, "K2": s.wide2}
text = json.dumps(screens, ensure_ascii=False, indent=1) + "\n"
target = D / "screens.json"
if "--check" in sys.argv:
    sys.exit(0 if target.read_text(encoding="utf-8") == text else "screens.json isn't what the drawings say: run docs/bookduet/screens/build.py")
target.write_text(text, encoding="utf-8")
if "--html" in sys.argv:
    out = Path(sys.argv[sys.argv.index("--html") + 1])
    groups = "".join(sec(letter, *(fig(c, t, a, b) for c, (t, a, b) in T.items() if c[0] == letter)) for letter in "ABCDEFGHI")
    groups += sec("J. Light", *(fig(c, "", "", b, dark=False) for c, b in light.items())) + sec("K. Unfolded", *(fig(c, "", "", b, wide=True) for c, b in wide.items()))
    out.write_text(page("BookDuet screens", groups), encoding="utf-8")
print(len(screens), "screens,", sum(len(x["taps"]) for x in screens), "ways on,", sum(len(x[k]) for x in screens for k in ("texts", "switches", "choices", "fields", "covers")), "other elements")
