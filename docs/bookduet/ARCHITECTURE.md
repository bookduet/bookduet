# Architecture

BookDuet is one app and one optional server. Phone books, free books and a Calibre server work with the app alone. The app asks a few sites for ratings by itself. More of them, shops, suggestions and syncing between devices need the server.

## Ours and theirs

| Ours                                  | Upstream: use it, edit it only when unavoidable                                                                     |
| ------------------------------------- | ------------------------------------------------------------------------------------------------------------------- |
| `android/bookduet/`                   | `android/core/`, `android/source/`, `android/feature/`, `android/app/` (Lirelle)                                    |
| `bookduet/` in `server/src/`          | the rest of `server/` (BookOrbit)                                                                                   |
| `bookduet/` in `client/src/`          | the rest of `client/` (BookOrbit), which may use our name and logo in `brand/`, our `texts/`, and lead to our pages |
| `bookduet/` in `packages/types/src/`  | the rest of `packages/` (BookOrbit)                                                                                 |
| `docs/bookduet/`, `scripts/bookduet/` | the rest of `docs/` and `scripts/`                                                                                  |

Every edit to an upstream file is listed in [FORK.md](../../FORK.md). Lirelle's own app, `android/app/`, keeps building because its tests show when an update breaks something. It is never shipped.

## App modules

| Module in `android/bookduet/` | Does                                                                                                                  | May use of ours                                                                                 |
| ----------------------------- | --------------------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------- |
| `app`                         | Starts the app and joins the modules                                                                                  | everything                                                                                      |
| `ui`                          | Theme, icons and shared parts                                                                                         | nothing                                                                                         |
| `nav`                         | Every place one can go to (`To`), and what screens ask of Android                                                     | nothing                                                                                         |
| `store`                       | The phone's database: books, copies, places, notes                                                                    | nothing                                                                                         |
| `sources`                     | The list of sources and their contracts                                                                               | `store`                                                                                         |
| `library`                     | One book from many copies: matching, search, sorting. Reading histories: contract and import                          | `store`, `sources`                                                                              |
| `server`                      | Asks our server for scores, shops and suggestions                                                                     | `store`, `sources`                                                                              |
| `ratings`                     | Keeps what readers think of the books, looked up ahead for the lists. Asks a few sites itself when there is no server | `library`, `server`, `sources`, `store`                                                         |
| `sharing`                     | Keeps taste, histories and stars the same on the phone and on our server                                              | `library`, `server`, `sources`, `store`                                                         |
| `shops`                       | Who sells a book in the reader's country, and for how much                                                            | `library`, `server`                                                                             |
| `suggestions`                 | What to read next, from the phone and our server, and how a row of it looks. Home and Discover show the same          | `ui`, `nav`, `library`, `ratings`, `server`, `sources`, `store`                                 |
| `file`                        | Opens the file of a book, whatever its format, for the page and the voice                                             | nothing                                                                                         |
| `player`                      | Plays audiobooks, reads any book with a text aloud, also in the background                                            | `file`, `library`, `sources`, `store`                                                           |
| `source/<name>`               | One place that has books                                                                                              | `sources`, `server` (only our own)                                                              |
| `rating/<name>`               | One site with ratings that a phone may ask itself                                                                     | `ratings`, `server`, `sources`                                                                  |
| `history/<name>`              | One reading history format                                                                                            | `library`, `ratings`, `server`, `sources`, `store`                                              |
| `screen/<name>`               | One area of screens                                                                                                   | `ui`, `nav`, `file`, `library`, `ratings`, `server`, `shops`, `sources`, `store`, `suggestions` |
| `testing`                     | Test support, never shipped                                                                                           | `ui`, `library`, `ratings`, `server`, `sources`, `store`, `suggestions`                         |

A source, a site with ratings, a history format and an area of screens join the app by being there: `settings.gradle.kts` finds the first three, and each adds itself to the app's sets with `@ContributesIntoSet`. An area's build file is one line, `plugins { id("bookduet.screens") }`.

Screens name each other only as `To`, in `nav`. Each one there has the code of its drawing in [screens](screens/).

A new book format is added in three places: `Opener` in `file` opens it, `Texts` in `player` reads its text aloud, and `Copies` in `library` says how good it is next to others of the same book. The places of the text must be those that the reader's page gives (EPUB CFIs, as foliate counts them), or the page can't follow the voice. A book that no voice can read says why through `Aloud` in `library`, and every "Listen" is grey then. For the website `texts` on the server has to read it too, sentence by sentence as the app does.

Covers load through one image loader, made in `app` from the shared HTTP client. A cover's address may be a file, one of Android's own addresses or a web address.
For a web address it first asks the sources (`Source.cover`), so that one that needs a login adds it, and no screen has to know.

