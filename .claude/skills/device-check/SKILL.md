---
name: device-check
description: Build, test, install and visually check the app on the project's own Pixel 4a emulator or a connected phone, driving it by accessibility labels. Use to verify any UI or case change.
---

# Device check

1. Build from PowerShell: `.\tools\build.ps1` (add `-Device <adb id>` to install and launch, `-Quick` to skip lint). On test failures run `python tools/failed_tests.py`.
2. Device: run `bash tools/emu.sh start` (creates AVD `SolarFD_Review_Pixel4a_API36` if missing, boots it as `emulator-5590`, installs the debug APK). `tools/ui.sh` targets it by default. Check `adb emu avd name` before driving any other id: other emulators on this machine belong to other projects; never install on, drive or stop them. When done, reset the font to 1.0 and leave the emulator running with the app open; `bash tools/emu.sh stop` only when the user asks.
3. Install and launch: `adb -s <id> install -r app/build/outputs/apk/debug/app-debug.apk` then `adb -s <id> shell am start -n com.solarfaultdetective.game/.app.MainActivity`.
4. Drive with `tools/ui.sh` from Git Bash (`DEVICE=<id>` picks the device): `dump` lists labels with tap centres, `tap "<label text>"` taps the first match, `shot <name>` saves `.scratch/<name>.png` to view, `find "<label>"` scrolls down until the label shows and taps it (use it for anything below the fold, especially at large font). Scroll manually with `adb shell input swipe 540 1650 540 900 600`.
5. Typical path: Casebook → `Chapter N, …` → `Resume <case>` / `Start <case>` → scroll → `Open <bench>`. Leave a case with `Pause mission` → `Save and exit`. Avoid swiping down inside bottom sheets (it dismisses them).
6. Check at normal and large font scale (`tools/ui.sh font 1.3`, then `tools/ui.sh font 1.0` after). Force-stop and relaunch the app after changing it; the splash takes ~12s. For Home and other first screens, `tools/ui.sh scales` saves 1.0/1.3/2.0 side by side in `.scratch/scales.png` and resets the font.
7. To see a bench or case from the start without losing progress: `tools/ui.sh save-backup`, `save-fresh`, check, then `save-restore`. Bench CTAs (`Open <bench>`) sit below the scene: swipe inside the mission column (`input swipe 540 1150 540 500 600`) before tapping. Close a bench sheet with the back key, not `Close sheet`.
8. Replaying a solved case resets it to in-progress (best score kept): say so if you do it on the user's save.
