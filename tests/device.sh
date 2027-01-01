#!/usr/bin/env bash
# Runs the APK on an emulator (Android 13 x86_64 build, or the arm64 APK on the Android 11 image) and works the real panel with
# adb touches: capture, Vision, Mouse, rotation, a killed process and RECONNECT. Needs adb root and ImageMagick.
# Usage: tests/device.sh <apk> <output dir>
set -uo pipefail
APK=$1
OUT=$2
PKG=app.vexa.assistant CLS=app.buddy.assistant
mkdir -p "$OUT"
FAILS=0
check() { if [[ $1 == 0 ]]; then echo "RESULT ok   $2"; else echo "RESULT FAIL $2"; FAILS=$((FAILS + 1)); fi; }
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
logs() { adb logcat -d -v brief; }
# waits up to $2 seconds for a log line matching $1
await() { for _ in $(seq "$2"); do logs | grep -qE "$1" && return 0; sleep 1; done; return 1; }
control() { logs | grep -E "control $1 [0-9]+ [0-9]+" | tail -1 | sed -E "s/.*control $1 ([0-9]+) ([0-9]+).*/\1 \2/"; }
tap() { local at; at=$(control "$1"); [[ -n $at ]] || { echo "no control $1"; return 1; }; adb shell input tap $at; }
enable_service() {
  adb shell settings put secure enabled_accessibility_services "$PKG/$CLS.BuddyService"
  adb shell settings put secure accessibility_enabled 1
}

adb wait-for-device
adb root && sleep 3
adb shell getprop ro.build.version.release
adb shell getprop ro.product.cpu.abilist
adb shell wm size 720x1600
adb shell wm density 320
adb install -r "$APK"
if [[ $? != 0 ]]; then
  echo "RESULT FAIL APK installs"
  exit 1
fi
echo "RESULT ok   APK installs"
adb shell appops set $PKG PROJECT_MEDIA allow # the capture consent dialog answers itself
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
adb shell setprop log.tag.BuddyPanel DEBUG
adb logcat -G 8M
adb logcat -c
enable_service
sleep 8
adb shell input keyevent KEYCODE_HOME # (the first-run guide)
sleep 2
adb shell am start -W -a android.settings.SETTINGS >/dev/null
sleep 3
await "control pill" 20
check $? "floating panel shows as a pill"
shot 1-pill

tap pill
await "control connect" 15
check $? "panel opens"
tap connect
await "BuddyCapture.*state CONNECTED" 20
check $? "MediaProjection connects"
adb shell dumpsys activity services $PKG | grep -q "isForeground=true"
check $? "capture runs as a foreground service"
sleep 2
shot 2-connected
tap minimize; sleep 1; tap pill; sleep 2

pss() { adb shell dumpsys meminfo $PKG | grep -E "TOTAL PSS|TOTAL:" | head -1 | awk '{print $1" "$2" "$3}'; }
# the newest log line matching $1, with its time: comparing it tells a new one (counting lines doesn't, old ones drop out)
last() { adb logcat -d -v time | grep -E "$1" | tail -1; }
# waits up to $3 seconds for a line matching $1 that isn't $2
newer() { local now; for _ in $(seq "$3"); do now=$(last "$1"); [[ -n $now && $now != "$2" ]] && return 0; sleep 1; done; return 1; }
# taps Analyze and waits for one more result that found some text
scan() {
  local before; before=$(last "BuddyVision.*screen:")
  tap scan
  newer "BuddyVision.*screen:" "$before" 60 && last "BuddyVision.*screen:" | grep -qE "screen: [1-9]"
}

if [[ -n ${SKIP_VISION:-} ]]; then
  echo "RESULT skip Buddy Vision: the ARM translator of this image lacks a NEON instruction (tested on real ARM64 instead)"
else
  PID=$(adb shell pidof $PKG)
  scan
  check $? "Buddy Vision reads texts on the real screen"
  [[ $(adb shell pidof $PKG) == "$PID" ]]
  check $? "same process after the scan (no crash)"
  echo "RESULT info memory right after a scan: $(pss) KB"
  sleep 1
  shot 3-vision
  sleep 55 # surface detached after 10 s, OCR engine freed after 45 s
  echo "RESULT info memory after 55 s idle: $(pss) KB"
  tap minimize; sleep 1; tap pill; sleep 2
  scan
  check $? "Vision works again after the idle release"
fi

