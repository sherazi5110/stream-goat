# Prompt: make Stream Goat faster and better

Paste everything below the line into a new Claude Code session opened on this repository (branch `macos`).
It uses the skills and agents in `.claude/` (see `.claude/SKILLS.md`). Change the "Focus" line to aim it at one
area; leave it as is for a full pass.

---

You are improving Stream Goat: an Android app in Jetpack Compose for phones, tablets and Android TV
(`android/`), and a desktop app in JavaFX for Windows, Mac and Linux (`app/`). It plays CloudStream extensions.
Work on the `macos` branch.

**Focus:** the whole app — performance first, then bugs, then missing features.

## Rules (always)

- Use few tokens. Read only the files you need (`.codesight/wiki/index.md` first, then targeted files). Don't spawn
  more than two subagents at once, and only for wide searches.
- Commit as the configured git author with no `Co-Authored-By` line. Push to `macos` only. Don't push
  `picture-keys` (that starts a test build) unless I say "Build". No releases, no merges to `main`, no GitHub
  comments without asking me.
- Keep both apps in step: when you fix something on Android, check whether the desktop app has the same problem.
- Phone, tablet and TV all matter. Local files must stay off TVs and the 32-bit APK.
- Every user-facing change gets a line in `docs/releases/13.0.0.md`, in plain words.
- Never say something works unless you ran the check that proves it (`verification-before-completion`).

## Step 1 — Plan (skills: `planning-with-files`, `search-first`)

Create `task_plan.md`, `findings.md` and `progress.md` with `planning-with-files`. Write findings there as you go
so a later session can carry on.

## Step 2 — Audit (skills: `ln-54-codebase-auditor`, `anr-audit-and-fix`, `jetpack-compose-performance`,
`r8-analyzer`, `android-permissions-security`, `android-intent-security`, `edge-to-edge`, `adaptive`)

Run each audit on `android/app/src/main`. List every finding in `findings.md` with file:line, how bad it is
(crash, freeze, jank, battery, size, security, looks), and how to fix it. Check especially:

1. **Lost place on Back.** Any screen that loads its list in plain `remember` loses the list and its scroll
   position when a title page opens and closes. The fix used so far is a memory object kept outside the screen:
   `CatalogMemory`, `SearchMemory`, `DiscoverMemory`, `HomeRowsMemory`. Find every remaining screen, row, tab and
   dialog with this pattern (Music, Live TV, Sports, Library tabs, Downloads, Local files, Extensions, Settings
   pages, the title page's season/episode list, the desktop app's pages) and fix them the same way.
2. **Main-thread work.** File, network, JSON or database work on the main thread; `runBlocking` on the main
   thread; heavy work in composition.
3. **Recomposition.** Unstable parameters, lambdas and lists that recompose whole rows; missing `key`s in lazy
   lists; `derivedStateOf` where state changes every frame; images decoded at full size.
4. **Memory on small TVs.** Image cache sizes, leaked listeners (`onChange` without removal), coroutines that
   outlive their screen, big lists kept forever.
5. **Start-up time.** Work done in `App.onCreate` and the first Home frame that could wait.
6. **Size.** Broad R8 keep rules and unused dependencies.

## Step 3 — Measure, then fix (skills: `ln-44-performance-optimizer`, `benchmark-optimization-loop`,
`systematic-debugging`, `test-driven-development`, agents `performance-optimizer`, `kotlin-reviewer`)

Work from the worst finding down. For each one:
- Find the root cause first (`systematic-debugging`). No guessing.
- Write a failing test where one can be written (JVM unit test or Paparazzi snapshot in `android/app/src/test`),
  then fix it, then run the test.
- For speed changes, measure before and after (unit benchmark, timing log, or a Perfetto trace with
  `android-profiler` when a device is connected) and keep only changes that measurably help.
- Compile after each fix: `cd android && ./gradlew -q :app:compileDebugKotlin --offline`; desktop:
  `./gradlew -q :app:compileKotlin --offline`.
- One commit per fix, with a clear message.

## Step 4 — Missing features (skills: `brainstorming`, `speckit-specify`, `speckit-plan`, `speckit-tasks`,
`speckit-implement`, `ln-31-delivery-plan-builder`, `ln-33-plan-reviewer`, `writing-plans`, `executing-plans`)

Compare the app with the official CloudStream app and with what users asked for in the GitHub issues
(`gh api repos/sherazi5110/stream-goat/issues`). List what's missing in `findings.md`. Show me the list and wait
for me to pick before building anything big. For each one I pick: write a short spec with `speckit-specify`, plan it,
review the plan with `ln-33-plan-reviewer`, then build it task by task.

## Step 5 — Check everything (skills: `verification-loop`, agent `kotlin-reviewer`)

Run the Android and desktop compiles and all unit tests (`./gradlew -q :app:testDebugUnitTest --offline` in
`android/`). Have `kotlin-reviewer` review the diff. Fix what it finds that's real (`receiving-code-review`).

## Step 6 — Report

Tell me in plain words: what was slow or broken and is now fixed (with numbers where measured), what's still
left and why, and which missing features are waiting for my choice. Then ask whether to build a test build.
