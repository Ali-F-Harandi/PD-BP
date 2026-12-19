#!/bin/bash
# Generates iosApp/PokeDaisy.xcodeproj (XcodeGen), with crash reports (Firebase Crashlytics, iosApp/firebase.yml) when
# the project's GoogleService-Info.plist is at iosApp/GoogleService-Info.plist. Forks and CI's checks have none: the same
# app without CRASH REPORTS.
set -euo pipefail
cd "$(dirname "$0")/.."
export POKEDAISY_IOS_FIREBASE=NO
if [ -f iosApp/GoogleService-Info.plist ]; then POKEDAISY_IOS_FIREBASE=YES; fi
echo "crash reports (Firebase): $POKEDAISY_IOS_FIREBASE"
xcodegen="$(scripts/ci/xcodegen.sh)"
cd iosApp && "$xcodegen"
