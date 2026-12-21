#!/bin/bash
# Restarts Lumiere TV (frees its memory, reloads rows) and shows the home screen on the TV.
# Android switches off a force-stopped app's accessibility service, and won't start it again until
# the app has been opened, so: stop, open Lumiere, then cycle only Lumiere's Home button service back on.
set -e
. "$(dirname "$0")/_common.sh"
P="$LUMIERE_PKG"
A shell am force-stop "$P"
sleep 2
A shell input keyevent KEYCODE_HOME
sleep 3
for try in 1 2 3; do
  cur=$(A shell settings get secure enabled_accessibility_services | tr -d '\r\n')
  rest=$(a11y_without "$cur" "$P")
  if [ -n "$rest" ]; then
    A shell settings put secure enabled_accessibility_services "$rest"
  else
    A shell settings put secure enabled_accessibility_services "''"
  fi
  a11y_enable_lumiere
  sleep 2
  A shell dumpsys accessibility </dev/null | grep -q "HomeButtonService" && break
done
if A shell dumpsys accessibility </dev/null | grep -q "HomeButtonService"; then echo "Lumiere restarted."
else echo "Lumiere restarted, but the Home button service isn't running: double-click use-lumiere-tv.command"; fi
