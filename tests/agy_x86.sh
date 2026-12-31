#!/usr/bin/env bash
# Antigravity in the x86_64 APK's Linux (issue on BlissOS): installed as Vexa does it, and what each step says.
# Usage: tests/agy_x86.sh app.apk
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
printf 'nameserver 8.8.8.8\nnameserver 1.1.1.1\n' > /etc/resolv.conf
for i in 1 2 3 4 5 6; do apk add -q bash curl jq libgcc libstdc++ ripgrep git ca-certificates util-linux-misc file && break; [ $i = 6 ] && exit 1; sleep 20; done
echo "AGY cpu: $(grep -m1 'model name' /proc/cpuinfo) aes=$(grep -m1 flags /proc/cpuinfo | grep -cw aes) avx=$(grep -m1 flags /proc/cpuinfo | grep -cw avx) avx2=$(grep -m1 flags /proc/cpuinfo | grep -cw avx2)"
curl -fsSL https://antigravity.google/cli/install.sh -o /tmp/agy-install.sh; echo "AGY script $?"
grep -n -i 'musl\|x86_64\|amd64\|sha\|manifest' /tmp/agy-install.sh | cut -c1-200 | head -50
bash /tmp/agy-install.sh >/tmp/agy.log 2>&1; echo "AGY installer $?"; tail -30 /tmp/agy.log | cut -c1-300
ls -la /root/.local/bin; file -L /root/.local/bin/agy
/root/.local/bin/agy --version >/tmp/v.log 2>&1; echo "AGY version exit $?"; head -c 3000 /tmp/v.log
timeout 60 /root/.local/bin/agy models >/tmp/m.log 2>&1; echo "AGY models exit $? (signed out)"; head -c 2000 /tmp/m.log
timeout 40 script -qec "/root/.local/bin/agy -p 'Reply with just: ok'" /dev/null >/tmp/s.log 2>&1; echo "AGY sign-in exit $?"
echo "AGY sign-in link: $(grep -c 'accounts.google.com/o/oauth2' /tmp/s.log)"; sed 's/https[^ ]*/<link>/g' /tmp/s.log | head -c 2500
IN
adb push "$w/t.sh" $D/root/tmp/t.sh >/dev/null
adb shell "cd $D && PROOT_LOADER=$D/lib/libproot-loader.so PROOT_TMP_DIR=$D/tmp LD_LIBRARY_PATH=$D/lib timeout 1500 $D/lib/libproot.so --kill-on-exit --link2symlink -0 -r $D/root -b /dev -b /proc -b /sys -w /root /usr/bin/env -i HOME=/root PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin /bin/sh /tmp/t.sh" | tee "$w/out.txt"
grep -q '^AGY version exit 0' "$w/out.txt"
grep -q '^AGY sign-in link: [1-9]' "$w/out.txt"
