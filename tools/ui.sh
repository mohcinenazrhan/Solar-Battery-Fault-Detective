#!/usr/bin/env bash
# Drive the app by on-screen labels (Git Bash).
# usage: tools/ui.sh dump              list labels with tap centres
#        tools/ui.sh tap "label text"  tap the first label containing the text
#        tools/ui.sh shot name         screenshot to .scratch/name.png
#        tools/ui.sh find "label text" scroll down (up to 8 swipes) until the label shows, then tap it
#        tools/ui.sh font 1.3|1.0      set the system font scale (reset to 1.0 when done)
#        tools/ui.sh scales [1.0 1.3 2.0]  relaunch at each font scale and save a side-by-side .scratch/scales.png
#        tools/ui.sh bench "Ch 4" "The Hidden Shade"  relaunch, open the case from the casebook and open its bench
#        tools/ui.sh save-backup       copy the app's saves to .scratch/save_backup.tar
#        tools/ui.sh save-fresh        delete the mission save so every case starts fresh (back up first)
#        tools/ui.sh save-restore      put .scratch/save_backup.tar back and relaunch
# DEVICE=<adb id> selects the device (default emulator-5590, the project emulator from tools/emu.sh).
export MSYS_NO_PATHCONV=1
SDK="${ANDROID_HOME:-${LOCALAPPDATA:-$HOME/AppData/Local}/Android/Sdk}"; ADB="$SDK/platform-tools/adb"; S="-s ${DEVICE:-emulator-5590}"; PKG=com.solarfaultdetective.game
# Remove the old dump first, so a failed uiautomator dump gives nothing rather than a stale screen.
dump(){ "$ADB" $S shell rm -f /sdcard/u.xml; "$ADB" $S shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; "$ADB" $S exec-out cat /sdcard/u.xml 2>/dev/null; }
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
 bench) [ -n "${2:-}" ] && [ -n "${3:-}" ] || { echo 'usage: tools/ui.sh bench "Ch N" "<case title>" (add ", Callout A|B" for case 3)'; exit 2; }
      "$ADB" $S shell am force-stop $PKG; "$ADB" $S shell am start -n $PKG/.app.MainActivity >/dev/null; sleep 5
      "$0" dump | grep -q "^Skip @" && "$0" tap "Skip" >/dev/null  # first-run onboarding
      "$0" find "Casebook" >/dev/null || { echo "Casebook button not found on the home screen"; exit 1; }
      # Chapter tabs may scroll sideways at large font: use a visible tab, else swipe the row left once and look again.
      tab() { "$0" dump | awk -v t="$2 @" 'index($0, t) == 1 && $0 !~ /@ 0 0$/' | head -1; }
      T=$(tab "$@")
      if [ -z "$T" ]; then
        # swipe from the rightmost visible tab to the leftmost one, at the row's height
        R=$("$0" dump | grep '^Ch [0-9] @' | grep -v '@ 0 0$' | awk 'NR==1{l=$(NF-1)} {r=$(NF-1); y=$NF} END{if (NR) print r, y, l}')
        set -- "$@" $R; [ -n "$R" ] || set -- "$@" 900 800 100
        "$ADB" $S shell input swipe "$4" "$5" "$6" "$5" 300; sleep 1
        T=$(tab "$@"); [ -n "$T" ] || { echo "chapter tab not found: $2"; exit 1; }
      fi
      "$ADB" $S shell input tap $(echo "$T" | awk '{print $(NF-1), $NF}'); sleep 2
      # Case cards: the title's own text node, matched literally (titles may contain ? or parentheses). A callout
      # ("<title>, Callout B") also needs "CALLOUT B" on the case label line just above the title.
      T="${3%%, Callout *}"; C=""; case "$3" in *", Callout "*) C="callout ${3##*, Callout }";; esac
      # cards prints each hit; callout_hit says whether a hit's own case label (the line above) names a callout.
      cards(){ "$0" dump | awk -v t="$T" -v c="$C" '{ l = tolower($0)
        if (index(l, tolower(t) " @ ") == 1 && (c == "" || index(prev, tolower(c)) > 0)) print; prev = l }'; }
      callout_hit(){ "$0" dump | awk -v t="$T" '{ l = tolower($0); if (index(l, tolower(t) " @ ") == 1 && index(prev, "callout ") > 0) f = 1; prev = l } END { exit !f }'; }
      for i in 1 2 3 4 5 6 7 8; do
        hits=$(cards)
        # A card clipped at the screen edge dumps as "@ 0 0": keep scrolling until it is fully on screen.
        if [ -n "$hits" ] && ! printf '%s' "$hits" | grep -q '@ 0 0$'; then break; fi
        "$ADB" $S shell input swipe 540 1500 540 1000 400; sleep 1
      done
      hits=$(cards | grep -v '@ 0 0$')  # fresh bounds after the last swipe; never tap a clipped card
      [ -n "$hits" ] || { echo "case not found: $3"; exit 1; }
      # Case 3 has two callouts with the same title; one may be off screen, so insist on the callout suffix.
      [ -n "$C" ] || ! callout_hit || { echo "case 3 has two callouts: add \", Callout A\" or \", Callout B\""; exit 1; }
      [ "$(printf '%s\n' "$hits" | wc -l)" -eq 1 ] || { echo "ambiguous case title, add more of the label:"; printf '%s\n' "$hits"; exit 1; }
      "$ADB" $S shell input tap $(printf '%s' "$hits" | sed 's/.* @ //'); sleep 4
      "$0" dump | grep -q "^Pause mission" || { echo "the case did not open (solved or diagnosed cases open their results)"; exit 1; }
      for i in 1 2 3 4 5 6; do
        xy=$("$0" dump | grep -E '^Open [^.]* @' | grep -v '@ 0 0$' | head -1 | sed 's/.* @ //')
        if [ -n "$xy" ]; then
          "$ADB" $S shell input tap $xy; sleep 2
          "$0" dump | grep -q "^Close sheet" && { echo "opened bench"; exit 0; }
          echo "tapped the bench button but no sheet opened (case past inspection?)"; exit 1
        fi
        "$ADB" $S shell input swipe 540 1300 540 600 300; sleep 1
      done; echo "no bench button found (case past inspection?)"; exit 1;;
 font) "$ADB" $S shell settings put system font_scale "${2:-1.0}" && echo "font_scale ${2:-1.0}";;
 # Relaunch at each font scale (default 1.0 1.3 2.0), screenshot after the splash, and join the shots side by side.
 scales) shift; [ $# -gt 0 ] || set -- 1.0 1.3 2.0; mkdir -p .scratch; files=()
      "$ADB" $S get-state >/dev/null || exit 1
      trap '"$ADB" $S shell settings put system font_scale 1.0' EXIT  # never leave the device at a large scale
      for f in "$@"; do
        "$ADB" $S shell settings put system font_scale "$f" || exit 1
        [ "$("$ADB" $S shell settings get system font_scale | tr -d '\r')" = "$f" ] || { echo "font scale $f not applied"; exit 1; }
        "$ADB" $S shell am force-stop $PKG; "$ADB" $S shell am start -n $PKG/.app.MainActivity >/dev/null || exit 1
        sleep 8; "$0" dump | grep -q "^Skip @" && "$0" tap "Skip" >/dev/null  # first-run onboarding
        # The splash covers Home for ~12s while Home's labels already dump, so wait it out, then confirm Home.
        sleep 14; ok=""; for i in 1 2 3; do "$0" dump | grep -q "^Open settings @" && { ok=1; break; }; sleep 2; done
        [ -n "$ok" ] || { echo "Home did not appear at $f"; exit 1; }
        "$ADB" $S exec-out screencap -p > ".scratch/scale_$f.png" && [ -s ".scratch/scale_$f.png" ] || { echo "screenshot failed at $f"; exit 1; }; files+=(".scratch/scale_$f.png"); done
      python -c "
import sys; from PIL import Image
ims=[Image.open(f) for f in sys.argv[1:]]; w,h=ims[0].size; o=Image.new('RGB',(w*len(ims),h))
for i,im in enumerate(ims): o.paste(im,(i*w,0))
o.resize((w*len(ims)//2,h//2)).save('.scratch/scales.png')" "${files[@]}" && echo ".scratch/scales.png"
      # Reset now and verify; the EXIT trap only covers failures before this point.
      "$ADB" $S shell settings put system font_scale 1.0 && [ "$("$ADB" $S shell settings get system font_scale | tr -d '\r')" = "1.0" ] \
        || { echo "font reset failed: run tools/ui.sh font 1.0"; exit 1; }; trap - EXIT; echo "font reset to 1.0";;
esac
