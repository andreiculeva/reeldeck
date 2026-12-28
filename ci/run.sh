#!/usr/bin/env bash
# Installs the app on the running emulator and does one of the tests.
sleep 30
adb install -r Reeldeck-*-x86_64.apk
[ "$1" = sticker ] && adb install -r ci/standin/standin.apk
if [ "$1" = visuals ]; then exec python3 ci/visuals_test.py 'Reeldeck-*-x86_64.apk' shots; fi
exec python3 "ci/$1_test.py"
