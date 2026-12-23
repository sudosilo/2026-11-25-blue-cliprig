"""BLUE PHONE EDIT: sends queued ClipRig videos to YouTube.

Each file in queue/ describes one video: file, title, description, tags, and publishAt (with a time zone) or privacy.
Anything already listed in uploaded.json is skipped, so a video never goes up twice.
"""
import datetime, json, os, pathlib, subprocess, sys, time, urllib.error, urllib.parse, urllib.request

HERE = pathlib.Path(__file__).resolve().parent
AUTH = os.environ.get("CLIPRIG_AUTH", "https://oauth2.googleapis.com")
API = os.environ.get("CLIPRIG_API", "https://www.googleapis.com")
DONE = HERE / "uploaded.json"
CHUNK = 8 * 1024 * 1024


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


def save(done, name):
    DONE.write_text(json.dumps(done, indent=2) + "\n")
    if os.environ.get("GITHUB_ACTIONS") != "true":
        return
    git = lambda *a: subprocess.run(["git", *a], cwd=HERE, check=True)
    git("add", str(DONE)); git("commit", "-m", f"Record the YouTube link for {name} [skip ci]")
    for n in range(4):
        git("pull", "--rebase", "origin", "main")
        if subprocess.run(["git", "push", "origin", "HEAD:main"], cwd=HERE).returncode == 0:
            return
        time.sleep(3 * (n + 1))
    sys.exit("The video is up, but its link could not be saved. Stopping so nothing goes up twice.")


def main():
    done = json.loads(DONE.read_text()) if DONE.exists() else {}
    access = token()
    print("The channel key works.")
    bad = 0
    for q in sorted((HERE / "queue").glob("*.json")):
        if q.stem in done:
            continue
        try:
            video, meta = check(json.loads(q.read_text()), q.stem)
            vid = send(video, meta, access)
        except (ValueError, KeyError, RuntimeError) as e:
            print(e); bad += 1
            continue
        done[q.stem] = {"url": f"https://www.youtube.com/watch?v={vid}", "title": meta["snippet"]["title"], "publishAt": meta["status"].get("publishAt", "")}
        print(f"Uploaded {q.stem}: {done[q.stem]['url']}")
        save(done, q.stem)
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