# Mouse: the pointer starts in the middle; a click from the pad's tap, then a drag
tap drag; sleep 1
at=($(control drag))
pad_x=${at[0]}
pad_y=$((at[1] - 266)) # the pad's centre: 133 dp above the last row, at density 320
adb shell input swipe $pad_x $((pad_y + 40)) $pad_x $((pad_y - 40)) 500
sleep 1
tap drag
await "BuddyMouse.*drag at .* done" 15
check $? "mouse drag"
sleep 2
shot 4-drag
adb shell input tap $pad_x $pad_y
await "BuddyMouse.*gesture at .* done" 15
check $? "mouse click"
sleep 2
shot 5-click
for kind in double long; do
  before=$(last "BuddyMouse.*gesture at .* done")
  tap $kind
  newer "BuddyMouse.*gesture at .* done" "$before" 10
  check $? "mouse $kind click"
done

# rotation: the capture follows the screen
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1
sleep 4
shot 6-landscape
if [[ -z ${SKIP_VISION:-} ]]; then
  # Local wake phrase: check that its model loads and the emulator does not silence its microphone.
  adb shell pm grant $PKG android.permission.RECORD_AUDIO
  adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --ez wake true >/dev/null
  await "BuddyWake.*ready" 60
  check $? "local wake-word model loads"
  await "BuddyWake.*listening, silenced=false" 30
  check $? "wake-word microphone is not silenced"
  logs | grep -E "BuddyWake" | head -20 | cut -c1-300 | sed "s/^/RESULT info wake: /"
  pss | sed "s/^/RESULT info memory with the wake word: /"
  adb shell am start -W -S -a android.settings.SETTINGS >/dev/null # a screen with plenty to read
  sleep 3
  at=($(control drag))
  [[ ${at[1]:-9999} -lt 700 ]]
  check $? "the whole panel fits in landscape (last row at y=${at[1]:-?} of 720)"
  scan
  found=$?
  line=$(last "BuddyVision.*screen:")
  echo "RESULT info after rotating (scan status $found): ${line#*screen: }"
  [[ $found == 0 && $line == *"capture 1600x720"* ]]
  check $? "capture and Vision follow a rotation"
  shot 6b-landscape-scan
fi
adb shell settings put system user_rotation 0
sleep 4

# Android ends the projection (IMediaProjectionManager.stopActiveProjection on API 33)
adb shell service call media_projection 5 >/dev/null
await "BuddyCapture.*state DISCONNECTED" 15
check $? "a stopped projection is detected"
sleep 2
shot 7-disconnected
tap minimize; sleep 1; tap pill; sleep 2
before=$(last "BuddyCapture.*state CONNECTED")
tap connect
newer "BuddyCapture.*state CONNECTED" "$before" 20
check $? "RECONNECT brings capture back"
shot 8-reconnected

