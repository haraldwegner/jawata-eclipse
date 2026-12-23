# D23 report lines, sourced by scripts/28k-e2e.sh (the way lib-bundles.sh is). Reads files only.
# The caller's ok and fail functions print the verdicts (28k-e2e.sh lines 31-32).

# d23_check <tests_out> <surefire_dir> <class> <tests run> [testcase name...]
# Prints the reason and returns 1 when the report does not show the class with the given count and no failure or error,
# or when a named testcase is not a self-closed element (a child such as <skipped/> or <failure> makes it not pass).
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
    for name in "$@"; do
        if ! grep -Eq "<testcase name=\"$name\"[^>]*/>" "$xml"; then
            echo "$name is not a self-closed testcase in $xml"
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
