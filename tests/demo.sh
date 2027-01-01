#!/usr/bin/env bash
# Films Vexa doing real orders on an emulator: the released APK, its own Linux, OpenCode with its default free model.
# Nothing is staged: what the model does is what the video shows, and Android is asked afterwards whether it was done.
# Usage: tests/demo.sh <x86_64 apk> <output dir>. Needs adb root. With ORDER, it films that order alone.
set -uo pipefail
APK=$1 OUT=$2 PKG=app.vexa.assistant CLS=app.buddy.assistant
mkdir -p "$OUT"
# (an emulator that stops answering must not hold the whole job: no call takes longer than this)
adb() { timeout -k 5 "${LONG:-60}" adb "$@"; }
up() { for _ in $(seq 60); do [[ $(timeout 10 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r') == 1 ]] && return 0; sleep 2; done; return 1; }
up; for _ in 1 2 3 4 5; do adb root && break; sleep 3; done; sleep 3; up
adb shell wm size 720x1600; adb shell wm density 300
adb shell "setprop persist.sys.locale es-ES; setprop sys.boot_completed 0; stop; start"; sleep 15; up; sleep 15 # the phone in Spanish
adb shell getprop persist.sys.locale
adb shell settings put system screen_off_timeout 1800000
LONG=300 adb install -r -g "$APK" || exit 1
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
    adb shell settings put secure enabled_accessibility_services "$PKG/$CLS.BuddyService"
    adb shell settings put secure accessibility_enabled 1
  fi
  sleep 3
done
adb shell dumpsys accessibility | grep -E "Bound services:" | cut -c1-200
for try in 1 2 3; do
  adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --ez install true >/dev/null
  for _ in $(seq 300); do adb logcat -d -v brief | grep -q "BuddyEye.*install over" && break; sleep 2; done
  adb logcat -d -v brief | grep -q "install over, signed in true" && break
  adb logcat -d -v brief | grep BuddyEye | tail -3
  adb shell input keyevent KEYCODE_BACK; sleep 15
done
adb logcat -d -v brief | grep -q "install over, signed in true" || { echo "DEMO no OpenCode"; exit 1; }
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
CHATS=/data/data/$PKG/files/chats
newest() { adb shell "ls -t $CHATS/*.json | head -1" | tr -d '\r'; }
film() { # film <name> <seconds at most> <the order>: until Vexa has answered, its approval cards approved as the user would
  local name=$1 end=$((SECONDS + $2)) say=$3 rec chat state last="" since=$SECONDS at n=0
  adb shell am force-stop com.android.settings; adb shell am force-stop com.google.android.deskclock
  adb shell input keyevent KEYCODE_HOME; sleep 2; adb logcat -c
  adb shell am start -W -n $PKG/$CLS.ShareActivity -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "'$say'" >/dev/null
  sleep 3; tap 'OpenCode'; sleep 8
  rm -f stop; (for i in 1 2 3; do [[ -f stop ]] || LONG=185 adb shell screenrecord --bit-rate 5000000 --time-limit 175 /sdcard/$name-$i.mp4; done) & rec=$!
  sleep 3; adb shell input tap 634 1531 # Send
  sleep 5; chat=$(newest); echo "DEMO $name chat $chat ($(date +%T))"
  while ((SECONDS < end)); do
    adb exec-out screencap > screen.raw
    at=$(python3 tests/approve_card.py < screen.raw)
    if [[ -n $at ]]; then
      n=$((n + 1)); adb exec-out screencap -p > "$OUT/$name-card$n.png"
      sleep 1; echo "DEMO $name approves at $at"; adb shell input tap $at; sleep 2; since=$SECONDS
    fi
    state=$(adb exec-out cat "$chat" | md5sum)
    [[ $state != "$last" ]] && { last=$state; since=$SECONDS; }
    ((SECONDS - since > ${IDLE:-30})) && break
    sleep 1
  done
  adb shell am start -W -n $PKG/$CLS.ChatActivity --es id "$(basename "$chat" .json)" | grep -iE "error|status"; sleep 3; adb shell input swipe 360 1000 360 900 300; sleep 5; adb shell input swipe 360 900 360 1000 300; sleep 1 # what it answered
  touch stop; adb shell pkill -INT screenrecord; wait $rec; sleep 2
  for i in 1 2 3; do LONG=120 adb pull /sdcard/$name-$i.mp4 "$OUT/" >/dev/null 2>&1; done
  adb exec-out screencap -p > "$OUT/$name-end.png"
  echo "DEMO $name chat:"; adb exec-out cat "$chat" | cut -c1-6000; echo
  adb shell "tail -c 1500 \$(ls -t \$(find /data/data/$PKG/files/linux/alpine -name last-error.log) | head -1)"
  adb logcat -d -v time | grep -E "Buddy" | cut -c1-260 | tail -40
}
adb shell cmd uimode night no
if [[ -n ${ORDER:-} ]]; then
  ORDER=$(tr -d "'\\\\" <<<"$ORDER" | tr '\n' ' ') # (it goes to the phone's shell between quotes)
  IDLE=75 film pedido 480 "${ORDER:0:500}"
  adb exec-out cat "$(newest)" > chat.json
  exit 0
fi
film alarma 420 "Abre el Reloj y pon una alarma a las 7:30 con la etiqueta Gimnasio"
echo "DEMO proof alarm:"; adb shell settings get system next_alarm_formatted; adb shell dumpsys alarm | grep -iA3 "Next alarm clock" | head -8
film oscuro 420 "Activa el tema oscuro en los Ajustes y luego dime que version de Android tengo"
echo "DEMO proof dark:"; adb shell cmd uimode night; adb shell getprop ro.build.version.release
adb shell cmd uimode night no
film contacto 420 "Crea en Contactos un contacto llamado Sam con el telefono 555 0100 y guardalo"
echo "DEMO proof contact:"; adb shell content query --uri content://com.android.contacts/data/phones --projection display_name:data1
