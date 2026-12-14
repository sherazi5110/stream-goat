# Developer logs from test builds (Sentry)

Test builds (the `picture-keys` branch → the "test-build" pre-release) send developer logs to Sentry on Android,
Windows, macOS and Linux. Releases never send anything.

What is sent:
- **Crashes and "not responding" closes** from the last run (once each), as `fatal` events with the full report.
- **Session errors:** when the app is put away (Android) or every 15 minutes and on close (desktop), this run's
  warnings and errors since the last time, only when there was an error. Attached as `log.txt` and `steps.txt`.
- **Glitch reports** made with the bug button, with the screenshot.

Passwords, tokens, email addresses, the user folder's name and the query part of web addresses are blanked first.
Testers see a one-time notice; it can't be turned off in test builds.

## Setup (once)

1. Make a free account at sentry.io and create a project (platform: Java or Android).
2. Copy the project's **DSN** (Settings → Client Keys). It's public by design (it only lets apps send events).
3. In GitHub: the repository → Settings → Secrets and variables → Actions → **Variables** → New repository variable:
   name `SENTRY_DSN`, value the DSN.
4. Push to `picture-keys`: the next test build sends logs. Events are tagged with `app_platform` (android,
   android-tv, windows, macos, linux), `app_version`, `build`, `device`/`os` and `arch`.
