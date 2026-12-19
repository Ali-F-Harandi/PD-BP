#!/bin/bash
# Builds the website to deploy (website/dist). While a beta is the newest release on the site, its game tables must still
# be the public release's, with the beta's own games on top, tagged BETA (website/src/lib/betaRelease.js). A beta is
# published from its own checkout, whose compat.json already has those games, so this takes each one's tables from its tag:
#   the newest release's compat.json and ROM_FEATURES.md for the build, put back afterwards
#   the beta's beside its files (website/release-files/<tag>/), where the build reads them
# With no beta out it's a plain build. Run by publish.sh, or by hand before a site-only deploy.
#   scripts/ci/build_site.sh
set -euo pipefail
cd "$(dirname "$0")/../.."
read -r stable beta < <(cd website && node --input-type=module -e '
import { readFileSync } from "node:fs";
import { compareVersions, pickBeta } from "./src/lib/beta.js";
const list = JSON.parse(readFileSync("src/data/releases.json", "utf8")).releases.map((r) => ({ ...r, tag_name: r.tag }));
const stable = list.filter((r) => !r.draft && !r.prerelease).map((r) => r.tag).sort(compareVersions).pop();
console.log(stable, pickBeta(list)?.tag ?? "none");')
if [ "$beta" = none ]; then
    cd website && npm run build
    exit 0
fi

data=website/src/data/compat.json
tmp="$(mktemp -d)"
cp "$data" "$tmp/own.json"
trap 'cp "$tmp/own.json" "$data"; rm -rf "$tmp"' EXIT
for t in "$stable" "$beta"; do # CI's checkout is shallow: a tag it doesn't have is fetched
    git rev-parse -q --verify "refs/tags/$t" >/dev/null || git fetch -q --depth 1 origin "refs/tags/$t:refs/tags/$t"
done
# Read first, so a missing file stops it before anything is replaced.
git show "refs/tags/$stable:$data" > "$tmp/compat.json"
git show "refs/tags/$stable:docs/ROM_FEATURES.md" > "$tmp/ROM_FEATURES.md"
git show "refs/tags/$beta:$data" > "$tmp/beta.json"
git show "refs/tags/$beta:docs/ROM_FEATURES.md" > "$tmp/beta.md"
mkdir -p "website/release-files/$beta"
cp "$tmp/beta.json" "website/release-files/$beta/compat.json"
cp "$tmp/beta.md" "website/release-files/$beta/ROM_FEATURES.md"
cp "$tmp/compat.json" "$data"
echo "The site's games: $stable's, and $beta's new ones tagged BETA"
(cd website && ROM_FEATURES="$tmp/ROM_FEATURES.md" npm run build)
