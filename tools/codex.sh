#!/usr/bin/env bash
# Run Codex non-interactively from the android folder.
# usage: tools/codex.sh review|write <prompt.txt> [name]
#   review  read-only (reviews, research)   write  workspace-write (art, content edits)
# Output goes to .scratch/<name>.md and the log to .scratch/<name>.log. Run it with the Bash tool's
# run_in_background (you are notified when it exits). CODEX_TIMEOUT (seconds, default 1800) stops a stuck run.
set -e
cd "$(dirname "$0")/.."
mode=$1; prompt=$2; name=${3:-codex_$mode}
[ -f "$prompt" ] || { echo "prompt file not found: $prompt"; exit 1; }
case $mode in review) sb=read-only;; write) sb=workspace-write;; *) echo "mode must be review or write"; exit 1;; esac
mkdir -p .scratch; : > ".scratch/$name.md"
rc=0
timeout --kill-after=30 "${CODEX_TIMEOUT:-1800}" codex exec -s "$sb" --skip-git-repo-check -o ".scratch/$name.md" - < "$prompt" > ".scratch/$name.log" 2>&1 || rc=$?
[ $rc -eq 124 ] && echo "codex timed out after ${CODEX_TIMEOUT:-1800}s (see .scratch/$name.log)"
[ $rc -eq 137 ] && echo "codex timed out after ${CODEX_TIMEOUT:-1800}s and was killed (see .scratch/$name.log)"
echo ".scratch/$name.md"
exit $rc
