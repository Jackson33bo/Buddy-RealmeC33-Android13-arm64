set -x
P=app.buddy.assistant
D=/data/data/$P
mkdir -p shots seed
adb root && sleep 3
adb shell wm size 1080x2280
adb shell wm density 420
adb install -r build/buddy-release.apk
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
python3 - <<'PY'
import json,time
now=int(time.time()*1000)
chats=[("aaaaaaaaaaa1","Organiza mi semana","Organiza mi semana y dime qué tengo pendiente","Claro. Esto es lo que tienes:\n\n• Lunes: entrenamiento a las 18:00.\n• Miércoles: entregar el proyecto.\n• Viernes: llamar al dentista."),
 ("aaaaaaaaaaa2","Abre Google","Abre Google","Google ya está abierto."),
 ("aaaaaaaaaaa3","Receta para cenar","Dame una receta rápida","Tortilla de calabacín: lista en 15 minutos.")]
for i,(id,t,q,a) in enumerate(chats):
    json.dump({"id":id,"backend":"opencode","title":t,"model":"","updated":now-i*3600000*9,
      "messages":[{"k":"USER","t":q},{"k":"BUDDY","t":a}]},open("seed/%s.json"%id,"w"))
open("seed/buddy.xml","w").write('<?xml version="1.0" encoding="utf-8"?><map><boolean name="onboarded" value="true"/><string name="theme_mode">dark</string><string name="surface">crystal</string></map>')
PY
adb shell mkdir -p $D/files/chats $D/shared_prefs
for f in seed/*.json; do adb push $f $D/files/chats/; done
adb push seed/buddy.xml $D/shared_prefs/buddy.xml
U=$(adb shell stat -c %u $D | tr -d '\r')
adb shell "chown -R $U:$U $D; restorecon -R $D"
adb shell cmd locale set-app-locales $P --locales es-ES
adb shell settings put global hide_error_dialogs 1
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS
sleep 30
adb shell am start -W -n $P/.MainActivity
sleep 10
adb exec-out screencap -p > shots/1-chats.png
adb shell input tap 540 970
sleep 6
adb exec-out screencap -p > shots/2-chat.png
adb logcat -d -b crash > shots/crash.txt
true
adb shell input keyevent KEYCODE_BACK
sleep 3
adb shell input tap 540 2100
sleep 5
adb exec-out screencap -p > shots/3-sessions.png
adb shell input tap 880 2100
sleep 5
adb exec-out screencap -p > shots/4-settings.png
adb logcat -d -b crash > shots/crash.txt
true
