#!/usr/bin/env bash
# Installs the minified release build, signed with a throwaway key, and checks that it starts and stays up.
set -euo pipefail
exec > >(tee /tmp/smoke.log) 2>&1
set -x
trap 'adb logcat -d -b crash | head -60; adb shell cat /sdcard/ui.xml | head -c 3000' ERR
./gradlew :app:assembleRelease
tools="$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)"
keytool -genkeypair -keystore /tmp/smoke.jks -storepass android -keypass android -alias smoke \
  -keyalg RSA -keysize 2048 -validity 1 -dname CN=smoke
"$tools/apksigner" sign --ks /tmp/smoke.jks --ks-pass pass:android --out /tmp/smoke.apk \
  app/build/outputs/apk/release/app-release-unsigned.apk
app=com.baris.screenshotvault
adb uninstall "$app" >/dev/null 2>&1 || true
adb install /tmp/smoke.apk
adb logcat -c
# Gallery is opened by tapping its tab, so the database, Hilt graph and image library all load under R8.
adb shell am start -W -n "$app/.MainActivity"
sleep 5
adb shell uiautomator dump /sdcard/ui.xml
bounds=$(adb shell cat /sdcard/ui.xml | grep -o 'text="Gallery"[^>]*bounds="\[[0-9]*,[0-9]*\]' | head -1 | grep -o '\[[0-9]*,[0-9]*' | tr -d '[')
adb shell input tap $(( ${bounds%,*} + 5 )) $(( ${bounds#*,} + 5 ))
sleep 5
adb shell uiautomator dump /sdcard/ui.xml
adb shell cat /sdcard/ui.xml | grep -q 'text="Import"'
adb shell pidof "$app"
if adb logcat -d -b crash | grep -q "$app"; then adb logcat -d -b crash; exit 1; fi
