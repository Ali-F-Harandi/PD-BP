#!/bin/bash
# The unsigned iOS IPA and its AltStore source into $3, for version $1, build number $2 (.gitlab-ci.yml's ios-release;
# was ios-release.yml). The Xcode project is generated first (XcodeGen).
set -euxo pipefail
version="$1"; build="$2"; out="$3"
derived="$(mktemp -d)"
xcodebuild -project iosApp/PokeDaisy.xcodeproj -scheme PokeDaisy \
    -configuration Debug -sdk iphoneos -destination 'generic/platform=iOS' \
    -derivedDataPath "$derived" ARCHS=arm64 CODE_SIGNING_ALLOWED=NO \
    MARKETING_VERSION="$version" CURRENT_PROJECT_VERSION="$build" build
app="$derived/Build/Products/Debug-iphoneos/PokeDaisy.app"
test "$(plutil -extract CFBundleShortVersionString raw "$app/Info.plist")" = "$version"
test "$(plutil -extract CFBundleVersion raw "$app/Info.plist")" = "$build"
xcrun vtool -show-build "$app/PokeDaisy" | grep -E 'platform[[:space:]]+IOS$'
pkg="$(mktemp -d)"
mkdir -p "$pkg/Payload" "$out"
ditto "$app" "$pkg/Payload/PokeDaisy.app"
# No macOS metadata in the zip: plain ditto -c -k adds an AppleDouble file per extended attribute (39 in 1.7.0 beta 1,
# Payload/._PokeDaisy.app among them), and SideStore then found no app bundle in the IPA.
(cd "$pkg" && ditto -c -k --norsrc --noextattr --noqtn --noacl --keepParent Payload "$OLDPWD/$out/PokeDaisy.ipa")
if unzip -Z1 "$out/PokeDaisy.ipa" | grep -E '(^|/)\._|__MACOSX'; then echo "macOS metadata in the IPA" >&2; exit 1; fi
test "$(unzip -Z1 "$out/PokeDaisy.ipa" | grep -cE '^Payload/[^/]+\.app/$')" = 1
# The AltStore / SideStore sources (generate_altstore_source.py): the beta one for every build, the release one for
# a release only.
python3 scripts/generate_altstore_source.py "$out/PokeDaisy.ipa" "v$version" --beta > "$out/beta-source.json"
if [[ "$version" != *-* ]]; then
    python3 scripts/generate_altstore_source.py "$out/PokeDaisy.ipa" "v$version" > "$out/source.json"
fi
ls -l "$out"
