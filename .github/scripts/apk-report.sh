#!/usr/bin/env bash
# Sizes, permissions, 16 KB page alignment and the exported database schema, printed into the build log.
set -euo pipefail
tools="$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)"
for apk in app/build/outputs/apk/{debug,release}/*.apk; do
  echo "===== $apk: $(stat -c %s "$apk") bytes ====="
  unzip -v "$apk" | awk '
    $8 ~ /^lib\// { split($8, p, "/"); abi[p[2]] += $3 }
    $8 ~ /^assets\/mlkit/ { n = $8; sub(/^assets\//, "", n); sub(/\/[^\/]*$/, "", n); model[n] += $3 }
    END { for (a in abi) print "native " a ": " abi[a]; for (m in model) print "model " m ": " model[m] }' | sort
  "$tools/aapt2" dump permissions "$apk"
  if "$tools/aapt2" dump permissions "$apk" | grep -q 'android.permission.INTERNET'; then
    echo "INTERNET permission must not be present"; exit 1
  fi
  "$tools/zipalign" -c -P 16 4 "$apk" && echo "zip alignment for 16 KB pages: OK"
done
echo "===== who asks for INTERNET (the app manifest removes it) ====="
grep -h -A8 '^uses-permission#android.permission.INTERNET' app/build/outputs/logs/manifest-merger-*-report.txt || echo "no entry found"
rm -rf /tmp/libs && unzip -q app/build/outputs/apk/release/*.apk 'lib/arm64-v8a/*' 'lib/x86_64/*' -d /tmp/libs
for so in /tmp/libs/lib/*/*.so; do
  echo "${so#/tmp/libs/} LOAD alignment: $(readelf -lW "$so" | awk '/LOAD/ {print $NF}' | sort -u | tr '\n' ' ')"
done
echo "===== schema 3.json ====="
cat app/schemas/*/3.json