The reader's devices are kept together by `Syncing` in `library`. The database is the truth of each phone, and `exchanged` in it says what every server has been told, so that nothing is sent twice or lost. Servers are asked through the sources' `Sync`, and our own through `ByName`, which knows a book by its name instead of its source. A place of another device is only written down: the reader is asked before the page moves.

Taste, histories, stars and "not for me" are the same on the phone and on the website through `sharing`. The server only hands over what it has, whole, with a digest, and keeps what it is given. The phone does all the merging: a table, `shared`, says what both last agreed on, so what only one of them says otherwise was changed there. Where both changed the same thing the phone's word counts, and of a history that both changed every book stays. A history is taken out only when the other side says that the reader did so. What the phone can't place, such as the stars of a book it doesn't have, isn't noted as agreed on, or it would look taken back the next time. Stars that only a history gave don't count as the phone's word until both have agreed on them. The server keeps the stars it is given in a table of its own, `stars`, so that they outlive the history that told of the book. A backup copy takes `shared` along, marked as another phone's, so that what it brings back isn't taken for something the reader has just said. Home goes one way: the website offers to copy the phone's arrangement. The books picked as liked at the start stay on the phone, because the server has only books that were read.

What the app and the server say to each other is in [api](api/): one sample for each question. The tests of both sides use them, so neither can change alone. Both also have to tell when two names are of one book, as in `Names.kt` in `store` and `names.ts` in `works`. [rules](rules/names.json) has what both must answer. Both make scores too, `OneScore.kt` in `ratings` and `score`, and share [cases](rules/score.json).

## Server modules

| Module in `bookduet/` in `server/src/` | Does                                                                                       |
| -------------------------------------- | ------------------------------------------------------------------------------------------ |
| `works`                                | Knows that editions and translations are the same work                                     |
| `info`                                 | Ratings, bestsellers and prices: contract, list of sources, cache, limits                  |
| `info/sources/<name>`                  | One such source                                                                            |
| `score`                                | Our score and the orders. Pure functions, and the same sums in SQL                         |
| `advice`                               | Answers the app's questions from the three above                                           |
| `library`                              | Looks up every book of the server's libraries ahead, slowly. Which work each one is        |
| `shelf`                                | What a reader has of a work and did with it, and the scores of their library               |
| `website`                              | Answers our pages of the website: what `advice` tells the app, with what is on the `shelf` |
| `history`                              | Brings what somebody read before, from files and from sites with an account                |
| `reading`                              | All that somebody read, here, on the phone and before, as one                              |
| `taste`                                | What a reader likes and what isn't theirs, and what to read next                           |
| `home`                                 | What Home of the website has, and the books of its rows                                    |
| `shared`                               | Hands taste, histories and stars to the phone and takes them back                          |
| `places`                               | One place per device in each book, and whether the book is finished                        |
| `backup`                               | The last copy of what each app holds, and an older one                                     |
| `drop`                                 | Files what people put into the drop folder, recordings to their books                      |
| `voices`                               | Says a sentence with an AI voice, and keeps the sound                                      |
| `stresses`                             | How a Russian word with two readings is said in a sentence, and who chose that             |
| `made`                                 | Has `voices` say every sentence of a book ahead, in the background                         |
| `texts`                                | Takes a book of the library apart into the app's chapters and sentences                    |

What sites say is kept once for all readers, each site's numbers apart. Every reader chooses which sites count, so the same book can have another score for someone else. Who chose nothing has what the owner of the server chose, except keys and countries.

A part of Home is a name in `HOME_PARTS` in `packages/types`, its texts, and what shows it in `cards.ts` in `client/src/bookduet/home/`. It asks for what it shows itself, and isn't there when that is nothing.

A book that a reader has goes by the title and the author that it has in their library, also when a site or a history calls it something else.

BookOrbit sorts and filters a library in SQL, so `shelf` keeps the scores of a reader's library in a table, `library_scores`, and makes them again when other sites count, or when they are ten minutes old and the reader looks at them (an hour when not). BookOrbit's query reads that table and none of our code.

A history comes from outside, so it is read in a thread of its own, with limits on what it may hold. `formats` has one file for each kind of file and `accounts` one for each site. What was found is kept apart until the reader has chosen, and an import can be undone. The app reads the same files, and [rules](rules/history.json) has what both must make of a day, a rating and a children's book.

`reading` makes no rows of its own: it reads BookOrbit's, those of `places` and those of `history` when it is asked. A book that several of them know was finished once, on the day that the best of them tells: a book read here before one from a history, and a tick last. The same hour counts once too.

The drop folder is looked at every 20 seconds. `folders` finds what is copied to the end, and `grouping` says which files are one book. BookOrbit's Book Dock reads it. Then `recording` says what it is called and `matching` which book of the library it belongs to, and the Book Dock files it there, so a dropped book ends up exactly as one that BookOrbit filed. Nothing is ever deleted or written over: what can't be filed stays in the folder. Only a sure match joins. An unsure one is filed alone, and the owner is asked on the page in `client/src/bookduet/drop/`.

