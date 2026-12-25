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
6. Extend `KindTest` and test it against recorded answers: a normal one, an empty one, a wrong login, a page that isn't the server at all, no network, and a title in Cyrillic. With `LIVE_<KIND>=<address>` and `LIVE_USER`, `LIVE_PASSWORD` or `LIVE_KEY` in the environment the same class tries a real server; without them it skips that.

The contracts explain themselves: `Source.kt` and `SourceKind.kt` in [sources](../../android/bookduet/sources/src/main/kotlin/org/bookduet/sources/).

## A history format

Same steps in `history/<name>`, with the contract `HistoryFormat`.

## Rules

| Do                                          | Because                                                      |
| ------------------------------------------- | ------------------------------------------------------------ |
| Send books in pieces, page by page          | A library can have 155,000 books                             |
| Throw a `SourceProblem`, and nothing else   | The app tells the reader what to do about each               |
| Use the `OkHttpClient` you are given        | It knows the certificate, headers and address at home that the reader chose, and tests answer in its place |
| Return the site's own numbers               | `score` puts all sites on one scale                          |
| Return nothing when unsure it is the same book | A wrong rating is worse than none                         |
| Never log addresses, titles or keys         | They are private                                             |

**Finished when** its tests pass and the change touches only the new folder. If you had to change anything else, the contract has a gap: fix it there, in a change of its own.
