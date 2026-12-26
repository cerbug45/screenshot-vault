#!/usr/bin/env bash
# Instrumented tests with Wi-Fi and mobile data off, then a real process-restart check.
set -uo pipefail
exec > >(tee /tmp/device.log) 2>&1
app=com.baris.screenshotvault
runner="$app.test/androidx.test.runner.AndroidJUnitRunner"

adb shell svc wifi disable
adb shell svc data disable
# Some emulator images stay connected through another interface, so take those down too (adb does not use them).
adb root
adb wait-for-device
for i in eth0 wlan0 radio0; do adb shell ip link set "$i" down 2>/dev/null || true; done
sleep 15
echo "===== Network state ====="
adb shell dumpsys connectivity | grep -E "Active default network|NetworkAgentInfo" | head -10
adb logcat -c
adb logcat -G 4M || true

./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.offline=true --stacktrace
status=$?
echo "===== Recognition output ====="
adb logcat -d -s OCRREPORT:I || true
echo "===== Instrumented test counts ====="
grep -ho '<testsuite [^>]*' app/build/outputs/androidTest-results/connected/*/*.xml \
  | grep -o '\(tests\|failures\|errors\|skipped\)="[0-9]*"' | tr '\n' ' '
echo
[ $status -eq 0 ] || exit $status

echo "===== Restart check ====="
./gradlew :app:installDebug :app:installDebugAndroidTest || exit 1
adb shell pm clear "$app" || exit 1
for phase in seed:seed resume:resumesPending verify:completedSurvives; do
  adb shell am force-stop "$app"
  out=$(adb shell am instrument -w -e restartPhase "${phase%:*}" \
    -e class "$app.RestartTest#${phase#*:}" "$runner")
  echo "$out"
  echo "$out" | grep -q '^OK (1 test)' || { adb logcat -d -t 300; exit 1; }
done
