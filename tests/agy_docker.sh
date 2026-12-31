#!/bin/sh
# linux/buddy-agy in a clean Alpine (docker), on either processor: installs, runs, a second time finds nothing to do.
set -e
docker run --rm -v "$PWD/linux:/w:ro" alpine:3.24 sh -c '
  apk add -q bash curl ca-certificates util-linux-misc
  sh /w/buddy-agy; echo "AGY installed $?"
  sh /w/buddy-agy >/dev/null && echo "AGY again $?"
  timeout 40 script -qec "/root/.local/bin/agy -p \"Reply with just: ok\"" /dev/null >/tmp/s.log 2>&1 || true
  echo "AGY sign-in link: $(grep -c "accounts.google.com/o/oauth2" /tmp/s.log)"
  grep -q "accounts.google.com/o/oauth2" /tmp/s.log || { head -c 1500 /tmp/s.log; exit 1; }'
