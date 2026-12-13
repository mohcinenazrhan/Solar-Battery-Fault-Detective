#!/usr/bin/env bash
# Drive the app by on-screen labels (Git Bash).
# usage: tools/ui.sh dump              list labels with tap centres
#        tools/ui.sh tap "label text"  tap the first label containing the text
#        tools/ui.sh shot name         screenshot to .scratch/name.png
#        tools/ui.sh find "label text" scroll down (up to 8 swipes) until the label shows, then tap it
#        tools/ui.sh font 1.3|1.0      set the system font scale (reset to 1.0 when done)
#        tools/ui.sh bench "Ch 4" "The Hidden Shade"  relaunch, open the case from the casebook and open its bench
#        tools/ui.sh save-backup       copy the app's saves to .scratch/save_backup.tar
#        tools/ui.sh save-fresh        delete the mission save so every case starts fresh (back up first)
#        tools/ui.sh save-restore      put .scratch/save_backup.tar back and relaunch
# DEVICE=<adb id> selects the device (default emulator-5590, the project emulator from tools/emu.sh).
export MSYS_NO_PATHCONV=1
ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb"; S="-s ${DEVICE:-emulator-5590}"; PKG=com.solarfaultdetective.game
dump(){ "$ADB" $S shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; "$ADB" $S exec-out cat /sdcard/u.xml; }
case "$1" in
 dump) dump | python -c "
import sys,re
x=sys.stdin.read()
for m in re.finditer(r'<node[^>]*?text=\"([^\"]*)\"[^>]*?content-desc=\"([^\"]*)\"[^>]*?bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"',x):
    t=(m.group(1) or m.group(2)).strip()
    if t: print(t[:90].encode('ascii','replace').decode(),'@',(int(m.group(3))+int(m.group(5)))//2,(int(m.group(4))+int(m.group(6)))//2)
";;
 shot) mkdir -p .scratch; "$ADB" $S get-state >/dev/null || exit 1; "$ADB" $S exec-out screencap -p > ".scratch/${2:-shot}.png" && echo ".scratch/${2:-shot}.png";;
 tap) xy=$(dump | python -c "
import sys,re
x=sys.stdin.read(); q=sys.argv[1].lower()
for m in re.finditer(r'<node[^>]*?text=\"([^\"]*)\"[^>]*?content-desc=\"([^\"]*)\"[^>]*?bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"',x):
    if q in (m.group(1)+' '+m.group(2)).lower():
        print((int(m.group(3))+int(m.group(5)))//2,(int(m.group(4))+int(m.group(6)))//2); break
" "$2"); echo "tap $2 -> $xy"; [ -n "$xy" ] && "$ADB" $S shell input tap $xy; sleep 2;;
 find) for i in 1 2 3 4 5 6 7 8; do
        if dump | grep -qi -- "$2"; then exec "$0" tap "$2"; fi
        "$ADB" $S shell input swipe 540 1650 540 900 600; sleep 1
      done; echo "not found: $2"; exit 1;;
 save-backup) mkdir -p .scratch; "$ADB" $S shell am force-stop $PKG; "$ADB" $S exec-out run-as $PKG tar cf - files shared_prefs > .scratch/save_backup.tar && echo ".scratch/save_backup.tar";;
 save-fresh) [ -s .scratch/save_backup.tar ] || { echo "run save-backup first"; exit 1; }
      "$ADB" $S shell am force-stop $PKG; "$ADB" $S shell run-as $PKG rm -f files/mission_snapshot.json; "$ADB" $S shell am start -n $PKG/.app.MainActivity >/dev/null; echo "fresh mission save";;
 save-restore) "$ADB" $S shell am force-stop $PKG; "$ADB" $S exec-in run-as $PKG tar xf - < .scratch/save_backup.tar && "$ADB" $S shell am start -n $PKG/.app.MainActivity >/dev/null && echo "restored";;
 bench) "$ADB" $S shell am force-stop $PKG; "$ADB" $S shell am start -n $PKG/.app.MainActivity >/dev/null; sleep 5
      "$0" find "Casebook" >/dev/null || exit 1
      "$ADB" $S shell input swipe 900 800 100 800 300; sleep 1; "$0" tap "$2" >/dev/null
      for i in 1 2 3 4 5 6 7 8; do
        if dump | grep -qiE -- "(Start|Resume|Replay) $3"; then break; fi
        "$ADB" $S shell input swipe 540 1650 540 900 600; sleep 1
      done
      "$ADB" $S shell input swipe 540 1500 540 1000 400; sleep 1  # lift a card found at the bottom edge into view
      for v in Resume Start Replay; do dump | grep -qi -- "$v $3" && { "$0" tap "$v $3" >/dev/null; break; }; done; sleep 4
      for i in 1 2 3 4 5 6; do
        xy=$("$0" dump | grep -m1 -E '^Open [^.]* @' | sed 's/.* @ //')
        [ -n "$xy" ] && { "$ADB" $S shell input tap $xy; sleep 2; echo "opened bench at $xy"; exit 0; }
        "$ADB" $S shell input swipe 540 1300 540 600 300; sleep 1
      done; echo "no bench button found"; exit 1;;
 font) "$ADB" $S shell settings put system font_scale "${2:-1.0}" && echo "font_scale ${2:-1.0}";;
esac
