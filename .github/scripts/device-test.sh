#!/usr/bin/env bash
# Instrumented tests with Wi-Fi and mobile data off, then a real process-restart check.
set -uo pipefail
app=com.baris.screenshotvault
runner="$app.test/androidx.test.runner.AndroidJUnitRunner"

# Offline for real: airplane mode keeps radios from reconnecting. Root is needed on older images.
adb root
adb wait-for-device
go_offline() {
  adb shell settings put global airplane_mode_on 1
  adb shell am broadcast -a android.intent.action.AIRPLANE_MODE --ez state true >/dev/null
  adb shell svc wifi disable
  adb shell svc data disable
  for i in eth0 wlan0 radio0; do adb shell ip link set "$i" down 2>/dev/null || true; done
}
quiet=0
for _ in $(seq 30); do
  go_offline
  sleep 5
  if adb shell dumpsys connectivity | grep -q 'Active default network: none'; then quiet=$((quiet + 1)); else quiet=0; fi
  [ "$quiet" -ge 3 ] && break
done
[ "$quiet" -ge 3 ] || { echo "Emulator is still online"; adb shell dumpsys connectivity | head -40; exit 1; }
echo "===== Network state ====="
adb shell dumpsys connectivity | grep -E "Active default network|NetworkAgentInfo" | head -10
adb logcat -c
adb logcat -G 4M || true

./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.offline=true --stacktrace
status=$?
# Pictures of the main screens, for looking at, see ScreensTest.
adb pull /data/local/tmp/screens app/build/outputs/screens || true
echo "===== Recognition output ====="
adb logcat -d -s OCRREPORT:I || true
echo "===== Instrumented test counts ====="
grep -ho '<testsuite [^>]*' app/build/outputs/androidTest-results/connected/*/*.xml \
  | grep -o '\(tests\|failures\|errors\|skipped\)="[0-9]*"' | tr '\n' ' '
echo
# What failed and why, here in the log and not only in the downloadable report.
python3 - app/build/outputs/androidTest-results/connected/*/*.xml <<'PY'
import sys, xml.etree.ElementTree as xml
cases = [case for path in sys.argv[1:] for case in xml.parse(path).getroot().iter("testcase")]
for case in cases:
    for problem in case:
        text = problem.text or ""
        if problem.tag in ("failure", "error") and "AssumptionViolatedException" not in text:
            print("FAILED", case.get("classname"), case.get("name"))
            print("\n".join(text.splitlines()[:14]))
            # Also as an annotation, which can be read without downloading the log.
            short = "\n".join(text.splitlines()[:30]).replace("%", "%25").replace("\n", "%0A")
            print(f"::error title={case.get('classname')}.{case.get('name')}::{short}")
print("slowest:", ", ".join(f"{c.get('classname').split('.')[-1]}.{c.get('name')} {float(c.get('time')):.0f}s"
    for c in sorted(cases, key=lambda c: -float(c.get("time")))[:8]))
PY
[ $status -eq 0 ] || {
  echo "::error title=Gradle device tests::exit $status, see the failures above"
  exit $status
}

echo "===== Restart check ====="
./gradlew :app:installDebug :app:installDebugAndroidTest || exit 1
adb shell pm clear "$app" || exit 1
for phase in seed:seed resume:resumesPending verify:completedSurvives; do
  adb shell am force-stop "$app"
  out=$(adb shell am instrument -w -e restartPhase "${phase%:*}" \
    -e class "$app.RestartTest#${phase#*:}" "$runner")
  echo "$out"
  echo "$out" | grep -q '^OK (1 test)' || {
    echo "::error title=Restart check ${phase%:*}::$(echo "$out" | head -30 | sed 's/%/%25/g' | awk '{printf "%s%%0A", $0}')"
    adb logcat -d -t 300
    exit 1
  }
done
