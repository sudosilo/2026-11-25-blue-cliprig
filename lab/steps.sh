A="appassets"
busy() { adb shell dumpsys activity services $P | grep -q "\.WorkService"; }
wait_clips() { # seconds
  sleep 6; local t=0
  while [ $t -lt "$1" ]; do if ! busy; then sleep 4; busy || break; fi; sleep 5; t=$((t+5)); done
  echo "cutting took about $t seconds"
}
pull_clips() { adb shell find /sdcard/Movies/cliprig -type f | tr -d '\r' | while read -r f; do n=$(basename "$f"); [ -f "$OUT/clips/$n" ] || adb pull "$f" "$OUT/clips/$n" < /dev/null; done; }
type_in() { adb shell input text "$(echo "$1" | sed 's/ /%s/g')"; sleep 1; }
adb shell appops set $P PROJECT_MEDIA allow
# a 120 beats a minute test song, kept inside the app
ffmpeg -y -loglevel error -f lavfi -i "aevalsrc='0.8*sin(2*PI*70*t)*exp(-18*mod(t\,0.5))+0.15*sin(2*PI*330*t)*exp(-8*mod(t+0.25\,0.5))':d=60:s=44100" -c:a aac /tmp/song.m4a
adb push /tmp/song.m4a /data/local/tmp/song.m4a
adb shell "run-as $P sh -c 'mkdir -p files shared_prefs; cp /data/local/tmp/song.m4a files/song.m4a'"
cat > /tmp/p.xml <<X
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><string name="musicMode">Queue</string><string name="musicQueue">file:///data/data/$P/files/song.m4a</string>
<int name="demoSec" value="10" /><int name="adSec" value="15" /><int name="clipCount2" value="2" /><int name="clipLenSec" value="5" /></map>
X
adb push /tmp/p.xml /data/local/tmp/p.xml; adb shell "run-as $P cp /data/local/tmp/p.xml shared_prefs/cliprig_v1.xml"

adb shell am start -n $P/.MainActivity; sleep 12; shot 01-record
for k in Library Looks Music More; do tap "Tab $k"; sleep 1; shot "02-$k"; done
for k in "Games and apps" "Videos on this phone" Punchlines "Ad kit" Settings; do tap "Tab More"; tap "$k"; sleep 1; shot "03-$(echo $k | tr -d ' ')"; done
tap "Tab Record"; tap "Show more kinds"; shot 04-kinds; adb shell input swipe 540 1700 540 500; sleep 1; tap "More choices.*"; adb shell input swipe 540 1700 540 500; shot 05-more-choices
adb shell input swipe 540 700 540 2100; adb shell input swipe 540 700 540 2100

echo "== app demo"
tap "Change"; tap "type to search.*"; type_in "High Energy"; adb shell input keyevent 111; shot 06-chooser; tap "High Energy.*"; shot 07-picked
tap "Start recording"; sleep 9; shot 10-play-start
for i in $(seq 1 26); do
  adb shell input tap $((200 + (i * 173) % 700)) $((900 + (i * 311) % 1100)); sleep 0.5
  [ $i = 8 ] && shot 11-playing; [ $i = 14 ] && adb shell input keyevent 25; [ $i = 20 ] && shot 12-playing
done
adb shell input swipe 300 1400 800 1100 900
adb shell input keyevent 4; sleep 1; shot 13-buttons-back; adb shell input keyevent 4; sleep 5; shot 14-cutting
wait_clips 500; shot 15-library
adb shell "run-as $P ls -la files/raw"; RAW=$(adb shell "run-as $P ls files/raw" | grep mp4 | head -1 | tr -d '\r')
adb exec-out run-as $P cat "files/raw/$RAW" > "$OUT/clips/raw-demo.mp4"
adb shell "run-as $P sh -c 'cat files/raw/*.json'" > "$OUT/sessions.json"
pull_clips

echo "== game ad from the same recording"
adb shell input tap 300 700; sleep 2; shot 16-folder; adb shell input tap 180 700; sleep 4; shot 17-player
tap "Cut again"; shot 18-cut-again; tap "Game ad"; wait_clips 700; shot 19-library; pull_clips
adb shell "run-as $P cat shared_prefs/cliprig_v1.xml" | tr '\r' '\n' | grep -v '"games"' > "$OUT/prefs.txt"
for look in Dark Neon; do
  adb shell am force-stop $P
  adb shell "run-as $P sed -i '/name=\"look\"/d; s#</map>#<string name=\"look\">$look</string></map>#' shared_prefs/cliprig_v1.xml"
  adb shell am start -n $P/.MainActivity; sleep 7; shot 20-$look-record; tap "Tab Library"; sleep 1; shot 21-$look-library; tap "Tab More"; shot 22-$look-more; tap Settings; shot 23-$look-settings
done
