#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION="$(python3 -c "import tomllib, pathlib; print(tomllib.loads(pathlib.Path('$ROOT/pyproject.toml').read_text())['project']['version'])")"
ARCH="amd64"
BUILD_DIR="$ROOT/build/deb"
PKG_DIR="$BUILD_DIR/buddy-desktop_${VERSION}_${ARCH}"
OUT="$BUILD_DIR/buddy-desktop_${VERSION}_${ARCH}.deb"

rm -rf "$PKG_DIR"
mkdir -p "$PKG_DIR/DEBIAN" \
         "$PKG_DIR/usr/bin" \
         "$PKG_DIR/usr/share/buddy-desktop" \
         "$PKG_DIR/usr/share/applications" \
         "$PKG_DIR/usr/share/icons/hicolor/scalable/apps" \
         "$PKG_DIR/usr/share/doc/buddy-desktop"

cp -r "$ROOT/buddy_desktop" "$PKG_DIR/usr/share/buddy-desktop/"
find "$PKG_DIR/usr/share/buddy-desktop/buddy_desktop" -type d -name '__pycache__' -exec rm -rf {} + 2>/dev/null || true
find "$PKG_DIR/usr/share/buddy-desktop/buddy_desktop" -type f -name '*.pyc' -delete 2>/dev/null || true
cp "$ROOT/README.md" "$PKG_DIR/usr/share/doc/buddy-desktop/README.md"

cat > "$PKG_DIR/usr/bin/buddy-desktop" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
export PYTHONPATH="/usr/share/buddy-desktop${PYTHONPATH:+:$PYTHONPATH}"
exec /usr/bin/python3 -m buddy_desktop "$@"
EOF
chmod 755 "$PKG_DIR/usr/bin/buddy-desktop"

cp "$ROOT/packaging/buddy-desktop.desktop" "$PKG_DIR/usr/share/applications/buddy-desktop.desktop"
cp "$ROOT/buddy_desktop/assets/buddy.svg" "$PKG_DIR/usr/share/icons/hicolor/scalable/apps/buddy-desktop.svg"

# rough installed size
SIZE=$(du -sk "$PKG_DIR/usr" | cut -f1)
cat > "$PKG_DIR/DEBIAN/control" <<EOF
Package: buddy-desktop
Version: ${VERSION}
Section: utils
Priority: optional
Architecture: ${ARCH}
Maintainer: Buddy contributors <noreply@example.com>
Installed-Size: ${SIZE}
Depends: python3 (>= 3.10), python3-gi, gir1.2-gtk-4.0, gir1.2-adw-1, python3-requests
Recommends: python3-speechd, speech-dispatcher, alsa-utils, scrot, wmctrl, xdotool, gir1.2-atspi-2.0, at-spi2-core, x11-utils, imagemagick, zenity
Description: Buddy Linux desktop assistant
 A Linux desktop port of Buddy with chat, configurable model providers,
 voice input/output hooks, screen capture with user authorization,
 independent vision engine/client/memory, desktop accessibility context,
 and user-confirmed desktop actions.
EOF

mkdir -p "$BUILD_DIR"
dpkg-deb --build --root-owner-group "$PKG_DIR" "$OUT"
echo "Built: $OUT"
