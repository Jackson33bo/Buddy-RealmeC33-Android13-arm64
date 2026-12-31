#!/bin/sh
# linux/buddy-agy in a clean Alpine (docker), on either processor: installs, runs, a second time finds nothing to do.
docker run --rm -v "$PWD/linux:/w:ro" alpine:3.24 sh -c '
  apk add -q bash curl ca-certificates util-linux-misc
  sh /w/buddy-agy; echo "AGY installed $?"
  sh /w/buddy-agy >/dev/null && echo "AGY again $?"
  # what Vexa counts on (Account, buddy-run): the names of its files, its flags
  for w in antigravity-oauth-token mcp_config.json; do echo "AGY knows $w: $(grep -ac "$w" /root/.local/bin/agy)"; done
  /root/.local/bin/agy --help 2>&1 | grep -E -- "--(output-format|conversation|log-file|dangerously-skip-permissions|print-timeout|model|effort) " | wc -l
  timeout 25 script -qec "/root/.local/bin/agy login --no-browser" /dev/null >/tmp/s.log 2>&1 </dev/null
  n=$(grep -c "https://accounts.google.com/o/oauth2/auth?" /tmp/s.log); echo "AGY sign-in link: $n"
  find /root/.gemini -type f | head -20
  [ "$n" -gt 0 ]'
