"""BLUE PHONE EDIT: sends queued ClipRig videos to YouTube.

Each file in queue/ describes one video: file, title, description, tags, and publishAt (with a time zone) or privacy.
publishAt can also be "end of line": the next open slot after everything already scheduled on the channel, two a day at most.
saltAt drops a video into the middle of the schedule: the video it lands on moves to the end of the line.
Anything already listed in uploaded.json is skipped, so a video never goes up twice.
"""
import datetime, json, os, pathlib, subprocess, sys, time, urllib.error, urllib.parse, urllib.request, zoneinfo

HERE = pathlib.Path(__file__).resolve().parent
AUTH = os.environ.get("CLIPRIG_AUTH", "https://oauth2.googleapis.com")
API = os.environ.get("CLIPRIG_API", "https://www.googleapis.com")
DONE = HERE / "uploaded.json"
CHUNK = 8 * 1024 * 1024
ZONE = zoneinfo.ZoneInfo("America/Los_Angeles")
SLOTS = (15, 19)
PER_DAY = 2


def call(url, data=None, headers=None, method=None):
    req = urllib.request.Request(url, data=data, headers=headers or {}, method=method)
    try:
        with urllib.request.urlopen(req, timeout=120) as r:
            return r.status, dict(r.headers), r.read()
    except urllib.error.HTTPError as e:
        return e.code, dict(e.headers), e.read()


def reason(body):
    try:
        e = json.loads(body)
        return e.get("error_description") or (e["error"]["message"] if isinstance(e.get("error"), dict) else e.get("error")) or "no reason given"
    except Exception:
        return "no reason given"


def token():
    names = ("YT_CLIENT_ID", "YT_CLIENT_SECRET", "YT_REFRESH_TOKEN")
    if any(not os.environ.get(n) for n in names):
        sys.exit("The channel is not linked yet. Run the setup command once.")
    body = urllib.parse.urlencode({"client_id": os.environ[names[0]], "client_secret": os.environ[names[1]],
                                   "refresh_token": os.environ[names[2]], "grant_type": "refresh_token"}).encode()
    code, _, out = call(AUTH + "/token", body)
    if code != 200:
        sys.exit(f"Google would not accept the key: {reason(out)}")
    return json.loads(out)["access_token"]


def get(path, access, **q):
    code, _, out = call(f"{API}/youtube/v3/{path}?{urllib.parse.urlencode(q)}", headers={"Authorization": "Bearer " + access})
    if code != 200:
        raise RuntimeError(f"YouTube would not show the schedule: {reason(out)}")
    return json.loads(out)


def pages(path, access, **q):
    while True:
        d = get(path, access, **q)
        yield from d.get("items", [])
        if not d.get("nextPageToken"):
            return
        q["pageToken"] = d["nextPageToken"]


def channel(access):
    """Everything on the channel: the text of every video, and every release time still to come."""
    me = get("channels", access, part="contentDetails", mine="true")["items"][0]
    uploads = me["contentDetails"]["relatedPlaylists"]["uploads"]
    ids = {i["contentDetails"]["videoId"] for i in pages("playlistItems", access, part="contentDetails", playlistId=uploads, maxResults=50)}
    ids |= {i["id"]["videoId"] for i in pages("search", access, part="id", forMine="true", type="video", maxResults=50)}
    ids, text, times, coming = sorted(ids), [], [], []
    now = datetime.datetime.now(datetime.timezone.utc)
    for n in range(0, len(ids), 50):
        for v in get("videos", access, part="snippet,status", id=",".join(ids[n:n + 50])).get("items", []):
            text.append((v["snippet"]["title"] + " " + v["snippet"].get("description", "")).lower())
            if v["status"].get("publishAt"):
                t = datetime.datetime.fromisoformat(v["status"]["publishAt"].replace("Z", "+00:00"))
                if t > now:
                    times.append(t.astimezone(ZONE))
                    coming.append({"id": v["id"], "title": v["snippet"]["title"], "at": t.astimezone(ZONE), "status": v["status"]})
    return text, times, coming


