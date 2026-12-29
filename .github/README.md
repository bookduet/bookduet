# <img src="../client/public/pwa-192x192.png" alt="" width="40" align="top"> BookDuet

Read and listen to your own library in one place: a self-hosted server and an Android app.

The app reads and plays books from folders on the phone, from your own server (BookDuet, BookOrbit, Calibre, Audiobookshelf, Komga, Kavita, OPDS) and from free libraries. Text and recording of one book go together, and your place goes along to your other devices. It works offline and needs no account.

**Status:** every part is built and tested, but few people have used it yet.

## Install

- **App**, on Android 14 or later: in [Obtainium](https://github.com/ImranR98/Obtainium), add `https://github.com/bookduet/bookduet`. It installs the app and tells you about updates. Or install the APK of the [latest release](https://github.com/bookduet/bookduet/releases/latest) yourself.
- **Server**, if you want one: build it as the [guide](../docs/bookduet/GUIDE.md) says and run it as BookOrbit's [README.md](../README.md) says, with this image in place of BookOrbit's. There is no ready image yet.

## Based on

**The server is a modified version of BookOrbit and is not an official BookOrbit release.** First modified 2026-12-23.

> **[Powered by BookOrbit](https://github.com/bookorbit/bookorbit)**
>
> Copyright (C) 2025-2026 neon. Additional copyright is held by the respective BookOrbit contributors.

The Android app is based on [Lirelle](https://github.com/lirelle-reader/lirelle), copyright 2026 François-Xavier Payet and contributors.

Please report BookDuet problems here, not to those projects.

## Licence

- Server and website: [AGPL-3.0-only](../LICENSE), with [additional terms](../ADDITIONAL_TERMS.md) for BookOrbit material
- Android app: [GPL-3.0-or-later](../android/LICENSE)

## More

- [GUIDE.md](../docs/bookduet/GUIDE.md): how things work, for readers and for who runs the server
- [ARCHITECTURE.md](../docs/bookduet/ARCHITECTURE.md), [TESTING.md](../docs/bookduet/TESTING.md), [ADDING_A_SOURCE.md](../docs/bookduet/ADDING_A_SOURCE.md): for who builds it
- [FORK.md](../FORK.md): layout, changes, and how to take upstream updates
- [README.md](../README.md): BookOrbit's original README, kept unchanged
