#!/bin/bash
# The unsigned iOS IPA and its AltStore source into $3, for version $1, build number $2 (.gitlab-ci.yml's ios-release;
# was ios-release.yml). It generates the Xcode project (scripts/ios_project.sh), with crash reports when the project's
# Firebase file is on this Mac: GoogleService-Info.plist in $POKEDAISY_RELEASE_SECRETS (default
# ~/.config/pokedaisy/release), copied in for the build; then the app's symbols go to Crashlytics.
# First it builds the app for the simulator and opens it and a game there (ios_launch_check.sh): a crash or no picture
# ends the script with no IPA made, so a release goes without iOS rather than with a broken app (1.7.2's betas went out
# with a white screen in every game).
set -euxo pipefail
version="$1"; build="$2"; out="$3"
rm -f "$out/PokeDaisy.ipa" "$out/source.json" "$out/beta-source.json" # an earlier run's, never left for this one's
secrets="${POKEDAISY_RELEASE_SECRETS:-$HOME/.config/pokedaisy/release}"
firebase=iosApp/GoogleService-Info.plist
if [ -f "$secrets/GoogleService-Info.plist" ]; then cp "$secrets/GoogleService-Info.plist" "$firebase"; fi
[ -f "$firebase" ] || echo "WARNING: no GoogleService-Info.plist: this iOS release can't send crash reports"
# Xcode looks for ANGLE's frameworks before its Gradle phase would fetch them: a fresh checkout needs them first.
[ -d shared/build/pkcore/angle/libEGL.xcframework ] || sh shared/native/fetch_angle_ios.sh
scripts/ios_project.sh
derived="$(mktemp -d)"
xcodebuild -project iosApp/PokeDaisy.xcodeproj -scheme PokeDaisy \
    -configuration Debug -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' \
    -derivedDataPath "$derived" ARCHS=arm64 CODE_SIGNING_ALLOWED=NO \
    MARKETING_VERSION="$version" CURRENT_PROJECT_VERSION="$build" build
LAUNCH_KIND=release scripts/ci/ios_launch_check.sh "$derived/Build/Products/Debug-iphonesimulator/PokeDaisy.app" \
    || { echo "the app crashed or showed no game picture on the simulator (above): no IPA made" >&2; exit 1; }
xcodebuild -project iosApp/PokeDaisy.xcodeproj -scheme PokeDaisy \
    -configuration Debug -sdk iphoneos -destination 'generic/platform=iOS' \
    -derivedDataPath "$derived" ARCHS=arm64 CODE_SIGNING_ALLOWED=NO \
    DEBUG_INFORMATION_FORMAT=dwarf-with-dsym \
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
if [ -f "$firebase" ]; then
    # The Firebase app's own file is in the app, and its functions' names go to Crashlytics (a crash shows addresses else).
    [ -f "$app/GoogleService-Info.plist" ] || { echo "the app has no GoogleService-Info.plist"; exit 1; }
    dsym="$app.dSYM"
    [ -d "$dsym" ] || { echo "no symbols at $dsym"; exit 1; }
    "$derived/SourcePackages/checkouts/firebase-ios-sdk/Crashlytics/upload-symbols" -gsp "$firebase" -p ios "$dsym"
fi
ls -l "$out"
