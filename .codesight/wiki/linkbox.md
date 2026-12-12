# Linkbox

> **Navigation aid.** Route list and file locations extracted via AST. Read the source files listed below before implementing or modifying this subsystem.

The Linkbox subsystem handles **1 routes** and touches: auth.

## Routes

- `GET` `$mainUrl/api/file/share_out_list/?sortField=utime&sortAsc=0&pageNo=1&pageSize=50&shareToken=$token` [auth] `[inferred]`
  `upstream/cloudstream/library/src/commonMain/kotlin/com/lagradost/cloudstream3/extractors/Linkbox.kt`

## Source Files

Read these before implementing or modifying this subsystem:
- `upstream/cloudstream/library/src/commonMain/kotlin/com/lagradost/cloudstream3/extractors/Linkbox.kt`

---
_Back to [overview.md](./overview.md)_