The app takes a book of any format apart and asks `voices` for one sentence after another, a few ahead. The models run in a program of their own, audio.cpp, started by `docker-compose.voices.yml`, and `docker-compose.voices-gpu.yml` starts a second one on a graphics card. On a Mac our own program answers as audio.cpp does: `workers/bookduet-mac` runs VoxCPM2 in MLX-Audio, as audio.cpp is slow there, and reads several sentences at once. It says how many in its list of models (`together`), and `made` then asks for that many, marked `ahead`, so that somebody who listens goes first. `VOICES_GPU_URL` lists such places, and the first that has the model and can say the sentence is used. Some voices are models' own. The others are recordings in `voices/recordings`, made by VoxCPM2 from a description: it imitates them in English, and in Russian MioCodec gives them what GigaEdge has read. A new one is a file there and a line in `catalogue.ts`. How a language is to be read, where to pause and what to cut, is in a file of rules for each language. GigaEdge lifts its voice at every question mark, so `questions.ts` finds the Russian questions in which it falls, and they lose the mark. With each sentence come its paragraph and the sentence after that, as `told.ts` has it: by them it knows how long to pause. A voice with `inOneGo` in the catalogue reads several sentences of a paragraph as one text, so that its melody goes through them, and `parts.ts` cuts the sound at the pauses between them. A sentence's file is named by its pieces and its voice, so a changed rule makes again only what it changes. For a whole book the app sends `made` all its sentences at once, under a name that it makes from the text and the voice. A book that is added on the website is taken apart by `texts` in the same way, so that it gets the same name: the cases in `docs/bookduet/rules/texts.json` hold both sides to that. A word that a reader corrects is kept in `corrections`, for one book or for all, and changed in the sentence before those rules see it: only the sentences with that word are made again, and those that are read in one go with them. A stress is written as an acute accent. A Russian word that is said in two ways is settled by `stresses`, once for each sentence: `words.tsv` has the words and what each reading means, `grammar.ts` settles more than half by the words around them, also without a language model, and one is asked about the meaning of the others, never about the stress. It is asked twice, with the meanings in both orders, and is unsure when the answers differ. `made` waits for it, somebody who listens only two seconds; when it doesn't answer, the voice chooses what grammar leaves open, and `made` looks through the book later. The reader's own word always wins. What the owner chooses about the voices is a row in BookOrbit's `app_settings`. The date of a sentence's file is the day it was last heard: at night the oldest go when there is more sound than the owner gives space for, and a book that lost its sound is no longer ready.

A program without the text, such as a speaker in the kitchen, plays a made book by chapters. An API key that may only read is enough for that. `GET made/<key>` lists them ([sample](api/made.index.json)), `made/<key>/chapters/<n>/sound` is one Ogg Opus file of which any range can be fetched, and `…/times` says where each sentence begins ([sample](api/made.times.json)). `ogg.ts` joins the sentences' packets when somebody asks, without packing them anew, so nothing is kept twice. Each time has an `at` and a `fraction`, which go back to `places` as they are, with the kind `text`: that takes a key that may write. A chapter that isn't whole answers 409, and its `version` changes when it sounds otherwise. `made` remembers the sentences that the engine can't say, and only those are left out: when other sound is gone, it is made again, unless the reader has stopped the book.

Our tables have their own database schema, migration folder and journal in `db`, and are brought up to date at start. BookOrbit's migration tool skips every migration older than the last one applied, so mixing ours in could make it skip theirs without an error.

## Rules

`scripts/bookduet/check_structure.py` catches the common ways to break 1 to 6. The review looks for the rest.

1. A screen never uses a source or another screen area. `app` joins them.
2. Sources never use each other, and only `app` uses them.
3. No code names a source outside its own folder. Nothing says "if Calibre".
4. Upstream code never uses ours. The exceptions are `server/src/app.module.ts`, which registers our server modules, `packages/types/src/index.ts`, which lists our types, and on the website the list of pages, the sidebar, the settings, the loading of texts, the score under a cover, and on the page of a book the link to our page and the ratings.
5. The server's `info` returns the sites' own numbers, and so does a `RatingSite` in the app. Only `score` and `OneScore.kt` make scores.
6. Text on screen comes from `strings.xml`, and every request goes through the shared HTTP client. A string's name has the same text in every module, because the app keeps one of each.
7. A source that can open a book is in the app. One that only tells something about a book is on the server, because rating files are large, keys don't belong in a public app, and slow lookups should be shared. A site with ratings can be in the app as well when it lets programs in, needs no key of ours and answers in a few kilobytes: the phone asks it only when there is no server.
8. Offline first: a screen shows what the phone has, then updates. It never waits for a network to show a book.
