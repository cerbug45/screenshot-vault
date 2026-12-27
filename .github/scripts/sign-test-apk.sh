#!/usr/bin/env bash
# Signs the minified release build with the debug key so it can be installed on a real phone for testing.
# This is NOT the store key. With the DEBUG_KEYSTORE_BASE64 secret set, every run signs with the same key.
set -euo pipefail
tools="$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)"
out=app/build/test-apk
apk="$out/screenshot-vault-release-TEST.apk"
mkdir -p "$out"

# The debug build before this step has made a key if there was none.
"$tools/apksigner" sign --ks "${ANDROID_USER_HOME:-$HOME/.android}/debug.keystore" --ks-key-alias androiddebugkey \
  --ks-pass pass:android --key-pass pass:android --out "$apk" \
  app/build/outputs/apk/release/app-release-unsigned.apk
rm -f "$apk.idsig"
"$tools/apksigner" verify "$apk"
sha256sum "$apk"
