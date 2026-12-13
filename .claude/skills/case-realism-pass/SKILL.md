---
name: case-realism-pass
description: Audit or change a mission case (C01–C18, C03B) so it matches a real residential solar/battery fault pattern and stays consistent across sim, bench, text, tests and saves. Use when adding a case, changing case numbers or text, or adding a field-bench feature.
---

# Case realism pass

1. **Research the pattern.** Web-search the real fault (manufacturer docs, NREL, Victron, Fronius, Enphase, SolarEdge). Note the signature an instrument would really show, and its typical numbers.
2. **Model it, not just describe it.** Behaviour lives in `core/engine/Sim.kt` (SimParams/SimView, tokens in `fill`) and `core/engine/Field.kt` (bench samples, verdicts). Add optional fields with defaults (`@Serializable`) so other cases are unchanged. Text alone must never carry a fact the model contradicts.
3. **Make one case agree with itself.** In `app/src/main/assets/content/<case>.json` check the same numbers in `sim`, `field`, observations, guide meanings, hypotheses feedback, repairs, checks, debrief and `realWorld`. Prefer `{tokens}` to hard-coded values; hard-coded ones need a test.
4. **Instrument honesty.** Benches show only what a tool could show: a thermal camera sees the casing, not cells; power comes from named inverter inputs; stored history shows only what was logged. HUD rows must not reveal the answer before the proof clue (`Engine.bmsRevealed`, `Engine.holdRevealed`).
5. **realWorld block.** headline, text (>120 chars), ≥3 signs, handledBy, `art: field_*`. No tokens, no "virtual", never a procedure (`RealWorldNotesTest`).
6. **Safety copy.** Virtual and symbolic actions only; no real electrical steps anywhere.
7. **Saves.** If stored readings or the model change, bump `SnapshotCodec.VERSION` in `core/data/Data.kt`, add the old version to `SAME_SHAPE`, and extend `SnapshotCodecTest`.
8. **Tests.** Add engine tests for the new numbers and verdicts; update tests that pinned old values only when the change is intended.
9. **UI.** Charts/overlays/animations are native Compose (`FieldBench*.kt`), with contentDescription summaries, scalable text, no fixed-width single-line labels, and `LocalReduceMotion` respected.
10. Build and check: see the `device-check` skill; then run the `dual-review` skill.
