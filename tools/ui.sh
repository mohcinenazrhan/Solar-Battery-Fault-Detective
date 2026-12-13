#!/usr/bin/env bash
# Drive the app by on-screen labels (Git Bash).
# usage: tools/ui.sh dump              list labels with tap centres
#        tools/ui.sh tap "label text"  tap the first label containing the text
#        tools/ui.sh shot name         screenshot to .scratch/name.png
# DEVICE=<adb id> selects the device (default emulator-5554).
export MSYS_NO_PATHCONV=1
ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb"; S="-s ${DEVICE:-emulator-5554}"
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
esac
