---
name: case-realism-pass
description: Audit or change a mission case (C01–C21, C03B) so it matches a real residential solar/battery fault pattern and stays consistent across sim, bench, text, tests and saves. Use when adding a case, changing case numbers or text, or adding a field-bench feature.
---

# Case realism pass

1. **Research the pattern.** Web-search the real fault (manufacturer docs, NREL, Victron, Fronius, Enphase, SolarEdge). Note the signature an instrument would really show, and its typical numbers.
2. **Model it, not just describe it.** Behaviour lives in `core/engine/Sim.kt` (SimParams/SimView, tokens in `fill`) and `core/engine/Field.kt` (bench samples, verdicts). Add optional fields with defaults (`@Serializable`) so other cases are unchanged. Text alone must never carry a fact the model contradicts.
3. **Make one case agree with itself.** In `app/src/main/assets/content/<case>.json` check the same numbers in `sim`, `field`, observations, guide meanings, hypotheses feedback, repairs, checks, debrief and `realWorld`. Prefer `{tokens}` to hard-coded values; hard-coded ones need a test.
4. **Instrument honesty.** Benches show only what a tool could show: a thermal camera sees the casing, not cells; power comes from named inverter inputs; stored history shows only what was logged. HUD rows must not reveal the answer before the proof clue (`Engine.bmsRevealed`, `Engine.holdRevealed`). Before the proof clue, symptom, question, guide meanings and log lines give readings, not the cause. A bench reading question's wrong answers must be false at every point the bench accepts and cite only what the bench shows.
5. **realWorld block.** headline, text (>120 chars), ≥3 signs, handledBy, `art: field_*`. No tokens, no "virtual", never a procedure (`RealWorldNotesTest`).
6. **Safety copy.** Virtual and symbolic actions only; no real electrical steps anywhere.
7. **Saves.** Still in local dev: no old-save compatibility code. Changing saved shapes is fine.
8. **Tests.** Add engine tests for the new numbers and verdicts; update tests that pinned old values only when the change is intended.
9. **Map position.** If the case's difficulty changed, recheck its place in `PREVIEW` (`HomeCatalog.kt`): difficulty rises along the route and prerequisites come first.
10. **UI.** Charts/overlays/animations are native Compose (`FieldBench*.kt`), with contentDescription summaries, scalable text, no fixed-width single-line labels, and `LocalReduceMotion` respected.
11. **Timelines.** Label each value's window: an instant reading and a 10-minute average are not compared as if they were the same thing, and a window must not span a stop and its reconnect. `Field.validate` must reject any authored timeline the bench could not play: every slot readable, at least one pair the verdict accepts, every rule the feedback relies on (for example one dead input, a dropout exactly at the limit). Pin each number that text quotes to its slot in a test.
12. Build and check: see the `device-check` skill; then run the `dual-review` skill.
