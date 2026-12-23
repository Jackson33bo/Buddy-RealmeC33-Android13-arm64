#!/usr/bin/env bash
# Runs the APK's x86_64 proot on an emulator, unpacks Buddy's x86_64 Alpine in it and installs OpenCode there.
# Usage: tests/linux_x86.sh app.apk
set -euo pipefail
apk=$1
w=$(mktemp -d)
url=https://dl-cdn.alpinelinux.org/alpine/v3.24/releases/x86_64/alpine-minirootfs-3.24.2-x86_64.tar.gz
sha=$(grep -oE '"c5ca[0-9a-f]{60}"' app/src/main/java/app/buddy/assistant/Linux.java | tr -d '"')
curl -fsSL --retry 3 "$url" -o "$w/alpine.tgz"
echo "$sha  $w/alpine.tgz" | sha256sum -c -
unzip -q -j "$apk" 'lib/x86_64/*' -d "$w/lib"
D=/data/local/tmp/buddy
adb shell "rm -rf $D; mkdir -p $D/root $D/tmp"
adb push "$w/lib" $D/lib >/dev/null
adb push "$w/alpine.tgz" $D/alpine.tgz >/dev/null
adb shell "chmod 755 $D/lib/*; cd $D/root && tar -xzf ../alpine.tgz"
cat > "$w/t.sh" <<'IN'
set -e
printf 'nameserver 8.8.8.8\nnameserver 1.1.1.1\n' > /etc/resolv.conf
# (the emulator's network is flaky in its first minutes)
for i in 1 2 3 4 5 6; do apk add -q bash curl libgcc libstdc++ ripgrep git ca-certificates nodejs npm && break; [ $i = 6 ] && exit 1; sleep 20; done
npm install -g @opencode/cli >/tmp/npm.log 2>&1 || { tail -20 /tmp/npm.log; exit 1; }
rm -rf /usr/local/lib/node_modules/@opencode/cli/node_modules/@opencode/cli-linux-x64 /usr/local/lib/node_modules/@opencode/cli/node_modules/@opencode/cli-linux-x64-baseline
echo "OPENCODE $(opencode --version)"
IN
adb push "$w/t.sh" $D/root/tmp/t.sh >/dev/null
adb shell "cd $D && PROOT_LOADER=$D/lib/libproot-loader.so PROOT_TMP_DIR=$D/tmp LD_LIBRARY_PATH=$D/lib timeout 1500 $D/lib/libproot.so --kill-on-exit --link2symlink -0 -r $D/root -b /dev -b /proc -b /sys -w /root /usr/bin/env -i HOME=/root PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin /bin/sh /tmp/t.sh" | tee "$w/out.txt"
grep -qE '^OPENCODE (opencode )?v?[0-9]' "$w/out.txt"
