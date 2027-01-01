#!/usr/bin/env bash
# build/deb/vexa_<version>_all.deb
set -euo pipefail
ROOT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION="$(sed -n 's/^version = "\(.*\)"/\1/p' "$ROOT/pyproject.toml")"
OUT="$ROOT/build/deb/vexa_${VERSION}_all.deb"
PKG="$(mktemp -d)"; trap 'rm -rf "$PKG"' EXIT
chmod 755 "$PKG"
mkdir -p "$PKG"/{DEBIAN,usr/bin,usr/share/{vexa,applications,doc/vexa,icons/hicolor/scalable/apps}} "$(dirname "$OUT")"
tar -C "$ROOT" --exclude=__pycache__ -cf - buddy_desktop | tar -C "$PKG/usr/share/vexa" -xf -
cp "$ROOT/README.md" "$PKG/usr/share/doc/vexa/"
cp "$ROOT/packaging/vexa.desktop" "$PKG/usr/share/applications/"
cp "$ROOT/buddy_desktop/assets/vexa.svg" "$PKG/usr/share/icons/hicolor/scalable/apps/"
mkdir -p "$PKG/usr/share/gnome-shell/extensions"
cp -r "$ROOT"/packaging/gnome-shell/* "$PKG/usr/share/gnome-shell/extensions/"
for c in vexa:buddy_desktop vexa-cli:buddy_desktop.agent; do
  printf '#!/bin/sh\nPYTHONPATH=/usr/share/vexa exec /usr/bin/python3 -m %s "$@"\n' "${c#*:}" > "$PKG/usr/bin/${c%%:*}"
  chmod 755 "$PKG/usr/bin/${c%%:*}"
done
cat > "$PKG/DEBIAN/control" <<C
Package: vexa
Version: $VERSION
Section: utils
Priority: optional
Architecture: all
Maintainer: Vexa contributors <noreply@example.com>
Installed-Size: $(du -sk "$PKG/usr" | cut -f1)
Depends: python3 (>= 3.10), python3-gi, python3-gi-cairo, gir1.2-gtk-4.0, gir1.2-adw-1, gir1.2-atspi-2.0, at-spi2-core, python3-requests, python3-numpy, xdotool, wmctrl, x11-utils, imagemagick
Recommends: tesseract-ocr, tesseract-ocr-spa, alsa-utils, speech-dispatcher, playerctl, pulseaudio-utils, zenity, pkexec | policykit-1
Conflicts: buddy-desktop
Replaces: buddy-desktop
Description: an assistant that uses your computer
 Ask for something by writing or speaking, and it does it with the mouse and the
 keyboard: it opens apps, clicks, types and asks before anything serious.
C
dpkg-deb --build --root-owner-group "$PKG" "$OUT"