# Looking at the screen, through the app: the local model is downloaded and checksummed by the app itself, then
# describes the Settings screen behind it and watches it.
if [[ -n ${TEST_EYE:-} ]]; then
  adb shell am start -W -a android.settings.SETTINGS >/dev/null
  sleep 2
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --ez download true >/dev/null
  await "BuddyEye.*check download: installed" 600
  check $? "the app downloads and verifies the local vision model"
  # memory while the model loads and answers: the highest of many readings
  peak=0
  for _ in $(seq 360); do
    now=$(adb shell dumpsys meminfo $PKG | grep -E "TOTAL PSS|TOTAL:" | head -1 | grep -oE "[0-9]+" | head -1)
    (( ${now:-0} > peak )) && peak=$now
    logs | grep -qE "BuddyEye.*check done" && break
    sleep 0.5
  done
  echo "RESULT info peak memory during screen analysis: $peak KB PSS"
  await "BuddyEye.*check done" 30
  check $? "screen analysis finishes"
  sleep 10
  echo "RESULT info memory 10 s after, model still loaded: $(pss) KB"
  sleep 100
  echo "RESULT info memory after the model is freed: $(pss) KB"
  logs | grep -E "BuddyEye|BuddyFlorence|BuddyNanoDet" | cut -c1-400
  logs | grep -qE "BuddyEye.*check: Visual description \[Florence-2"
  check $? "Florence-2 describes the screen on the device"
  sleep 3
  shot 8b-eye
  adb shell input keyevent KEYCODE_BACK
  adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --ei watch 6 >/dev/null
  await "BuddyEye.*check done" 180
  check $? "watching the screen finishes"
  logs | grep -qE "BuddyEye.*check: Watched 6 s"
  check $? "watch reports representative frames"
  logs | grep -E "BuddyEye" | cut -c1-400
  # Gemini chosen with a key Google turns down: the real address is reached, and the local model still answers
  adb shell input keyevent KEYCODE_BACK
  adb shell am start -W -a android.settings.SETTINGS >/dev/null
  adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --es gemini not-a-real-key >/dev/null
  await "BuddyEye.*check done" 180
  check $? "screen analysis with Gemini chosen finishes"
  logs | grep -qE "BuddyEye.*vision provider: HTTP 400: API key not valid"
  check $? "the Gemini API is reached and its refusal is reported"
  logs | grep -qE "BuddyEye.*check: Visual description \[Florence-2"
  check $? "the local model answers when Gemini fails"
  logs | grep -E "BuddyEye" | cut -c1-400
  adb shell input keyevent KEYCODE_BACK
  adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --es gemini '""' >/dev/null
  await "BuddyEye.*check done" 180
  # an action's result brings the screen with it
  adb shell input keyevent KEYCODE_HOME
  adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --es open Settings >/dev/null
  await "BuddyEye.*check done" 60
  logs | grep -qE "BuddyEye.*open: Opened Settings"
  check $? "open_app opens the app"
  logs | grep -qE "BuddyEye.*open: The screen now"
  check $? "open_app returns the screen, without another read_screen"
  logs | grep -E "BuddyEye" | head -30 | cut -c1-300
  # how much shorter the screen is told than with a line for every element, and how it reads
  adb shell setprop log.tag.BuddyRows DEBUG
  for APP in Settings Clock Contacts Chrome Calendar; do
    adb shell input keyevent KEYCODE_HOME
    adb logcat -c
    adb shell am start -n $PKG/$CLS.VisionCheckActivity --es open $APP >/dev/null
    await "BuddyEye.*check done" 60
    logs | grep "BuddyRows" | tail -1 | sed "s/.*BuddyRows[^:]*: */RESULT info screen of $APP, characters before and now: /"
    logs | grep "BuddyEye.*open:" | cut -c1-240 | head -45
  done
  # "open X" typed by the user opens the app at once, with or without a model to ask
  adb shell input keyevent KEYCODE_HOME
  adb shell am force-stop com.android.settings
  adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --es say "'abre Settings'" >/dev/null
  await "BuddyQuickOpen.*opened com.android.settings" 30
  check $? "a message asking to open an app opens it at once"
  await "BuddyEye.*check done" 30
  logs | grep -E "BuddyEye|BuddyQuickOpen" | cut -c1-300
  # simple orders are done by Vexa itself: no agent, and how long that takes
  adb shell cmd media_session volume --stream 3 --set 3 >/dev/null 2>&1
  adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --es say "'sube el volumen al 100'" >/dev/null
  await "BuddyPerf.*done here in" 30
  check $? "a simple order is done without an agent"
  await "BuddyEye.*check done" 30
  logs | grep "done here in" | sed "s/^/RESULT info volume order: /"
  VOL=$(adb shell cmd media_session volume --stream 3 --get 2>/dev/null | tr -d '\r')
  echo "RESULT info volume now: $VOL"
  echo "$VOL" | grep -qE "volume is 15 in range"
  check $? "the volume order really changed the volume"
  # the corrector for dictated text, on Android's own regular expressions
  adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --ez spelling true >/dev/null
  await "BuddyEye.*spelling wrong=0 " 30
  check $? "dictated text is corrected"
  logs | grep "spelling" | cut -c1-200 | sed "s/^/RESULT info /"
  # the direct engine: a chat on a service works the phone with no Linux installed (a stand-in service on the runner)
  python3 "$(dirname "$0")/stand_in_model.py" 8099 > "$OUT/stand-in.txt" 2>&1 &
  STAND_IN=$!
  for i in $(seq 50); do curl -s -o /dev/null http://127.0.0.1:8099/ && break; sleep 0.2; done
  adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --es direct http://10.0.2.2:8099/v1 --es say "'entra en Ajustes y mira la pantalla'" >/dev/null
  await "BuddyEye.*check done" 90
  logs | grep -q "linux installed: false"
  check $? "the direct engine is tried on a phone without Linux"
  logs | grep -q "chat BUDDY: Listo, estoy en Ajustes"
  check $? "a chat on a service works the phone without Linux"
  logs | grep -E "BuddyPerf.*(direct|parts of)|BuddyEye.*chat |BuddyDirect" | cut -c1-200 | sed "s/^/RESULT info /"
  # the next step thought out while the phone does this one: the same task without it and with it
  for think in false true; do
    adb shell am force-stop com.android.settings; adb shell input keyevent KEYCODE_HOME; sleep 2; adb logcat -c
    adb shell am start -n $PKG/$CLS.VisionCheckActivity --es direct http://10.0.2.2:8099/v1 --ez think $think --es say "'entra en Conexiones'" >/dev/null
    await "BuddyEye.*check done" 60
    logs | grep -q "chat BUDDY: Listo, estoy en Conexiones"
    check $? "a task of several steps is done (thinking ahead: $think)"
    if $think; then
      logs | grep -qE "BuddyPerf.*direct: .* [1-9][0-9]* right"
      check $? "steps thought out ahead are used"
    else
      logs | grep -q "BuddyPerf.*direct: .* 0 thought ahead"
      check $? "nothing is thought ahead with the switch off"
    fi
    logs | grep -E "BuddyPerf.*direct|BuddyEye.*chat |BuddyDirect" | cut -c1-200 | sed "s/^/RESULT info think $think: /"
  done
  # the whole task as one plan: the same way as "Conexiones", then one with branches, a row further down and a shortcut
  # (the emulator comes without animations; a phone has them: "corto" once more with them, to see what they cost)
  for plan in corto largo animado; do
    if [[ $plan == animado ]]; then
      for k in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $k 1; done
    fi
    adb shell am force-stop com.android.settings; adb shell input keyevent KEYCODE_HOME; sleep 2; adb logcat -c
    adb shell am start -n $PKG/$CLS.VisionCheckActivity --es direct http://10.0.2.2:8099/v1 --es say "'entra en Ajustes, plan ${plan/animado/corto}'" >/dev/null
    await "BuddyEye.*check done" 60
    logs | grep -q "chat BUDDY: Listo, plan hecho"
    check $? "a whole plan is done with one question ($plan)"
    logs | grep -E "BuddyPerf.*(direct|parts of)|BuddyEye.*chat |BuddyDirect" | cut -c1-900 | sed "s/^/RESULT info plan $plan: /"
  done
  for k in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $k 0; done
  grep "plan said" "$OUT/stand-in.txt" | cut -c1-900 | sed "s/^/RESULT info /"
  # corrected by voice while it works: during a plan (Vexa does it itself), while the model thinks, and "para"
  for way in plan lenta para; do
    case $way in
      plan) said="una tarea corregible"; fix="6000|no|ahi no|vuelve";;
      lenta) said="una tarea corregible lenta"; fix="2500|no|eso no|mejor el wifi";;
      para) said="una tarea corregible lenta"; fix="2500|no|para";;
    esac
    adb shell am force-stop com.android.settings; adb shell input keyevent KEYCODE_HOME; sleep 2; adb logcat -c
    adb shell am start -n $PKG/$CLS.VisionCheckActivity --es direct http://10.0.2.2:8099/v1 --ei for 15000 --es fix "'$fix'" --es say "'$said'" >/dev/null
    await "BuddyEye.*check done" 40
    case $way in
      plan) logs | grep -q "BuddyCorrect.*LOCAL atras done"; check $? "what the user says while it works is done at once"
        logs | grep -q "chat BUDDY: Listo, corregido"; check $? "and its agent goes on from there";;
      lenta) logs | grep -q "chat BUDDY: Listo, corregido" && ! logs | grep -q "direct step open_app"; check $? "a correction goes before the step it was thinking out";;
      para) logs | grep -q "BuddyCorrect.*stopped by voice" && ! logs | grep -q "chat BUDDY"; check $? "it stops by voice";;
    esac
    logs | grep -E "BuddyCorrect|BuddyEye.*(chat |correct)|BuddyPerf.*direct" | cut -c1-300 | sed "s/^/RESULT info correct $way: /"
  done
  # a page of Settings, without the model
  adb shell am force-stop com.android.settings; adb shell input keyevent KEYCODE_HOME; sleep 2; adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --es say "'abre los ajustes de bluetooth'" >/dev/null
  await "BuddyPerf.*done here in" 30
  check $? "a Settings page is opened without the model"
  sleep 3; adb shell dumpsys activity activities | grep -m1 "ResumedActivity" | tee "$OUT/page.txt" | sed "s/^/RESULT info page: /"
  grep -qi "settings.*\(bluetooth\|connected\|SubSettings\)" "$OUT/page.txt"
  check $? "and it is that page"
  await "BuddyEye.*check done" 30
  # what the model did once is done again without it; when the screen no longer fits, the model goes on
  for turn in learn again spoilt; do
    adb shell am force-stop com.android.settings; adb shell input keyevent KEYCODE_HOME; sleep 2; adb logcat -c
    SPOIL=""; [[ $turn == spoilt ]] && SPOIL="--es spoil 'Connection preferences'"
    adb shell am start -n $PKG/$CLS.VisionCheckActivity --es direct http://10.0.2.2:8099/v1 --ez ways true --ei for 18000 $SPOIL --es say "'entra en Conexiones'" >/dev/null
    await "BuddyEye.*check done" 60
    case $turn in
      learn) logs | grep -q "BuddyLearned.*learned a way of 3 steps"; check $? "a task done well is learned";;
      again) logs | grep -q "a learned way was done" && logs | grep -q "direct: by a learned way.* 0 turns"; check $? "it is done again without the model";;
      spoilt) logs | grep -q "a learned way didn't fit" && logs | grep -q "chat BUDDY: Listo, estoy en Conexiones"; check $? "when it no longer fits the model goes on";;
    esac
    adb shell dumpsys activity activities | grep -m1 -i "ResumedActivity" | sed "s/^/RESULT info ways $turn: /"
    logs | grep -E "BuddyPerf.*(direct|parts of)|BuddyEye.*chat |BuddyDirect|BuddyLearned" | cut -c1-400 | sed "s/^/RESULT info ways $turn: /"
  done
  # with another word in the same place
  for word in wifi bateria; do
    adb shell am force-stop com.android.settings; adb shell input keyevent KEYCODE_HOME; sleep 2; adb logcat -c
    adb shell am start -n $PKG/$CLS.VisionCheckActivity --es direct http://10.0.2.2:8099/v1 --ez ways true --ei for 15000 --es say "'busca $word en Settings'" >/dev/null
    await "BuddyEye.*check done" 60
    if [[ $word == wifi ]]; then logs | grep -q "BuddyLearned.*learned a way"; check $? "a search is learned"
    else logs | grep -q "a learned way was done, typed 7"; check $? "it is done with another word, without the model"; fi
    logs | grep -E "BuddyPerf.*(direct|parts of)|BuddyEye.*chat |BuddyDirect|BuddyLearned" | cut -c1-400 | sed "s/^/RESULT info search $word: /"
  done
  grep -q "thinking minimal" "$OUT/stand-in.txt" && [[ $(grep -c "refused: none" "$OUT/stand-in.txt") -lt $(grep -c "thinking minimal" "$OUT/stand-in.txt") ]]
  check $? "the model is told not to think before a tap"
  # the answer prepared while the user talks: thrown away when they go on, used when they had finished
  adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --es direct http://10.0.2.2:8099/v1 --es talk "'cuánto es dos|más dos'" --es say "'Cuánto es dos más dos.'" >/dev/null
  await "BuddyEye.*check done" 60
  logs | grep -q "answer was begun while the user talked"
  check $? "the answer is prepared while the user talks"
  [[ $(logs | grep -c "chat BUDDY: ") == 1 ]] && logs | grep -q "chat BUDDY: Son cuatro"
  check $? "only the answer to the whole message shows"
  logs | grep -E "BuddyPerf.*direct|BuddyEye.*(chat|talk)|BuddyAhead" | cut -c1-200 | sed "s/^/RESULT info ahead: /"
  # and nothing is done with one whose message never comes, or comes different
  adb shell input keyevent KEYCODE_HOME; sleep 2; adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --es direct http://10.0.2.2:8099/v1 --es talk "'calla un momento'" --es say "'cuánto es dos más dos'" >/dev/null
  await "BuddyEye.*check done" 60
  logs | grep -q "an answer begun ahead wasn't used" && ! logs | grep -q "direct step"
  check $? "an answer that isn't used does nothing"
  logs | grep -E "BuddyPerf.*direct|BuddyEye.*(chat|talk)" | cut -c1-200 | sed "s/^/RESULT info unused: /"
  # orders done as they're said, one after another, with no model
  adb shell am force-stop com.android.settings; adb shell input keyevent KEYCODE_HOME; sleep 2; adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --es direct http://10.0.2.2:8099/v1 --ez control true --es say x --es talk "'open Settings|tap network and internet|go back|scroll down|open the settings app|that is all folks|'" >/dev/null
  await "BuddyEye.*check done" 60
  logs | grep -q "voice order OPEN done" && logs | grep -q "voice order TAP done" && logs | grep -q "voice order LOCAL done" && logs | grep -q "voice order SCROLL done"
  check $? "orders are done one after another as they are said"
  logs | grep -q "voice control sends: that is all folks"
  check $? "what isn't one of those orders goes to the model"
  logs | grep -E "voice order|BuddyVoiceControl|BuddyEye.*(chat|voice control)|BuddyPerf.*parts of" | cut -c1-200 | sed "s/^/RESULT info control: /"
  # said without a breath: each still waits for the screen the one before brings
  adb shell am force-stop com.android.settings; adb shell input keyevent KEYCODE_HOME; sleep 2; adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --es direct http://10.0.2.2:8099/v1 --ez control true --ei gap 250 --es say x --es talk "'open Settings|tap network and internet|go back|tap notifications|go back|scroll down'" >/dev/null
  await "BuddyEye.*check done" 60
  [[ $(logs | grep -c "voice order [A-Z]* done") == 6 ]] && ! logs | grep -q "voice order.*not done here"
  check $? "orders said in a rush are all done, in order"
  adb shell dumpsys activity activities | grep -m1 -i "ResumedActivity" | sed "s/^/RESULT info rush: /"
  logs | grep -E "voice order|BuddyVoiceControl|BuddyEye.*(chat|voice control)|BuddyPerf.*parts of" | cut -c1-200 | sed "s/^/RESULT info rush: /"
  # a field found by its name, and text in it
  adb shell am force-stop com.android.settings; adb shell input keyevent KEYCODE_HOME; sleep 2; adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --es direct http://10.0.2.2:8099/v1 --ez control true --es say x --es talk "'open Settings|tap search settings|type battery'" >/dev/null
  await "BuddyEye.*check done" 60
  logs | grep -q "voice order TYPE done"
  check $? "text said aloud is typed"
  logs | grep -E "voice order|BuddyVoiceControl|BuddyEye.*(chat|voice control)|BuddyPerf.*parts of" | cut -c1-200 | sed "s/^/RESULT info typing: /"
  # things said by their place, and on a screen painted as a game's: by what is read in a picture, by colour, by place
  adb shell am force-stop com.android.settings; adb shell input keyevent KEYCODE_HOME; sleep 2; adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --es direct http://10.0.2.2:8099/v1 --ez control true --ei gap 2500 --es say x --es talk "'open Settings|tap the second one|go back'" >/dev/null
  await "BuddyEye.*check done" 60
  logs | grep -q "voice control: Tapped Connected devices"
  check $? "the second of a list is tapped by saying so"
  logs | grep -E "voice order|BuddyVoiceControl|BuddyPerf.*looked|BuddyEye.*voice control" | cut -c1-200 | sed "s/^/RESULT info place: /"
  adb install -r "$(dirname "$APK")/drawn.apk" >/dev/null
  adb shell input keyevent KEYCODE_HOME; sleep 2; adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --es direct http://10.0.2.2:8099/v1 --ez control true --ei gap 3000 --es say x --es talk "'open drawn game|tap play|tap the red button|tap the last one|tap buy'" >/dev/null
  await "BuddyDrawn.*pressed Exit" 40
  shot 11-drawn
  logs | grep -q "BuddyDrawn.*pressed PLAY"
  check $? "a button that is only a picture is tapped by its name"
  logs | grep -q "BuddyDrawn.*pressed Settings"
  check $? "a button is tapped by its colour"
  logs | grep -q "BuddyDrawn.*pressed Exit"
  check $? "a painted button is tapped by its place"
  await "BuddyPerf.*looked for a spoken target.*seen" 5; sleep 6
  shot 11-buy-card
  ! logs | grep -q "BuddyDrawn.*pressed Buy"
  check $? "a painted Buy waits for the user's approval"
  adb shell input tap 146 1260; sleep 2 # Deny (a card left open holds back every later tap)
  shot 11-denied
  await "BuddyEye.*check done" 60
  ! logs | grep -q "BuddyDrawn.*pressed Buy"
  check $? "and isn't pressed without it"
  logs | grep -E "BuddyDrawn|voice order|BuddyVoiceControl|BuddyPerf.*(looked|read a picture)|BuddyVision|BuddyEye.*voice control" | cut -c1-200 | sed "s/^/RESULT info drawn: /"
  # two fingers at once: by voice, then as the model asks for them (turned while it grows; one holds while the other draws a curve)
  adb shell input keyevent KEYCODE_HOME; sleep 2; adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --es direct http://10.0.2.2:8099/v1 --ez control true --ei gap 3000 --es say x --es talk "'open drawn game|agranda|aleja|gira 30 grados'" >/dev/null
  await "BuddyDrawn.*turned (29|30|31)$" 40
  shot 12-hands
  await "BuddyEye.*check done" 60
  logs | grep -q "two fingers: size x1.6 turned 0" && logs | grep -q "two fingers: size x0.6 turned 0" && logs | grep -qE "two fingers: size x1.0 turned (29|30|31)$"
  check $? "two fingers enlarge, reduce and turn by voice"
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --es hands "'{\"action\":\"pinch\",\"scale\":1.5,\"degrees\":-40}'" >/dev/null
  await "BuddyDrawn.*turned -(39|40|41)$" 30; sleep 2
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --es hands "'{\"action\":\"strokes\",\"strokes\":[{\"points\":[150,300],\"ms\":2500},{\"points\":[200,1350,360,1250,520,1350],\"start_ms\":400,\"ms\":900}]}'" >/dev/null
  sleep 4; await "hands: Moved" 20; sleep 5
  logs | grep -qE "two fingers: size x1.5 turned -(39|40|41)$"
  check $? "two fingers turn and enlarge at once"
  [[ $(logs | grep -c "BuddyEye.*hands: Moved") -ge 2 ]] && logs | grep "BuddyDrawn.*two fingers" | tail -1 | grep -qv "turned -\(39\|40\|41\)$"
  check $? "one finger holds while the other draws"
  logs | grep -E "BuddyDrawn|voice order|BuddyEye.*(hands|voice control)" | cut -c1-200 | sed "s/^/RESULT info hands: /"
  adb shell am force-stop app.buddy.drawn
  sed "s/^/RESULT info service: /" "$OUT/stand-in.txt" | cut -c1-900 | head -30
  kill $STAND_IN
  # timings: the same app already running (open_app), and messages that ask and don't ask to open one
  for n in 1 2 3; do
    adb shell input keyevent KEYCODE_HOME; sleep 2; adb logcat -c
    adb shell am start -n $PKG/$CLS.VisionCheckActivity --es open Settings >/dev/null
    await "BuddyEye.*check done" 60
    logs | grep BuddyPerf | sed "s/^/RESULT info warm run $n: /"
    adb shell input keyevent KEYCODE_HOME; sleep 2; adb logcat -c
    adb shell am start -n $PKG/$CLS.VisionCheckActivity --es say "'abre Settings'" >/dev/null
    await "BuddyEye.*check done" 30
    logs | grep BuddyPerf | sed "s/^/RESULT info ask run $n: /"
    adb logcat -c
    adb shell am start -n $PKG/$CLS.VisionCheckActivity --es say "hola" >/dev/null
    await "BuddyEye.*check done" 30
    logs | grep BuddyPerf | sed "s/^/RESULT info plain message run $n: /"
  done
