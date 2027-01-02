# D23 report lines, sourced by scripts/28k-e2e.sh (the way lib-bundles.sh is). Reads files only.
# The caller's ok and fail functions print the verdicts (28k-e2e.sh lines 31-32).

# d23_check <tests_out> <surefire_dir> <class> <tests run> [testcase name...]
# Prints the reason and returns 1 when the report does not show the class with the given count and no failure or error,
# or when a named testcase is absent or not passing: a self-closed element passes, and so does one that holds only captured output
# (system-out, system-err, properties); a failure, error, skipped, flaky or rerun child makes it not pass.
d23_check() {
    local tests_out="$1" sd="$2" cls="$3" n="$4"
    shift 4
    if [ ! -f "$tests_out" ]; then
        echo "no test report at $tests_out"
        return 1
    fi
    local esc
    esc="$(printf '%s' "$cls" | sed 's/\./\\./g')"
    if ! grep -Eq "Tests run: $n, Failures: 0, Errors: 0,.* in $esc\$" "$tests_out"; then
        echo "$cls is not in $tests_out with Tests run: $n, Failures: 0, Errors: 0"
        return 1
    fi
    local xml="$sd/TEST-$cls.xml" name
    if [ ! -f "$xml" ]; then
        echo "no surefire xml $xml for $cls"
        return 1
    fi
    local block
    for name in "$@"; do
        # the testcase's own block: from its opening line to its closing tag, or only its opening line when self-closed
        block="$(awk -v n="$name" '
          !on && index($0, "<testcase name=\"" n "\"") { on = 1; first = 1 }
          on {
            print
            if ($0 ~ /<\/testcase>/ || (first && $0 ~ /\/>[ \t]*$/)) exit
            first = 0
          }
        ' "$xml")"
        if [ -z "$block" ]; then
            echo "$name is not a testcase in $xml"
            return 1
        fi
        if printf '%s\n' "$block" | grep -Eq '<(failure|error|skipped|flakyFailure|rerunFailure|flakyError|rerunError)[ />]'; then
            echo "$name is not a passing testcase in $xml"
            return 1
        fi
    done
    return 0
}

# d23_report_lines <pkg> <tests_out> <surefire_dir>
# Line one: the view is named Jawata Project Manager. Line two: the connection stays up while the chat view is closed.
d23_report_lines() {
    local pkg="$1" tests_out="$2" sd="$3" why
    if why="$(d23_check "$tests_out" "$sd" org.jawata.eclipse.tests.ProjectManagerViewTest 4 \
        theRegistryHoldsOneProjectManagerViewInTheJawataGroupWithItsRole)"; then
        ok "D23 $pkg: the view is named Jawata Project Manager (ProjectManagerViewTest)"
    else
        fail "D23 $pkg: the view is named Jawata Project Manager is not shown: $why (ProjectManagerViewTest)"
    fi
    if why="$(d23_check "$tests_out" "$sd" org.jawata.eclipse.tests.ChatCoreLifetimeTest 6 \
        theAgentsProcessKeepsRunningAfterTheChatViewCloses \
        agentControlStillHearsTheCoreAfterTheChatViewCloses \
        closingTheChatViewDoesNotEndTheHost)"; then
        ok "D23 $pkg: the connection stays up while the chat view is closed (ChatCoreLifetimeTest)"
    else
        fail "D23 $pkg: the connection does not stay up while the chat view is closed: $why (ChatCoreLifetimeTest)"
    fi
}

# d23_plans_check <status answer text> <record file> <sprint name>
# Prints the reason and returns 1 unless the status answer carries fileState with exactly the value 'plans folder' (plain, or escaped
# with a backslash before each quote as in a JSON text field) and the record file exists and names the sprint.
d23_plans_check() {
    local st="$1" record="$2" sprint="$3"
    if ! printf '%s' "$st" | grep -Eq '\\?"fileState\\?":\\?"plans folder\\?"'; then
        echo "the status answer does not say fileState is exactly plans folder"
        return 1
    fi
    if [ ! -f "$record" ]; then
        echo "no record file $record"
        return 1
    fi
    if ! grep -Eq "\"$sprint\"" "$record"; then
        echo "$record does not name the sprint $sprint"
        return 1
    fi
    return 0
}

