# Solar & Battery Fault Detective for Android

A native Kotlin and Jetpack Compose offline prototype with six playable cases (C01–C06; C07–C12 are previews). It needs no network and no Google Play. The full product specification and controls concept are in the parent folder.

- C04 Sensor Gone Silent (stale gateway feed vs live local meter, virtual telemetry refresh), C05 The Inverter Warning (loaded vs commissioned virtual profile, symbolic profile restoration) and C06 Grid Not Available (utility interruption, observed virtual restoration) use the same case model and `Sim.kt`. All actions are virtual and symbolic.

## Open or build

Open this `android` directory in Android Studio. Use a JDK 17 or newer and install Android SDK 36. The app supports API 28 and above.

From PowerShell in this directory:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
.\gradlew.bat :app:installDebug
adb shell am start -n com.solarfaultdetective.game/.app.MainActivity
```

The Gradle wrapper pins the build version. Add `--offline` when the dependencies are already cached.

## Project layout

- `app/src/main/java/com/solarfaultdetective/game/app` holds the Android entry point and app state coordination.
- `core/engine` holds pure mission rules. `core/data` loads content and saves progress.
- `feature` and `designsystem` hold the Compose screens and visual components.
- `app/src/main/assets/content` holds the authored mission content.
- `app/src/main/res/drawable-nodpi` holds the production artwork. [ARTWORK.md](ARTWORK.md) records its origin, prompts and scene coordinates.
- [CLAUDE.md](CLAUDE.md) records the implementation brief and milestone scope.

## Callouts and simulation (C03)

- Two selectable callouts share the same customer symptom and art: **Callout A** (id `C03`, interrupted virtual charge path) and **Callout B** (id `C03B`, controller/BMS charge hold, path closed). Each keeps its own progress and best score. The Home selector switches without resetting either.
- `core/engine/Sim.kt` is the single deterministic model. HUD telemetry, tool readings (`{token}` text in the JSON), event log text and verification before/after values all derive from it. The symbolic repair clears the fault; the safe state shows `LOCKOUT` (charge and export 0 W) until the verification window returns the system to virtual operation.
- Repair options are both always offered. The one that does not match the fault has no effect, is explained and costs efficiency.
- Verification is player-selected and persisted: charge power and SOC trend are required, controller status is supporting, PV output is a plausible but insufficient check. The 15-virtual-minute window runs once. Re-running or adding checks re-reads it without advancing time or score. Repeating an identical insufficient set is a no-op.
- Snapshots are version 2 (`{activeCaseId, cases}`). Version 1 single-case saves migrate to `C03`. Legacy saves past the inspection gate keep full evidence credit so their score and best score do not drop. Legacy `SAFE` still needs the explicit repair, and legacy `REPAIRED` still needs player-chosen verification. Legacy completed saves keep their recorded readings.
- Known limits: v1 saves still in inspection need the new battery-permission clue before diagnosing. A save written by this version cannot be read by the old build. Verified on the JVM (unit tests) and by build; on-device behavior is for the emulator review.

This app presents a fictional, educational simulation. All measurements and repairs are virtual.
