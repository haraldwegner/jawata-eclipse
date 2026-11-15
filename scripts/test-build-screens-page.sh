#!/usr/bin/env bash
# Tests of the screens page (Sprint 28k, Amendment 3, Stage 25g), run after scripts/build-screens-page.sh:
#   the Eclipse adapter answers every call of the port or says it does not yet, classified as the port classifies it (node, a fake bridge);
#   the page shipped in the bundle holds nothing of the studio and no Tauri reference.
set -euo pipefail

here="$(cd "$(dirname "$0")/.." && pwd)"
chat="${JAWATA_CHAT_SCREENS:-${JAWATA_CHAT:-$here/../jawata-chat}}"
page="$here/bundles/org.jawata.eclipse.screens/page"
fail() { echo "test-build-screens-page: FAILED: $*" >&2; exit 1; }

[ -f "$page/screens.js" ] || fail "no built page at $page; run scripts/build-screens-page.sh first"
if grep -q '@tauri-apps' "$page/screens.js" "$page/index.html"; then fail "the shipped page has a Tauri reference"; fi
if grep -qi 'jawata-studio' "$page/screens.js" "$page/index.html"; then fail "the shipped page names jawata-studio"; fi
if grep -q 'acquireVsCodeApi' "$page/screens.js"; then fail "the shipped page has a VS Code reference"; fi
[ -f "$page/THIRD-PARTY-LICENSES.txt" ] || fail "the shipped page has no licence list"
if grep -qi 'jawata-studio\|@tauri-apps' "$page"/*.txt; then fail "a licence text of the shipped page names the studio or Tauri"; fi
echo "shipped page: no studio, no Tauri, no VS Code; licences present"

JAWATA_SCREENS_DIST="$chat/packages/screens/dist/index.js" node --test --test-timeout=30000 "$here/scripts/screens-page/host-adapter.test.mjs"
