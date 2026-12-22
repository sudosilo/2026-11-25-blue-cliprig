# BLUE PHONE EDIT: hands ClipRig a filmed app as if it had just been recorded, and lets it cut the demo.
source <(sed -n '2,8p;/^pull_clips()/p' lab/steps.sh)
python3 - <<'PY'
import json,time
from xml.sax.saxutils import escape
D='/data/data/com.sudosilo.cliprig/files/raw/'
url='https://sudosilo.github.io/2026-12-11-orange-junglepedal/'
g=[dict(id='junglefilm',name='Jungle Pedal',url=url,captions=['Tap a bug, start a rave'],endText='',hook=False,promoUrl='',tagline='Tap a bug, start a rave',
 popups=['Pick a break','Add a drum circle','Every bug is a sound','Swap the bass while it plays','Then hit the drums'],kind='music')]
ses=dict(id='junglefilm1',videoPath=D+'junglefilm1.mp4',gameId='junglefilm',gameName='Jungle Pedal',url=url,createdAt=int(time.time()*1000),clipLenSec=15,
 taps=[600,3400,5600,9100,9900,10600,11300,12600,13500,14200,14700,15500,17400,17750,18100,18600,18950,19300,19800,20300,20650,21000,21800],marks=[],events=[],quiet=[])
json.dump(ses,open('/tmp/s.json','w'))
open('/tmp/p.xml','w').write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map><string name=\"games\">"+escape(json.dumps(g))+"</string><string name=\"clipStyle\">Demo</string><boolean name=\"resumeReady\" value=\"true\" /><int name=\"demoSec\" value=\"20\" /></map>\n")
PY
adb push lab/film/raw.mp4 /data/local/tmp/r.mp4; adb push /tmp/s.json /data/local/tmp/s.json; adb push /tmp/p.xml /data/local/tmp/p.xml
adb shell "run-as $P sh -c 'mkdir -p files/raw shared_prefs; cp /data/local/tmp/r.mp4 files/raw/junglefilm1.mp4; cp /data/local/tmp/s.json files/raw/junglefilm1.json; cp /data/local/tmp/p.xml shared_prefs/cliprig_v1.xml'"
adb shell am start -n $P/.MainActivity; sleep 10; shot 01-cutting; wait_clips 1500; tap "Tab Library"; shot 02-library; pull_clips
