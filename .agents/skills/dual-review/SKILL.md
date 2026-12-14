---
name: dual-review
description: Review a finished batch of changes with Codex and a separate Claude reviewer in parallel, then fix and test the findings. Use after a feature or content pass, before committing.
---

# Dual review

1. Make sure tests, build and lint pass first.
2. Start both reviews at once, read-only:
   - Codex: write the brief with `python tools/review_brief.py <sha> "<what changed>"` (it writes `.scratch/review_<sha>.txt` with the checklist in step 3), then run `CODEX_TIMEOUT=2400 bash tools/codex.sh review .scratch/review_<sha>.txt codex_review_<sha>` with the Bash tool's `run_in_background` (you are notified when it exits; don't use `&` plus a polling loop). It writes `.scratch/codex_review_<sha>.md`; read the findings with `sed -n '/^1\./,$p'`.
   - Claude: a general-purpose subagent (the user has asked for the Fable model) pointed at the same brief file; say "code reading only" unless it needs the emulator.
3. Brief for both: `tools/review_brief.py` holds the checklist (edit it there, not here): what changed (files, new fields, cases), read AGENTS.md first, report only real defects most severe first with file:line, defect, failure scenario and fix, covering (1) Kotlin/Compose correctness, empty lists, accessibility (no old-save compatibility needed while in local dev); (2) case text contradicting the simulator, text that states the answer before the proof clue, and bench reading answers that are partly true or cite what the bench does not show; (3) electrical realism; (4) anything reading as a real procedure; (5) test gaps. No file changes; under ~900 words.
4. Triage each finding against the code: apply, adapt or leave out. Prefer the simpler fix when the reviewers disagree, and say which findings were wrong. A finding that only asks for old-save compatibility is out of scope (AGENTS.md).
4b. For a device check by a reviewer, start the project emulator first (`bash tools/emu.sh start`) and name `emulator-5590` in the brief; reviewers must not touch other emulators.
5. Fix (findings both reviewers raise first; when a finding is a rule the authored data could break, enforce it in `Field.validate` and test it with a `rejects(...)` case), add a test per fixed behaviour; for layout, extract the decision into a pure function (as `heroCopyGap`, `ChipsArrangement`) so it can be unit tested, rerun the build, recheck affected screens on the emulator.
6. Report what was fixed, what was rejected and why, and what remains.
