# Task plan: make Stream Goat faster and better

Source: docs/prompts/improve-app.md. Branch: macos.

## Phases
1. [x] Plan files created
2. [x] Audit (lost place on Back, main-thread work, recomposition, memory on small TVs, start-up, size, security)
3. [x] Measure and fix, worst first (safe fixes done; risky ones need a device)
4. [x] Missing features listed; waiting for the pick
5. [x] Check everything: Android + desktop compile, 116 unit tests pass, review fixes applied
6. [ ] Report

## Next Step
Report to the owner; wait for the pick of missing features and the R8 / card-modifier decisions.
Phase 2: audit.

## Decisions
- Fix pattern for lost place on Back: a memory object outside the screen (CatalogMemory, SearchMemory, DiscoverMemory, HomeRowsMemory).
