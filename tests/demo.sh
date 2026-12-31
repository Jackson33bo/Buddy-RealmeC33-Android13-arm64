#!/usr/bin/env bash
# Films Vexa doing real orders on an emulator: the released APK, its own Linux, OpenCode with its default free model.
# Nothing is staged: what the model does is what the video shows, and Android is asked afterwards whether it was done.
# Usage: tests/demo.sh <x86_64 apk> <output dir>. Needs adb root.
set -uo pipefail
APK=$1 OUT=$2 PKG=app.buddy.assistant
mkdir -p "$OUT"
up() { for _ in $(seq 60); do [[ $(timeout 10 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r') == 1 ]] && return 0; sleep 2; done; return 1; }
up; for _ in 1 2 3 4 5; do adb root && break; sleep 3; done; sleep 3; up
adb shell wm size 720x1600; adb shell wm density 300
adb shell settings put system screen_off_timeout 1800000
adb install -r -g "$APK" || exit 1
adb logcat -G 8M
adb shell cmd locale set-app-locales $PKG --locales es
adb shell "mkdir -p /data/data/$PKG/shared_prefs; cat > /data/data/$PKG/shared_prefs/buddy.xml" <<X
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><boolean name="onboarded" value="true" /><string name="backend">opencode</string></map>
X
adb shell "chown -R \$(stat -c %u:%g /data/data/$PKG) /data/data/$PKG/shared_prefs; restorecon -R /data/data/$PKG/shared_prefs"
for n in $(seq 40); do
  adb shell dumpsys accessibility | grep -E "Bound services:|Service\[label" | grep -qiE "vexa|buddy" && break
  if ((n % 10 == 1)); then
    adb shell settings put secure enabled_accessibility_services none
    adb shell settings put secure enabled_accessibility_services "$PKG/$PKG.BuddyService"
    adb shell settings put secure accessibility_enabled 1
  fi
  sleep 3
done
adb shell dumpsys accessibility | grep -E "Bound services:" | cut -c1-200
for try in 1 2 3; do
  adb logcat -c
  adb shell am start -n $PKG/.VisionCheckActivity --ez install true >/dev/null
  for _ in $(seq 300); do adb logcat -d -v brief | grep -q "BuddyEye.*install over" && break; sleep 2; done
  adb logcat -d -v brief | grep -q "install over, signed in true" && break
  adb logcat -d -v brief | grep BuddyEye | tail -3
  adb shell input keyevent KEYCODE_BACK; sleep 15
done
adb logcat -d -v brief | grep -q "install over, signed in true" || { echo "DEMO no OpenCode"; exit 1; }
adb shell settings put global sysui_demo_allowed 1
demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null; }
demo enter; demo battery -e level 100 -e plugged false; demo network -e wifi show -e level 4 -e fully true; demo notifications -e visible false

tap() { # the first thing whose text or description matches $1
  local at
  for _ in 1 2 3 4 5; do
    adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
    at=$(adb exec-out cat /sdcard/u.xml | python3 -c '
import re, sys, xml.etree.ElementTree as E
for n in E.fromstring(sys.stdin.buffer.read()).iter("node"):
    if re.search(sys.argv[1], n.get("text")) or re.search(sys.argv[1], n.get("content-desc")):
        a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds"))); print((a + c) // 2, (b + d) // 2); break' "$1" 2>/dev/null)
    [[ -n $at ]] && { adb shell input tap $at; return 0; }
    sleep 2
  done
  echo "DEMO nothing to tap: $1"; adb exec-out cat /sdcard/u.xml | grep -oE '(text|content-desc)="[^"]+"' | head -40
  return 1
}
film() { # film <name> <seconds> <the order>
  local name=$1 secs=$2 say=$3
  adb shell input keyevent KEYCODE_HOME; sleep 2; adb logcat -c
  adb shell am start -W -n $PKG/.ShareActivity -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'$say'" >/dev/null
  sleep 3; tap 'OpenCode'; sleep 4
  adb shell screenrecord --bit-rate 5000000 --time-limit "$secs" /sdcard/$name.mp4 & local rec=$!
  sleep 3; tap '^Enviar$'
  wait $rec; sleep 1
  adb pull /sdcard/$name.mp4 "$OUT/$name.mp4" >/dev/null
  adb exec-out screencap -p > "$OUT/$name-end.png"
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; echo "DEMO $name last screen:"; adb exec-out cat /sdcard/u.xml | grep -oE 'text="[^"]+"' | head -40
  echo "DEMO $name log:"; adb logcat -d -v time | grep -E "Buddy" | cut -c1-260 | tail -60
}
film alarma 175 "Abre el Reloj y pon una alarma a las 7:30 con la etiqueta Gimnasio"
echo "DEMO proof alarm:"; adb shell dumpsys alarm | grep -iE "Next alarm clock|deskclock" | head -8
adb shell settings get system next_alarm_formatted
adb shell cmd uimode night no
film oscuro 175 "Activa el tema oscuro en los Ajustes y luego dime que version de Android tengo"
echo "DEMO proof dark:"; adb shell cmd uimode night; adb shell getprop ro.build.version.release
