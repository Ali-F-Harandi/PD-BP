#!/bin/bash
# The signed release APK (arm64 + 32-bit ARM) -> dist/PokeDaisy-<version>.apk, its key checked, its native symbols sent
# to Crashlytics (.gitlab-ci.yml's android-release; was release.yml's publish job and .github/actions/release-build).
#
# The key and the build's other secrets never go to GitLab: they're read from the Mac, from $POKEDAISY_RELEASE_SECRETS
# (default ~/.config/pokedaisy/release, docs/RELEASING.md):
#   keystore.properties      storeFile (an absolute path), keyAlias, and the passwords or none (then the Keychain's)
#   google-services.json     optional: crash reports
#   build-secrets.properties optional: screenscraper.devId / devPassword, coop.relayUrl, firebase.apiKey / bucket,
#                            google.webClientId (appended to local.properties for this build)
set -euo pipefail
# Every release must be signed with this certificate, or the in-app update won't install (the 1.x releases' key).
RELEASE_CERT_SHA256=6a37679eaf61e505840da9b6d74895d28831ded17fe0d5a782b4a6a26eb556fd

secrets="${POKEDAISY_RELEASE_SECRETS:-$HOME/.config/pokedaisy/release}"
[ -f "$secrets/keystore.properties" ] || { echo "no $secrets/keystore.properties: the release would be unsigned"; exit 1; }
cp "$secrets/keystore.properties" keystore.properties
if [ -f "$secrets/google-services.json" ]; then
    cp "$secrets/google-services.json" app/google-services.json
else
    echo "WARNING: no google-services.json: this release can't send crash reports"
fi
if [ -f "$secrets/build-secrets.properties" ]; then
    cat "$secrets/build-secrets.properties" >> local.properties
fi
grep -q '^screenscraper.devId=' local.properties || echo "WARNING: no ScreenScraper developer login: it may refuse this release's calls"
grep -q '^coop.relayUrl=' local.properties || echo "NOTE: no co-op relay URL: this release's co-op is the same Wi-Fi and BY IP only"

version="$(sed -n 's/^ *versionName = "\(.*\)"/\1/p' app/build.gradle.kts)"
./gradlew :app:assembleRelease -Ppokedaisy.armv7=true --stacktrace

apk=app/build/outputs/apk/release/app-release.apk
[ -f "$apk" ] || { echo "no signed APK (app-release.apk) in app/build/outputs/apk/release"; ls -la app/build/outputs/apk/release || true; exit 1; }
files="$(unzip -Z1 "$apk")"
for abi in arm64-v8a armeabi-v7a; do
    grep -qx "lib/$abi/libpokedaisy.so" <<< "$files" || { echo "the APK has no lib/$abi/libpokedaisy.so"; exit 1; }
done
# 3DS games (Azahar, arm64 only) ship since 1.7.0 as a download beside the APK (NativePacks.kt): never in the APK, and
# the release without its pack is a mistake (players couldn't start a 3DS game).
grep -qx "lib/arm64-v8a/libpk_n3ds.so" <<< "$files" && { echo "the APK carries libpk_n3ds.so: it should be a download"; exit 1; }
grep -qx "assets/native-packs/n3ds.properties" <<< "$files" || { echo "the APK has no assets/native-packs/n3ds.properties"; exit 1; }
packs=(app/build/outputs/native-packs/libpk_n3ds-arm64-*.so.gz)
[ -f "${packs[0]}" ] || { echo "no 3DS core pack in app/build/outputs/native-packs"; exit 1; }
# The second 3DS core (Azahar RF, 3DS CORE, 1.7.2): a download of its own, the same way.
grep -qx "lib/arm64-v8a/libpk_n3ds_rf.so" <<< "$files" && { echo "the APK carries libpk_n3ds_rf.so: it should be a download"; exit 1; }
grep -qx "assets/native-packs/n3ds-rf.properties" <<< "$files" || { echo "the APK has no assets/native-packs/n3ds-rf.properties"; exit 1; }
rf_packs=(app/build/outputs/native-packs/libpk_n3ds_rf-arm64-*.so.gz)
[ -f "${rf_packs[0]}" ] || { echo "no Azahar RF pack in app/build/outputs/native-packs"; exit 1; }
packs+=("${rf_packs[@]}")
apksigner="$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -1)apksigner"
certs="$("$apksigner" verify --print-certs "$apk")"
echo "$certs"
echo "$certs" | grep -qi "SHA-256 digest: $RELEASE_CERT_SHA256" || { echo "the APK isn't signed with the release key"; exit 1; }

mkdir -p dist
cp "$apk" "dist/PokeDaisy-$version.apk"
cp "${packs[@]}" dist/
if [ -f app/google-services.json ]; then
    ./gradlew :app:uploadCrashlyticsSymbolFileRelease --stacktrace
fi
ls -l dist
