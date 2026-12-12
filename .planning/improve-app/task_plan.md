# Task plan: make Stream Goat faster and better

Source: docs/prompts/improve-app.md. Branch: macos.

## Phases
1. [x] Plan files created
2. [ ] Audit (lost place on Back, main-thread work, recomposition, memory on small TVs, start-up, size, security)
3. [ ] Measure and fix, worst first
4. [ ] Missing features: list, then wait for the user's pick
5. [ ] Check everything (compiles, unit tests, review)
6. [ ] Report

## Next Step
Phase 2: audit.

## Decisions
- Fix pattern for lost place on Back: a memory object outside the screen (CatalogMemory, SearchMemory, DiscoverMemory, HomeRowsMemory).
