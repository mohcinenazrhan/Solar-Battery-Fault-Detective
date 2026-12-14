---
name: add-case
description: Add a new mission case (or callout) end to end, or move a case in the casebook. Use when the user asks for a new case, a new bench kind, or a casebook/difficulty change.
---

# Add a case or move it in the casebook

Read AGENTS.md first. Copy the nearest existing case (same bench kind) rather than inventing a pattern.

## Design first
- One real residential fault pattern, a distinct symptom, and a cause the evidence separates from every existing case. Research it first (see `case-realism-pass`).
- Decide the proof clue and the wrong answers players will pick. Before the proof clue, symptoms, questions, guide meanings and log lines give raw readings, never the cause.
- Write the engine tests' expectations first (what the sim and bench actually show), run them, then write the text from those results, so no sentence claims something the model does not do.

## Touchpoints
- `app/src/main/assets/content/cNN_<slug>.json`: sim, field (bench), observations, clues, hypotheses with feedback, repairs, checks, debrief, `realWorld` (no procedure), `scene` and `afterScene`.
- `ScenarioLoader.FILES` in `core/data`: add the file. A case added for the casebook only also goes in `Drill.NOT_IN_DAILY` (`core/engine/Daily.kt`), so the Daily rotation and decoys stay unchanged; extend the `NOT_IN_DAILY` assertions in `ColdAndRecorderBenchesTest` and `HandsOnMissionsTest`.
- Behaviour the text relies on goes in `Sim.kt` / `Field.kt` (new bench kind: `FieldKind`, verdict, `demo`/`answer`, `logBlocked` if it has a log precondition; a bench with its own Log button goes in `benchHasOwnLog` and calls `LogRefusalNote()` under it).
- Casebook: `PREVIEW` in `feature/home/HomeCatalog.kt`, placed by difficulty after the cases whose ideas it combines; case ids never change. Update `FinalChaptersCasesTest` order and counts and the file count in `RealWorldNotesTest`.
- Art through `codex-art`: scene (and a shadow-free or fixed `afterScene` when the bench draws its own overlay), `home_case_NN` thumbnail, `field_*` debrief photo (1080x720). Record each in ARTWORK.md.
- README: a bullet for the new case.

## Tests and checks
- Engine tests: wrong diagnosis feedback, required clue gate, duplicate clue, the bench verdict for right and wrong comparisons, every bench reading question's wrong answers false at every accepted point, successful verification.
- Order: build and tests (step 1–2 of `check-and-commit`), then `device-check` on `emulator-5590` at 1.0 and 1.3 font (`tools/ui.sh bench "Ch N" "<title>"` opens the bench), then `dual-review`; commit last, and only when the user asked.
