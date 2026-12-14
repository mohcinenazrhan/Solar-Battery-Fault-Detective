#!/usr/bin/env bash
# The project's own review emulator (Git Bash). Other projects' emulators share this machine: never drive or stop them.
# usage: tools/emu.sh start     create the AVD if missing, boot it on its own port, wait, install the debug APK
#        tools/emu.sh stop      shut down this emulator only
#        tools/emu.sh status    show whether it is running
# The device id is emulator-5590 (tools/ui.sh uses it by default).
set -euo pipefail
AVD=SolarFD_Review_Pixel4a_API36; PORT=5590; ID=emulator-$PORT
SDK="${ANDROID_HOME:-${LOCALAPPDATA:-$HOME/AppData/Local}/Android/Sdk}"; ADB="$SDK/platform-tools/adb"
IMAGE="system-images;android-36;google_apis_playstore;x86_64"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"; APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"

running() { "$ADB" devices | grep -q "^$ID[[:space:]]" && [ "$("$ADB" -s $ID emu avd name 2>/dev/null | head -1 | tr -d '\r')" = "$AVD" ]; }

case "${1:-status}" in
  start)
    if ! "$SDK/emulator/emulator.exe" -list-avds | tr -d '\r' | grep -qx "$AVD"; then
      echo "no" | "$SDK/cmdline-tools/bin/avdmanager.bat" create avd -n "$AVD" -k "$IMAGE" -d pixel_4a >/dev/null
      # avdmanager writes a path relative to a wrong root; point the AVD at the SDK image explicitly.
      CFG="$USERPROFILE/.android/avd/$AVD.avd/config.ini"
      WIN_SDK="$(cygpath -w "$SDK")"
      sed -i "s#^image.sysdir.1=.*#image.sysdir.1=${WIN_SDK//\\/\\\\}\\\\system-images\\\\android-36\\\\google_apis_playstore\\\\x86_64\\\\#" "$CFG"
      echo "created $AVD"
    fi
    if "$ADB" devices | grep -q "^$ID[[:space:]]" && ! running; then echo "port $PORT is taken by another emulator; pick a free PORT in tools/emu.sh" >&2; exit 1; fi
    if ! running; then
      "$SDK/emulator/emulator.exe" -avd "$AVD" -port $PORT -no-snapshot-save -no-boot-anim >/dev/null 2>&1 &
      "$ADB" -s $ID wait-for-device
    fi
    until [ "$("$ADB" -s $ID shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do sleep 5; done
    [ -f "$APK" ] && "$ADB" -s $ID install -r "$APK" >/dev/null && echo "installed debug APK"
    echo "$ID ready ($AVD)" ;;
  stop) running && "$ADB" -s $ID emu kill >/dev/null && echo "stopped $ID" || echo "$ID not running" ;;
  status) running && echo "$ID running ($AVD)" || echo "$ID not running" ;;
  *) sed -n 2,6p "$0"; exit 1 ;;
esac
