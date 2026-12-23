#!/usr/bin/env bash
# Tests scripts/lib-d23.sh: the two D23 report lines (the view's name, the connection kept up while the chat view is closed).
# Builds fixture reports under a folder in /tmp, sources the lib with stand-in ok/fail that record what was called,
# and exits non-zero when a verdict is wrong.
set -uo pipefail

here="$(cd "$(dirname "$0")/.." && pwd)"
lib="$here/scripts/lib-d23.sh"
work="$(mktemp -d /tmp/d23-test.XXXXXX)"
failures=0

if [ ! -f "$lib" ]; then
    echo "FAIL  $lib is missing"
    exit 1
fi

pmv="org.jawata.eclipse.tests.ProjectManagerViewTest"
ccl="org.jawata.eclipse.tests.ChatCoreLifetimeTest"

oks=()
fails=()
ok()   { oks+=("$*"); }
fail() { fails+=("$*"); }

# $1 folder, $2 the tests report text, $3 "child" (a child element in closingTheChatViewDoesNotEndTheHost), $4 "no-pmv-xml" (the ProjectManagerViewTest xml is not written)
make_case() {
    local dir="$1" report="$2" child="$3" nopmv="$4"
    mkdir -p "$dir/surefire"
    printf '%s\n' "$report" > "$dir/tests.out"
    if [ -z "$nopmv" ]; then
        cat > "$dir/surefire/TEST-$pmv.xml" <<'XML'
<testsuite name="org.jawata.eclipse.tests.ProjectManagerViewTest" tests="4" failures="0" errors="0">
  <testcase name="theRegistryHoldsOneProjectManagerViewInTheJawataGroupWithItsRole" classname="org.jawata.eclipse.tests.ProjectManagerViewTest" time="0.1"/>
</testsuite>
XML
    fi
    local closing='<testcase name="closingTheChatViewDoesNotEndTheHost" classname="org.jawata.eclipse.tests.ChatCoreLifetimeTest" time="0.1"/>'
    if [ -n "$child" ]; then
        closing='<testcase name="closingTheChatViewDoesNotEndTheHost" classname="org.jawata.eclipse.tests.ChatCoreLifetimeTest" time="0.1"><skipped/></testcase>'
    fi
    cat > "$dir/surefire/TEST-$ccl.xml" <<XML
<testsuite name="org.jawata.eclipse.tests.ChatCoreLifetimeTest" tests="6" failures="0" errors="0">
  <testcase name="theAgentsProcessKeepsRunningAfterTheChatViewCloses" classname="org.jawata.eclipse.tests.ChatCoreLifetimeTest" time="0.1"/>
  <testcase name="agentControlStillHearsTheCoreAfterTheChatViewCloses" classname="org.jawata.eclipse.tests.ChatCoreLifetimeTest" time="0.1"/>
  $closing
</testsuite>
XML
}

good_pmv='Tests run: 4, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 1.0 s - in org.jawata.eclipse.tests.ProjectManagerViewTest'
good_ccl='Tests run: 6, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 2.0 s - in org.jawata.eclipse.tests.ChatCoreLifetimeTest'

# the verdict of one line: ok when its ok text was recorded, fail when a fail text names its class, none otherwise
verdict() {  # $1 the ok prefix, $2 the class
    local o f
    for o in "${oks[@]+"${oks[@]}"}"; do case "$o" in "$1"*) echo ok; return;; esac; done
    for f in "${fails[@]+"${fails[@]}"}"; do case "$f" in *"$2"*) echo fail; return;; esac; done
    echo none
}

expect() {  # $1 label, $2 expected line one, $3 expected line two
    local v1 v2
    v1="$(verdict 'D23 java: the view is named' "$pmv")"
    v2="$(verdict 'D23 java: the connection stays up' "$ccl")"
    if [ "$v1" = "$2" ] && [ "$v2" = "$3" ]; then
        echo "  ok    $1: line one $v1, line two $v2"
    else
        echo "  FAIL  $1: line one $v1 (want $2), line two $v2 (want $3)"
        failures=$((failures + 1))
    fi
}

run_case() {  # $1 folder
    oks=(); fails=()
    # shellcheck source=/dev/null
    source "$lib"
    d23_report_lines java "$1/tests.out" "$1/surefire"
}

# 1. a good report: two ok, no fail
make_case "$work/good" "$good_pmv"$'\n'"$good_ccl" "" ""
run_case "$work/good"
expect "good report" ok ok
[ "${#fails[@]}" = 0 ] || { echo "  FAIL  good report gave ${#fails[@]} fail(s)"; failures=$((failures + 1)); }

# 2. no ProjectManagerViewTest line: a fail for line one, an ok for line two
make_case "$work/nopmvline" "$good_ccl" "" ""
run_case "$work/nopmvline"
expect "report without the ProjectManagerViewTest line" fail ok

# 3. ProjectManagerViewTest says Failures: 1: a fail for line one
make_case "$work/failures1" "Tests run: 4, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 1.0 s - in org.jawata.eclipse.tests.ProjectManagerViewTest"$'\n'"$good_ccl" "" ""
run_case "$work/failures1"
expect "ProjectManagerViewTest with Failures: 1" fail ok

# 4. closingTheChatViewDoesNotEndTheHost has a child element: a fail for line two, an ok for line one
make_case "$work/child" "$good_pmv"$'\n'"$good_ccl" "child" ""
run_case "$work/child"
expect "closing testcase with a child element" ok fail

# 5. the ProjectManagerViewTest xml is missing: a fail for line one
make_case "$work/noxml" "$good_pmv"$'\n'"$good_ccl" "" "no-pmv-xml"
run_case "$work/noxml"
expect "missing ProjectManagerViewTest xml" fail ok

if [ "$failures" -gt 0 ]; then
    echo "test-lib-d23: $failures case(s) wrong"
    exit 1
fi
echo "test-lib-d23: all cases as expected"
