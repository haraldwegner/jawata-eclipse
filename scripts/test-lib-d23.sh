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

# 6-11. d23_plans_check: the status answer's fileState and the record file that names the sprint
good_status='{"result":{"data":{"fileState":"plans folder"}}}'
no_folder_status='{"result":{"data":{"fileState":"engine folder: no plans folder handed over"}}}'
escaped_status='{\"result\":{\"data\":{\"fileState\":\"plans folder\"}}}'
mkdir -p "$work/plans"
printf '%s' '{"format":2,"sprints":[{"name":"alpha"}]}' > "$work/plans/project-control.json"
printf '%s' '{"format":2,"sprints":[]}' > "$work/plans/empty.json"

# $1 label, $2 the status answer text, $3 the record file, $4 the return code wanted (0 passes, 1 fails)
plans_case() {
    local label="$1" status="$2" record="$3" want="$4" why rc
    why="$(source "$lib"; d23_plans_check "$status" "$record" alpha)"; rc=$?
    if [ "$rc" = "$want" ]; then
        echo "  ok    $label: rc $rc"
    else
        echo "  FAIL  $label: rc $rc (want $want) $why"
        failures=$((failures + 1))
    fi
}

plans_case "fileState plans folder and a record naming alpha" "$good_status" "$work/plans/project-control.json" 0
plans_case "fileState is the no-folder state" "$no_folder_status" "$work/plans/project-control.json" 1
plans_case "empty status answer" "" "$work/plans/project-control.json" 1
plans_case "good status, missing record file" "$good_status" "$work/plans/missing.json" 1
plans_case "good status, record does not name alpha" "$good_status" "$work/plans/empty.json" 1
plans_case "escaped good status, record naming alpha" "$escaped_status" "$work/plans/project-control.json" 0

# 12-16. d23_page_lines: the five item classes, one test each; d23_not_run lines never count as ok or fail
page_classes=(ProjectPageImportTest ProjectPageListTest ProjectPageHeaderTest ProjectPageAuditTest ProjectPageMarkTest ProjectPageOverrideTest AgentControlHireTest)
page_methods=(theImportWizardListsTheSprintsOfTheFixturePlansFolderAndImportsOne aListLongerThanTheViewScrollsToItsLastRow theEmptyPageShowsItsTextAndButtons theAuditRowOfAPhaseSaysNotAudited aClickOnTheStageMarkBoxMarksTheStageInThePageAndTheRecordAndASecondClickTakesItOff theOverrideOfAShowstopperIsOfferedAsItsChoiceAndStandsInTheRecord aLeadAndItsRunningHireShowOnAgentControl)

# $1 folder, $2 the class to leave out (or empty), $3 "headerfail" (the header class reports Failures: 1), $4 "listchild" (the list testcase has a child)
page_fixture() {
    local dir="$1" omit="$2" hf="$3" lc="$4" fc="${5:-}" nosecond="${6:-}" i c m fl child tc n second tc2
    mkdir -p "$dir/surefire"
    : > "$dir/tests.out"
    for i in 0 1 2 3 4 5 6; do
        c="${page_classes[$i]}"; m="${page_methods[$i]}"
        [ "$c" = "$omit" ] && continue
        fl=0; [ "$c" = ProjectPageHeaderTest ] && [ -n "$hf" ] && fl=1
        child=""; [ "$c" = ProjectPageListTest ] && [ -n "$lc" ] && child=1
        # ProjectPageOverrideTest holds two tests since 64aaad5: the second is the no-phase spec step showstopper
        n=1; second=""; tc2=""
        if [ "$c" = ProjectPageOverrideTest ]; then
            n=2; second=theOverrideOfASpecStepShowstopperWithNoPhaseIsOfferedAndStandsInTheRecord
        fi
        printf 'Tests run: %s, Failures: %s, Errors: 0, Skipped: 0, Time elapsed: 1.0 s - in org.jawata.eclipse.tests.%s\n' "$n" "$fl" "$c" >> "$dir/tests.out"
        if [ -n "$fc" ] && [ "$c" = "$fc" ]; then
            tc="<testcase name=\"$m\" classname=\"org.jawata.eclipse.tests.$c\" time=\"0.1\"><failure message=\"x\">y</failure></testcase>"
        elif [ -n "$child" ]; then
            tc="<testcase name=\"$m\" classname=\"org.jawata.eclipse.tests.$c\" time=\"0.1\"><skipped/></testcase>"
        else
            tc="<testcase name=\"$m\" classname=\"org.jawata.eclipse.tests.$c\" time=\"0.1\"/>"
        fi
        if [ -n "$second" ] && [ -z "$nosecond" ]; then
            tc2="
  <testcase name=\"$second\" classname=\"org.jawata.eclipse.tests.$c\" time=\"0.1\"/>"
        fi
        printf '<testsuite name="org.jawata.eclipse.tests.%s" tests="%s" failures="%s" errors="0">\n  %s%s\n</testsuite>\n' "$c" "$n" "$fl" "$tc" "$tc2" > "$dir/surefire/TEST-org.jawata.eclipse.tests.$c.xml"
    done
}

