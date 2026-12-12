# Findings

Format: file:line — kind (crash, freeze, jank, battery, size, security, looks) — fix.

## Freezes and jank
- FIXED Library.kt read() — freeze (HIGH). Every read parsed the whole saved JSON; the title page called it 3x per episode
  on the main thread (DetailsScreen.kt:164, :491-492, :556-557). Measured on a fast JVM: 1,000 episodes with 3,000
  saved progress entries = 6,364 ms; parse once = 2 ms. Fix: parsed values kept per profile file and key, dropped on
  any change (OnSharedPreferenceChangeListener + on own writes). Test: LibraryCacheTest.
  Desktop (app/.../linux/Library.kt): same bug, fixed by reusing the parse while the saved text is unchanged. Compiled, no test.
- OPEN Library.record() — jank (MEDIUM). Each progress save re-serialises the whole progress map (grows forever).
  Fix idea: cap the map (e.g. newest 5,000) or store per title.
- DISMISSED PluginManager.kt:201 Thread.sleep loop — runs on the extension-loading dispatcher (loadOne), not main.
- DISMISSED Downloads.kt runBlocking (hlsPiece) — proxy threads, not main. Downloads.kt join() runBlocking — download
  coroutine on IO; LOW, could be suspend.
- DISMISSED CloudBackup.kt commit() — small prefs, background callers. LOW.
