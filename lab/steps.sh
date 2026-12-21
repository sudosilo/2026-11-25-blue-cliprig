wait_clips() { # wait until cutting is over
  for i in $(seq 1 "$1"); do
    sleep 5
    if ! adb shell dumpsys activity services $P | grep -q WorkService; then sleep 4; adb shell dumpsys activity services $P | grep -q WorkService || break; fi
  done
}
pull_clips() {
  adb shell find /sdcard/Movies/cliprig -type f | tr -d '\r' | while read -r f; do adb pull "$f" "$OUT/clips/" < /dev/null; done
}
adb shell am start -n $P/.MainActivity; sleep 8; shot 01-launch
for k in inbox library games themes music kit punch; do
  adb shell input tap 70 210; sleep 1
  case $k in inbox) tap Inbox;; library) tap Library;; games) tap Games;; themes) tap Themes;; music) tap Music;; kit) tap "Ad kit";; punch) tap Punchlines;; esac
  sleep 2; shot "02-$k"
done
adb shell input tap 70 210; sleep 1; shot 03-menu; tap Launch
adb shell am force-stop $P
adb shell "run-as $P sh -c 'cat shared_prefs/cliprig_v1.xml'" | head -c 600