# d23_page_lines <pkg> <tests_out> <surefire_dir>
# Line per D23 item read from the Maven report: items 2, 3, 4 (the empty page), 5 (the audit row and the override), 6 (the stage mark) and 8 (Agent Control), each
# through d23_check on its one test class. Then the NOT RUN lines of the items with no passing test (never ok, never fail).
d23_page_lines() {
    local pkg="$1" tests_out="$2" sd="$3" why
    if why="$(d23_check "$tests_out" "$sd" org.jawata.eclipse.tests.ProjectPageImportTest 1 theImportWizardListsTheSprintsOfTheFixturePlansFolderAndImportsOne)"; then
        ok "D23 $pkg: the import wizard lists the sprints of a plans folder and imports one (ProjectPageImportTest)"
    else
        fail "D23 $pkg: the import wizard lists the sprints of a plans folder and imports one is not shown: $why (ProjectPageImportTest)"
    fi
    if why="$(d23_check "$tests_out" "$sd" org.jawata.eclipse.tests.ProjectPageListTest 1 aListLongerThanTheViewScrollsToItsLastRow)"; then
        ok "D23 $pkg: a list longer than the view scrolls to its last row (ProjectPageListTest)"
    else
        fail "D23 $pkg: a list longer than the view scrolls to its last row is not shown: $why (ProjectPageListTest)"
    fi
    if why="$(d23_check "$tests_out" "$sd" org.jawata.eclipse.tests.ProjectPageHeaderTest 1 theEmptyPageShowsItsTextAndButtons)"; then
        ok "D23 $pkg: the empty page shows its text and buttons (ProjectPageHeaderTest)"
    else
        fail "D23 $pkg: the empty page shows its text and buttons is not shown: $why (ProjectPageHeaderTest)"
    fi
    if why="$(d23_check "$tests_out" "$sd" org.jawata.eclipse.tests.ProjectPageAuditTest 1 theAuditRowOfAPhaseSaysNotAudited)"; then
        ok "D23 $pkg: the audit row of a phase says not audited (ProjectPageAuditTest)"
    else
        fail "D23 $pkg: the audit row of a phase says not audited is not shown: $why (ProjectPageAuditTest)"
    fi
    if why="$(d23_check "$tests_out" "$sd" org.jawata.eclipse.tests.ProjectPageMarkTest 1 aClickOnTheStageMarkBoxMarksTheStageInThePageAndTheRecordAndASecondClickTakesItOff)"; then
        ok "D23 $pkg: a mark set in Eclipse reaches the engine as its channel (ProjectPageMarkTest)"
    else
        fail "D23 $pkg: a mark set in Eclipse reaches the engine as its channel is not shown: $why (ProjectPageMarkTest)"
    fi
    if why="$(d23_check "$tests_out" "$sd" org.jawata.eclipse.tests.ProjectPageOverrideTest 2 theOverrideOfAShowstopperIsOfferedAsItsChoiceAndStandsInTheRecord)"; then
        ok "D23 $pkg: the override of a showstopper is offered as his choice and stands in the record (ProjectPageOverrideTest)"
    else
        fail "D23 $pkg: the override of a showstopper offered as his choice and standing in the record is not shown: $why (ProjectPageOverrideTest)"
    fi
    if why="$(d23_check "$tests_out" "$sd" org.jawata.eclipse.tests.ProjectPageOverrideTest 2 theOverrideOfASpecStepShowstopperWithNoPhaseIsOfferedAndStandsInTheRecord)"; then
        ok "D23 $pkg: the override of a showstopper of a spec step with no phase is offered as his choice and stands in the record (ProjectPageOverrideTest)"
    else
        fail "D23 $pkg: a showstopper of a spec step with no phase offered as his choice and standing in the record is not shown: $why (ProjectPageOverrideTest)"
    fi
    d23_not_run "$pkg" "item 4, the header states 'no plans folder yet', 'record changed outside' and 'saved, not pushed'" "not reachable in a started engine"
    d23_not_run "$pkg" "item 7" "off by his word: no shared plans folder, per workspace"
    if why="$(d23_check "$tests_out" "$sd" org.jawata.eclipse.tests.AgentControlHireTest 1 aLeadAndItsRunningHireShowOnAgentControl)"; then
        ok "D23 $pkg: a lead and its running hire show on Agent Control, the hire below the lead and both running (AgentControlHireTest)"
    else
        fail "D23 $pkg: a lead and its running hire on Agent Control are not shown: $why (AgentControlHireTest)"
    fi
    d23_not_run "$pkg" "S6.3, the profile page" "deferred, ledger row 28k-D23-2"
}

# d23_not_run <pkg> <item> <reason>: prints the line; it is neither an ok nor a fail
d23_not_run() {
    echo "NOT RUN D23 $1: $2: $3"
}
