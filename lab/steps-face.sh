source <(sed -n '2,7p;/^pull_clips()/p;/^type_in()/p' lab/steps.sh)
adb shell appops set $P PROJECT_MEDIA allow
cat > /tmp/p.xml <<X
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><string name="clipStyle">Demo</string><int name="demoSec" value="10" /></map>
X
adb push /tmp/p.xml /data/local/tmp/p.xml; adb shell "run-as $P sh -c 'mkdir -p shared_prefs; cp /data/local/tmp/p.xml shared_prefs/cliprig_v1.xml'"
adb shell pm revoke $P android.permission.CAMERA
adb shell am start -n $P/.MainActivity; sleep 12
tap "Show the player with the front camera"; shot 01-record
tap "Change"; tap "type to search.*"; type_in "TV W"; adb shell input keyevent 111; tap "TV Wall"
tap "App demo"; tap "Start recording"; sleep 2; shot 02-permission; tap "While using the app"; sleep 12; shot 03-playing
adb shell input tap 240 300; sleep 2; shot 04-bigger
adb shell input swipe 300 350 800 2300 900; sleep 2; shot 05-dragged
for i in $(seq 1 22); do adb shell input tap $((200 + (i * 173) % 400)) $((700 + (i * 111) % 500)); sleep 0.6; done; shot 06-late
adb shell input keyevent 4; sleep 1; adb shell input keyevent 4; wait_clips 600; shot 07-library; pull_clips
echo "== permission refused, sideways"
adb shell am force-stop $P; adb shell pm revoke $P android.permission.CAMERA
adb shell am start -n $P/.MainActivity; sleep 8; tap "Start recording"; sleep 2; tap "Don.*t allow"; sleep 10; shot 08-refused
adb shell input keyevent 4; sleep 1; adb shell input keyevent 4; wait_clips 400
adb shell pm grant $P android.permission.CAMERA; adb shell am force-stop $P
adb shell "run-as $P sed -i 's#</map>#<boolean name=\"sideways\" value=\"true\" /></map>#' shared_prefs/cliprig_v1.xml"
adb shell am start -n $P/.MainActivity; sleep 8; tap "Start recording"; sleep 12; shot 09-sideways
adb shell input keyevent 4; sleep 1; adb shell input keyevent 4; wait_clips 400
adb shell "run-as $P cat shared_prefs/cliprig_v1.xml" | grep -o 'name="face[^/]*' 
