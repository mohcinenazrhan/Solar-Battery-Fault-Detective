---
name: check-and-commit
description: Run the full build, test and lint check, report the results, update README when scope changed, and commit on main when the user asked. Use when a change is finished, or when the user says "commit".
---

# Check and commit

1. From PowerShell in the android folder (Git Bash breaks on the `&` in the path):
   `.\gradlew.bat --offline -q :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`
2. Gradle's exit status is the gate (a compile failure leaves old or no test XML). `python tools/failed_tests.py` then explains test failures: it lists failing tests with message and line ("No failing tests." when clean). Lint issues are in `app/build/reports/lint-results-debug.html`. Never commit over a failure; report it with its output.
3. Count- or order-based tests (`FinalChaptersCasesTest` casebook order, case totals) need updating after content changes; change an expectation only when the new value is intended.
4. README.md describes each pass: add a short bullet when the playable scope, a case or a bench changed. New or replaced images go in ARTWORK.md (see `codex-art`).
5. Commit only when the user asked, on `main` (no feature branches unless asked); push only when asked. Stage the files you changed, never `.scratch/`. Message: one-line summary, a short body (what and why), then the attribution line from the session's system reminder.
6. Report the commit hash if you committed, that build/tests/lint passed, and anything not verified (for example a screen not checked on the emulator).
