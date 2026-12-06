#!/usr/bin/env bash
# Copies the Mochi library sources Klaude builds against into ./mochi and records the commit.
# Usage: tools/sync_mochi.sh /path/to/mochi-checkout
set -euo pipefail
src="${1:?path to a Mochi checkout}"
dest="$(cd "$(dirname "$0")/.." && pwd)/mochi"
rm -rf "$dest"
mkdir -p "$dest/core/src/main" "$dest/android/src/main" "$dest/assets/mochi/source"
cp -R "$src/core/src/main/kotlin" "$dest/core/src/main/"
cp -R "$src/android/src/main/kotlin" "$dest/android/src/main/"
cp "$src/assets/mochi/source/mochi-figma-symbols.json" "$dest/assets/mochi/source/"
[ -f "$src/LICENSE" ] && cp "$src/LICENSE" "$dest/LICENSE"
git -C "$src" rev-parse HEAD > "$dest/MOCHI_VERSION"
echo "Synced Mochi $(cat "$dest/MOCHI_VERSION")"
