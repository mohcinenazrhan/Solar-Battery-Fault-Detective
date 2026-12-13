#!/usr/bin/env bash
# Run Codex non-interactively from the android folder.
# usage: tools/codex.sh review|write <prompt.txt> [name]
#   review  read-only (reviews, research)   write  workspace-write (art, content edits)
# Output goes to .scratch/<name>.md and the log to .scratch/<name>.log. Add & to run in the background
# and wait with: while [ ! -s .scratch/<name>.md ]; do sleep 15; done
set -e
cd "$(dirname "$0")/.."
mode=$1; prompt=$2; name=${3:-codex_$mode}
[ -f "$prompt" ] || { echo "prompt file not found: $prompt"; exit 1; }
case $mode in review) sb=read-only;; write) sb=workspace-write;; *) echo "mode must be review or write"; exit 1;; esac
mkdir -p .scratch; : > ".scratch/$name.md"
codex exec -s "$sb" --skip-git-repo-check -o ".scratch/$name.md" - < "$prompt" > ".scratch/$name.log" 2>&1
echo ".scratch/$name.md"
