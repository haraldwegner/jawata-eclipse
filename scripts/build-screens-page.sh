#!/usr/bin/env bash
# Build jawata's web screens into bundles/org.jawata.eclipse.screens/page/ (Sprint 28k, Amendment 3, Stage 25g; gitignored, part of the bundle by
# build.properties' bin.includes).
#
# The screens are never built from source here: the plug-in consumes @jawata/screens of ONE jawata-chat commit, named by the file screens.ref at
# the repository root. This script
#   1. finds the chat checkout (JAWATA_CHAT, default ../jawata-chat) and refuses it when its HEAD is not the commit in screens.ref
#      (JAWATA_CHAT_ALLOW_DRIFT=1 builds anyway and says so);
#   2. builds and packs @jawata/screens there;
#   3. installs that tarball with the chat's own React and pinned webpack into .work/screens-page and bundles scripts/screens-page/entry.js;
#   4. writes index.html, screens.js and the licence texts into the page folder;
#   5. prints one summary line.
# The page is the screens on the Eclipse adapter (scripts/screens-page/host-adapter.js); it needs nothing from jawata-studio.
#
# Run it BEFORE `mvn verify`, like scripts/build-chat-page.sh. Needs: node 20+, npm, git, and the network when webpack is not installed yet.
# Tested by scripts/test-build-screens-page.sh.
set -euo pipefail

here="$(cd "$(dirname "$0")/.." && pwd)"
# JAWATA_CHAT_SCREENS names the checkout at screens.ref when JAWATA_CHAT is a checkout at chat.ref: the two files may name two commits until
# the branch of this work is merged, and one checkout cannot be at both.
chat="${JAWATA_CHAT_SCREENS:-${JAWATA_CHAT:-$here/../jawata-chat}}"
webpack_version="5.112.0"
webpack_cli_version="5.1.4"
page="$here/bundles/org.jawata.eclipse.screens/page"
scratch="$here/.work/screens-page"

die() { echo "build-screens-page: $*" >&2; exit 1; }

command -v node >/dev/null && command -v npm >/dev/null || die "node and npm are needed on PATH"
[ -f "$here/screens.ref" ] || die "screens.ref is missing: it names the jawata-chat commit these screens are built from"
ref="$(tr -d '[:space:]' < "$here/screens.ref")"
[ -d "$chat/packages/screens" ] || die "no @jawata/screens at $chat/packages/screens (set JAWATA_CHAT)"
chat="$(cd "$chat" && pwd)"
head="$(git -C "$chat" rev-parse HEAD)" || die "$chat is not a git checkout"
if [ "$head" != "$ref" ]; then
    if [ "${JAWATA_CHAT_ALLOW_DRIFT:-}" = 1 ]; then
        echo "build-screens-page: WARNING: $chat is at $head, screens.ref names $ref (JAWATA_CHAT_ALLOW_DRIFT=1)" >&2
    else
        die "$chat is at commit $head but screens.ref names $ref. Check out $ref there, or change screens.ref to the commit you mean, or set JAWATA_CHAT_ALLOW_DRIFT=1 to build anyway."
    fi
fi
if [ -n "$(git -C "$chat" status --porcelain --untracked-files=no)" ]; then
    echo "build-screens-page: WARNING: $chat has uncommitted changes; the page is built from them, not from $ref alone" >&2
fi

# 2. the package, built and packed where it lives
if [ ! -x "$chat/node_modules/.bin/tsc" ]; then
    (cd "$chat" && npm ci --no-audit --no-fund --ignore-scripts) || die "npm ci in $chat failed"
