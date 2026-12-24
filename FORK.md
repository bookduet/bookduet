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

- `.gitignore`, `.dockerignore`: make room for `android/`.
- `.github/README.md`: BookDuet's front page. GitHub shows it instead of the root `README.md`, which stays BookOrbit's so updates merge cleanly.

Add every change here, with its date once released.

## Taking updates

Both upstream remotes are fetch-only. Commit or stash first.

```bash
git fetch bookorbit --tags && git merge v3.14.0      # server: use a release tag
git fetch lirelle refs/tags/v1.4.0 && git subtree merge --prefix=android FETCH_HEAD   # app: use a release tag
```

Do not fetch all of Lirelle's tags: BookOrbit uses the same `v1.2.3` names.

## Building the app

It needs JDK 25 (Gradle downloads it) and the Android SDK, named in `android/local.properties`.

```bash
cd android && ./gradlew assembleDebug testDebugUnitTest testAndroidHostTest
```

`testDebugUnitTest` alone runs only the `app` module's tests; the other modules' run under `testAndroidHostTest`.

## Before publishing

- The GitHub workflows at the root are BookOrbit's: they publish images and sync translations. Keep Actions turned off in the repository settings until they are replaced. Deleting them here would cause conflicts on every update. Those in `android/.github` do not run from there.
- The app still carries Lirelle's name, icon and ID (`app.tfdn.lirelle`), and the website still says BookOrbit. Replace both. Add the notices required by ADDITIONAL_TERMS.md to the website, and Lirelle's copyright and licence to the app's About screen.
