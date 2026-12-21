#!/bin/bash
# Builds LumiereTV.apk from launcher/, copies it to windows/LumiereTV.apk,
# and installs it on the Shield via mac/install-lumiere.command (with backups and safe a11y merging).
set -e
M="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$M/.." && pwd)"

echo "Building LumiereTV.apk…"
"$ROOT/launcher/build.sh"
cp "$ROOT/launcher/build/LumiereTV.apk" "$ROOT/windows/LumiereTV.apk"

exec "$M/install-lumiere.command" "$ROOT/windows/LumiereTV.apk"
