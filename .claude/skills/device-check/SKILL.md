---
name: device-check
description: Build, test, install and visually check the app on the Pixel 4a emulator or a connected phone, driving it by accessibility labels. Use to verify any UI or case change.
---

# Device check

1. Build from PowerShell (Git Bash breaks on the `&` in the path):
   `Set-Location "<android dir>"; & .\gradlew.bat --offline :app:testDebugUnitTest :app:assembleDebug :app:lintDebug -q`
2. Devices: `adb devices -l`. Emulator AVD `PipeCraft_Pixel4a_API36` (start it with `emulator -avd PipeCraft_Pixel4a_API36 -no-snapshot-save -no-boot-anim` in the background if absent). Never stop emulators you did not start.
3. Install and launch: `adb -s <id> install -r app/build/outputs/apk/debug/app-debug.apk` then `adb -s <id> shell am start -n com.solarfaultdetective.game/.app.MainActivity`.
4. Drive with `ui.sh` in this folder (Git Bash, sets `MSYS_NO_PATHCONV=1`): `bash ui.sh dump` lists labels with tap centres; `bash ui.sh tap "<label text>"` taps the first match. Scroll with `adb shell input swipe 540 1650 540 900 600`. Screenshot: `adb exec-out screencap -p > shot.png`, then view it.
5. Typical path: Casebook → `Chapter N, …` → `Resume <case>` / `Start <case>` → scroll → `Open <bench>`. Leave a case with `Pause mission` → `Save and exit`. Avoid swiping down inside bottom sheets (it dismisses them).
6. Check at normal and large font scale (`adb shell settings put system font_scale 1.3`, reset to 1.0 after).
7. Replaying a solved case resets it to in-progress (best score kept): say so if you do it on the user's save.
