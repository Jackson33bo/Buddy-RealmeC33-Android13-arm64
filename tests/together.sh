#!/usr/bin/env bash
# Vexa beside an app with the old id (app.buddy.assistant): Buddy, or Vexa 2.13.17 and older. Both installed, both
# running, neither ends the other. With "move", the old one is a Vexa: its backup is restored in the new one, by its buttons.
# Usage: tests/together.sh <new vexa apk> <other apk> <output dir> [move]. Needs adb root.
set -uo pipefail
NEW=$1 OLD=$2 OUT=$3 MOVE=${4:-}
CLS=app.buddy.assistant A=app.vexa.assistant B=app.buddy.assistant FAILS=0
mkdir -p "$OUT"
adb() { timeout -k 5 "${LONG:-60}" adb "$@"; }
check() { if [[ $1 == 0 ]]; then echo "RESULT ok   $2"; else echo "RESULT FAIL $2"; FAILS=$((FAILS + 1)); fi; }
shot() { # a picture, and its words in the log
  adb exec-out screencap -p > "$OUT/$1.png"
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
  echo "SCREEN $1: $(adb exec-out cat /sdcard/u.xml | grep -oE '(text|content-desc)="[^"]+"' | cut -d'"' -f2 | cut -c1-90 | paste -sd'|')"
}
at() { # where the thing whose text matches $1 is
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
  adb exec-out cat /sdcard/u.xml | python3 -c '
import re, sys, xml.etree.ElementTree as E
f = [n for n in E.fromstring(sys.stdin.buffer.read()).iter("node") if re.search(sys.argv[1], n.get("text"))]
if f:
    a, b, c, d = map(int, re.findall(r"\d+", f[-1].get("bounds"))); print((a + c) // 2, (b + d) // 2)' "$1" 2>/dev/null
}
tap() { local p; for _ in 1 2 3 4 5 6; do p=$(at "$1"); [[ -n $p ]] && { adb shell input tap $p; return 0; }; sleep 2; done; echo "nothing to tap: $1"; return 1; }
listens() { for _ in $(seq 30); do adb shell cat /proc/net/tcp /proc/net/tcp6 | grep -qiE ":$(printf %04X "$1") [0-9A-F:]+ 0A" && return 0; sleep 2; done; return 1; }

adb wait-for-device; adb root; sleep 3
LONG=300 adb install -r -g "$OLD" >/dev/null; check $? "the app with the old id installs"
if [[ -n $MOVE ]]; then # something to move: a chat and a setting
  adb shell am start -W -n $B/$CLS.MainActivity >/dev/null; sleep 5; adb shell am force-stop $B
  adb shell "cat > /data/local/tmp/c.json" <<'J'
{"id":"abc123def456","backend":"opencode","title":"Mudanza","updated":1798733818924,"messages":[{"k":"USER","t":"hola de la app vieja"},{"k":"BUDDY","t":"hola"}],"apps":[]}
J
  adb shell "cat > /data/local/tmp/p.xml" <<'J'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><boolean name="onboarded" value="true" /><string name="backend">opencode</string><string name="token">old-token</string></map>
J
  adb shell "d=/data/data/$B; o=\$(stat -c %u:%g \$d); mkdir -p \$d/files/chats \$d/shared_prefs; cp /data/local/tmp/c.json \$d/files/chats/abc123def456.json; cp /data/local/tmp/p.xml \$d/shared_prefs/buddy.xml; chown -R \$o \$d/files/chats \$d/shared_prefs; restorecon -R \$d"
  adb shell am start -W -n $B/$CLS.BackupActivity >/dev/null; sleep 3
  tap '^Back up now$'; sleep 12; shot 1-backup
  made=$(adb shell ls -l /sdcard/Download/Buddy 2>&1); echo "SCREEN files: $made"
  grep -q 'buddy-backup.*zip' <<<"$made"; check $? "the old Vexa makes a backup"
fi
LONG=300 adb install -r -g "$NEW"; check $? "Vexa installs beside it"
[[ $(adb shell pm list packages | tr -d '\r' | grep -cxE "package:($A|$B)") == 2 ]]; check $? "both are installed"
adb logcat -c
if [[ -n $MOVE ]]; then
  adb shell am start -W -n $A/$CLS.MainActivity >/dev/null; sleep 5
  adb shell am start -W -n $A/$CLS.BackupActivity >/dev/null; sleep 3
  tap '^Restore from a backup$'; sleep 5; shot 2-picker
  tap '^buddy-backup'; sleep 4; shot 3-confirm
  tap '^Restore from a backup$'; sleep 10; shot 4-restored
  adb shell cat /data/data/$A/files/chats/abc123def456.json | grep -q 'hola de la app vieja'; check $? "its chat is in the new Vexa"
  p=$(adb shell cat /data/data/$A/shared_prefs/buddy.xml)
  grep -q 'name="onboarded" value="true"' <<<"$p" && ! grep -q old-token <<<"$p"; check $? "its settings too, but not its key"
  adb shell am start -W -n $A/$CLS.MainActivity >/dev/null; sleep 5; shot 5-chats
  [[ -n $(at '^Mudanza$') ]]; check $? "the chat shows in the list"
fi
adb shell settings put secure enabled_accessibility_services "$A/$CLS.BuddyService:$B/$CLS.BuddyService"
adb shell settings put secure accessibility_enabled 1
listens 8865; check $? "Vexa's tools answer on its own port"
listens 8765; check $? "the other's on its own"
sleep 10
[[ -n $(adb shell pidof $A) && -n $(adb shell pidof $B) ]]; check $? "both run at once"
! adb logcat -d | grep -A8 'FATAL EXCEPTION' | grep -A8 "Process: $A"; check $? "Vexa doesn't crash"
# each one's background helper is ended by its class's name: Vexa's must not look like the other's, nor the reverse
apk=$(adb shell pm path $A | head -1 | cut -d: -f2 | tr -d '\r')
other=$(adb shell pm path $B | head -1 | cut -d: -f2 | tr -d '\r')
LONG=20 adb shell "su 2000 sh -c 'CLASSPATH=$other setsid app_process / $CLS.Shell 8771 t >/dev/null 2>&1 & CLASSPATH=$apk setsid app_process / $CLS.VexaShell 8871 t >/data/local/tmp/h.log 2>&1 & sleep 6'"
listens 8871; check $? "Vexa's helper starts"
adb shell cat /data/local/tmp/h.log | head -5
adb shell "pkill -f '^app_process.*assistant.Shell'"; sleep 1
adb shell pgrep -f assistant.VexaShell >/dev/null; check $? "Buddy ending its helper leaves Vexa's"
adb shell pm list packages | grep -i buddy; shot 6-both
echo "RESULT $FAILS failed"; exit $((FAILS > 0))
