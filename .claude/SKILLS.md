# Skills and agents installed for this project

Installed 11 December 2026. Each folder in `skills/` and file in `agents/` is copied unchanged from its source,
except where noted.

- **Planning:** spec-kit (`/speckit-*` skills and `.specify/`, from github/spec-kit), `brainstorming`, `writing-plans`,
  `executing-plans` (obra/superpowers), `planning-with-files` (OthmanAdi/planning-with-files; its automatic hooks were
  removed so it only runs when asked), `ln-31-delivery-plan-builder`, `ln-33-plan-reviewer`
  (levnikolaevich/claude-code-skills), agent `planner` (affaan-m/ECC).
- **Debugging and checking:** `systematic-debugging`, `verification-before-completion`, `test-driven-development`,
  `receiving-code-review` (superpowers), `verification-loop`, `search-first` (ECC), `ln-54-codebase-auditor`,
  `ln-41-surgical-change-implementer` (levnikolaevich).
- **Performance:** `android-profiler`, `jetpack-compose-performance`, `anr-audit-and-fix`, `r8-analyzer`
  (android/skills), `ln-44-performance-optimizer`, `ln-45-benchmark-comparator` (levnikolaevich),
  `benchmark-optimization-loop` (ECC), agent `performance-optimizer` (ECC).
- **Android and Kotlin:** `adaptive`, `edge-to-edge`, `media3-cast-integration`, `testing-setup`,
  `android-intent-security`, `android-permissions-security`, `android-cli` (android/skills), `kotlin-patterns`,
  `kotlin-coroutines-flows`, `android-clean-architecture` (ECC), agents `kotlin-reviewer`, `kotlin-build-resolver` (ECC).
- **Codebase map:** `.codesight/` made by `npx codesight --wiki` (Houseofmvps/codesight). Start with
  `.codesight/wiki/index.md`; run the command again after big changes.

Left out: hooks that run on every action, skills for other languages and platforms, and ECC's full set (over a
thousand skills). The VIBE framework page (aakashdhar.me) couldn't be reached from the build machine.
