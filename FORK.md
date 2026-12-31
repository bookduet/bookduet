# BookDuet

One app for reading and listening: a self-hosted library server and an Android app, in one repository.

**The server is a modified version of BookOrbit and is not an official BookOrbit release.** First modified 2026-12-23.

> **Powered by BookOrbit**
>
> Copyright (C) 2025-2026 neon. Additional copyright is held by the respective BookOrbit contributors.
> Original project: <https://github.com/bookorbit/bookorbit>

- **Server and website:** AGPL-3.0-only, with the terms in [ADDITIONAL_TERMS.md](ADDITIONAL_TERMS.md) for BookOrbit material.
- **Android app:** based on [Lirelle](https://github.com/lirelle-reader/lirelle), copyright 2026 François-Xavier Payet and contributors, GPL-3.0-or-later ([android/LICENSE](android/LICENSE)). [android/REUSE.toml](android/REUSE.toml) lists the parts under other licences.

## Layout

| Path                  | What                                    | Comes from                             |
| --------------------- | --------------------------------------- | -------------------------------------- |
| `/` except `android/` | Server, website, workers                | `bookorbit` remote, started at v3.13.0 |
| `android/`            | Android app (standalone Gradle project) | `lirelle` remote, started at v1.3.0    |

The server stays at the root so upstream updates merge without moving files. Keep changes to upstream files small, in the server and in the app: put new work in new modules.

## Changes from upstream

- `.gitignore`, `.dockerignore`: make room for `android/`, and leave out what Python compiles.
- `.github/`: BookOrbit's workflows, issue forms, code owners, funding link and dependency updates are removed. Ours are the `bookduet-` files there.
- `AGENTS.md`, `CLAUDE.md`: a BookDuet section at the top.
- `android/settings.gradle.kts`, `android/build.gradle.kts`: a line for the modules and three for the plugins of `android/bookduet/`.
- `android/REUSE.toml`: the licence of `android/bookduet/`.
- `server/src/app.module.ts`: an import and a line for `BookduetModule`.
- `server/nest-cli.json`, `server/nest-cli.dev.json`: a line that copies our migrations into the build.
- `server/src/common/utils/log-url.utils.ts` and its test: what a reader asks `/api/v1/bookduet/` stays out of the log.
- `server/src/modules/metadata/metadata.service.ts` and its test, `lib/isbn-detect.ts`: a file that lists several ISBNs keeps its title, author and other details.
- `server/test/authorization-matrix.e2e-spec.ts`: leaves out our addresses, which our own tests cover.
- `server/test/e2e/app-harness.ts`: a line, so that a route's own limit for what it is sent counts in tests as in the real server.
- `packages/types/src/index.ts`: a line for our types. `server/.env.example`: two for `BOOKDUET_DROP_PATH`.
- The page of the drop folder: its address in `client/src/router/index.ts`, its row in the sidebar in `client/src/composables/useSidebarNav.ts` and that file's test, and our texts in `client/src/i18n/index.ts`. `client/scripts/validate-locales.mjs` checks them with the others.
- The pages of the voices, and that of a made book's words: their addresses in `client/src/router/index.ts`, and their rows in `client/src/features/settings/lib/settings-nav.ts` and in the sidebar, as the drop folder's. `DetailsTab.vue` has our "Make with a voice" under its buttons.
- The pages of Discover and the ratings: their addresses in `client/src/router/index.ts`, and their rows in the sidebar and in `settings-nav.ts`, as the drop folder's. `DetailsTab.vue` shows the ratings above the details.
- "Mark as read" in the menu of a book's page, and a message when a reading status can't be saved: `DetailsTab.vue` and its test. BookOrbit has the status only in the small list beside the stars.
- The pages of what a reader read, their history and their taste: their addresses in `client/src/router/index.ts` and their rows in the sidebar, as the drop folder's.
- Home: `client/src/router/index.ts` opens our page in place of `DashboardView.vue`, which nothing leads to any more. Our page uses its welcome, its tour, its goal and two of its cards.
- The groups of the sidebar: `useSidebarNav.ts` has the group Manage and calls the dashboard Home, `useSidebarLayout.ts` the order, `useSidebarPrefs.ts` and `packages/types/src/sidebar.ts` whether Manage is open, `AppSidebar.vue` joins Browse to the libraries above it and has our `SidebarBottom.vue`, `SidebarZone.vue` shows a count, and `SidebarDock.vue` leaves the settings to us. Requests are there only when a download client is set up. Their tests were changed with them.
- `server/src/modules/dashboard/dashboard-widget.service.test.ts`: passes on December 31 too.
- `server/src/modules/file-write/formats/pdf/pdf-write-roundtrip.test.ts`: allows a few bytes, as the size of a packed time varies.
- The score under a cover: `BookCoverCard.vue` shows it, and `VirtualBookGrid.vue` makes room for it. A title is under its cover unless a reader chose otherwise (`useDisplaySettings.ts`); BookOrbit shows it over the cover. Tests that knew the old state were changed with them: `useDisplaySettingsSync.spec.ts`, `settings-nav.spec.ts`, `AuthorDetailView.spec.ts` and `SeriesDetailView.spec.ts`.
- "Readers' score" to sort and filter a library by, `readersScore`: `packages/types/src/query.ts`, `book-sort-builder.service.ts`, `book-query-builder.service.ts` and `jump-buckets-cache.service.ts` in `server/src/modules/book/`, `sort-fields.ts`, `filter-fields.ts` and `FilterNumberValue.vue` in `client/src/features/book/`. It reads our table `bookduet_own.library_scores`.
- Our name and logo, since 2026-12-29:
  - `client/src/i18n/index.ts` has `texts.ts` put our name in the texts of every language as they load, except those about BookOrbit itself. The files in `client/src/locales/` stay BookOrbit's. `server/src/common/filters/http-exception.filter.ts` does the same for errors as they are sent; errors that are stored say it themselves.
  - `client/src/components/legal/`: the notices that ADDITIONAL_TERMS.md asks of a modified version, and the link to the source of the version that runs.
  - `Dockerfile`: the version for that link, and our labels.
  - The logo in the sidebar and on the sign-in page (`AppSidebar.vue`, `AuthShell.vue`), the icons in `client/public/` and their links in `client/index.html`, the name on the shared picture (`share-poster.ts`). `scripts/bookduet/make_icons.mjs` makes every icon, the app's too, from `docs/bookduet/logo.png`.
  - Removed: BookOrbit's logo, the galaxy of its sign-in page, and the galaxy behind Nostalgia's glow, which is plain now.
  - Links to our guide, source, releases and Android app in the sidebar and the "Get Started" card. The link to support BookOrbit's developer moved to "About BookDuet".
  - The name in texts that BookOrbit's code holds, in user agents, mails, OPDS and the API's pages. The search `git grep "BookDuet" -- client server packages` finds them.
  - Still BookOrbit's: the KOReader plugin, the texts about it and about BookOrbit's own apps, and every name that a file, a device or another program reads.
- `docker-compose.voices.yml`, `docker-compose.voices-gpu.yml` and `docker-compose.voices-mac.yml`: ours, start the programs that read books aloud, or reach the one in `workers/bookduet-mac`, ours too. `server/nest-cli.json` and `nest-cli.dev.json` copy our voices' recordings, and the words with two readings in `server/src/bookduet/stresses/words.tsv`. Those words come from [Silero Stress](https://github.com/snakers4/silero-stress), Silero Team, MIT.
- `.github/README.md`: BookDuet's front page. GitHub shows it instead of the root `README.md`, which stays BookOrbit's so updates merge cleanly.

Add every change here, with its date once released.

## Taking updates

Both upstream remotes are fetch-only. Commit or stash first.

```bash
git fetch bookorbit --tags && git merge v3.14.0      # server: use a release tag
git fetch lirelle refs/tags/v1.4.0 && git subtree merge --prefix=android FETCH_HEAD   # app: use a release tag
```

An update that changes a file we removed stops with "deleted by us". Remove those again, and only those:

```bash
git status --porcelain | sed -n 's/^DU //p' | xargs -r git rm -q
```

An update can also bring a new workflow, which merges without a conflict and would run here. `scripts/bookduet/check.sh docs` fails until it is removed: run it before pushing an update.

Do not fetch all of Lirelle's tags: BookOrbit uses the same `v1.2.3` names.

## Building the app

It needs JDK 25 (Gradle downloads it) and the Android SDK, named as `sdk.dir` in `local.properties` in `android/`.

```bash
cd android && ./gradlew :bookduet:app:assembleDebug
```

The app is then in `build/outputs/apk/debug/` of `android/bookduet/app/`.

## Checks

`scripts/bookduet/check.sh` runs the checks, `scripts/bookduet/check.sh app-test` one of them. [TESTING.md](docs/bookduet/TESTING.md) explains them and the review every change gets.

## Releasing the app

1. Raise `versionName` in `android/bookduet/app/build.gradle.kts`, push it to `main` and wait for its checks.
2. Write what changed for readers in a file outside the repository.
3. Run `scripts/bookduet/release.sh <that file>`. It builds, signs and publishes, or says what is in the way.

The key is in `~/.config/bookduet`, on the maintainer's machine and in their backup only. Without it no update installs over an app that is out.
