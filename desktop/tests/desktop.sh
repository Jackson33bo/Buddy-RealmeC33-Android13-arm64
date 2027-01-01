#!/usr/bin/env bash
# Vexa on a virtual desktop with a stand-in model (desktop.py). Usage: tests/desktop.sh [folder for the pictures]
# Needs Xvfb, openbox, picom, xdotool, wmctrl, imagemagick, at-spi2-core, gnome-text-editor, gnome-calculator and opencode.
set -uo pipefail
cd "$(dirname "$0")/.."
OUT=$(realpath -m "${1:-build/desktop}"); T=$(mktemp -d); PY=${PYTHON:-python3}
D=${VEXA_TEST_DISPLAY:-77}; PORT=$((8100 + D))
mkdir -p "$OUT" "$T/run" "$T/home/.config/buddy-desktop"; chmod 700 "$T/run"
export HOME=$T/home XDG_RUNTIME_DIR=$T/run DISPLAY=:$D PYTHONPATH=$PWD LANG=es_ES.UTF-8 GTK_A11Y=atspi LIBGL_ALWAYS_SOFTWARE=1 GSK_RENDERER=cairo
export ANTHROPIC_BASE_URL=http://127.0.0.1:$PORT ANTHROPIC_API_KEY=none CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC=1
unset CLAUDECODE CLAUDE_CODE_OAUTH_TOKEN XDG_DATA_HOME XDG_CONFIG_HOME XDG_CACHE_HOME WAYLAND_DISPLAY XDG_SESSION_TYPE LC_ALL
echo '{"agent":{"engine":"'"${ENGINE:-api}"'","ready":true},"active_chat_provider":"t","providers":[{"id":"t","type":"openai_compatible","base_url":"http://127.0.0.1:'"$PORT"'/v1","model":"m"}]}' > "$HOME/.config/buddy-desktop/config.json"
Xvfb "$DISPLAY" -screen 0 1280x800x24 >/dev/null 2>&1 & X=$!
"$PY" tests/stand_in.py "$PORT" > "$OUT/stand-in.txt" 2>&1 & M=$!
trap 'kill $X $M 2>/dev/null; rm -rf "$T"' EXIT
for _ in $(seq 60); do xwininfo -root >/dev/null 2>&1 && break; sleep 0.25; done
export PY OUT SCRIPT=${SCRIPT:-}
timeout "${LIMIT:-240}" dbus-run-session -- bash -c '
  /usr/libexec/at-spi-bus-launcher --launch-immediately & openbox & picom --backend xrender &
  sleep 1; "$PY" -m buddy_desktop > "$OUT/app.txt" 2>&1 & sleep 3
  "$PY" ${SCRIPT:-tests/desktop.py} "$OUT"; echo $? > "$OUT/code"' 2> "$OUT/desktop.txt"
code=$(cat "$OUT/code" 2>/dev/null || echo 1); rm -f "$OUT/code"
grep -iE "traceback|error|critical" -A6 "$OUT/app.txt" | grep -v portal | head -20
exit "$code"
