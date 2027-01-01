#!/usr/bin/env bash
# clean-test-build.sh <files> <keep>: takes the files matching <files> but not <keep> (regular expressions) off the
# "test-build" pre-release, so it holds one version only. Never touches a real release.
set -euo pipefail
gh release view test-build -R "$GITHUB_REPOSITORY" --json assets -q '.assets[].name' | tr -d '\r' | { grep -E -- "$1" || true; } | { grep -v -E -- "$2" || true; } |
  while IFS= read -r name; do
    echo "removing $name"
    gh release delete-asset test-build "$name" -R "$GITHUB_REPOSITORY" -y < /dev/null || true
  done
