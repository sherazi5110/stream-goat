#!/usr/bin/env bash
# Fetches the pinned YouTube engine the apps' YouTube and Music sections use: MeeTube's forks of SmartTube's
# MediaServiceCore and SharedModules (MIT). They're compiled from upstream/ (android/ytengine; yt-engine on computers).
set -euo pipefail
cd "$(dirname "$0")/.."
MSC_COMMIT="${MSC_COMMIT:-377ea402423b2e03464fac4e681a77c483bd5fa7}"
SHARED_COMMIT="${SHARED_COMMIT:-4f91002d62a80bc580b094f3e194fb096ef95279}"

fetch() { # url dir ref
  if [ ! -d "upstream/$2/.git" ]; then
    git init -q "upstream/$2"
    git -C "upstream/$2" remote add origin "$1"
  fi
  git -C "upstream/$2" fetch -q --depth 1 origin "$3"
  git -C "upstream/$2" checkout -q FETCH_HEAD
  echo "upstream/$2 @ $(git -C "upstream/$2" rev-parse --short HEAD)"
}
fetch https://github.com/yashoncode/MediaServiceCore.git MediaServiceCore "$MSC_COMMIT"
fetch https://github.com/yashoncode/SharedModules.git SharedModules "$SHARED_COMMIT"
