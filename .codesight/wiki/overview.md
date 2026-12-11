# cloudstream-linux — Overview

> **Navigation aid.** This article shows WHERE things live (routes, models, files). Read actual source files before implementing new features or making changes.

**cloudstream-linux** is a kotlin project built with ktor, organized as a monorepo.

**Workspaces:** `cs-library` (`android/cs-library`), `cs-library` (`cs-library`)

## Scale

25 API routes · 1 library files

## Subsystems

- **[Acefile](./acefile.md)** — 1 routes
- **[Dailymotion](./dailymotion.md)** — 1 routes
- **[DdosGuardKiller](./ddosguardkiller.md)** — 1 routes — touches: db
- **[DemoProvider](./demoprovider.md)** — 2 routes — touches: auth
- **[Evolaod](./evolaod.md)** — 2 routes
- **[Flyfile](./flyfile.md)** — 1 routes — touches: auth
- **[Gofile](./gofile.md)** — 1 routes — touches: auth
- **[InternetArchiveProvider](./internetarchiveprovider.md)** — 2 routes
- **[Krakenfiles](./krakenfiles.md)** — 1 routes
- **[Linkbox](./linkbox.md)** — 1 routes — touches: auth
- **[LiveTv](./livetv.md)** — 2 routes — touches: auth, db, cache
- **[LocalLibrary](./locallibrary.md)** — 1 routes — touches: db
- **[MainAPI](./mainapi.md)** — 1 routes — touches: auth, cache
- **[MainActivity](./mainactivity.md)** — 3 routes
- **[PlaybackFeaturesTest](./playbackfeaturestest.md)** — 1 routes — touches: auth, db
- **[ShimTest](./shimtest.md)** — 1 routes — touches: cache
- **[TorrentStreamingTest](./torrentstreamingtest.md)** — 1 routes — touches: auth
- **[Userload](./userload.md)** — 1 routes
- **[Uservideo](./uservideo.md)** — 1 routes

---
_Back to [index.md](./index.md) · Generated 2026-12-11_