#!/bin/bash
# A release tag must be v<versionName> and on main (.gitlab-ci.yml's verify; was release.yml's verify job).
set -euo pipefail
tag="${CI_COMMIT_TAG:?not a tag pipeline}"
version="$(sed -n 's/^ *versionName = "\(.*\)"/\1/p' app/build.gradle.kts)"
[ "v$version" = "$tag" ] || { echo "tag $tag doesn't match versionName $version"; exit 1; }
git fetch -q origin main
git merge-base --is-ancestor "$CI_COMMIT_SHA" FETCH_HEAD || { echo "$tag isn't on main: release from main only"; exit 1; }
echo "$tag is versionName $version, on main"
# What PUBLISH needs, checked now rather than after an hour of building.
grep -q "\"tag\": \"$tag\"" website/src/data/releases.json || { echo "website/src/data/releases.json has no notes for $tag"; exit 1; }
if [[ "$tag" != *-* ]]; then
    grep -q "\"destination\": \"/dl/$tag/:file\"" website/firebase.json && grep -q "\"destination\": \"/releases/$tag/\"" website/firebase.json \
        || { echo "website/firebase.json's /downloads/latest/ and /releases/latest don't point at $tag"; exit 1; }
fi
echo "its notes and the site's latest links are in"
