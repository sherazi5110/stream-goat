# DemoProvider

> **Navigation aid.** Route list and file locations extracted via AST. Read the source files listed below before implementing or modifying this subsystem.

The DemoProvider subsystem handles **2 routes** and touches: auth.

## Routes

- `GET` `$mainUrl/slow?s=8` [auth] `[inferred]`
  `tests/DemoProvider/src/main/kotlin/com/cloudstreamlinux/demo/DemoProvider.kt`
- `GET` `$mainUrl/hang` [auth] `[inferred]`
  `tests/DemoProvider/src/main/kotlin/com/cloudstreamlinux/demo/DemoProvider.kt`

## Source Files

Read these before implementing or modifying this subsystem:
- `tests/DemoProvider/src/main/kotlin/com/cloudstreamlinux/demo/DemoProvider.kt`

---
_Back to [overview.md](./overview.md)_