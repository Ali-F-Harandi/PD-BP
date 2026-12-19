#!/bin/bash
# The submodules a CI job needs, clean, in one call:
#   scripts/ci/submodules.sh [--depth N] [path...] [--recursive [path...]]
# Paths after --recursive come with their own submodules; --recursive alone is every submodule.
#
# The runners reuse their checkouts between jobs and branches, and GitLab's own clean leaves submodules alone
# (GIT_SUBMODULE_STRATEGY none). Our builds patch some of them in place (third_party/patches), so a job on main found
# dev's newer melonDS patch there and failed (2026-12-15). So every submodule checkout goes first, the ones this job
# doesn't name too (some builds and checks use one when it's there); what was fetched stays in .git/modules, so putting
# one back downloads nothing.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
there="$(git submodule --quiet foreach 'echo "$sm_path"')"
while IFS= read -r path; do
    [ -z "$path" ] || git submodule --quiet deinit --force -- "$path"
done <<< "$there"

depth=() plain=() nested=() recursive=
while [ $# -gt 0 ]; do
    case "$1" in
        --depth) depth=(--depth "$2"); shift ;;
        --recursive) recursive=1 ;;
        *) if [ -n "$recursive" ]; then nested+=("$1"); else plain+=("$1"); fi ;;
    esac
    shift
done
# ${a[@]+...}: the Mac's bash 3.2 calls an empty array unset.
if [ ${#plain[@]} -gt 0 ]; then
    git submodule update --init ${depth[@]+"${depth[@]}"} -- "${plain[@]}"
fi
if [ -n "$recursive" ]; then
    git submodule update --init --recursive ${depth[@]+"${depth[@]}"} -- ${nested[@]+"${nested[@]}"}
fi
