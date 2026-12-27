#!/bin/bash
# Puts a release out (docs/RELEASING.md): the files to R2, the website deployed from this checkout, Cloudflare's cache
# cleared, and the GitLab release made, its files linking to dl.pokedaisy.com. Run by the tag pipeline's PUBLISH job, or
# by hand on the Mac from a checkout of the tag:
#   scripts/ci/publish.sh v<x.y.z>
#   scripts/ci/publish.sh v<x.y.z> --release-only   # only the GitLab release (files and site already out)
# The files must be in website/release-files/<tag>/ (stage_files.sh gathers the pipeline's; by hand, copy your builds
# there). Uses the Mac's own logins (wrangler, firebase) and ~/.config/pokedaisy/cloudflare.env. The GitLab release
# goes through the pipeline's job token, else a GITLAB_TOKEN you export first (a personal access token with the api
# scope: `read -rs GITLAB_TOKEN && export GITLAB_TOKEN`); with neither, it prints what to fill in on GitLab's
# Deploy > Releases page instead.
# Afterwards commit website/src/data/release-files.json to main, or the next deploy lists the release without its files.
set -euo pipefail
tag="${1:?usage: scripts/ci/publish.sh v<x.y.z> [--release-only]}"
only="${2:-}"
cd "$(dirname "$0")/../../website"
if [ "$only" != --release-only ]; then
[ -d "release-files/$tag" ] || { echo "no website/release-files/$tag: put the release's files there first"; exit 1; }
npm ci --silent
npm install --prefix functions --no-audit --no-fund --silent # its tests read functions/ (no lockfile there)
grep -q "\"tag\": \"$tag\"" src/data/releases.json || { echo "src/data/releases.json has no notes for $tag: add them before tagging"; exit 1; }
if [[ "$tag" != *-* ]] && ! ls "release-files/$tag"/*.apk >/dev/null 2>&1; then
    # A hotfix for some platforms only: /downloads/latest/ (every platform's files) and /releases/latest (Obtainium reads
    # it for the APK) stay on the last full release. The download cards find the new file by themselves.
    echo "no APK in $tag: a hotfix for $(ls "release-files/$tag" | grep -v source.tar | tr '\n' ' ')"
    if grep -q "\"destination\": \"/dl/$tag/:file\"\|\"destination\": \"/releases/$tag/\"" firebase.json; then
        echo "firebase.json's /downloads/latest/ or /releases/latest points at $tag, which has no APK: put it back"; exit 1
    fi
elif [[ "$tag" != *-* ]]; then
    # A release (not a beta) is the newest: the site's /downloads/latest/ and /releases/latest must point at it.
    grep -q "\"destination\": \"/dl/$tag/:file\"" firebase.json && grep -q "\"destination\": \"/releases/$tag/\"" firebase.json \
        || { echo "firebase.json's /downloads/latest/ and /releases/latest don't point at $tag: move them before tagging"; exit 1; }
fi

# The updater's list of the files, signed on the owner's machine (scripts/sign_update.py): without it a computer or a 3DS only
# points at the release's page. A list that doesn't match the files stops here.
if grep -q '0x' ../3ds/core/pd_update_keys.h; then
    if [ -f "release-files/$tag/pokedaisy-update.sig" ]; then
        python3 ../scripts/sign_update.py --check "$tag"
    elif ls "release-files/$tag" | grep -Eq '(windows-x86_64|macos)\.zip|pokedaisy-linux-|\.3dsx$|\.cia$'; then
        echo "no signed update list in release-files/$tag: run python3 scripts/sign_update.py $tag first"; exit 1
    fi
fi
node scripts/release-files.mjs "$tag" --upload
npm test
../scripts/ci/build_site.sh # a beta: the public release's games, with the beta's tagged BETA
npx --yes firebase-tools@15.31.0 deploy --only hosting,functions:downloads --project pokedaisy --non-interactive

if [ -f "$HOME/.config/pokedaisy/cloudflare.env" ]; then
    # shellcheck disable=SC1091
    . "$HOME/.config/pokedaisy/cloudflare.env"
    CF_TOKEN="${CF_TOKEN:-${CLOUDFLARE_PURGE_TOKEN:-}}"; CF_ZONE="${CF_ZONE:-${CLOUDFLARE_ZONE_ID:-}}" # the file's own names
    if [ -n "${CF_TOKEN:-}" ] && [ -n "${CF_ZONE:-}" ]; then
        curl -fsS -X POST "https://api.cloudflare.com/client/v4/zones/$CF_ZONE/purge_cache" \
            -H "Authorization: Bearer $CF_TOKEN" -H "Content-Type: application/json" --data '{"purge_everything":true}' >/dev/null
        echo "Cloudflare's cache cleared"
    fi
fi

# Last, once the site has the release: the 3DS's copy of the updates list, over plain http (its own HTTPS can't reach the site).
node scripts/updates-list.mjs --upload

fi # --release-only

# The GitLab release: the notes from releases.json, each file a link to the download counter.
node --input-type=module - "$tag" > /tmp/pokedaisy-gitlab-release.json <<'JS'
import { readFileSync } from 'node:fs';
const tag = process.argv[2];
const notes = JSON.parse(readFileSync('src/data/releases.json', 'utf8')).releases.find((r) => r.tag === tag);
const files = JSON.parse(readFileSync('src/data/release-files.json', 'utf8')).releases[tag] ?? [];
const description = `${notes.prerelease ? '**Beta.** ' : ''}${notes.body}\n\nDownloads and the release page: https://pokedaisy.com/releases/${tag}/`;
process.stdout.write(JSON.stringify({
  name: notes.name ?? tag, tag_name: tag, description,
  assets: { links: files.map((f) => ({ name: f.name, url: `https://pokedaisy.com/dl/${tag}/${f.name}`, link_type: f.name.endsWith('.tar.gz') ? 'other' : 'package' })) },
}));
JS
api="${CI_API_V4_URL:-https://gitlab.com/api/v4}/projects/${CI_PROJECT_ID:-pokedaisy%2Fpokedaisy}/releases"
if [ -n "${CI_JOB_TOKEN:-}" ]; then
    auth="JOB-TOKEN: $CI_JOB_TOKEN"
elif [ -n "${GITLAB_TOKEN:-}" ]; then
    auth="PRIVATE-TOKEN: $GITLAB_TOKEN"
else
    auth=""
fi
if [ -z "$auth" ]; then
    echo "No GitLab token: make the release by hand on gitlab.com/pokedaisy/pokedaisy > Deploy > Releases > New release:"
    echo "  tag $tag, these notes and links:"
    python3 -c 'import json,sys;d=json.load(open(sys.argv[1]));print(d["description"]);[print("  link:",l["name"],l["url"]) for l in d["assets"]["links"]]' /tmp/pokedaisy-gitlab-release.json
elif curl -fsS -H "$auth" "$api/$tag" >/dev/null 2>&1; then
    echo "the GitLab release $tag exists already: left as it is"
else
    git ls-remote --exit-code --tags origin "refs/tags/$tag" >/dev/null 2>&1 \
        || { echo "$tag isn't on GitLab: push the tag first (git push origin $tag)"; rm -f /tmp/pokedaisy-gitlab-release.json; exit 1; }
    curl -fsS -X POST -H "$auth" -H "Content-Type: application/json" \
        --data @/tmp/pokedaisy-gitlab-release.json "$api" >/dev/null
    echo "GitLab release $tag made: https://gitlab.com/pokedaisy/pokedaisy/-/releases/$tag"
fi
rm -f /tmp/pokedaisy-gitlab-release.json
