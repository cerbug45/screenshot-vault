#!/usr/bin/env bash
# Installs the minified release build, signed with a throwaway key, and checks that it starts, stays up and reads
# text offline. The emulator image allows root, which is used to plant a screenshot the way an import would.
set -euo pipefail
./gradlew :app:assembleRelease
stat -c 'release APK %s bytes' app/build/outputs/apk/release/app-release-unsigned.apk
tools="$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)"
keytool -genkeypair -keystore /tmp/smoke.jks -storepass android -keypass android -alias smoke \
  -keyalg RSA -keysize 2048 -validity 1 -dname CN=smoke
"$tools/apksigner" sign --ks /tmp/smoke.jks --ks-pass pass:android --out /tmp/smoke.apk \
  app/build/outputs/apk/release/app-release-unsigned.apk
app=com.baris.screenshotvault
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
adb uninstall "$app" >/dev/null 2>&1 || true
adb install /tmp/smoke.apk
adb logcat -c

# First start creates the database.
adb shell am start -W -n "$app/.MainActivity"
sleep 5
adb shell am force-stop "$app"

# An image of this text is drawn on the runner and placed in the app's own import folder.
python3 -m pip install --quiet pillow
python3 - <<'PY'
from PIL import Image, ImageDraw, ImageFont
image = Image.new("RGB", (1080, 400), "white")
font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 72)
ImageDraw.Draw(image).text((60, 150), "Release build reads this", fill="black", font=font)
image.save("/tmp/smoke.png")
PY
adb root
adb wait-for-device
data=/data/data/$app
db=$data/databases/vault.db
owner=$(adb shell stat -c %u:%g $data | tr -d '\r')
adb shell mkdir -p $data/files/imports
# Skip the introduction, as a returning user would.
echo '<map><boolean name="onboardingDone" value="true" /></map>' > /tmp/settings.xml
adb shell mkdir -p $data/shared_prefs
adb push /tmp/settings.xml $data/shared_prefs/settings.xml
adb push /tmp/smoke.png $data/files/imports/smoke.png
adb shell "sqlite3 $db \"INSERT INTO screenshot (uri, displayName, mimeType, fileSize, width, height, dateAdded, dateModified, extractedText, categoryIsManual, isFavorite, ocrStatus, storageType) VALUES ('file://$data/files/imports/smoke.png', 'smoke.png', 'image/png', 1, 1080, 400, 1, 1, '', 0, 0, 'PENDING', 'COPY')\""
adb shell chown -R $owner $data/files $data/databases $data/shared_prefs
adb shell restorecon -R $data

# Gallery is opened by tapping the Photos card on Home, so the database, Hilt graph and image library all load under R8.
adb shell am start -W -n "$app/.MainActivity"
diagnose() {
  echo "===== Screen ====="
  adb shell cat /sdcard/ui.xml | grep -oE '(text|content-desc|package)="[^"]+"' | sort | uniq -c | head -40
  echo "===== Crash buffer ====="
  adb logcat -d -b crash | tail -60
  echo "===== App log ====="
  adb logcat -d -s VaultOcr:W VaultVisual:W AndroidRuntime:E DEBUG:F | tail -80
  adb logcat -d | grep -E "ANR in|Process $app .*died|Force finishing" | tail -10
}

bounds=""
for _ in $(seq 10); do
  sleep 5
  adb shell uiautomator dump /sdcard/ui.xml || true
  bounds=$(adb shell cat /sdcard/ui.xml | grep -o 'text="Photos"[^>]*bounds="\[[0-9]*,[0-9]*\]' | head -1 | grep -o '\[[0-9]*,[0-9]*' | tr -d '[' || true)
  [ -n "$bounds" ] && break
  # On a short screen the card starts below the fold.
  adb shell input swipe 160 400 160 250
done
[ -n "$bounds" ] || { diagnose; exit 1; }
adb shell input tap $(( ${bounds%,*} + 5 )) $(( ${bounds#*,} + 5 ))
sleep 5
adb shell uiautomator dump /sdcard/ui.xml
adb shell cat /sdcard/ui.xml | grep -Eq '(text|content-desc)="Add to the archive"' || { diagnose; exit 1; }

result=""
for _ in $(seq 30); do
  result=$(adb shell "sqlite3 $db 'SELECT ocrStatus, extractedText FROM screenshot'" | tr -d '\r')
  case "$result" in COMPLETED*) break ;; esac
  sleep 3
done
echo "Release OCR result: $result"
echo "$result" | grep -qi 'COMPLETED|.*release build' || { diagnose; exit 1; }

# Looking at the picture comes after its text and uses a library and a model of its own, which can break separately.
visual=""
for _ in $(seq 40); do
  visual=$(adb shell "sqlite3 $db 'SELECT state, attempts FROM visual_analysis'" | tr -d '\r' || true)
  case "$visual" in DONE*) break ;; esac
  sleep 3
done
echo "Release visual analysis: ${visual:-not started}"
case "$visual" in DONE*) ;; *) diagnose; exit 1 ;; esac

adb shell pidof "$app"
if adb logcat -d -b crash | grep -q "$app"; then adb logcat -d -b crash; exit 1; fi
