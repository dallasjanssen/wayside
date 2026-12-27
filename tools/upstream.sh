#!/usr/bin/env bash
# Brings in a newer release of the original project: takes what changed between two of its releases, gives both sides
# this app's names, and applies the difference as one commit. Conflicts are left for you to resolve.
# Usage: tools/upstream.sh v5.0.0 v5.1.0      (its tags must be fetched; the folder must have no uncommitted changes)
set -euo pipefail
old=$1; new=$2; here=$(cd "$(dirname "$0")" && pwd)
[ -z "$(git status --porcelain)" ] || { echo "Commit or stash your changes first."; exit 1; }
tmp=$(mktemp -d); trap 'git worktree remove --force "$tmp/w" 2>/dev/null || true; rm -rf "$tmp"' EXIT
cp "$here/rename.sh" "$tmp/"
git worktree add -q --detach "$tmp/w" "$old"
renamed() { ( cd "$tmp/w" && git checkout -qf --detach "$1" && git clean -fdq && bash "$tmp/rename.sh" >&2 && git add -A && git write-tree ); }
a=$(renamed "$old"); b=$(renamed "$new")
base=$(git commit-tree "$a" -m "Original $old, renamed")
next=$(git commit-tree "$b" -p "$base" -m "Bring in the original project's $new")
git cherry-pick "$next"
