#!/usr/bin/env bash
# Opens Vexa's screens on a fresh emulator and saves a picture and the texts of each, for the docs.
# Usage: tests/screens.sh <apk> <output dir>. Needs adb root.
set -uo pipefail
APK=$1
OUT=$2
PKG=app.vexa.assistant CLS=app.buddy.assistant
mkdir -p "$OUT"
adb wait-for-device
adb root && sleep 3
adb wait-for-device
adb shell wm size 1080x2376
adb shell wm density 440
adb shell cmd uimode night yes
adb install -r -g "$APK" || exit 1
adb shell settings put global sysui_demo_allowed 1
demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null; }
demo enter; demo clock -e hhmm 1000; demo battery -e level 100 -e plugged false
demo network -e wifi show -e level 4 -e fully true; demo notifications -e visible false
shot() {
  sleep 3
  adb exec-out screencap -p > "$OUT/$1.png"
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1 && adb exec-out cat /sdcard/u.xml > "$OUT/$1.xml"
  echo "shot $1"
}
# taps the first thing whose text or description matches $1
tap() {
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
  local at; at=$(adb exec-out cat /sdcard/u.xml | python3 -c '
import re, sys, xml.etree.ElementTree as E
for n in E.fromstring(sys.stdin.buffer.read()).iter("node"):
    if re.search(sys.argv[1], n.get("text")) or re.search(sys.argv[1], n.get("content-desc")):
        a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds"))); print((a + c) // 2, (b + d) // 2); break' "$1")
  [[ -n $at ]] && adb shell input tap $at || echo "nothing to tap: $1"
}
open() { adb shell am start -W -n "$PKG/$CLS.$1" "${@:2}" >/dev/null; }

for lang in en es; do
  adb shell am force-stop $PKG
  adb shell cmd locale set-app-locales $PKG --locales $lang
  open OnboardingActivity; shot $lang-guide
  adb shell am force-stop $PKG
  adb shell "mkdir -p /data/data/$PKG/shared_prefs; cat > /data/data/$PKG/shared_prefs/buddy.xml" <<X
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><boolean name="onboarded" value="true" /></map>
X
  adb shell "chown -R \$(stat -c %u:%g /data/data/$PKG) /data/data/$PKG/shared_prefs; restorecon -R /data/data/$PKG/shared_prefs"
  open MainActivity; shot $lang-chats
  tap '^(New chat|Nuevo chat)$'; shot $lang-new-chat
  adb shell input keyevent KEYCODE_BACK
  open SetupActivity; shot $lang-settings
  for page in agents bubble voice safety background vision tools appearance; do
    open SetupActivity --es page $page; shot $lang-settings-$page
    adb shell input keyevent KEYCODE_BACK
  done
  for a in MemoryActivity AutomationsActivity RulesActivity SchedulesActivity RoutinesActivity ToolsActivity SkillsActivity OnPhoneActivity AddConnectionActivity BackgroundActivity OtherDevicesActivity CheckActivity; do
    open $a; shot $lang-$a
    adb shell input keyevent KEYCODE_BACK
  done
  # the bubble over another app, and its panel
  adb shell settings put secure enabled_accessibility_services "$PKG/$CLS.BuddyService"
  adb shell settings put secure accessibility_enabled 1
  sleep 5
  adb shell am start -W -a android.settings.SETTINGS >/dev/null; shot $lang-bubble
  adb logcat -d -b crash > "$OUT/$lang-crash.txt"
  adb shell settings put secure enabled_accessibility_services '""'
  adb shell am force-stop com.android.settings
done
