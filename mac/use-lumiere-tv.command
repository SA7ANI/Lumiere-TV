#!/bin/bash
# Make Lumiere TV the home screen again (preserves any other accessibility services).
set -e
. "$(dirname "$0")/_common.sh"
backup_home_and_a11y
A shell cmd package set-home-activity "$LUMIERE_PKG/.HomeActivity" >/dev/null
a11y_enable_lumiere
A shell input keyevent KEYCODE_HOME
echo "Lumiere TV is the home screen again."