# $1 label, $2 ok calls wanted, $3 fail calls wanted, $4 a class the one fail must name (or empty)
page_expect() {
    local label="$1" wok="$2" wfail="$3" named="$4" nok nf notrun bad
    nok=${#oks[@]}; nf=${#fails[@]}
    notrun="$(grep -c '^NOT RUN D23 java' "$work/page.out" || true)"
    bad="$(printf '%s\n' "${oks[@]+"${oks[@]}"}" "${fails[@]+"${fails[@]}"}" | grep -c 'NOT RUN' || true)"
    local named_ok=yes
    if [ -n "$named" ]; then
        printf '%s\n' "${fails[@]+"${fails[@]}"}" | grep -q "$named" || named_ok=no
    fi
    if [ "$nok" = "$wok" ] && [ "$nf" = "$wfail" ] && [ "$notrun" = 3 ] && [ "$bad" = 0 ] && [ "$named_ok" = yes ]; then
        echo "  ok    $label: ok $nok, fail $nf, NOT RUN $notrun"
    else
        echo "  FAIL  $label: ok $nok (want $wok), fail $nf (want $wfail), NOT RUN $notrun (want 3), NOT RUN in ok or fail $bad, names $named_ok"
        failures=$((failures + 1))
    fi
}

# runs d23_page_lines over the fixture folder $1 with a fresh ok and fail record
page_run() {
    oks=(); fails=()
    # shellcheck source=/dev/null
    source "$lib"
    d23_page_lines java "$1/tests.out" "$1/surefire" > "$work/page.out"
}

page_fixture "$work/pgood" "" "" ""
page_run "$work/pgood"
page_expect "good page report: eight items, no fail, three NOT RUN lines" 8 0 ""

page_fixture "$work/pnosecond" "" "" "" "" nosecond
page_run "$work/pnosecond"
page_expect "ProjectPageOverrideTest with the second testcase missing (tests.out still says 2)" 7 1 ProjectPageOverrideTest

page_fixture "$work/pnomark" ProjectPageMarkTest "" ""
page_run "$work/pnomark"
page_expect "page report without the ProjectPageMarkTest line" 7 1 ProjectPageMarkTest

page_fixture "$work/pheaderfail" "" headerfail ""
page_run "$work/pheaderfail"
page_expect "ProjectPageHeaderTest with Failures: 1" 7 1 ProjectPageHeaderTest

page_fixture "$work/plistchild" "" "" listchild
page_run "$work/plistchild"
page_expect "ProjectPageListTest testcase with a child element" 7 1 ProjectPageListTest

page_fixture "$work/pnooverride" ProjectPageOverrideTest "" "" ""
page_run "$work/pnooverride"
page_expect "page report without the ProjectPageOverrideTest line" 6 2 ProjectPageOverrideTest

page_fixture "$work/pagentfail" "" "" "" AgentControlHireTest
page_run "$work/pagentfail"
page_expect "AgentControlHireTest testcase with a failure child" 7 1 AgentControlHireTest

# 17-24. d23_check on a named testcase (S8r5-A): a passing testcase with captured output passes; a failure, error or skipped child does not
dcn=0
dcheck_case() {  # $1 label, $2 the xml text, $3 the rc wanted, $4 a word the reason must name (or empty), then the testcase names
    local label="$1" xmltext="$2" want="$3" named="$4" dir rc why
    shift 4
    dcn=$((dcn + 1)); dir="$work/dc$dcn"
    mkdir -p "$dir/surefire"
    printf '%s\n' 'Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 5.5 s -- in org.jawata.eclipse.tests.ProjectPageImportTest' > "$dir/tests.out"
    printf '%s\n' "$xmltext" > "$dir/surefire/TEST-org.jawata.eclipse.tests.ProjectPageImportTest.xml"
    why="$(source "$lib"; d23_check "$dir/tests.out" "$dir/surefire" org.jawata.eclipse.tests.ProjectPageImportTest 1 "$@")"; rc=$?
    if [ "$rc" = "$want" ] && { [ -z "$named" ] || printf '%s' "$why" | grep -q "$named"; }; then
        echo "  ok    $label: rc $rc"
    else
        echo "  FAIL  $label: rc $rc (want $want) $why"
        failures=$((failures + 1))
    fi
}

real_name=theImportWizardListsTheSprintsOfTheFixturePlansFolderAndImportsOne
real_head='<testsuite name="org.jawata.eclipse.tests.ProjectPageImportTest" tests="1" failures="0" errors="0">'
real_case="  <testcase name=\"$real_name\" classname=\"org.jawata.eclipse.tests.ProjectPageImportTest\" time=\"5.531\">
    <system-err><![CDATA[Exception in thread \"jawata chat agent agent_1 end\" org.eclipse.swt.SWTException: Widget is disposed
    at org.eclipse.swt.SWT.error(SWT.java:4934)
    at org.jawata.eclipse.chat.ChatHost.onClosed(ChatHost.java:338)
]]></system-err>
  </testcase>"
other_case='  <testcase name="aFailingNeighbourTest" classname="org.jawata.eclipse.tests.ProjectPageImportTest" time="0.1"><failure message="x">y</failure></testcase>'

# (a) a passing testcase with a multi-line system-err CDATA child, in the real shape
dcheck_case "(a) passing testcase with a multi-line system-err child" "$real_head
$real_case
</testsuite>" 0 "" "$real_name"
# (b) a self-closed passing testcase
dcheck_case "(b) self-closed passing testcase" "$real_head
  <testcase name=\"$real_name\" classname=\"org.jawata.eclipse.tests.ProjectPageImportTest\" time=\"0.1\"/>
</testsuite>" 0 "" "$real_name"
# (c) a failure child
dcheck_case "(c) testcase with a failure child" "$real_head
  <testcase name=\"$real_name\" classname=\"org.jawata.eclipse.tests.ProjectPageImportTest\" time=\"0.1\"><failure message=\"boom\">expected true</failure></testcase>
</testsuite>" 1 "$real_name" "$real_name"
# (d) an error child
dcheck_case "(d) testcase with an error child" "$real_head
  <testcase name=\"$real_name\" classname=\"org.jawata.eclipse.tests.ProjectPageImportTest\" time=\"0.1\"><error message=\"boom\">npe</error></testcase>
</testsuite>" 1 "$real_name" "$real_name"
# (e) a skipped child
dcheck_case "(e) testcase with a skipped child" "$real_head
  <testcase name=\"$real_name\" classname=\"org.jawata.eclipse.tests.ProjectPageImportTest\" time=\"0.1\"><skipped/></testcase>
</testsuite>" 1 "$real_name" "$real_name"
# (f) the named testcase is absent from the file
dcheck_case "(f) named testcase absent from the file" "$real_head
  <testcase name=\"someOtherTest\" classname=\"org.jawata.eclipse.tests.ProjectPageImportTest\" time=\"0.1\"/>
</testsuite>" 1 "$real_name" "$real_name"
# (g) the named testcase passes with captured output; a neighbour testcase has a failure child
dcheck_case "(g) named passes, a neighbour has a failure child" "$real_head
$real_case
$other_case
</testsuite>" 0 "" "$real_name"
# (h) the real surefire report of ProjectPageImportTest, when a copy exists under /tmp (else skipped, counted ok)
if [ -f /tmp/28k-s8r5-fixtures/real-ProjectPageImportTest.xml ]; then
    dcheck_case "(h) the real surefire report of ProjectPageImportTest" "$(cat /tmp/28k-s8r5-fixtures/real-ProjectPageImportTest.xml)" 0 "" "$real_name"
else
    echo "  ok    (h) skipped: no real copy"
fi

if [ "$failures" -gt 0 ]; then
    echo "test-lib-d23: $failures case(s) wrong"
    exit 1
fi
echo "test-lib-d23: all cases as expected"
