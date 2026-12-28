#!/usr/bin/env bash
# Puts a folder on its own throwaway branch, replacing what was there.
set -euo pipefail
[ -d "$1" ] || exit 0
cd "$1"
git init -q -b "$2"
git config user.name "github-actions[bot]"
git config user.email "41898282+github-actions[bot]@users.noreply.github.com"
git add -A
git commit -qm "Results of run $GITHUB_RUN_ID"
git push -qf "https://x-access-token:$GH_TOKEN@github.com/$GITHUB_REPOSITORY" "$2"
