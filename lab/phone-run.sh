#!/usr/bin/env bash
# Boots an emulator, drives ClipRig the way a person does, saves what it sees.
OUT="$PWD/out"; mkdir -p "$OUT/screens" "$OUT/clips"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
P=com.sudosilo.cliprig
export ANDROID_AVD_HOME="$HOME/avd"; mkdir -p "$ANDROID_AVD_HOME"
echo no | avdmanager create avd -n lab -k "system-images;android-35;google_apis;x86_64" -d pixel_6 --force
sed -i 's/^hw.ramSize.*//; s/^disk.dataPartition.size.*//' "$ANDROID_AVD_HOME"/lab.avd/config.ini
printf 'hw.ramSize=4096\ndisk.dataPartition.size=6G\nhw.keyboard=yes\nhw.gpu.enabled=yes\nhw.camera.front=emulated\n' >> "$ANDROID_AVD_HOME"/lab.avd/config.ini
nohup emulator -avd lab -no-window -no-audio -no-boot-anim -no-snapshot -camera-front emulated -gpu swiftshader_indirect -cores 4 > "$OUT/emulator.txt" 2>&1 &
timeout 180 adb wait-for-device || { echo "no emulator"; exit 1; }
for i in $(seq 1 120); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 3; done
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put secure show_ime_with_hard_keyboard 0
adb shell input keyevent 82
sleep 45
shot() { adb exec-out screencap -p > "$OUT/screens/$1.png"; }
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml; }
# tap the middle of the first thing whose text matches
tap() {
  local k xy
  dump > /tmp/d.xml; grep -q "isn&apos;t responding\|isn.t responding" /tmp/d.xml && adb shell input keyevent 4
  for k in 1 2 3 4 5; do
    xy=$(dump | python3 -c "
import re,sys
want=sys.argv[1]
for m in re.finditer(r'<node [^>]*>', sys.stdin.read()):
    n=m.group(0)
    t=re.search(r' text=\"([^\"]*)\"',n).group(1); d=re.search(r'content-desc=\"([^\"]*)\"',n).group(1)
    if re.fullmatch(want,t,re.I) or (d and re.fullmatch(want,d,re.I)):
        a,b,c,e=map(int,re.search(r'bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',n).groups()); print((a+c)//2,(b+e)//2); break
" "$1")
    if [ -n "$xy" ]; then echo "tap $1 at $xy"; adb shell input tap $xy; sleep 1.5; return 0; fi
    sleep 1
  done
  echo "could not find: $1"; return 1
}
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
adb logcat -c
source "lab/${STEPS:-steps}.sh"
adb logcat -d | grep -E "AndroidRuntime|cliprig|Transformer|ExportException|media3" | tail -400 > "$OUT/logcat.txt"
adb shell run-as $P cat files/last-crash.txt > "$OUT/crash.txt" 2>/dev/null
adb emu kill
