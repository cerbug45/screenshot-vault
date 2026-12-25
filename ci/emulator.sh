#!/bin/bash
# Temporary: instrumentation tests, then launch the minified release APK.
mkdir -p out
./gradlew :app:connectedDebugAndroidTest --stacktrace > out/test.log 2>&1; echo "test exit $?" > out/summary.txt
cp app/build/outputs/androidTest-results/connected/debug/*.xml out/ 2>/dev/null
./gradlew :app:assembleRelease > out/release.log 2>&1; echo "release exit $?" >> out/summary.txt
apk=app/build/outputs/apk/release/app-release-unsigned.apk
signer=$(ls -d $ANDROID_HOME/build-tools/*/ | sort -V | tail -1)apksigner
keytool -genkeypair -keystore /tmp/k.jks -storepass android -keypass android -alias k -keyalg RSA -validity 1 -dname CN=ci >/dev/null 2>&1
$signer sign --ks /tmp/k.jks --ks-pass pass:android --out /tmp/release.apk $apk >> out/summary.txt 2>&1; echo "sign exit $?" >> out/summary.txt
adb uninstall com.baris.screenshotvault >/dev/null 2>&1
adb install /tmp/release.apk >> out/summary.txt 2>&1
adb logcat -c
adb shell am start -W -n com.baris.screenshotvault/.MainActivity >> out/summary.txt 2>&1
sleep 20
echo "pid=$(adb shell pidof com.baris.screenshotvault)" >> out/summary.txt
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml > out/ui.xml
adb logcat -d -b crash > out/crash.log
adb logcat -d '*:E' | grep -iE 'screenshotvault|AndroidRuntime|sqlite|room' | tail -60 > out/errors.log
# Export the exact APK that was installed above, plus its signature report.
cp /tmp/release.apk out/ScreenshotVault-faz2-release.apk
$signer verify --verbose --print-certs /tmp/release.apk > out/signature.txt 2>&1; echo "verify exit $?" >> out/summary.txt
