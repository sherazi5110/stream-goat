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
## Lost place on Back
- FIXED Search (SearchMemory), Home Up next / MDBList rows (HomeRowsMemory) — earlier commit f575d7f.
- FIXED MusicScreen.kt HomePage — charts reloaded on every visit and the page jumped; kept in MusicUi.charts.
- FIXED DetailsScreen.kt:142 — Sub/Dub choice reset after the player; now rememberSaveable.
- CHECKED OK: CatalogScreen (CatalogMemory), Discover (DiscoverMemory), Local files (LocalLibrary.titles), Details
  response (Titles cache), season and range (rememberSaveable), Library tabs (synchronous data), Live TV (in-memory).
- MINOR: Discover genre chips (produceState empty first) — chips above the grid, grid keeps its place.
## Compose and start-up (static review; no device here)
- OPEN Components.kt:101 card modifier — jank (MEDIUM, unmeasured). `composed {}` on every poster (91 call sites):
  animation, remember, DisposableEffect and FocusKeeper registration per card. Skill fix: Modifier.Node. Holds the
  TV focus logic, so only with on-device testing and a Perfetto trace (android-profiler) before and after.
- OPEN build.gradle.kts:55 isMinifyEnabled = false — speed and size (HIGH impact, HIGH risk). Deliberate: extensions
  call library classes by name. Option: R8 with -dontobfuscate and keep rules for every library extensions use;
  must be tested on devices with many extensions. Needs the owner's decision.
- OK Baseline profiles: profileinstaller 1.4.1 is in the release build; library profiles are installed.
- OK Images: Coil sizes to the view; memory cache % and trimming by Memory.kt.
- OPEN App.init on the main thread: Network.init, NewPipe.init, ThemeState/I18n load, Images.install. Measure with a
  start-up trace before moving any of it.
- LOW Navigation.kt:147, SportsScreen.kt:332/497, CloudBackupUi.kt:89 — date formatters made while composing.

## Missing features (waiting for the owner's pick)
- Chromecast (official app has it; skill media3-cast-integration).
- AniList / MyAnimeList / Simkl account sync (official app has it).
- Sleep timer in the player.
- Open issues: #107 extension menu scroll (fixed earlier: SourceList dialog), #108 (fixed: player class stubs),
  #109 VLC native crash (engine fallback exists; no app fix possible in VLC's native code).
## Found by the full test run
- FIXED LocalLibrary.kt:72 — crash (HIGH). Regex `[^]]` is fine on the JVM but Android's ICU regex rejects it, so
  Local files would crash on a phone when cleaning a file name. Escaped. Caught by RegexIcuSafetyTest.
- FIXED ScreenshotsTest phoneSearch* — tests had no activity result registry (voice button). Test-only fix.
## Review (kotlin-reviewer) — all fixed
- Library cache could keep a stale parse (a slow read finishing after a write). Now reused only while the saved text
  is the same one (as on desktop); the change listener is gone.
- Home's remembered Up next / MDBList rows weren't tied to the profile: the first frame after a switch could show the
  other profile's rows. Now keyed by profile.
- A saved Sub/Dub the page no longer offers falls back to the first.
- Search / Retry on the same words now searches again (SearchMemory.fresh).
