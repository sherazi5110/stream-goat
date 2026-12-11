# LiveTv

> **Navigation aid.** Route list and file locations extracted via AST. Read the source files listed below before implementing or modifying this subsystem.

The LiveTv subsystem handles **2 routes** and touches: auth, db, cache.

## Routes

- `GET` `$base/logos.json` [auth, db, cache] `[inferred]`
  `android/app/src/main/java/io/github/sherazi5110/cloudstream/LiveTv.kt`
- `GET` `$base/channels.json` [auth, db, cache] `[inferred]`
  `android/app/src/main/java/io/github/sherazi5110/cloudstream/LiveTv.kt`

## Source Files

Read these before implementing or modifying this subsystem:
- `android/app/src/main/java/io/github/sherazi5110/cloudstream/LiveTv.kt`

---
_Back to [overview.md](./overview.md)_