fi

# (not under the ARM translator: it runs the helper program itself through its own loader, which crashes)
if [[ -z ${SKIP_VISION:-} ]]; then
# "Vexa": the keyword helper loads from the APK and keeps the microphone with Vexa in the background
adb shell pm grant $PKG android.permission.RECORD_AUDIO
adb logcat -c
adb shell am start -n $PKG/$CLS.VisionCheckActivity --ez wake true >/dev/null
await "BuddyWake.*ready" 60
check $? "wake word helper loads its model"
await "BuddyWake.*listening, silenced=false" 30
check $? "wake word microphone is not silenced in the background"
logs | grep -E "BuddyWake" | head -20 | cut -c1-300 | sed "s/^/RESULT info wake: /"
pss | sed "s/^/RESULT info memory with the wake word: /"
sleep 10
adb shell 'ps -A -o PID,RSS,%CPU,TIME+,NAME | grep buddykws' | sed "s/^/RESULT info wake helper (pid, KB, cpu%, time): /"
fi

# screenshots carry numbers that can be tapped, and a part of the screen can be zoomed into
adb shell am start -W -a android.settings.SETTINGS >/dev/null; sleep 3; adb logcat -c
adb shell am start -n $PKG/$CLS.VisionCheckActivity --ez marks true >/dev/null
await "BuddyEye.*check done" 90
logs | grep -qE "BuddyEye.*shot: 1 "
check $? "a screenshot numbers what can be tapped"
logs | grep -qE "BuddyEye.*zoom: Zoomed picture"
check $? "a screenshot can zoom into a part of the screen"
logs | grep -qE "BuddyEye.*tap: Tapped"
check $? "tap by number works"
logs | grep -E "BuddyEye|BuddyTools" | head -60 | cut -c1-300 | sed "s/^/RESULT info marks: /"
adb shell am force-stop com.android.settings
adb shell am start -W -a android.settings.SETTINGS >/dev/null; sleep 3; adb logcat -c

