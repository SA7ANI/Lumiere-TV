#!/bin/bash
# Turns off the weekly automatic health check (undo of weekly-check-on.command) and removes its
# copy in ~/Library/Application Support/LumiereKit. The log stays in ~/Library/Logs/LumiereKit.
L=com.lumierekit.weekly-check
launchctl bootout "gui/$(id -u)/$L" 2>/dev/null
rm -f "$HOME/Library/LaunchAgents/$L.plist"
rm -rf "$HOME/Library/Application Support/LumiereKit"
echo "Weekly check is off."
