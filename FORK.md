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
- `.github/`: BookOrbit's workflows, issue forms, code owners, funding link and dependency updates are removed. Ours are the `bookduet-` files there.
- `android/settings.gradle.kts`, `android/build.gradle.kts`: one line each, for the modules and the plugin of `android/bookduet/`.
- `android/REUSE.toml`: the licence of `android/bookduet/`.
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
cd android && ./gradlew assembleDebug testDebugUnitTest testAndroidHostTest
```

`testDebugUnitTest` alone runs only the `app` module's tests; the other modules' run under `testAndroidHostTest`.

## Checks

`scripts/bookduet/check.sh` runs the checks, `scripts/bookduet/check.sh app-test` one of them. `.github/workflows/bookduet-checks.yml` runs the same on GitHub, and also looks for secrets and missing licences.

## Before publishing

- The app still carries Lirelle's name, icon and ID (`app.tfdn.lirelle`), and the website still says BookOrbit. Replace both. Add the notices required by ADDITIONAL_TERMS.md to the website, and Lirelle's copyright and licence to the app's About screen.
