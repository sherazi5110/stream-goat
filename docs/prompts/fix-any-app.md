# Prompt: fix and speed up any Android app (low token use)

Paste everything below the line into a Claude Code session opened on the app's repository. Fill in the two lines in
brackets. Works for any Android (Kotlin/Java, Compose or Views) project.

---

Fix and speed up this Android app. **Problem:** [what's wrong, or "full check"]. **Don't touch:** [files, features or
"nothing"].

## Token rules (follow all the time)
- Never read whole folders. Search first (`grep -rn`, Glob), then read only the lines you need (`sed -n a,bp`).
- Load a skill only when its step starts, and only one at a time. Don't load a skill's reference files unless a
  finding needs its exact fix.
- No subagents, except at most one `kotlin-reviewer` at the end.
- Short messages: what you found, what you changed, the proof. No plans or summaries in between.
- Stop and ask me before: changing the build setup (R8, Gradle, SDK versions), adding a dependency, deleting files,
  pushing, or anything that needs a real device.

## 0. Set up (skip what's already there)
If `.claude/skills/` lacks these skills, install them once by copying their folders from the repos (clone with
`--depth 1` into a temp folder, copy only these folders, delete the clone). Never install hooks.
- github/spec-kit: run `uvx --from git+https://github.com/github/spec-kit.git specify init --here --integration claude --script sh --ignore-agent-tools --force --non-interactive`
- obra/superpowers `skills/`: systematic-debugging, test-driven-development, verification-before-completion, writing-plans
- android/skills: performance/anr-audit-and-fix, jetpack-compose/jetpack-compose-performance, performance/r8-analyzer, profilers/android-profiler, security/android-permissions-security
- levnikolaevich/claude-code-skills: ln-44-performance-optimizer, ln-54-codebase-auditor
- OthmanAdi/planning-with-files `skills/planning-with-files` (delete the `hooks:` block from its SKILL.md)
- affaan-m/ECC: skills kotlin-patterns, kotlin-coroutines-flows; agent agents/kotlin-reviewer.md → `.claude/agents/`
- Map the code: `npx -y codesight --wiki`, then read only `.codesight/wiki/index.md`.

## 1. Plan (planning-with-files)
Make `.planning/fix/task_plan.md` and `findings.md`. Write every finding as one line:
`file:line — crash | freeze | jank | battery | size | security | bug — fix`. Update them as you go.

## 2. Find (in this order; stop a step early if nothing is found)
1. **Crashes:** run the unit tests (`./gradlew -q testDebugUnitTest --offline`) and read failures. Grep for `!!`,
   `lateinit` read before set, Regex patterns Android's ICU rejects (`[^]]`), `runBlocking` on the main thread.
2. **Freezes** (`anr-audit-and-fix`, Path A): file, network, JSON or database work on the main thread, work inside
   composables, parsing repeated per list item. Prove the thread before reporting.
3. **Jank** (`jetpack-compose-performance`): lazy lists without `key`, state read in composition that changes every
   frame, `composed {}` modifiers on list items, lists reloaded in plain `remember` (the screen loses its place on
   Back — keep them in a holder outside the screen).
4. **Bugs:** what the Problem line describes (`systematic-debugging`: root cause first, never guess).
5. **Size and security** only if asked: `r8-analyzer`, `android-permissions-security`.

## 3. Fix (worst first; one at a time)
For each finding: write a failing test where one can be written (JVM or Robolectric), fix it, run that test, compile
(`./gradlew -q :app:compileDebugKotlin --offline`). For speed fixes, measure before and after with a small timing test
and keep only what measurably helps (`ln-44-performance-optimizer`). One commit per fix with a clear message.
Anything needing a device (traces, start-up time, UI focus on TV) goes into findings.md as OPEN, not fixed blind.

## 4. Check (verification-before-completion)
Run all unit tests and the compile once more. Then one `kotlin-reviewer` agent on `git diff <first commit>~1 HEAD`,
asking for at most 8 real defects. Verify each one in the code before fixing it; ignore style.

## 5. Report
In plain words, at most 15 lines: what was broken or slow and is fixed (with numbers where measured), what's still
open and why, and what you need from me.
