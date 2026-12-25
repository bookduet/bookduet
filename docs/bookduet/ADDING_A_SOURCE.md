# Adding a source

## Which kind?

| You want to add                                      | Kind     | Where                                             |
| ---------------------------------------------------- | -------- | ------------------------------------------------- |
| A site with an OPDS address                          | none     | No code. The reader types the address in the app  |
| A folder, server or site that books are opened from  | Source   | `android/bookduet/source/<name>`                  |
| Ratings, readers, bestsellers or prices              | Info     | `server/src/bookduet/info/sources/<name>`         |
| Ratings, but in your own repository                  | none     | A web service, see [BUILDING_METADATA_PROVIDERS.md](../BUILDING_METADATA_PROVIDERS.md) |
| A reading history file                               | History  | `android/bookduet/history/<name>`                 |

One site can be two kinds. Write two; they don't know each other.

## Before you write code

- Read the site's terms. Prefer an official API.
- The books must be free, or the reader's own. We don't add sites that share books without permission.
- Choose the `id`. It is stored with every book, so it never changes.

## A source in the app

1. Make the folder with a `build.gradle.kts` like its neighbours'. Nothing lists it: being there is enough.
2. Write a `SourceKind`: its name, icon, form and `connect`. Add it to the app with `@ContributesIntoSet(AppScope::class)`.
3. Write its `Source`: `books()` and `open()`. The rest (`libraries`, `sync`, `narration`, `catalogue`) stays null when the site can't do it, and the app hides what needs it.
4. Say in `login` how a request is signed. Everything the app asks for under the address of the source is signed with it, a cover and a stream too.
5. When the site can tell what changed, give `changes`. Else the app reads the whole list again.
6. When the site keeps places, notes or reading time, give `sync`. The app decides what to send and when, and whose word counts; the source only passes it on. Say in `eachDevice` whether it keeps a place for each device or only the last one, and in `together` whether it moves text and recording along with each other.
7. Extend `KindTest` and test it against recorded answers: a normal one, an empty one, a wrong login, a page that isn't the server at all, no network, and a title in Cyrillic. With `LIVE_<KIND>=<address>` and `LIVE_USER`, `LIVE_PASSWORD` or `LIVE_KEY` in the environment the same class tries a real server; without them it skips that.

The contracts explain themselves: `Source.kt` and `SourceKind.kt` in [sources](../../android/bookduet/sources/src/main/kotlin/org/bookduet/sources/).

## A source on the server

1. Make the folder with an `index.ts`: a class that `implements InfoSource`. The contract explains itself: [info-source.ts](../../server/src/bookduet/info/info-source.ts). A shop with only a link is the shortest example (`librofm`), FantLab a full one.
2. Add the class to the list in [sources/index.ts](../../server/src/bookduet/info/sources/index.ts). Its place there is the order in which sites are asked: the first to know a book names it.
3. Say in `about` what the site allows, with the address of its terms and when you read them in a comment above. If it doesn't want programs, give `askFirst`: what turning it on means for the reader. It is then off until they agree, and never asked in the background. If it forbids them outright, make it a link.
4. Ask the site only through the `Ask` you are given. It keeps your `pace`, stops when the site is busy or refuses, and never opens a private address. Say it is no answer with a `SiteProblem`; give null when the book isn't there.
5. Give the site's own numbers. For a site with many ratings, measure how they are spread and add a line in [scales.ts](../../server/src/bookduet/score/scales.ts); until then it counts half.
6. Test it with `fakeAsk` and answers you made up in the site's shape: the book, another book, nothing, and a page that is no answer. `sources.test.ts` checks the rest by itself.

It needs no table: answers are kept for `keepsDays`. A site that offers a file of everything can have one, see `openlibrary`; add it to `schema.ts` in `db` and run the command written there.

## A history format

Same steps in `history/<name>`, with the contract `HistoryFormat` in [library](../../android/bookduet/library/src/main/kotlin/org/bookduet/library/history/). Beside it are the parts that read tables in any encoding, days, ratings and files in a zip: use those, because a file from outside can be broken or made to harm.

## Rules

| Do                                          | Because                                                      |
| ------------------------------------------- | ------------------------------------------------------------ |
| Send books in pieces, page by page          | A library can have 155,000 books                             |
| Throw a `SourceProblem`, and nothing else   | The app tells the reader what to do about each               |
| Use the `OkHttpClient` you are given        | It knows the certificate, headers and address at home that the reader chose, and tests answer in its place |
| Return the site's own numbers               | `score` puts all sites on one scale                          |
| Return nothing when unsure it is the same book | A wrong rating is worse than none                         |
| Never log addresses, titles or keys         | They are private                                             |

**Finished when** its tests pass and the change touches only the new folder, and for the server the line in the list. If you had to change anything else, the contract has a gap: fix it there, in a change of its own.