# and a part of the screen can be read as numbered text, for models that see no pictures
if [[ -z ${SKIP_VISION:-} ]]; then
  adb shell am force-stop com.android.settings
  adb shell am start -W -a android.settings.SETTINGS >/dev/null; sleep 3; adb logcat -c
  adb shell am start -n $PKG/$CLS.VisionCheckActivity --ez astext true >/dev/null
  await "BuddyEye.*check done" 120
  logs | grep -qE "BuddyEye.*astext: .*[0-9] .*\([0-9]+,[0-9]+\)"
  check $? "the screen reads as numbered text with positions"
  logs | grep -qE "BuddyEye.*astext tap: Tapped"
  check $? "tap by a number from that reading"
  logs | grep -E "BuddyEye|BuddyTools" | head -40 | cut -c1-300 | sed "s/^/RESULT info astext: /"
  adb shell am force-stop com.android.settings
  adb shell am start -W -a android.settings.SETTINGS >/dev/null; sleep 3; adb logcat -c
fi

# the process dies: on the way back the panel offers RECONNECT
logs > "$OUT/logcat-1.txt"
adb logcat -c
adb shell "kill \$(pidof $PKG)"
sleep 5
enable_service
await "BuddyCapture.*state DISCONNECTED" 45
check $? "after a killed process capture reads disconnected"
sleep 3
shot 9-after-kill

