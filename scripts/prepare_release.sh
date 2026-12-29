#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
# Keep machine-local signing settings out of Git and independent of the checkout path.
if [[ -f .env.release ]]; then
  source .env.release
fi
: "${ANDROID_HOME:?Set ANDROID_HOME}"
: "${MONOPAINT_KEYSTORE:?Set the private signing keystore path}"
: "${MONOPAINT_KEY_ALIAS:?Set the signing key alias}"
: "${MONOPAINT_STORE_PASSWORD:?Set the keystore password}"
: "${MONOPAINT_KEY_PASSWORD:?Set the key password}"
export MONOPAINT_STORE_PASSWORD MONOPAINT_KEY_PASSWORD
release_tools="$ANDROID_HOME/build-tools/34.0.0"
apksigner_bin="$release_tools/apksigner"
if [[ ! -x "$apksigner_bin" && -f "$release_tools/apksigner.bat" ]]; then
  apksigner_bin="$release_tools/apksigner.bat"
fi
./gradlew :app:assembleRelease :app:lintRelease
mkdir -p dist
release_tmp=$(mktemp -d)
trap 'rm -rf "$release_tmp"' EXIT
"$release_tools/zipalign" -p -f 4 app/build/outputs/apk/release/app-release-unsigned.apk "$release_tmp/aligned.apk"
"$apksigner_bin" sign --ks "$MONOPAINT_KEYSTORE" --ks-key-alias "$MONOPAINT_KEY_ALIAS" \
  --ks-pass env:MONOPAINT_STORE_PASSWORD --key-pass env:MONOPAINT_KEY_PASSWORD \
  --out "$release_tmp/Monopainter.apk" "$release_tmp/aligned.apk"
"$apksigner_bin" verify --verbose "$release_tmp/Monopainter.apk"
"$release_tools/zipalign" -c -p 4 "$release_tmp/Monopainter.apk"
release_version=$("$release_tools/aapt" dump badging "$release_tmp/Monopainter.apk" | sed -n "s/.*versionName='\([^']*\)'.*/\1/p")
test -n "$release_version"
cp "$release_tmp/Monopainter.apk" dist/Monopainter.apk
cp app/src/main/assets/Monopainter_Users_Guide.pdf dist/Monopainter_Users_Guide.pdf
printf '%s\n' "$release_version" > dist/VERSION
(cd dist && sha256sum Monopainter.apk Monopainter_Users_Guide.pdf > SHA256SUMS)
