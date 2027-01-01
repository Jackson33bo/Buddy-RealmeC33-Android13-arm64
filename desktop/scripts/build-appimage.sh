#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION="$(python3 -c "import tomllib, pathlib; print(tomllib.loads(pathlib.Path('$ROOT/pyproject.toml').read_text())['project']['version'])")"
ARCH="${ARCH:-x86_64}"
BUILD_DIR="$ROOT/build/appimage"
APPDIR="$BUILD_DIR/AppDir"
OUT="$BUILD_DIR/Vexa-${VERSION}-${ARCH}.AppImage"
APPIMAGETOOL="${APPIMAGETOOL:-}"

if [ -z "$APPIMAGETOOL" ]; then
  if command -v appimagetool >/dev/null 2>&1; then
    APPIMAGETOOL="$(command -v appimagetool)"
  elif [ -x /tmp/opencode/appimagetool-x86_64.AppImage ]; then
    APPIMAGETOOL="/tmp/opencode/appimagetool-x86_64.AppImage"
  else
    echo "appimagetool not found. Set APPIMAGETOOL or place it in PATH." >&2
    exit 1
  fi
fi

rm -rf "$APPDIR"
mkdir -p "$APPDIR/usr/bin" "$APPDIR/usr/share/vexa" "$APPDIR/usr/share/applications" "$APPDIR/usr/share/icons/hicolor/scalable/apps"

cp -r "$ROOT/buddy_desktop" "$APPDIR/usr/share/vexa/"
find "$APPDIR/usr/share/vexa/buddy_desktop" -type d -name '__pycache__' -exec rm -rf {} + 2>/dev/null || true
find "$APPDIR/usr/share/vexa/buddy_desktop" -type f -name '*.pyc' -delete 2>/dev/null || true
cp "$ROOT/packaging/vexa.desktop" "$APPDIR/usr/share/applications/vexa.desktop"
cp "$ROOT/packaging/vexa.desktop" "$APPDIR/vexa.desktop"
cp "$ROOT/buddy_desktop/assets/vexa.svg" "$APPDIR/usr/share/icons/hicolor/scalable/apps/vexa.svg"
cp "$ROOT/buddy_desktop/assets/vexa.svg" "$APPDIR/vexa.svg"

cat > "$APPDIR/AppRun" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
HERE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
export PYTHONPATH="$HERE/usr/share/vexa${PYTHONPATH:+:$PYTHONPATH}"
exec /usr/bin/python3 -m buddy_desktop "$@"
EOF
chmod 755 "$APPDIR/AppRun"

cat > "$APPDIR/usr/bin/vexa" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
HERE="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)"
export PYTHONPATH="$HERE/usr/share/vexa${PYTHONPATH:+:$PYTHONPATH}"
exec /usr/bin/python3 -m buddy_desktop "$@"
EOF
chmod 755 "$APPDIR/usr/bin/vexa"

mkdir -p "$BUILD_DIR"
# FUSE may be unavailable in containers; extract-and-run fallback.
if "$APPIMAGETOOL" --version >/dev/null 2>&1; then
  ARCH="$ARCH" "$APPIMAGETOOL" "$APPDIR" "$OUT"
else
  ARCH="$ARCH" "$APPIMAGETOOL" --appimage-extract-and-run "$APPDIR" "$OUT"
fi

echo "Built: $OUT"
