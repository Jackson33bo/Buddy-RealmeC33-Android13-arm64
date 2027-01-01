#!/usr/bin/env bash
# Films the installed Vexa doing one real order on a virtual desktop, with OpenCode's free model. Nothing is staged.
# Usage: tests/film.sh "<order>" <output folder>. Writes vexa.mp4 and chat.json. Needs the vexa package, ffmpeg, feh, openbox and picom.
set -uo pipefail
export ORDER=$1 OUT=$(realpath -m "$2") DISPLAY=:78 GTK_A11Y=atspi LIBGL_ALWAYS_SOFTWARE=1 GSK_RENDERER=cairo
mkdir -p "$OUT"; cd "$(dirname "$0")"
export XDG_RUNTIME_DIR=$(mktemp -d); chmod 700 "$XDG_RUNTIME_DIR"; unset WAYLAND_DISPLAY XDG_SESSION_TYPE
Xvfb $DISPLAY -screen 0 1280x720x24 >/dev/null 2>&1 & X=$!
trap 'kill $X 2>/dev/null' EXIT
sleep 1
timeout "${LIMIT:-600}" dbus-run-session -- bash -c '
  /usr/libexec/at-spi-bus-launcher --launch-immediately & openbox & picom --backend xrender &
  convert -size 1280x720 radial-gradient:"#12455f"-"#050d1a" /tmp/back.png; sleep 1; feh --no-fehbg --bg-fill /tmp/back.png; vexa > "$OUT/app.txt" 2>&1 & sleep 4
  ffmpeg -nostdin -v error -y -f x11grab -framerate 15 -video_size 1280x720 -i $DISPLAY -c:v libx264 -crf 23 -preset veryfast -pix_fmt yuv420p -movflags +faststart "$OUT/vexa.mp4" & F=$!
  PYTHONPATH=/usr/share/vexa ${PYTHON:-/usr/bin/python3} ${WHAT:-film.py}; echo $? > "$OUT/code"; sleep 4
  kill -INT $F; wait $F' 2> "$OUT/desktop.txt"
code=$(cat "$OUT/code" 2>/dev/null || echo 1); rm -f "$OUT/code"; exit "$code"
