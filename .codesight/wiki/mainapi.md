# MainAPI

> **Navigation aid.** Route list and file locations extracted via AST. Read the source files listed below before implementing or modifying this subsystem.

The MainAPI subsystem handles **1 routes** and touches: auth, cache.

## Routes

- `GET` `https://www.google.com/recaptcha/api2/anchor?ar=1&hl=en&size=invisible&cb=cs3&k=$key&co=$domain&v=$vToken` [auth, cache] `[inferred]`
  `upstream/cloudstream/library/src/commonMain/kotlin/com/lagradost/cloudstream3/MainAPI.kt`

## Source Files

Read these before implementing or modifying this subsystem:
- `upstream/cloudstream/library/src/commonMain/kotlin/com/lagradost/cloudstream3/MainAPI.kt`

---
_Back to [overview.md](./overview.md)_