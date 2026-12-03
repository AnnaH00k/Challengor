#!/bin/sh
# Uses the repository's hooks in .githooks/ (the pre-commit hook regenerates documentation/generated).
# Run once per clone from anywhere in the repository: sh scripts/install-hooks.sh
set -e
root=$(git rev-parse --show-toplevel)
cd "$root"
chmod +x .githooks/* 2>/dev/null || true
git config core.hooksPath .githooks
echo "Git hooks installed: core.hooksPath = .githooks"