def next_slot(times, hours=SLOTS):
    last = max(times)
    day = last.date()
    while True:
        busy = sum(t.date() == day for t in times)
        for hour in hours:
            t = datetime.datetime(day.year, day.month, day.day, hour, tzinfo=ZONE)
            if t > last and busy < PER_DAY:
                return t
        day += datetime.timedelta(days=1)


def move(item, when, access):
    keep = {k: item["status"][k] for k in ("embeddable", "license", "publicStatsViewable", "selfDeclaredMadeForKids", "containsSyntheticMedia") if k in item["status"]}
    keep.update(privacyStatus="private", publishAt=when.astimezone(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"))
    code, _, out = call(f"{API}/youtube/v3/videos?part=status", json.dumps({"id": item["id"], "status": keep}).encode(),
                        {"Authorization": "Bearer " + access, "Content-Type": "application/json"}, "PUT")
    if code != 200:
        raise RuntimeError(f"YouTube would not move {item['title']}: {reason(out)}")


def salt(job, name, times, coming, done, notes, access):
    """Take a slot on the wanted day. If the day is full, the video nearest that hour goes to the end of the line first."""
    want = datetime.datetime.fromisoformat(job["saltAt"]).astimezone(ZONE)
    if want < datetime.datetime.now(ZONE) + datetime.timedelta(hours=6):
        raise ValueError(f"{name}: held, that day is too close")
    if not times or max(times) < want:
        raise ValueError(f"{name}: held, the line does not reach that day")
    day = [c for c in coming if c["at"].date() == want.date()]
    clash = [c for c in day if abs((c["at"] - want).total_seconds()) < 3600]
    if len(day) >= PER_DAY or clash:
        out = min(clash or day, key=lambda c: abs((c["at"] - want).total_seconds()))
        want, end = out["at"], next_slot(times)
        move(out, end, access)
        times.remove(want); times.append(end)
        out["at"] = end
        for d in done.values():
            if d["url"].endswith("=" + out["id"]):
                d["publishAt"] = end.astimezone(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
        notes.append(f"{out['title']}: moved from {want:%Y-%m-%d %H:%M} to {end:%Y-%m-%d %H:%M}")
    job["publishAt"] = want.isoformat()


def place(job, name, text, times):
    for word in job.get("skipIfOnChannel", []):
        if any(word.lower() in t for t in text):
            raise ValueError(f"{name}: held, the channel already has a video that mentions {word}")
    if job.get("publishAt") == "end of line":
        floor = job.get("lineReaches")
        if not times or (floor and max(times).date() < datetime.date.fromisoformat(floor)):
            raise ValueError(f"{name}: held, the line on the channel ends {max(times):%Y-%m-%d}" if times else f"{name}: held, nothing is scheduled on the channel")
        job["publishAt"] = next_slot(times, (job["hour"],) if job.get("hour") else SLOTS).isoformat()


def check(job, name):
    video = (HERE / "videos" / job["file"]).resolve()
    if video.parent != HERE / "videos" or not video.is_file():
        raise ValueError(f"{name}: there is no video called {job['file']}")
    if not 0 < len(job["title"]) <= 100 or len(job.get("description", "").encode()) > 5000 or any(c in job["title"] + job.get("description", "") for c in "<>"):
        raise ValueError(f"{name}: the title or description breaks YouTube's rules")
    status = {"selfDeclaredMadeForKids": bool(job.get("madeForKids", False)), "embeddable": True}
    if job.get("publishAt"):
        when = datetime.datetime.fromisoformat(job["publishAt"])
        if when.tzinfo is None:
            raise ValueError(f"{name}: publishAt needs a time zone")
        # A time in the past would go public the moment it lands, so it is refused.
        if when < datetime.datetime.now(datetime.timezone.utc) + datetime.timedelta(minutes=5):
            raise ValueError(f"{name}: that release time has already passed")
        status.update(privacyStatus="private", publishAt=when.astimezone(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"))
    else:
        status["privacyStatus"] = job.get("privacy", "private")
        if status["privacyStatus"] not in ("private", "unlisted", "public"):
            raise ValueError(f"{name}: privacy can be private, unlisted or public")
    meta = {"snippet": {"title": job["title"], "description": job.get("description", ""), "tags": job.get("tags", []), "categoryId": str(job.get("category", "20"))}, "status": status}
    return video, meta


def send(video, meta, access):
    size = video.stat().st_size
    head = {"Authorization": "Bearer " + access, "Content-Type": "application/json; charset=UTF-8", "X-Upload-Content-Type": "video/mp4", "X-Upload-Content-Length": str(size)}
    code, h, out = call(API + "/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status", json.dumps(meta).encode(), head)
    place = next((v for k, v in h.items() if k.lower() == "location"), None)
    if code != 200 or not place:
        raise RuntimeError(f"YouTube refused {video.name}: {reason(out)}")
    at, tries = 0, 0
    with video.open("rb") as f:
        while True:
            f.seek(at)
            part = f.read(CHUNK)
            try:
                code, h, out = call(place, part, {"Content-Type": "video/mp4", "Content-Range": f"bytes {at}-{at + len(part) - 1}/{size}"}, "PUT")
            except OSError:
                code, h, out = 0, {}, b""
            if code in (200, 201):
                return json.loads(out)["id"]
            if code == 308:
                got = next((v for k, v in h.items() if k.lower() == "range"), None)
                at, tries = (int(got.rsplit("-", 1)[1]) + 1 if got else 0), 0
                continue
            tries += 1
            if tries > 5 or 400 <= code < 500:
                raise RuntimeError(f"YouTube stopped taking {video.name}: {reason(out)}")
            time.sleep(min(60, 2 ** tries))
            # Ask how much arrived before sending more.
            try:
                code, h, out = call(place, b"", {"Content-Range": f"bytes */{size}"}, "PUT")
            except OSError:
                continue
            if code in (200, 201):
                return json.loads(out)["id"]
            got = next((v for k, v in h.items() if k.lower() == "range"), None)
            at = int(got.rsplit("-", 1)[1]) + 1 if got else 0


def save(done, name, notes):
    (HERE / "last-run.txt").write_text("\n".join(notes) + "\n")
    DONE.write_text(json.dumps(done, indent=2) + "\n")
    if os.environ.get("GITHUB_ACTIONS") != "true":
        return
    git = lambda *a: subprocess.run(["git", *a], cwd=HERE, check=True)
    git("add", str(DONE), str(HERE / "last-run.txt")); git("commit", "--allow-empty", "-m", f"Record {name} [skip ci]")
    for n in range(4):
        git("pull", "--rebase", "origin", "main")
        if subprocess.run(["git", "push", "origin", "HEAD:main"], cwd=HERE).returncode == 0:
            return
        time.sleep(3 * (n + 1))
    sys.exit("The run finished, but the record could not be saved. Stopping so nothing goes up twice.")


def main():
    done = json.loads(DONE.read_text()) if DONE.exists() else {}
    access = token()
    print("The channel key works.")
    bad, notes, seen = 0, [], None
    for q in sorted((HERE / "queue").glob("*.json")):
        if q.stem in done:
            continue
        try:
            job = json.loads(q.read_text())
            if job.get("publishAt") == "end of line" or job.get("skipIfOnChannel") or job.get("saltAt"):
                seen = seen or channel(access)
                place(job, q.stem, *seen[:2])
            if job.get("saltAt"):
                check(job, q.stem)
                salt(job, q.stem, seen[1], seen[2], done, notes, access)
            video, meta = check(job, q.stem)
            vid = send(video, meta, access)
        except (ValueError, KeyError, RuntimeError) as e:
            print(e); bad += 1; notes.append(str(e))
            continue
        if seen and job.get("publishAt"):
            t = datetime.datetime.fromisoformat(job["publishAt"]).astimezone(ZONE)
            seen[1].append(t)
            seen[2].append({"id": vid, "title": meta["snippet"]["title"], "at": t, "status": meta["status"]})
        done[q.stem] = {"url": f"https://www.youtube.com/watch?v={vid}", "title": meta["snippet"]["title"], "publishAt": meta["status"].get("publishAt", "")}
        print(f"Uploaded {q.stem}: {done[q.stem]['url']}")
        notes.append(f"{q.stem}: uploaded")
        save(done, q.stem, notes)
    if bad:
        save(done, "a held video", notes)
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
