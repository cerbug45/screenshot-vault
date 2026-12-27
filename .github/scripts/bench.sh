#!/usr/bin/env bash
adb logcat -G 4M || true
adb logcat -c
# Every result becomes an annotation at once, so that a run cut short still tells what it measured.
adb logcat -s OCRSPEED:I | grep --line-buffered -o 'BENCH.*' | while read -r line; do echo "::notice title=ocr-bench::$(date +%T) $line"; done &
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.baris.screenshotvault.OcrSpeedBench
