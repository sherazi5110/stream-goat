#!/usr/bin/env bash
# What the desktop app's update check reads, made in the GitHub builds (see UpdateTool.java and Boot.java).
#   ci.sh cert         before building: builds the signing key's certificate into the app
#   ci.sh make <os>    after building: build/update/streamgoat-update-<os>.properties (and .zip, on test builds)
# Uses the Android signing secrets (ANDROID_KEYSTORE_BASE64, ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS,
# ANDROID_KEY_PASSWORD); without them it does nothing and that build has none.
set -euo pipefail
cd "$(dirname "$0")/../.."
if [ -z "${ANDROID_KEYSTORE_BASE64:-}" ]; then echo "No signing key: no update file"; exit 0; fi
native() { if command -v cygpath > /dev/null; then cygpath -w "$1"; else echo "$1"; fi; }
tmp="${RUNNER_TEMP:-/tmp}"
if command -v cygpath > /dev/null; then tmp=$(cygpath -u "$tmp"); fi
ks="$tmp/update-key.jks"
[ -f "$ks" ] || echo "$ANDROID_KEYSTORE_BASE64" | base64 -d > "$ks"
case "$1" in
  cert)
    pem="$tmp/stream-goat-update.pem"
    java packaging/update/UpdateTool.java cert "$(native "$ks")" "$ANDROID_KEYSTORE_PASSWORD" "$ANDROID_KEY_ALIAS" "$(native "$pem")"
    echo "STREAMGOAT_UPDATE_CERT=$(native "$pem")" >> "$GITHUB_ENV"
    ;;
  make)
    version=$(grep -o 'VERSION = "[^"]*"' app/src/main/kotlin/com/lagradost/cloudstream3/linux/ui/AppWindow.kt | cut -d'"' -f2)
    java packaging/update/UpdateTool.java make app/build/install/cloudstream-linux/lib build/update "$2" "$version" \
      "${GITHUB_SHA:0:12}" "$(native "$ks")" "$ANDROID_KEYSTORE_PASSWORD" "$ANDROID_KEY_ALIAS" "$ANDROID_KEY_PASSWORD"
    # From 14.0.7 on the app downloads the whole new version, and reads only the .properties. Test builds keep the jars
    # for the test copies out there that still look for them (they'd take an older build's otherwise).
    if [[ "${GITHUB_REF:-}" == refs/tags/* ]]; then rm -f build/update/*.zip; fi
    ls -la build/update
    ;;
esac
