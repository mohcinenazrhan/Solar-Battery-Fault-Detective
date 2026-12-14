"""Copy Claude's instructions to Codex's: CLAUDE.md -> AGENTS.md, .claude/skills -> .agents/skills.

The copies differ only in naming AGENTS.md (ProjectFilesTest checks this). Edit the Claude side, then run:
    python tools/sync_agents.py
"""
import pathlib
import shutil


def write(path, data):
    with open(path, "w", encoding="utf-8", newline="") as f:
        f.write(data)


root = pathlib.Path(__file__).resolve().parent.parent


def text(p):
    return p.read_text(encoding="utf-8").replace("\r\n", "\n")


write((root / "AGENTS.md"), text(root / "CLAUDE.md"))
src, dst = root / ".claude" / "skills", root / ".agents" / "skills"
names = sorted(d.name for d in src.iterdir() if (d / "SKILL.md").exists())
for d in dst.iterdir() if dst.exists() else []:
    if d.is_dir() and d.name not in names:
        shutil.rmtree(d)
for n in names:
    (dst / n).mkdir(parents=True, exist_ok=True)
    write((dst / n / "SKILL.md"), text(src / n / "SKILL.md").replace("CLAUDE.md", "AGENTS.md"))
print(f"synced AGENTS.md and {len(names)} skills")
