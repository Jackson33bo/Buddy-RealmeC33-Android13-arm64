#!/usr/bin/env bash
# Vexa's own Linux and the real OpenCode in it, on an emulator, with a stand-in model on the runner: a cold start, one
# begun while the user talks, a task learned and done again without the agent, and one whose way no longer fits.
# Usage: tests/agents.sh app.apk
set -uo pipefail
PKG=app.vexa.assistant CLS=app.buddy.assistant FAILS=0
check() { if [[ $1 == 0 ]]; then echo "RESULT ok   $2"; else echo "RESULT FAIL $2"; FAILS=$((FAILS + 1)); fi; }
logs() { adb logcat -d -v brief; }
await() { for _ in $(seq "$2"); do logs | grep -qE "$1" && return 0; sleep 1; done; return 1; }
# (right after the boot adb still drops now and then, and "root" restarts it)
up() { for _ in $(seq 60); do [[ $(timeout 10 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r') == 1 ]] && return 0; sleep 2; done; return 1; }
up; for _ in 1 2 3 4 5; do adb root && break; sleep 3; done; sleep 3; up
adb shell wm size 720x1600; adb shell wm density 320
adb install -r -g "$1" || { echo "RESULT FAIL APK installs"; exit 1; }
adb logcat -G 8M
service() { # Vexa's accessibility service on, and really running (just after the boot it can take a while)
  local n
  for n in $(seq 40); do
    adb shell dumpsys accessibility | grep -E "Bound services:|Service\[label" | grep -qi buddy && return 0
    if ((n % 10 == 1)); then
      adb shell settings put secure enabled_accessibility_services none
      adb shell settings put secure enabled_accessibility_services "$PKG/$CLS.BuddyService"
      adb shell settings put secure accessibility_enabled 1
    fi
    sleep 3
  done
  return 1
}
service
check $? "Vexa's accessibility service runs"
sleep 5; adb shell input keyevent KEYCODE_HOME
python3 "$(dirname "$0")/stand_in_model.py" 8099 > stand-in.txt 2>&1 &
trap 'kill %1' EXIT
for try in 1 2 3; do # (the emulator's network is flaky in its first minutes)
  adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --ez install true >/dev/null
  # (it says how it goes every 5 s: with not a word in 40 s it hasn't begun)
  await "BuddyEye.*opencode: " 40 && await "BuddyEye.*install over" 600
  logs | grep -q "install over, signed in true" && break
  logs | grep "BuddyEye" | tail -3 | cut -c1-400 | sed "s/^/RESULT info install try $try: /"
  adb shell dumpsys activity activities | grep -m1 -E "ResumedActivity" | sed "s/^/RESULT info in front: /"
  adb shell input keyevent KEYCODE_BACK; sleep 15 # (the next try opens it anew)
done
logs | grep -q "install over, signed in true"
check $? "Vexa installs its Linux and OpenCode"
[[ $FAILS == 0 ]] || { echo "RESULT failures=$FAILS"; exit 1; }
adb shell free -m | sed -n 2p | sed "s/^/RESULT info memory: /"
go() { # go <name> <seconds to look on> <what is said> [more extras]
  local name=$1 secs=$2 said=$3; shift 3
  adb shell am force-stop com.android.settings; adb shell input keyevent KEYCODE_HOME; sleep 2; adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --es direct http://10.0.2.2:8099/v1 --ez linux true --ei for $((secs * 1000)) --es say "'$said'" "$@" >/dev/null
  await "BuddyEye.*check done" $((secs + 30))
  logs | grep -E "BuddyPerf|BuddyReady|BuddyLearned|BuddyEye|Buddy  .*helper" | cut -c1-330 | sed "s/^/RESULT info agent $name: /"
}
go cold 45 "entra en Conexiones"
logs | grep -q "chat BUDDY: Listo, estoy en Conexiones"
check $? "OpenCode in Vexa's Linux works the phone"
logs | grep -q "opencode: first answer after .*, lite"
check $? "an order for the phone runs in lite mode by itself"
go plan 45 "entra en Ajustes, plan largo"
logs | grep -q "chat BUDDY: Listo, plan hecho"
check $? "OpenCode does a whole plan with one question"
grep "plan said" stand-in.txt | cut -c1-900 | sed "s/^/RESULT info /"
go learn 65 "entra en Conexiones" --es talk x --ei gap 20000 --ez ways true
logs | grep -q "the agent was started while the user talked"
check $? "OpenCode starts while the user talks"
logs | grep -q "chat BUDDY: Listo, estoy en Conexiones"
check $? "and does what was said"
logs | grep -q "learned a way of 3 steps"
check $? "a task of an agent in Linux is learned"
go again 25 "entra en Conexiones" --ez ways true
logs | grep -q "by a learned way, without the agent" && ! logs | grep -q "opencode: first answer.*first answer"
check $? "it is done again without the agent"
go spoilt 50 "entra en Conexiones" --ez ways true --es spoil "'Connection preferences'"
logs | grep -q "a learned way didn't fit" && logs | grep -q "chat BUDDY: Listo, estoy en Conexiones"
check $? "when it no longer fits the agent goes on"
sleep 3
LEFT=$(adb shell ps -A -o ARGS | grep -c "[o]pencode")
[[ $LEFT == 0 ]]
check $? "nothing of OpenCode is left running ($LEFT)"
adb shell tail -n 25 /data/data/$PKG/cache/helper.log | cut -c1-300 | sed "s/^/RESULT info helper: /"
cut -c1-200 stand-in.txt | sed "s/^/RESULT info service: /"
! logs | grep -q "FATAL EXCEPTION"
check $? "no crashes"
echo "RESULT failures=$FAILS"
exit $((FAILS > 0))
