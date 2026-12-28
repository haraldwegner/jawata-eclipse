# The commands of jawata-eclipse

One table: the build and test commands of this repository. An instruction that has someone build or run a test here names
a row's command word for word, with the text in `<angle brackets>` filled in, and the folder it runs in. A command that is
not in the table is not this repository's way of doing it.

`where` is the folder the command runs in, from the repository's root. `who` is who runs it: a worker runs the small
ones; a run of more than one class is the tester's.

Node 22 first on the PATH is part of every command that builds the chat page or runs a test: the system's `node` is version
12, which cannot load the chat's replay player (`SyntaxError` at `recording.js:19`, optional chaining), and five test
classes were red for that reason alone (`28k-CR3-evidence/28k-25p-s6r2-evidence.md`, measured 2026-12-23). Every row
below carries `PATH=/home/harald/.nvm/versions/node/v22.22.2/bin:$PATH`, and a row does not run without it. Eclipse's
Maven runs behind `flock /tmp/jawata-eclipse-build.lock`, one run at a time. A clone of jawata-chat for `JAWATA_CHAT` and an
engine dist for `JAWATA_ENGINE_DIST` live under `/tmp`, never in a checked-out project. The `<engine clone folder>` of `JAWATA_MCP` in the rows `e2e-released` and `e2e` is a clone of the released tag of jawata-mcp under `/tmp` (with its dist built), never the sibling checkout, which may be many commits behind the tag.

| name | where | command | who | what it is for |
|---|---|---|---|---|
| engine-fetch | . | `env PATH=/home/harald/.nvm/versions/node/v22.22.2/bin:$PATH JAWATA_ENGINE_DIST=<dist folder> scripts/fetch-engine.sh` | worker | Takes the engine from a local dist folder instead of the released one named in `engine.version`. |
| engine-fetch-released | . | `env PATH=/home/harald/.nvm/versions/node/v22.22.2/bin:$PATH scripts/fetch-engine.sh` | worker | Downloads the released engine named in `engine.version` (needs curl, jq, network); used from the pin to the released 4.6.46 on. |
| page-build | . | `env PATH=/home/harald/.nvm/versions/node/v22.22.2/bin:$PATH JAWATA_CHAT=<chat clone> bash scripts/build-chat-page.sh` | worker | Builds the chat page from a pinned clone of jawata-chat at the commit `chat.ref` names. |
| one-class | . | `env PATH=/home/harald/.nvm/versions/node/v22.22.2/bin:$PATH JAWATA_CHAT=<chat clone> JAWATA_ENGINE_DIST=<dist folder> flock /tmp/jawata-eclipse-build.lock xvfb-run -a mvn -B verify -pl releng/org.jawata.eclipse.target,bundles/org.jawata.eclipse,bundles/org.jawata.eclipse.chat,bundles/org.jawata.eclipse.terminal,bundles/org.jawata.eclipse.screens,features/org.jawata.engine.feature,tests/org.jawata.eclipse.tests -am -Dtest=<test class> -DfailIfNoSpecifiedTests=false -Dsurefire.failIfNoSpecifiedTests=false` | worker | One test class (or one `Class#method`) in the Eclipse test bundle. Run it in the background with a log under /tmp. |
| site-build | . | `env PATH=/home/harald/.nvm/versions/node/v22.22.2/bin:$PATH JAWATA_CHAT=<chat clone> JAWATA_ENGINE_DIST=<dist folder> flock /tmp/jawata-eclipse-build.lock xvfb-run -a mvn -B verify` | tester | The whole update-site build with every Eclipse test; about ten minutes. Run it in the background with a log under /tmp. |
| site-build-released | . | `env PATH=/home/harald/.nvm/versions/node/v22.22.2/bin:$PATH JAWATA_CHAT=<chat clone> flock /tmp/jawata-eclipse-build.lock xvfb-run -a mvn -B verify` | tester | The whole update-site build on the released engine named in `engine.version` (fetched by `engine-fetch-released`, no local dist); about ten minutes. Run it in the background with a log under /tmp. |
| e2e-released | . | `env PATH=/home/harald/.nvm/versions/node/v22.22.2/bin:$PATH JAWATA_MCP=<engine clone folder> JAWATA_CHAT=<chat clone> bash scripts/28k-e2e.sh` | tester | The front-door lines in a clean Eclipse download under /tmp on the released engine; `JAWATA_E2E_D23_ONLY` selects the D23 lines. |
| e2e | . | `env PATH=/home/harald/.nvm/versions/node/v22.22.2/bin:$PATH JAWATA_MCP=<engine clone folder> JAWATA_CHAT=<chat clone> JAWATA_ENGINE_DIST=<dist folder> bash scripts/28k-e2e.sh` | tester | The front-door lines in a clean Eclipse download under /tmp with its own workspace; `JAWATA_E2E_D23_ONLY` selects the D23 lines. |
| shell-test | . | `bash scripts/test-lib-d23.sh` | worker | The fast shell test of the D23 report lines; no Eclipse. |
