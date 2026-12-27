#!/usr/bin/env bash
adb logcat -G 4M || true
adb logcat -c
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.baris.screenshotvault.OcrSpeedBench
status=$?
report=$(adb logcat -d -s OCRSPEED:I | grep -o 'BENCH.*')
echo "$report"
echo "::notice title=ocr-bench::$(echo "$report" | awk '{printf "%s%%0A", $0}')"
exit $status
