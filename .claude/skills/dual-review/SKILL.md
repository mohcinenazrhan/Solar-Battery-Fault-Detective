---
name: dual-review
description: Review a finished batch of changes with Codex and a separate Claude reviewer in parallel, then fix and test the findings. Use after a feature or content pass, before committing.
---

# Dual review

1. Make sure tests, build and lint pass first.
2. Start both reviews at once, read-only:
   - Codex: `codex exec -s read-only --skip-git-repo-check -o <scratch>/codex_review.md - < <prompt.txt>` in the background.
   - Claude: a general-purpose subagent (the user has asked for the Fable model) with the same brief.
3. Brief for both: what changed (files, new fields, cases), read CLAUDE.md first, report only real defects most severe first with file:line, defect, failure scenario and fix, covering (1) Kotlin/Compose correctness, empty lists, save compatibility, accessibility; (2) case text contradicting the simulator; (3) electrical realism; (4) anything reading as a real procedure; (5) test gaps. No file changes; under ~900 words.
4. Verify each finding against the code before acting; note any that are wrong.
5. Fix, add a test per fixed behaviour, rerun the build, recheck affected screens on the emulator.
6. Report what was fixed, what was rejected and why, and what remains.
