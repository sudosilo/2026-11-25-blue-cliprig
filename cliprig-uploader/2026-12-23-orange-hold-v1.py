"""ORANGE PHONE EDIT: takes the videos listed in 2026-12-23-orange-hold.json off the schedule.

Each one stays on the channel as private with no release time. Nothing is deleted.
"""
import importlib.util, json, pathlib, sys, urllib.parse
H = pathlib.Path(__file__).resolve().parent
sys.dont_write_bytecode = True
sp = importlib.util.spec_from_file_location("u", H / "cliprig-uploader-v1.py"); u = importlib.util.module_from_spec(sp); sp.loader.exec_module(u)
want = json.loads((H / "2026-12-23-orange-hold.json").read_text())
a = u.token(); bad = 0
for vid, title in want.items():
    v = u.get("videos", a, part="snippet,status", id=vid).get("items", [])
    if not v or v[0]["snippet"]["title"] != title:
        print("skipped, title does not match:", vid); bad = 1; continue
    s = v[0]["status"]
    if s["privacyStatus"] != "private":
        print("skipped, already public:", title); bad = 1; continue
    st = {k: s[k] for k in ("license", "embeddable", "publicStatsViewable", "selfDeclaredMadeForKids") if k in s}
    st["privacyStatus"] = "private"
    c, _, o = u.call(u.API + "/youtube/v3/videos?part=status", json.dumps({"id": vid, "status": st}).encode(), {"Authorization": "Bearer " + a, "Content-Type": "application/json"}, "PUT")
    if c != 200:
        print("refused:", title, u.reason(o)); bad = 1; continue
    n = u.get("videos", a, part="status", id=vid)["items"][0]["status"]
    print("now", n["privacyStatus"], "release time:", n.get("publishAt", "none"), "|", title)
    bad |= bool(n.get("publishAt"))
sys.exit(bad)
