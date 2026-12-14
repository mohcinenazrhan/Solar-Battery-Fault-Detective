"""Write the dual-review brief for a commit to .scratch/review_<sha>.txt and print its path.

    python tools/review_brief.py <sha> "<what changed: files, fields, cases, tests>"
"""
import pathlib
import sys

if len(sys.argv) != 3:
    sys.exit(__doc__)
sha, changed = sys.argv[1], sys.argv[2]

def write(path, data):
    with open(path, "w", encoding="utf-8", newline="") as f:
        f.write(data)


root = pathlib.Path(__file__).resolve().parent.parent
brief = f"""Review commit {sha} (git show {sha}) in this repo. Read CLAUDE.md first; it states the project rules.

What changed: {changed}

Report only real defects, most severe first, each with file:line, defect, failure scenario and fix, covering:
(1) Kotlin/Compose correctness, empty lists, accessibility (no old-save compatibility: the app is in local development);
(2) case text contradicting the simulator (numbers across sim, field slots, observations, guide, feedback, debrief, realWorld), and readings compared over different time windows (instant vs average);
(3) electrical realism;
(4) anything reading as a real procedure, or text giving the answer before the proof clue; bench reading questions whose wrong answers could be true at some accepted point, or whose feedback cites what the bench does not show; authored timelines that Field.validate accepts but the bench could not play;
(5) test gaps.
No file changes. Under ~900 words. If you find nothing substantive, say so plainly rather than padding.
"""
out = root / ".scratch" / f"review_{sha}.txt"
out.parent.mkdir(exist_ok=True)
write(out, brief)
print(out.relative_to(root).as_posix())
