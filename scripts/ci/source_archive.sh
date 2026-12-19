#!/bin/bash
# The release's source archive, pokedaisy-<version>-source.tar.gz in $2: the tracked files at the tag, with the
# submodules (not included) listed in SUBMODULES.txt (GPL: the source of what's released).
set -euo pipefail
version="$1"; out="$2"
prefix="pokedaisy-$version"
mkdir -p "$out"
tmp="$(mktemp -d)"
{
    echo "PokeDaisy $version's submodules (not included: fetch them with git submodule update --init):"
    git submodule status --cached | sed 's/^[-+ ]//' | while read -r sha path _; do
        echo "$path $(git config -f .gitmodules "submodule.$path.url") $sha"
    done
} > "$tmp/SUBMODULES.txt"
git archive --format=tar --prefix="$prefix/" HEAD > "$tmp/src.tar"
tar -rf "$tmp/src.tar" -C "$tmp" -s "|^SUBMODULES.txt|$prefix/SUBMODULES.txt|" SUBMODULES.txt
gzip -9 -c "$tmp/src.tar" > "$out/$prefix-source.tar.gz"
ls -l "$out"
