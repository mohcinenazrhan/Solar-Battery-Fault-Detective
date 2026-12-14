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
extra = sorted(d.name for d in dst.iterdir() if d.is_dir() and d.name not in names) if dst.exists() else []
if extra:
    print(f"left alone (no Claude copy): {extra}")
for n in names:
    for f in (src / n).rglob("*"):
        if f.is_file():
            out = dst / n / f.relative_to(src / n)
            out.parent.mkdir(parents=True, exist_ok=True)
            if f.suffix == ".md":
                write(out, text(f).replace("CLAUDE.md", "AGENTS.md"))
            else:
                shutil.copyfile(f, out)
print(f"synced AGENTS.md and {len(names)} skills")