fi
react_version="$(node -p "require('$chat/node_modules/react/package.json').version")" || die "no React in $chat/node_modules"
mkdir -p "$scratch/pack"
rm -f "$scratch"/pack/*.tgz
(cd "$chat" && npm run build --workspace @jawata/screens-port > "$scratch/tsc-port.log" 2>&1) || { tail -20 "$scratch/tsc-port.log" >&2; die "building @jawata/screens-port failed"; }
(cd "$chat" && npm run build --workspace @jawata/screens > "$scratch/tsc.log" 2>&1) || { tail -20 "$scratch/tsc.log" >&2; die "building @jawata/screens failed"; }
(cd "$chat" && npm pack --workspace @jawata/screens --pack-destination "$scratch/pack" > "$scratch/pack.log" 2>&1) || { tail -20 "$scratch/pack.log" >&2; die "packing @jawata/screens failed"; }
(cd "$chat" && npm pack --workspace @jawata/screens-port --pack-destination "$scratch/pack" > "$scratch/pack-port.log" 2>&1) || { tail -20 "$scratch/pack-port.log" >&2; die "packing @jawata/screens-port failed"; }
tarballs="$(ls "$scratch"/pack/*.tgz | tr '\n' ' ')"

# 3. the scratch folder: the tarball and the bundler; reinstalled only when either changed
stamp="$(cat $tarballs | sha256sum | cut -d' ' -f1) react@$react_version webpack@$webpack_version webpack-cli@$webpack_cli_version"
if [ ! -d "$scratch/node_modules/webpack" ] || [ "$(cat "$scratch/install.stamp" 2>/dev/null)" != "$stamp" ]; then
    rm -rf "$scratch/node_modules" "$scratch/package-lock.json" "$scratch/install.stamp"
    printf '{ "name": "jawata-screens-page-scratch", "private": true, "version": "0.0.0" }\n' > "$scratch/package.json"
    (cd "$scratch" && npm install --no-audit --no-fund --save-exact $tarballs "react@$react_version" "react-dom@$react_version" "webpack@$webpack_version" "webpack-cli@$webpack_cli_version" > install.log 2>&1) \
        || { tail -20 "$scratch/install.log" >&2; die "npm install in $scratch failed (full log: $scratch/install.log)"; }
    echo "$stamp" > "$scratch/install.stamp"
fi
cp "$here/scripts/screens-page/"*.js "$here/scripts/screens-page/webpack.config.cjs" "$scratch/"
rm -rf "$scratch/out"
(cd "$scratch" && node node_modules/webpack/bin/webpack.js --config webpack.config.cjs --json stats.json > webpack.log 2>&1) \
    || { tail -30 "$scratch/webpack.log" >&2; die "webpack failed (full log: $scratch/webpack.log)"; }
node -e 'const s=JSON.parse(require("fs").readFileSync(process.argv[1],"utf8")); if(s.errors&&s.errors.length){console.error(s.errors.map(e=>e.message).join("\n"));process.exit(1)}' "$scratch/stats.json" \
    || die "webpack reported errors"

# 4. the page folder
rm -rf "$page"
mkdir -p "$page"
cp "$here/scripts/screens-page/index.html" "$page/index.html"
cp "$scratch/out/screens.js" "$page/screens.js"
[ -f "$scratch/out/screens.js.LICENSE.txt" ] && cp "$scratch/out/screens.js.LICENSE.txt" "$page/screens.js.LICENSE.txt"
{
    echo "The jawata screens page: jawata's own code (@jawata/screens) is licensed AGPL-3.0-only."
    echo "Source: the jawata-chat repository, commit $head. The licences of the third-party libraries the page bundles are in THIRD-PARTY-LICENSES.txt."
    echo
    cat "$scratch/node_modules/@jawata/screens/LICENSE"
} > "$page/LICENSE.txt"
node "$here/scripts/chat-page/collect-licences.mjs" "$scratch/stats.json" "$scratch/node_modules" "$page/THIRD-PARTY-LICENSES.txt" > /dev/null

# 5. one line
size() { wc -c < "$1" | tr -d ' '; }
echo "screens page: index.html $(size "$page/index.html") B, screens.js $(size "$page/screens.js") B ($(gzip -c "$page/screens.js" | wc -c | tr -d ' ') B gzipped), jawata-chat ${head:0:10}"
