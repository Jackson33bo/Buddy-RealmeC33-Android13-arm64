#!/bin/sh
# linux/buddy-agy in a clean Alpine (docker), on either processor: installs, runs, a second time finds nothing to do.
docker run --rm -v "$PWD/linux:/w:ro" alpine:3.24 sh -c '
  apk add -q bash curl ca-certificates util-linux-misc
  sh /w/buddy-agy; echo "AGY installed $?"
  sh /w/buddy-agy >/dev/null && echo "AGY again $?"
  /root/.local/bin/agy login --help 2>&1 | head -30
  timeout 25 script -qec "/root/.local/bin/agy login" /dev/null >/tmp/s.log 2>&1 </dev/null; echo "AGY login exit $?"
  sed "s/\(state\|code_challenge\)=[^& ]*/\1=x/g" /tmp/s.log | cat -v | head -c 3500'
