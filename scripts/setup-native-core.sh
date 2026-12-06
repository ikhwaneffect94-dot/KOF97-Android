#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ARMSX2="$ROOT/external/armsx2"
PATCH_DIR="$ROOT/vendor/ametrine/patches/armsx2"

if [[ ! -f "$ARMSX2/platforms/android/app/src/main/cpp/CMakeLists.txt" ]]; then
  git -C "$ROOT" submodule update --init --depth 1 external/armsx2
fi

if [[ ! -f "$ARMSX2/platforms/android/app/src/main/cpp/CMakeLists.txt" ]]; then
  echo "ARMSX2 submodule was not checked out." >&2
  exit 1
fi

python3 "$ARMSX2/platforms/android/app/src/main/cpp/3rdparty/shaderc/utils/git-sync-deps"

for patch in "$PATCH_DIR"/*.patch; do
  [[ -f "$patch" ]] || continue
  if git -C "$ARMSX2" apply --reverse --check "$patch" >/dev/null 2>&1; then
    echo "Already applied: $(basename "$patch")"
  else
    git -C "$ARMSX2" apply "$patch"
    echo "Applied: $(basename "$patch")"
  fi
done
