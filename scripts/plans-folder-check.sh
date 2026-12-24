#!/usr/bin/env bash
# Plan D23 (sprint 28k S8): a plans folder chosen in the workspace reaches the engine's record.
#
# Usage: scripts/plans-folder-check.sh <eclipse dir with the plug-in installed> <empty work dir under /tmp>
#
# The work dir gets a plain folder plans/ (not a git repository) and a fresh workspace ws/ whose org.jawata.eclipse preference
# names that folder (PlansFolderSetting.KEY, bundles/org.jawata.eclipse/src/org/jawata/eclipse/host/PlansFolderSetting.java line 18).
# Eclipse starts on ws/ the way the P16 promise starts it, the engine writes its note, and one MCP client at the note's endpoint
# asks the engine's project tool for action=status (its answer carries data.fileState) and then for action=sprint_add with the
# name alpha, which makes the sprint's folder inside plans/ itself and enters the sprint in the record. The script creates no sprint
# folder and no brainstorm file. Eclipse is then closed through its console by the pid this script recorded. It passes only when
# d23_plans_check (scripts/lib-d23.sh) says so: the status answer's fileState is exactly 'plans folder' and plans/project-control.json
# names the sprint alpha.
#
# Exit 0 when it holds, 1 when it does not, 2 when a needed tool is missing (nothing is claimed in that case).
# It takes no lock itself: the caller runs it under flock /tmp/jawata-eclipse-build.lock when it starts Eclipse on its own.
set -uo pipefail

eclipse="${1:?the Eclipse directory}"
work="${2:?an empty work directory under /tmp}"
here="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=/dev/null
source "$here/lib-d23.sh"

for tool in xvfb-run curl jq; do
    command -v "$tool" >/dev/null || { echo "plans-folder-check: $tool is missing; nothing was checked"; exit 2; }
done

settings="$work/ws/.metadata/.plugins/org.eclipse.core.runtime/.settings"
mkdir -p "$work/plans" "$settings" "$work/notes"
printf 'eclipse.preferences.version=1\njawata.plans.folder=%s\n' "$work/plans" > "$settings/org.jawata.eclipse.prefs"

fifo="$work/console.in"; out="$work/console.out"
rm -f "$fifo"; mkfifo "$fifo"
xvfb-run -a "$eclipse/eclipse" -nosplash -data "$work/ws" -consoleLog -console -vmargs "-Djawata.engine.notes.dir=$work/notes" \
    < "$fifo" > "$out" 2>&1 &
pid=$!                                   # the one process this script started and stops
exec 4>"$fifo"

stop_eclipse() {  # a clean stop through the console, then the recorded pid only
    printf 'close\n' >&4 2>/dev/null; sleep 1; printf 'y\n' >&4 2>/dev/null
    exec 4>&-
    for _ in $(seq 1 30); do kill -0 "$pid" 2>/dev/null || break; sleep 1; done
    kill -0 "$pid" 2>/dev/null && { pkill -P "$pid"; kill "$pid"; } 2>/dev/null
    wait "$pid" 2>/dev/null
}

note=""
for _ in $(seq 1 36); do
    note="$(ls "$work/notes"/eclipse-*.json 2>/dev/null | head -1)"
    [ -n "$note" ] && break
    sleep 5
done
if [ -z "$note" ]; then
    stop_eclipse
    echo "plans-folder-check: FAIL no engine note within 180 s; console log: $out"
    exit 1
fi

url="$(jq -r .endpoint "$note")"
hdr="$work/mcp.hdr"
curl -sS -m 60 -D "$hdr" -o /dev/null -H 'Content-Type: application/json' -H 'Accept: application/json, text/event-stream' \
    -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"plans-folder-check","version":"1"}}}' "$url"
session="$(grep -i '^mcp-session-id:' "$hdr" | tr -d '\r' | cut -d' ' -f2)"

# one tools/call of the project tool with the given arguments object; prints the answer line
call_project() {
    local body
    body="$(jq -cn --argjson a "$1" '{jsonrpc:"2.0", id:2, method:"tools/call", params:{name:"project", arguments:$a}}')"
    curl -sS -m 120 -H 'Content-Type: application/json' -H 'Accept: application/json, text/event-stream' \
        ${session:+-H "Mcp-Session-Id: $session"} -d "$body" "$url" | sed -E 's/^data: ?//' | grep -v '^event:' | head -1
}

status_answer="$(call_project '{"action":"status"}')"
add_answer="$(call_project '{"action":"sprint_add","name":"alpha"}')"

stop_eclipse

file="$work/plans/project-control.json"
if why="$(d23_plans_check "$status_answer" "$file" alpha)"; then
    echo "plans-folder-check: ok the status answer says fileState is plans folder and $file names sprint alpha"
    exit 0
fi
echo "plans-folder-check: FAIL $why; status: ${status_answer:-nothing}; sprint_add: ${add_answer:-nothing}; console log: $out"
exit 1
