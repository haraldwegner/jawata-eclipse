#!/usr/bin/env bash
# The two pins of the chat and of the screens page: chat.ref and screens.ref name the same commit, and each holds a full hash of
# 40 lowercase hex characters. The folder holding the two files is the first argument; the default is the repository root.
set -euo pipefail

dir="${1:-$(cd "$(dirname "$0")/.." && pwd)}"
fail() { echo "test-pins-equal: FAILED: $*" >&2; exit 1; }
read_pin() {
  local f="$dir/$1"
  [ -f "$f" ] || fail "$1 is missing in $dir"
  tr -d '[:space:]' < "$f"
}

chat="$(read_pin chat.ref)"
screens="$(read_pin screens.ref)"
[[ "$chat" =~ ^[0-9a-f]{40}$ ]] || fail "chat.ref holds '$chat', not 40 lowercase hex characters"
[[ "$screens" =~ ^[0-9a-f]{40}$ ]] || fail "screens.ref holds '$screens', not 40 lowercase hex characters"
[ "$chat" = "$screens" ] || fail "chat.ref holds $chat but screens.ref holds $screens; the two pins must name the same commit"
echo "test-pins-equal: ok, chat.ref and screens.ref both hold $chat"
