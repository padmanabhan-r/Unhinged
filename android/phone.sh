#!/bin/sh
# Puts the test build on every phone attached by USB and starts it.
#
#   sh android/phone.sh          install and start
#   sh android/phone.sh build    build first, then install and start
#
# The test build is the release-speed one (:app:assemblePerf). It uses the App Check debug provider, so each
# phone has its own debug secret, which has to be on the allow list in the Firebase console once. When a
# phone's secret is not there yet, this copies it to the clipboard (it is never printed) and says where to
# paste it. Everything on the device works without it; only the cloud calls wait for it.
set -e
cd "$(dirname "$0")"
ADB="${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}"
[ -x "$ADB" ] || ADB=adb
APK=app/build/outputs/apk/perf/app-perf.apk
APP=site.hammerlimbo.unhinged

if [ "$1" = "build" ] || [ ! -f "$APK" ]; then ./gradlew :app:assemblePerf -q; fi

devices=$("$ADB" devices | awk 'NR > 1 && $2 == "device" { print $1 }')
if [ -z "$devices" ]; then
  echo "No phone found. Plug one in by USB, unlock it, and tap Allow on the USB debugging prompt."
  "$ADB" devices | awk 'NR > 1 && $2 == "unauthorized" { print "  " $1 " is attached but has not allowed this computer yet." }'
  exit 1
fi

for d in $devices; do
  model=$("$ADB" -s "$d" shell getprop ro.product.model | tr -d '\r')
  echo "== $model"
  if ! out=$("$ADB" -s "$d" install -r "$APK" 2>&1); then
    echo "$out" | tail -2
    case "$out" in
      *UPDATE_INCOMPATIBLE*|*signatures*)
        echo "   A copy signed with another key is on this phone (the Play or release-page one)."
        echo "   Removing it deletes its log. If that is fine: $ADB -s $d uninstall $APP   then run this again." ;;
    esac
    continue
  fi
  version=$("$ADB" -s "$d" shell dumpsys package $APP | awk -F= '/versionName/ { print $2; exit }' | tr -d '\r')
  echo "   installed $version"
  "$ADB" -s "$d" logcat -c
  "$ADB" -s "$d" shell am start -n $APP/.MainActivity >/dev/null
  verdict=""
  i=0
  while [ $i -lt 25 ] && [ -z "$verdict" ]; do
    sleep 1
    i=$((i + 1))
    log=$("$ADB" -s "$d" logcat -d 2>/dev/null | grep -E "UnhingedAppCheck|debug secret" || true)
    case "$log" in
      *"token issued"*) verdict=ok ;;
      *"token refused"*) verdict=refused ;;
    esac
  done
  case "$verdict" in
    ok) echo "   started. App Check accepted this phone: cloud calls will work." ;;
    refused)
      secret=$(echo "$log" | sed -n 's/.*debug secret[^:]*: *\([0-9a-fA-F-]\{36\}\).*/\1/p' | tail -1)
      if [ -n "$secret" ] && command -v pbcopy >/dev/null; then
        printf '%s' "$secret" | pbcopy
        echo "   started. This phone is not on the App Check allow list yet."
        echo "   Its debug secret is on the clipboard. In the Firebase console: App Check > Apps > the Android"
        echo "   app's menu > Manage debug tokens > Add debug token, name it \"$model\", paste, Save."
        echo "   Then close and reopen the app. Until then the device path works and cloud calls are refused."
      else
        echo "   started. App Check refused this phone and its debug secret was not found in the log."
        echo "   Look for \"debug secret\" in: $ADB -s $d logcat -d"
      fi ;;
    *) echo "   started. No App Check answer in 25 s (no connection, or no Firebase config in this build)." ;;
  esac
done
