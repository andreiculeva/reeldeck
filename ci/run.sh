#!/usr/bin/env bash
# Installs the app on the running emulator and does one of the tests.
#
# The emulator draws with a pretended graphics chip, and under load that one sometimes breaks down and takes the whole
# phone with it. When that provably happened (the system itself started over, or the app was stuck inside the
# emulator's graphics and nowhere in its own code) a failed test is done again from the start. Any other failure stands.
sleep 30
app=io.github.andreiculeva.reeldeck
for try in 1 2 3; do
  # On a slow computer other apps stop answering. Their messages would cover the one being tested
  adb shell settings put global hide_error_dialogs 1
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null
  adb install -r Reeldeck-*-x86_64.apk
  [ "$1" = sticker ] && adb install -r ci/standin/standin.apk
  mkdir -p shots; rm -f shots/gave_up
  system=$(adb shell pidof system_server)
  if [ "$1" = visuals ]; then python3 ci/visuals_test.py 'Reeldeck-*-x86_64.apk' shots; else python3 "ci/$1_test.py"; fi
  code=$?
  [ $code = 0 ] && exit 0
  if [ "$system" = "$(adb shell pidof system_server)" ] && [ ! -e shots/gave_up ]; then exit $code; fi
  [ $try = 3 ] && exit $code
  echo "THE EMULATED PHONE BROKE DOWN, so this says nothing about the app. Once more from the start."
  mkdir -p "shots/try$try"; find shots -maxdepth 1 -type f -exec mv {} "shots/try$try/" \;
  sleep 60
  adb shell setprop debug.reeldeck.blind "''"; adb shell setprop debug.reeldeck.stick "''"
  adb uninstall $app
  adb shell rm -rf /sdcard/Download/Reeldeck /sdcard/Movies /sdcard/Pictures /sdcard/Music
  adb shell "content delete --uri content://media/external/file --where \"_data like '/storage/emulated/0/%' and mime_type is not null\""
done
