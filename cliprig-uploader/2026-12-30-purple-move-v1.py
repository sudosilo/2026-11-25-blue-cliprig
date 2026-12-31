"""PURPLE EDIT: moves the one video named in 2026-12-30-purple-move.json to a new release time.

It stops if the title does not match, the video is already public, or another video sits within an hour of the new time.
"""
import datetime, importlib.util, json, pathlib, sys, time
H = pathlib.Path(__file__).resolve().parent
sys.dont_write_bytecode = True
sp = importlib.util.spec_from_file_location("u", H / "cliprig-uploader-v1.py"); u = importlib.util.module_from_spec(sp); sp.loader.exec_module(u)
job = json.loads((H / "2026-12-30-purple-move.json").read_text())
when = datetime.datetime.fromisoformat(job["publishAt"]).astimezone(u.ZONE)
a = u.token(); coming = u.channel(a)[2]
mine = next((c for c in coming if c["id"] == job["id"]), None)
if not mine or mine["title"] != job["title"] or mine["status"]["privacyStatus"] != "private":
    sys.exit("stopped, that video is not waiting on the schedule")
near = [c["title"] for c in coming if c["id"] != job["id"] and abs((c["at"] - when).total_seconds()) < 3600]
if near:
    sys.exit("stopped, that time is taken by " + near[0])
print("before", mine["at"])
good = False
for n in range(4):
    if mine["at"] != when:
        u.move(mine, when, a)
    time.sleep(20)
    s = u.get("videos", a, part="status", id=job["id"])["items"][0]["status"]
    print("now", s["privacyStatus"], "release time", s.get("publishAt"))
    mine["at"] = datetime.datetime.fromisoformat(s["publishAt"].replace("Z", "+00:00")).astimezone(u.ZONE)
    if mine["at"] == when:
        good = True
        break
for c in coming:
    if c["id"] != job["id"] and c["at"].hour == 12:
        print("noon:", c["at"].strftime("%Y-%m-%d"), c["title"])
sys.exit(0 if good else "the new time did not stick")
