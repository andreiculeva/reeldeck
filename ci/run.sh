#!/usr/bin/env bash
# Installs the app on the running emulator and does one of the tests.
sleep 30
# On a slow computer other apps stop answering. Their messages would cover the one being tested
adb shell settings put global hide_error_dialogs 1
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null
adb install -r Reeldeck-*-x86_64.apk
[ "$1" = sticker ] && adb install -r ci/standin/standin.apk
if [ "$1" = visuals ]; then exec python3 ci/visuals_test.py 'Reeldeck-*-x86_64.apk' shots; fi
exec python3 "ci/$1_test.py"
