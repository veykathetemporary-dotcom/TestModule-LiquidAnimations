#!/usr/bin/env bash
# Installs the APK on an emulator, sends one real Android notification through the
# system, and screenshots the app. Fails if the app crashes.
set -euo pipefail
PKG=dev.fluidui
ACTIVITY=$PKG/.ui.MainActivity
mkdir -p screens

# Slow emulators throw "isn't responding" pop-ups for their own launcher; hide them.
# A crash of our app is still caught through the crash log below.
adb shell settings put global hide_error_dialogs 1
# Also close one that popped up during boot, before the setting applied.
adb shell am force-stop com.google.android.apps.nexuslauncher
adb install apk/*.apk
adb shell cmd notification allow_listener $PKG/$PKG.notify.FluidListener
adb logcat -c

open_app() { adb shell am start -W -n $ACTIVITY "$@" >/dev/null; sleep 3; }
shot() { adb exec-out screencap -p > "screens/$1.png"; }

open_app
adb shell "cmd notification post -t 'Build test' fluid 'A real Android notification sent by the automated test, long enough to wrap onto a second line.'"
sleep 3
shot 1-notifications

adb shell uiautomator dump /sdcard/ui.xml >/dev/null
adb shell cat /sdcard/ui.xml | grep -q 'Build test' || { echo "Preview did not receive the notification"; exit 1; }

for ms in 90 330 520; do
  open_app --ei previewMs $ms
  shot 2-frame-${ms}ms
done

open_app --es tab COLORS
shot 3-colors
open_app --es tab PHONE
shot 4-phone

# Only System UI may write the report: a write from anyone else must be refused.
adb shell content call --uri content://dev.fluidui.probe --method report --extra report:s:forged \
  > screens/provider.log 2>&1 || true
grep -q 'Only System UI' screens/provider.log || { echo "Report provider accepted a stranger"; cat screens/provider.log; exit 1; }

adb logcat -d -b crash > screens/crash.log
if grep -q "$PKG" screens/crash.log; then
  echo "The app crashed:"; cat screens/crash.log; exit 1
fi
adb shell pidof $PKG >/dev/null
echo "Emulator test passed"
