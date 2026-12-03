# Solar & Battery Fault Detective for Android

A native Kotlin and Jetpack Compose offline prototype with twelve cases (C01–C12) that are fully implemented in code, with C03 offered as two independent callouts (C03 and C03B). C10–C12 are new in this batch. No case is a preview in the bundle. It needs no network and no Google Play. The full product specification and controls concept are in the parent folder.

- C04 Sensor Gone Silent (stale gateway feed vs live local meter, virtual telemetry refresh), C05 The Inverter Warning (loaded vs commissioned virtual profile, symbolic profile restoration) and C06 Grid Not Available (utility interruption, observed virtual restoration) use the same case model and `Sim.kt`. All actions are virtual and symbolic.
- C07 Cold Battery Morning (cold protective charge inhibit; the virtual sample warms the battery into the model's range and charge resumes), C08 Battery Nearly Full (normal taper near full, compared with a lower modelled charge level; SOC stays capped at 100%) and C09 Unexpected House Load (a scheduled dryer load drains the battery until the virtual sample ends it) are no-repair observation cases: evidence gate, diagnosis with feedback on wrong guesses, one confirmation, then player-chosen verification measured from the same simulator. Temperatures, charge limits and loads are fictional model values. A small native readout under the telemetry strip shows the case's modelled inputs (battery temperature, house load, spare solar, battery flow). C07 and C08 reuse the utility-bay art; C09 uses `scene_house_load.webp`. Wide art (2:1 utility bay) is drawn whole with markers on the same transform instead of cropped.

- C10 The Hidden Shade (no repair) opens a compact native generation trace once the production-history clue is found: output dips at the same time on several days while the light stays steady, then a shadow-free virtual window is compared at the same light reference. C11 Conflicting Readings (symbolic repair) has a fresh dashboard feed that disagrees with a corroborated local meter because its source sensor reads high, so it is a different fault from C04's old feed. The calibration token works only after the virtual safe state, and verification needs agreement at two different loads. C12 The Double Clue (symbolic repair) has local shade plus an open virtual battery path. The path fix alone restores only some charge and the shadow-free window alone restores solar but not charge, and verification measures each alone against both together. All numbers are fictional model values from the same `Sim.kt`.
- Field benches (learn by doing) in C09–C11. Each case has an authored `field` block in its JSON and a pure rule set in `core/engine/Field.kt`. The player adjusts a virtual model, logs readings and records a comparison, and the engine accepts the clue only when the comparison is meaningful. **C09 Load bench**: pause one modelled appliance at a time and compare house load and battery flow. Only a one-change comparison that flips the battery from supplying to charging records `BRANCH_HIGH`. **C10 Day timeline**: scrub with a slider or tap time and day chips. The shadow band on the scene's own array art follows the output lost at that time. Recording `DIP_RECURS` needs the same dip on two days plus a normal time at matching light (within 10%). **C11 Meter compare**: read the dashboard feed beside the local meter at modelled load levels. Recording `SOURCE_SENSOR` needs pairs at least 0.5 kW apart with the same offset. Runs started by this build are marked `fieldGated`, so the old one-tap observations for these clues are still noted but no longer count. Older saves keep the evidence they had, and Replay starts a gated run. Guide steps, hint level 2 and the observation sheet point to the bench. Bench setting, logged readings (deduplicated, capped at 6, no score cost) and the recorded comparison are saved after every step. The verification checks are unchanged. Nothing at a real house is switched or measured.
- The debrief now shows virtual verification and the explanation before the detailed score breakdown. Scoring is unchanged.

Build status: `:app:testDebugUnitTest`, `:app:assembleDebug` and `:app:lintDebug` pass offline on the live repo, with 103 JVM unit tests covering the engine, including `ClosingCasesTest` and `BatteryLoadCasesTest`. Emulator checks run separately and are not recorded here. C10–C12 reuse existing scene art (partial-shade house and utility bay) with the same marker positions as C02 and C04, and have no art of their own. Scenes are shared across cases where the same art fits, so a shared scene is not a sign of a missing case.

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