# the user's automations, on real broadcasts: the charger, the battery, an app opened
adb shell dumpsys battery set ac 1 >/dev/null; adb shell dumpsys battery set level 60 >/dev/null
# (a new one: the one from before the kill may still be on top, and would not read this)
adb shell am start -f 0x10008000 -n $PKG/$CLS.VisionCheckActivity --ez auto true >/dev/null; sleep 3
adb shell dumpsys battery unplug >/dev/null
await "automation t1 charger_off -> notify" 20
check $? "automation: charger disconnected"
adb shell dumpsys battery set level 12 >/dev/null
await "automation t2 battery_low -> notify" 20
check $? "automation: battery low"
adb shell input keyevent KEYCODE_HOME; sleep 2
adb shell am start -W -a android.settings.SETTINGS >/dev/null
await "automation t3 app -> notify" 20
check $? "automation: app opened"
adb shell dumpsys battery reset >/dev/null
adb shell am start -W -n $PKG/$CLS.AutomationsActivity >/dev/null; sleep 3
shot 8-automations
adb shell am start -W -n $PKG/$CLS.MainActivity >/dev/null; sleep 3
shot 10-home
adb shell input keyevent KEYCODE_HOME; sleep 1


logs > "$OUT/logcat-2.txt"
cat "$OUT"/logcat-*.txt | grep -A15 "FATAL EXCEPTION" | head -60
# native crashes land in their own buffer
adb logcat -d -b crash > "$OUT/crash.txt"
grep -E "Fatal signal|signal [0-9]+|Abort message|#[0-9]+ pc|FATAL|Cause:|Process:" "$OUT/crash.txt" | head -50 | sed 's/^/CRASH /'
grep -hE "ndk_translation|Unsupported|undefined instruction|UnsatisfiedLink|lowmemorykiller.*buddy" "$OUT"/logcat-*.txt | head -15 | sed 's/^/CRASH /'
adb shell 'cat /data/tombstones/tombstone_0? 2>/dev/null' | grep -E "signal |Abort message|Cause:| pc |backtrace|Cmdline" | head -40 | sed 's/^/CRASH /'
logs | cat - "$OUT/logcat-1.txt" | grep -E "F/|DEBUG|F/libc|ndk_translation.*(rror|nsupport|ndefined)" | head -30 | sed 's/^/CRASH /'
adb shell dumpsys activity exit-info $PKG | grep -E "reason=|description=" | head -10 | sed 's/^/CRASH /' 
! cat "$OUT"/logcat-*.txt "$OUT/crash.txt" | grep -qE "FATAL EXCEPTION|Fatal signal"
check $? "no crashes"
adb shell dumpsys meminfo $PKG | grep -E "TOTAL PSS|TOTAL:" | head -2
grep -hE "Buddy(Capture|Vision|Mouse|Panel)" "$OUT"/logcat-*.txt | grep -v "control " | tail -40

for f in "$OUT"/*.png; do
  convert "$f" -resize 360x800 -quality 55 "${f%.png}.jpg"
  echo "SHOT-BEGIN $(basename "${f%.png}")"
  base64 -w 1000 "${f%.png}.jpg"
  echo "SHOT-END"
done
echo "RESULT failures=$FAILS"
exit $((FAILS > 0))
