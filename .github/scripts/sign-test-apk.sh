#!/usr/bin/env bash
# Signs the minified release build with a throwaway key so it can be installed on a real phone for testing.
# This is NOT the store key. Every run makes a new key, so uninstall the previous test build first.
set -euo pipefail
tools="$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
out=app/build/test-apk
apk="$out/screenshot-vault-release-TEST.apk"
mkdir -p "$out"

keytool -genkeypair -keystore "$work/test.jks" -storepass android -keypass android -alias test \
  -keyalg RSA -keysize 2048 -validity 30 -dname "CN=Screenshot Vault device test"
"$tools/apksigner" sign --ks "$work/test.jks" --ks-pass pass:android --out "$apk" \
  app/build/outputs/apk/release/app-release-unsigned.apk
rm -f "$apk.idsig"
"$tools/apksigner" verify "$apk"
sha256sum "$apk"
