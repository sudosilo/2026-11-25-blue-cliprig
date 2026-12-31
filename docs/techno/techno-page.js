// PURPLE PHONE EDIT: the stage, the script reader, the voices and the video saver for Techno.
(function () {
"use strict";
var $ = function (id) { return document.getElementById(id); };
var APP = window.CliprigTechno || null; // there when the page runs inside the ClipRig app
var ADS = "https://raw.githubusercontent.com/sudosilo/2026-11-25-blue-cliprig/main/ad-footer/ads.json";
var KEY = "idea67-elevenlabs-key", SAVE = "cliprig-techno-v1";
var LEAD = .7, TAIL = 1, ENDCARD = 2.8, FPS = 30, MAXCHARS = 2500;
var SIZES = { tall: [720, 1280], square: [960, 960], wide: [1280, 720] };
var BGS = { sky: "Blue rays", shop: "Workshop", dots: "Dots", graph: "Graph paper", white: "White", green: "Green screen" };
var FONT = 'ui-rounded,"Arial Rounded MT Bold",system-ui,Roboto,sans-serif';

var S = { script: "[wave] Hi, I'm Techno! [thumbs] I am stuffed with fluff and ready to work.", name: "", url: "", tag: "", shape: "tall", bg: "sky", x: .5, y: .93, size: 100, caps: true, end: true, clipSound: false, voice: "mumble", pitch: 165, vid: "", vname: "", fur: "tungsten" };
try { var old = JSON.parse(localStorage.getItem(SAVE) || "{}"); for (var k0 in S) if (typeof old[k0] === typeof S[k0]) S[k0] = old[k0]; } catch (e) {}
if (!SIZES[S.shape]) S.shape = "tall"; if (!BGS[S.bg]) S.bg = "sky"; if (!Techno.FURS[S.fur]) S.fur = "tungsten";
function keep() { try { localStorage.setItem(SAVE, JSON.stringify(S)); } catch (e) {} }
function msg(t) { $("msg").textContent = t || ""; }

var cv = $("stage"), c = cv.getContext("2d"), bear = new Techno({ fur: S.fur });
var show = null, busy = false, actx = null, bgVid = null, bgImg = null, bgNode = null, bgGain = null, pic = null, picUp = 0, mine = null, cache = {}, ads = [], turn = 0;

// ---- reading the script ----
function clean(name) { return name.trim().toLowerCase().replace(/[^a-z0-9]/g, ""); }
function moveFor(tag) {
  var q = clean(tag), all = Techno.MOVES, k;
  if (all[q] || Techno.MOODS[q] || q === "show" || q === "hide") return q;
  for (k in all) if (clean(all[k].name) === q) return k;
  return null;
}
function read(src) {
  var text = "", cues = [], bad = [], re = /\[([^\]]*)\]/g, at = 0, m;
  function add(s) { s = s.replace(/\s+/g, " "); if (/ $/.test(text) || !text) s = s.replace(/^ /, ""); text += s; }
  while ((m = re.exec(src))) { add(src.slice(at, m.index)); at = re.lastIndex; var k = moveFor(m[1]); if (k) cues.push({ i: text.length, k: k }); else bad.push(m[1]); }
  add(src.slice(at)); text = text.replace(/ $/, "");
  return { text: text, cues: cues.concat(auto(text, cues)).sort(function (a, b) { return a.i - b.i; }), bad: bad };
}
// Sentences with no move written in get one picked from the words.
function auto(text, cues) {
  var out = [], re = /[^.!?]+[.!?]*/g, m, spin = 0, idle = ["explain", "explain2", "nod", "present", "hips"], last = "";
  while ((m = re.exec(text))) {
    var s = m[0], a = m.index, b = a + s.length, l = s.toLowerCase(), k;
    if (!s.trim() || cues.some(function (q) { return q.i >= a - 1 && q.i < b && !Techno.MOODS[q.k]; })) continue;
    if (/\b(hi|hello|hey|howdy|welcome)\b/.test(l)) k = "wave";
    else if (/\b(bye|see you|goodbye)\b/.test(l)) k = "bigwave";
    else if (/\b(link|below|down)\b/.test(l)) k = "down";
    else if (/\b(idea|imagine|what if)\b/.test(l)) k = "idea";
    else if (/\b(think|wonder|maybe|hmm)\b/.test(l)) k = "think";
    else if (/\b(big|huge|giant|biggest)\b/.test(l)) k = "big";
    else if (/\b(small|tiny|little)\b/.test(l)) k = "small";
    else if (/\b(love|friend|hug)\b/.test(l)) k = "hug";
    else if (/\b(no|not|never|without)\b/.test(l)) k = "no";
    else if (/\?/.test(l)) k = "shrug";
    else if (/\byou(r)?\b/.test(l)) k = "you";
    else if (/!/.test(l)) k = "cheer";
    else k = idle[spin++ % idle.length];
    if (k === last) k = idle[spin++ % idle.length];
    last = k; out.push({ i: a, k: k });
  }
  return out;
}
// Mouth shape for each letter: how open, wide, round, teeth, tongue.
var SHAPES = { a: [.85, .5, 0, 0, .3], e: [.5, .9, 0, .5, .2], i: [.45, .7, 0, .5, .2], o: [.75, 0, 1, 0, 0], u: [.4, 0, 1, 0, 0], y: [.4, .8, 0, .4, 0], w: [.25, 0, 1, 0, 0], q: [.25, 0, 1, 0, 0], r: [.3, .1, .6, 0, 0], f: [.16, .4, 0, 1, 0], v: [.16, .4, 0, 1, 0], s: [.16, .8, 0, 1, 0], z: [.16, .8, 0, 1, 0], c: [.25, .6, 0, .8, 0], x: [.2, .7, 0, .8, 0], j: [.25, .2, .5, .8, 0], l: [.4, .4, 0, .2, 1], t: [.25, .5, 0, .7, .7], d: [.28, .5, 0, .6, .7], n: [.25, .5, 0, .5, .7], h: [.45, .4, 0, 0, 0], g: [.35, .4, 0, .2, 0], k: [.35, .4, 0, .3, 0], m: [0, .2, 0, 0, 0], b: [0, .2, 0, 0, 0], p: [0, .1, .2, 0, 0] };
function mouth(a, f) { return { open: a[0] * f, wide: a[1], round: a[2], teeth: a[3], tongue: a[4] }; }
function guessTimes(text) { // seconds each letter starts, when there is no real voice timing
  var t = 0, st = [], i, ch;
  for (i = 0; i < text.length; i++) { st.push(t); ch = text[i]; t += /[.!?]/.test(ch) ? .34 : /[,;:]/.test(ch) ? .2 : ch === " " ? .075 : .066; }
  return { st: st, dur: t };
}

// ---- voices ----
function audio() { if (!actx) actx = new (window.AudioContext || window.webkitAudioContext)(); return actx.resume().then(function () { return actx; }); }
function mumble(text) {
  var g = guessTimes(text), sr = 22050, buf = actx.createBuffer(1, Math.ceil((g.dur + .1) * sr), sr), out = buf.getChannelData(0), F = { a: [800, 1250], e: [480, 1900], i: [340, 2200], o: [520, 880], u: [360, 780] };
  var vowel = "a", seed = 5;
  for (var i = 0; i < text.length; i++) {
    var ch = text[i].toLowerCase(); if (!/[a-z0-9]/.test(ch)) continue;
    if (F[ch]) vowel = ch;
    seed = seed * 16807 % 2147483647;
    var end = text.slice(i).search(/[.!?]/), lift = end > -1 && end < 7 ? (text[i + end] === "?" ? 1.28 : text[i + end] === "!" ? 1.15 : .86) : 1;
    var f0 = S.pitch * lift * (.93 + .14 * (seed / 2147483647)), n = Math.floor(.078 * sr), s0 = Math.floor(g.st[i] * sr), loud = F[ch] ? .3 : .14, fm = F[vowel], H = [];
    for (var h = 1; h * f0 < 3600 && h < 24; h++) { var f = h * f0; H.push([f, (Math.exp(-Math.pow((f - fm[0]) / 260, 2)) + .55 * Math.exp(-Math.pow((f - fm[1]) / 340, 2)) + .16 / h)]); }
    for (var q = 0; q < n && s0 + q < out.length; q++) { var e = Math.sin(Math.PI * q / n), v = 0; for (h = 0; h < H.length; h++) v += H[h][1] * Math.sin(6.28318 * H[h][0] * q / sr); out[s0 + q] += v * e * loud; }
  }
  return { buf: buf, st: g.st, off: 0 };
}
function savedKey() { try { return localStorage.getItem(KEY) || ""; } catch (e) { return ""; } }
var waits = {}, wid = 0;
window.technoAnswer = function (id, code, body) { var w = waits[id]; delete waits[id]; if (w) w(code, body); };
function eleven(path, body) {
  if (APP && APP.eleven) return new Promise(function (ok, no) { // inside the app the phone makes the call with the key from Radio promo
    var id = ++wid; waits[id] = function (code, txt) { if (code === 200) try { ok(JSON.parse(txt)); } catch (e) { no(new Error("ElevenLabs sent something unreadable.")); } else no(new Error(explain(code, txt))); };
    APP.eleven(id, path, body ? JSON.stringify(body) : "", savedKey());
  });
  var key = savedKey(); if (!key) return Promise.reject(new Error("Paste your ElevenLabs key in the Voice tab."));
  return fetch("https://api.elevenlabs.io/v1" + path, { method: body ? "POST" : "GET", headers: body ? { "xi-api-key": key, "Content-Type": "application/json" } : { "xi-api-key": key }, body: body ? JSON.stringify(body) : undefined })
    .catch(function () { throw new Error("Could not reach ElevenLabs."); })
    .then(function (r) { return r.ok ? r.json() : r.text().then(function (t) { throw new Error(explain(r.status, t)); }); });
}
function explain(code, t) { if (code === 0) return t || "Could not reach ElevenLabs."; if (code === 401) return "ElevenLabs refused the key. Paste it again in the Voice tab."; if (code === 402 || code === 429) return "ElevenLabs says the plan or credits are used up."; return "ElevenLabs answered " + code + "."; }
function b64buf(b) { var s = atob(b), u = new Uint8Array(s.length); for (var i = 0; i < s.length; i++) u[i] = s.charCodeAt(i); return u.buffer; }
function speak(text) {
  if (S.voice === "mumble") return Promise.resolve(mumble(text));
  if (S.voice === "mine") {
    if (!mine) return Promise.reject(new Error("Pick your sound file in the Voice tab."));
    var L = loud(mine), g = guessTimes(text), k = g.dur ? (L.b - L.a) / g.dur : 1;
    return Promise.resolve({ buf: mine, st: g.st.map(function (t) { return L.a + t * k; }), loud: L.e });
  }
  if (!S.vid) return Promise.reject(new Error("Pick an ElevenLabs voice in the Voice tab."));
  if (text.length > MAXCHARS) return Promise.reject(new Error("That script is too long. Keep it under " + MAXCHARS + " letters."));
  var id = S.vid + "|" + text; if (cache[id]) return Promise.resolve(cache[id]);
  msg("ElevenLabs is recording");
  return eleven("/text-to-speech/" + encodeURIComponent(S.vid) + "/with-timestamps?output_format=mp3_44100_128", { text: text, model_id: "eleven_multilingual_v2" }).then(function (j) {
    return actx.decodeAudioData(b64buf(j.audio_base64)).then(function (buf) {
      var st = j.alignment && j.alignment.character_start_times_seconds, g = guessTimes(text);
      if (!st || st.length !== text.length) st = g.st.map(function (t) { return t * buf.duration / (g.dur || 1); });
      return (cache[id] = { buf: buf, st: st });
    });
  });
}
function loud(buf) { // loudness 60 times a second, plus where the talking starts and stops
  var d = buf.getChannelData(0), n = Math.floor(buf.sampleRate / 60), e = [], top = .0001, i, j;
  for (i = 0; i + n < d.length; i += n) { var s = 0; for (j = 0; j < n; j += 4) s += d[i + j] * d[i + j]; s = Math.sqrt(s / (n / 4)); e.push(s); if (s > top) top = s; }
  e = e.map(function (v) { return Math.min(1, v / top * 1.5); });
  var a = 0, b = e.length - 1; while (a < b && e[a] < .12) a++; while (b > a && e[b] < .12) b--;
  return { e: e, a: a / 60, b: Math.max((b + 1) / 60, a / 60 + .2) };
}

// ---- putting a show together ----
function build() {
  var r = read($("script").value); if (!r.text && !r.cues.length) return Promise.reject(new Error("Give Techno something to say in the Say tab."));
  return audio().then(function () { return r.text || S.voice === "mine" ? speak(r.text) : { buf: null, st: [] }; }).then(function (v) {
    var dur = v.buf ? v.buf.duration : 0, st = v.st;
    var time = function (i) { return LEAD + (i < st.length ? st[i] : dur); };
    var prev = -9, cues = r.cues.map(function (q) { return { t: q.i === 0 ? .1 : time(q.i) - .12, k: q.k }; });
    cues.forEach(function (q) { if (/^(show|hide)$/.test(q.k) || Techno.MOODS[q.k]) return; if (q.t < prev + .75) q.t = prev + .75; prev = q.t; }); // moves in a row take turns
    if (pic && !cues.some(function (q) { return q.k === "show"; })) { var w = S.name ? r.text.toLowerCase().indexOf(S.name.toLowerCase()) : -1; cues.push({ t: w >= 0 ? time(w) - .1 : LEAD + dur * .25, k: "show" }); }
    cues.sort(function (a, b) { return a.t - b.t; });
    var tail = Math.max(LEAD + dur + TAIL, prev + 1.9), end = S.end && (S.name || S.url);
    return { text: r.text, st: st.map(function (t) { return t + LEAD; }), v: v, dur: dur, cues: cues, caps: captions(r.text, time, LEAD + dur), endAt: end ? tail : 1e9, total: tail + (end ? ENDCARD : 0), next: 0, bad: r.bad };
  });
}
function captions(text, time, stop) {
  var out = [], re = /\S+/g, m, cur = null;
  while ((m = re.exec(text))) {
    if (cur && (cur.s + " " + m[0]).length > 24 || cur && /[.!?]$/.test(cur.s)) { out.push(cur); cur = null; }
    if (!cur) cur = { t: time(m.index), s: m[0] }; else cur.s += " " + m[0];
  }
  if (cur) out.push(cur);
  out.forEach(function (o, i) { o.e = i + 1 < out.length ? out[i + 1].t : stop + .5; });
  return out;
}
function talk(sh, t) {
  var a = t - LEAD; if (a < 0 || a > sh.dur) return null;
  if (sh.v.loud) { var l = sh.v.loud[Math.floor(a * 60)] || 0; return l < .1 ? null : { open: l * .85, wide: .3 + .4 * Math.sin(a * 9), round: Math.max(0, Math.sin(a * 5.3)) * .6, teeth: l < .5 ? .5 : 0, tongue: .2 }; }
  var st = sh.st, lo = 0, hi = st.length - 1; if (hi < 0 || t < st[0]) return null;
  while (lo < hi) { var mid = (lo + hi + 1) >> 1; if (st[mid] <= t) lo = mid; else hi = mid - 1; }
  var ch = sh.text[lo].toLowerCase(), m = SHAPES[ch]; if (!m) { if (/[0-9]/.test(ch)) m = SHAPES.a; else return ch === " " ? mouth([.12, .3, 0, 0, 0], 1) : null; }
  return t - st[lo] > .3 ? null : mouth(m, 1);
}

// ---- drawing the scene ----
function cover(src, w, h, W, H) { var k = Math.max(W / w, H / h); c.drawImage(src, (W - w * k) / 2, (H - h * k) / 2, w * k, h * k); }
function floor(W, y, H, col) { c.fillStyle = col; c.fillRect(0, y, W, H - y); c.fillStyle = Techno.INK; c.fillRect(0, y - 4, W, 8); }
function backdrop(W, H, t) {
  var i, j;
  if (bgVid && bgVid.readyState >= 2) { c.fillStyle = "#000"; c.fillRect(0, 0, W, H); cover(bgVid, bgVid.videoWidth, bgVid.videoHeight, W, H); return; }
  if (bgImg) { cover(bgImg, bgImg.width, bgImg.height, W, H); return; }
  if (S.bg === "green") { c.fillStyle = "#00d43b"; c.fillRect(0, 0, W, H); return; }
  if (S.bg === "white") { c.fillStyle = "#fff"; c.fillRect(0, 0, W, H); return; }
  if (S.bg === "graph") { c.fillStyle = "#f8fbff"; c.fillRect(0, 0, W, H); c.strokeStyle = "#b9d2fb"; for (i = 0; i <= W; i += 40) { c.lineWidth = i % 200 ? 2 : 5; c.beginPath(); c.moveTo(i, 0); c.lineTo(i, H); c.stroke(); } for (i = 0; i <= H; i += 40) { c.lineWidth = i % 200 ? 2 : 5; c.beginPath(); c.moveTo(0, i); c.lineTo(W, i); c.stroke(); } return; }
  if (S.bg === "dots") { c.fillStyle = "#ffd23f"; c.fillRect(0, 0, W, H); c.fillStyle = "#ffe27d"; for (j = -1; j * 70 < H + 70; j++) for (i = -1; i * 80 < W + 80; i++) { c.beginPath(); c.arc(i * 80 + (j % 2 ? 40 : 0), j * 70 + (t * 14) % 140, 20, 0, 7); c.fill(); } return; }
  if (S.bg === "shop") {
    c.fillStyle = "#dbe7f8"; c.fillRect(0, 0, W, H); var fy = H * .84, u = Math.min(W, H) / 720; c.strokeStyle = Techno.INK; c.lineJoin = "round";
    c.fillStyle = "#c3d5ef"; for (i = 30; i < W; i += 44) for (j = 30; j < H * .5; j += 44) { c.beginPath(); c.arc(i, j, 4, 0, 7); c.fill(); }
    c.lineWidth = 8; [[.1, "#1e6bff"], [.2, "#ff8b94"], [.8, "#ffd23f"], [.9, "#93a9c4"]].forEach(function (q, n) { var x = W * q[0], y = H * .16, h = (120 + 34 * (n % 3)) * u; c.fillStyle = q[1]; c.beginPath(); c.rect(x - 14 * u, y, 28 * u, h * .55); c.fill(); c.stroke(); c.fillStyle = "#f7fafe"; c.beginPath(); c.rect(x - 6 * u, y + h * .55, 12 * u, h * .5); c.fill(); c.stroke(); });
    floor(W, fy, H, "#93b4e6"); return;
  }
  c.fillStyle = "#5b95ff"; c.fillRect(0, 0, W, H); c.fillStyle = "#74a5ff"; // rays
  for (i = 0; i < 12; i++) { var a = i * Math.PI / 6 + t * .06; c.beginPath(); c.moveTo(W / 2, H * .55); c.arc(W / 2, H * .55, W + H, a, a + Math.PI / 12); c.fill(); }
  floor(W, H * .86, H, "#1e55c9");
}
function scale() { var z = SIZES[S.shape]; return Math.min(z[0] / 800, z[1] / 1050) * S.size / 100; }
function fit(s, size, max) { do { c.font = "900 " + size + "px " + FONT; size -= 2; } while (size > 16 && c.measureText(s).width > max); }
function big(s, x, y, size, max, fill) { fit(s, size, max); c.textAlign = "center"; c.textBaseline = "middle"; c.lineJoin = "round"; c.lineWidth = size * .28; c.strokeStyle = Techno.INK; c.strokeText(s, x, y); c.fillStyle = fill; c.fillText(s, x, y); }
function box(x, y, w, h, r) { c.beginPath(); c.moveTo(x + r, y); c.arcTo(x + w, y, x + w, y + h, r); c.arcTo(x + w, y + h, x, y + h, r); c.arcTo(x, y + h, x, y, r); c.arcTo(x, y, x + w, y, r); c.closePath(); }
function draw(t) {
  var W = cv.width, H = cv.height, u = Math.min(W, H) / 720, wide = W >= H, sideX = S.x < .5 ? W * .74 : W * .26;
  c.setTransform(1, 0, 0, 1, 0, 0); c.setLineDash([]); backdrop(W, H, t);
  if (pic && picUp > .01) {
    var mw = wide ? W * .4 : W * .66, mh = wide ? H * .62 : H * .3, k = Math.min(mw / pic.width, mh / pic.height), w = pic.width * k, h = pic.height * k, px = wide ? sideX : W / 2, py = wide ? H * .4 : H * .19;
    c.save(); c.translate(px, py); c.scale(picUp, picUp); c.rotate(-.03); c.fillStyle = "#fff"; c.strokeStyle = Techno.INK; c.lineWidth = 10 * u; box(-w / 2 - 14 * u, -h / 2 - 14 * u, w + 28 * u, h + 28 * u, 18 * u); c.fill(); c.stroke(); c.drawImage(pic, -w / 2, -h / 2, w, h); c.restore();
  }
  bear.draw(c, S.x * W, S.y * H, scale(), S.bg !== "green" || bgVid || bgImg);
  if (!show) return;
  if (t >= show.endAt) {
    var q = Math.min(1, (t - show.endAt) / .3), cx = wide ? sideX : W / 2, top = H * (wide ? .3 : .05) - (1 - q) * H * .6, bh = (S.name && S.url ? 190 : 120) * u, bw = W * (wide ? .46 : .9);
    c.fillStyle = "#fff"; c.strokeStyle = Techno.INK; c.lineWidth = 12 * u; box(cx - bw / 2, top, bw, bh, 30 * u); c.fill(); c.stroke(); c.textAlign = "center"; c.textBaseline = "middle"; c.fillStyle = Techno.INK;
    if (S.name) { fit(S.name, 76 * u, bw * .9); c.fillText(S.name, cx, top + (S.url ? 68 : 62) * u); }
    if (S.url) { fit(S.url, 42 * u, bw * .9); c.fillStyle = "#1e55c9"; c.fillText(S.url, cx, top + (S.name ? 142 : 62) * u); }
  } else if (S.caps) for (var i = 0; i < show.caps.length; i++) { var o = show.caps[i]; if (t >= o.t && t < o.e) { big(o.s, W / 2, H * (wide ? .93 : .955), 60 * u, W * .92, "#fff"); break; } }
}

// ---- running it ----
var lastNow = 0, idleT = 0;
function frame(now) {
  requestAnimationFrame(frame);
  var dt = Math.min(.1, (now - lastNow) / 1000 || 0); lastNow = now; idleT += dt;
  var t = idleT, want = pic ? 1 : 0;
  if (show) {
    t = actx.currentTime - show.t0;
    while (show.next < show.cues.length && show.cues[show.next].t <= t) { var k = show.cues[show.next++].k; if (k === "show") { show.pic = true; if (show.cues[show.next - 2] == null || show.t0 + t - (show.lastMove || 0) > .8) bear.play(cv.width >= cv.height ? (S.x < .5 ? "right" : "left") : "up"); } else if (k === "hide") show.pic = false; else { bear.play(k); if (Techno.MOVES[k]) show.lastMove = show.t0 + t; } }
    if (t >= show.endAt && !show.cheered) { show.cheered = true; bear.play("cheer"); }
    bear.say(talk(show, t)); want = show.pic && t < show.endAt ? 1 : 0;
    if (show.rec && show.note !== Math.floor(t)) { show.note = Math.floor(t); msg("Saving, " + Math.min(99, Math.floor(t / show.total * 100)) + " percent. Keep this screen open."); }
    if (t >= show.total) { finish(); }
  }
  picUp += (want - picUp) * Math.min(1, dt * 11);
  bear.step(dt); draw(t);
}
function mime() { return ['video/mp4;codecs="avc1.42E01F,mp4a.40.2"', "video/webm;codecs=vp9,opus", "video/webm;codecs=vp8,opus", "video/webm"].filter(function (m) { return window.MediaRecorder && MediaRecorder.isTypeSupported(m); })[0]; }
function start(record) {
  if (busy) return; if (show) { stop(); return; }
  var type = record ? mime() : null;
  if (record && (!type || !cv.captureStream)) { msg("This browser cannot save video. Open this page in Firefox or the ClipRig app."); return; }
  busy = true; $("play").disabled = $("save").disabled = true;
  build().then(function (sh) {
    var out = actx.createGain(); out.connect(actx.destination); sh.out = out;
    if (sh.v.buf) { sh.src = actx.createBufferSource(); sh.src.buffer = sh.v.buf; sh.src.connect(out); }
    if (bgVid) {
      if (!bgNode) { bgNode = actx.createMediaElementSource(bgVid); bgGain = actx.createGain(); bgNode.connect(bgGain); }
      bgGain.disconnect(); bgGain.connect(out); bgGain.gain.value = S.clipSound ? .35 : 0; bgVid.muted = false; bgVid.currentTime = 0;
    }
    return (bgVid ? bgVid.play().catch(function () {}) : Promise.resolve()).then(function () {
      bear.reset(); picUp = 0;
      if (record) {
        var dest = actx.createMediaStreamDestination(); out.connect(dest); // a silent tone keeps the sound track running between words
        var hum = actx.createConstantSource(), hush = actx.createGain(); hush.gain.value = 0; hum.connect(hush); hush.connect(dest); hum.start(); sh.hum = hum;
        var st = cv.captureStream(FPS); st.addTrack(dest.stream.getAudioTracks()[0]);
        sh.rec = new MediaRecorder(st, { mimeType: type, videoBitsPerSecond: 7000000, audioBitsPerSecond: 160000 }); sh.parts = []; sh.type = type.split(";")[0];
        sh.rec.ondataavailable = function (e) { if (e.data.size) sh.parts.push(e.data); };
        sh.rec.onstop = function () { st.getTracks().forEach(function (x) { x.stop(); }); if (!sh.quit) deliver(new Blob(sh.parts, { type: sh.type }), sh.type === "video/mp4" ? "mp4" : "webm"); };
        sh.rec.start(1000);
      }
      sh.t0 = actx.currentTime + .05; if (sh.src) sh.src.start(sh.t0 + LEAD); show = sh; busy = false;
      $("play").disabled = false; $("play").textContent = "Stop"; $("save").disabled = true;
      msg(sh.bad.length ? "No move called " + sh.bad.join(", ") : "");
    });
  }).catch(function (e) { busy = false; $("play").disabled = $("save").disabled = false; msg(e.message || "That did not work."); });
}
function finish(quit) {
  var sh = show; if (!sh) return; show = null; sh.quit = quit; bear.say(null); bear.stay = {};
  try { if (sh.src) sh.src.stop(); } catch (e) {} if (sh.hum) sh.hum.stop(); sh.out.disconnect(); if (bgVid) bgVid.pause();
  if (sh.rec && sh.rec.state !== "inactive") sh.rec.stop();
  $("play").textContent = "Play"; $("save").disabled = false; if (quit) msg(sh.rec ? "Stopped. Nothing was saved." : "");
}
function stop() { finish(true); }
document.addEventListener("visibilitychange", function () { if (document.hidden && show) { var r = !!show.rec; stop(); if (r) msg("The screen closed, so the video stopped. Tap Save video again."); } });

// ---- saving files, each with its own name ----
function stamp() { var d = new Date(), p = function (v) { return ("0" + v).slice(-2); }; return d.getFullYear() + "-" + p(d.getMonth() + 1) + "-" + p(d.getDate()) + "-" + p(d.getHours()) + p(d.getMinutes()) + p(d.getSeconds()); }
function deliver(blob, ext) {
  var slug = S.name.toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, ""), name = "cliprig-techno-v1-" + (slug ? slug + "-" : "") + stamp() + "." + ext;
  window.technoLast = { name: name, size: blob.size, type: blob.type, blob: blob };
  if (APP && APP.begin) {
    var id = APP.begin(name, blob.type), at = 0, CH = 393216; if (!id) { msg("The phone would not make the file."); return; }
    (function next() {
      if (at >= blob.size) { msg(APP.end(id) ? (ext === "mp4" || ext === "webm" ? "Saved. Find it in Videos on this phone, on the More tab." : "Saved to Downloads, in the Techno folder.") : "Could not finish saving."); return; }
      var r = new FileReader(); r.onload = function () { if (!APP.add(id, String(r.result).split(",")[1])) { msg("Could not save. The phone may be out of space."); return; } at += CH; next(); }; r.readAsDataURL(blob.slice(at, at + CH));
    })(); return;
  }
  var a = document.createElement("a"), u = URL.createObjectURL(blob); a.href = u; a.download = name; document.body.appendChild(a); a.click(); a.remove(); setTimeout(function () { URL.revokeObjectURL(u); }, 60000); msg("Saved " + name);
}

// ---- script writing from the ad list ----
function write() {
  var a = ads[$("ad").value] || {}, nm = S.name || "this", dot = function (s) { s = (s || "").trim(); return !s || /[.!?]$/.test(s) ? s : s + "."; }, tag = dot(S.tag || a.tagline), l = (a.lines || []).map(dot);
  var T = ["[wave] Hi, I'm Techno! [show] This is " + nm + ". [explain] " + tag + " [thumbs] I tried it with my own two paws. [down] The link is right below.",
    "[think] I had one bright idea today. [idea] It's " + nm + "! [show] " + tag + " [shrug] I'm full of stuffing and even I can work it. [you] So you will be fine. [down] Tap the link.",
    "[walkin] Breaking news from the toy shelf! [show] " + nm + " is here. [present] " + (l[0] || tag) + " [explain2] " + (l[1] || "") + " [hug] I love it. [bigwave] Go get it!"];
  $("script").value = T[turn++ % T.length].replace(/ +/g, " "); S.script = $("script").value; keep(); msg("");
}
function fillAds() {
  fetch(ADS).then(function (r) { return r.json(); }).then(function (j) {
    ads = (j.ads || []).filter(function (a) { return a && a.name; });
    ads.forEach(function (a, i) { var o = document.createElement("option"); o.value = i; o.textContent = a.name; $("ad").appendChild(o); });
  }).catch(function () { $("ad").options[0].textContent = "Type my own (the ad list did not load)"; });
}

// ---- controls ----
function buttons(host, list, on, tap) { host.textContent = ""; list.forEach(function (q) { var b = document.createElement("button"); b.textContent = q[1]; b.dataset.v = q[0]; b.onclick = function () { tap(q[0], b); }; host.appendChild(b); }); mark(host, on); }
function mark(host, v) { [].forEach.call(host.children, function (b) { if (b.dataset.v != null) { b.classList.toggle("on", b.dataset.v === v); b.setAttribute("aria-pressed", b.dataset.v === v); } }); }
function tab(k) { ["say", "moves", "scene", "voice"].forEach(function (s) { $(s).classList.toggle("hide", s !== k); }); [].forEach.call($("tabs").children, function (b) { b.classList.toggle("on", b.dataset.t === k); }); }
function shapeTo(v) { S.shape = v; cv.width = SIZES[v][0]; cv.height = SIZES[v][1]; mark($("shape"), v); }
function voiceTo(v) { S.voice = v; mark($("vmode"), v); ["mumble", "eleven", "mine"].forEach(function (m) { $("v-" + m).classList.toggle("hide", m !== v); }); }
function dropBg() { if (bgVid) { bgVid.pause(); URL.revokeObjectURL(bgVid.src); bgVid.remove(); } if (bgNode) bgNode.disconnect(); bgVid = bgImg = bgNode = null; }
function image(f, ok) { var i = new Image(), u = URL.createObjectURL(f); i.onload = function () { ok(i); }; i.onerror = function () { msg("That picture did not open."); }; i.src = u; }
var movesList = Object.keys(Techno.MOVES).map(function (k) { return [k, Techno.MOVES[k].name]; });
[].forEach.call($("tabs").children, function (b) { b.onclick = function () { tab(b.dataset.t); }; });
buttons($("chips"), [["show", "Show product"], ["hide", "Hide product"]].concat(movesList, Object.keys(Techno.MOODS).map(function (k) { return [k, "Mood " + k]; })), null, function (k) {
  var t = $("script"), a = t.selectionStart, s = t.value, ins = "[" + k + "] "; if (a > 0 && !/\s/.test(s[a - 1])) ins = " " + ins;
  t.value = s.slice(0, a) + ins + s.slice(t.selectionEnd); t.selectionStart = t.selectionEnd = a + ins.length; S.script = t.value; keep(); if (!show) bear.play(k);
});
buttons($("mgrid"), movesList, null, function (k) { bear.stay = {}; bear.play(k); if (k === "walkout") setTimeout(function () { if (!show) bear.play("walkin"); }, 2800); });
buttons($("ogrid"), Object.keys(Techno.MOODS).map(function (k) { return [k, k[0].toUpperCase() + k.slice(1)]; }), "happy", function (k) { bear.mood(k); mark($("ogrid"), k); });
buttons($("fgrid"), Object.keys(Techno.FURS).map(function (k) { return [k, k[0].toUpperCase() + k.slice(1)]; }), S.fur, function (k) { bear.fur = S.fur = k; mark($("fgrid"), k); keep(); });
buttons($("bgs"), Object.keys(BGS).map(function (k) { return [k, BGS[k]]; }), S.bg, function (k) { if (show) return; dropBg(); S.bg = k; mark($("bgs"), k); keep(); });
[].forEach.call($("shape").children, function (b) { b.onclick = function () { if (show) return; shapeTo(b.dataset.v); S.x = S.shape === "tall" ? .5 : .73; S.y = .93; keep(); }; });
[].forEach.call($("vmode").children, function (b) { b.onclick = function () { voiceTo(b.dataset.v); keep(); }; });
$("play").onclick = function () { start(false); }; $("save").onclick = function () { start(true); }; $("write").onclick = write;
$("script").oninput = function () { S.script = this.value; keep(); };
$("pname").oninput = function () { S.name = this.value.trim(); S.tag = ""; keep(); }; $("purl").oninput = function () { S.url = this.value.trim(); keep(); };
$("ad").onchange = function () { var a = ads[this.value]; if (!a) return; S.name = $("pname").value = a.name; S.tag = a.tagline || ""; S.url = $("purl").value = (a.url || "").replace(/^https?:\/\//, "").replace(/\/$/, ""); keep(); write(); };
$("size").oninput = function () { S.size = +this.value; keep(); }; $("pitch").oninput = function () { S.pitch = +this.value; keep(); };
$("caps").onchange = function () { S.caps = this.checked; keep(); }; $("end").onchange = function () { S.end = this.checked; keep(); }; $("clipsound").onchange = function () { S.clipSound = this.checked; keep(); };
$("bgfile").onchange = function () {
  var f = this.files[0]; this.value = ""; if (!f || show) return; dropBg(); mark($("bgs"), "");
  if (/^image/.test(f.type)) { image(f, function (i) { bgImg = i; }); return; }
  var v = document.createElement("video"); v.playsInline = true; v.loop = true; v.muted = true; v.preload = "auto"; v.src = URL.createObjectURL(f); v.style.cssText = "position:fixed;width:2px;height:2px;opacity:.01;pointer-events:none;left:0;top:0"; document.body.appendChild(v);
  v.onloadeddata = function () { v.currentTime = .01; }; v.onerror = function () { if (bgVid === v) { dropBg(); mark($("bgs"), S.bg); } msg("That clip did not open."); }; bgVid = v;
};
$("pic").onchange = function () { var f = this.files[0]; this.value = ""; if (f) image(f, function (i) { pic = i; }); }; $("nopic").onclick = function () { pic = null; };
$("snd").onchange = function () { var f = this.files[0]; this.value = ""; if (!f) return; audio().then(function () { return f.arrayBuffer(); }).then(function (b) { return actx.decodeAudioData(b); }).then(function (b) { mine = b; $("sndname").textContent = f.name + ", " + Math.round(b.duration) + " seconds. His mouth follows how loud it is."; }).catch(function () { msg("That sound file did not open."); }); };
$("key").onchange = function () { try { localStorage.setItem(KEY, this.value.trim()); } catch (e) {} };
$("getv").onclick = function () { msg("Loading voices"); eleven("/voices").then(function (j) { var p = $("vpick"); p.textContent = ""; (j.voices || []).forEach(function (v) { var o = document.createElement("option"); o.value = v.voice_id; o.textContent = v.name; if (v.voice_id === S.vid) o.selected = true; p.appendChild(o); }); p.onchange(); msg(p.options.length ? "" : "No voices on that account."); }).catch(function (e) { msg(e.message); }); };
$("vpick").onchange = function () { S.vid = this.value; S.vname = this.selectedIndex >= 0 ? this.options[this.selectedIndex].textContent : ""; keep(); };
$("svg").onclick = function () { deliver(new Blob([bear.svg()], { type: "image/svg+xml" }), "svg"); };
$("png").onclick = function () { var a = document.createElement("canvas"); a.width = 1400; a.height = 1600; bear.draw(a.getContext("2d"), 700 - bear.v.x * 1.5, 1540, 1.5, false); a.toBlob(function (b) { deliver(b, "png"); }); };
var drag = null;
function at(e) { var r = cv.getBoundingClientRect(); return [(e.clientX - r.left) / r.width, (e.clientY - r.top) / r.height]; }
cv.onpointerdown = function (e) { var p = at(e); drag = [p[0] - S.x, p[1] - S.y]; cv.setPointerCapture(e.pointerId); };
cv.onpointermove = function (e) { if (!drag) return; var p = at(e); S.x = Math.max(0, Math.min(1, p[0] - drag[0])); S.y = Math.max(.3, Math.min(1.25, p[1] - drag[1])); };
cv.onpointerup = cv.onpointercancel = function () { drag = null; keep(); };

$("script").value = S.script; $("pname").value = S.name; $("purl").value = S.url; $("size").value = S.size; $("pitch").value = S.pitch; $("caps").checked = S.caps; $("end").checked = S.end; $("clipsound").checked = S.clipSound; $("key").value = savedKey();
if (APP && APP.hasKey && APP.hasKey()) $("keybox").classList.add("hide");
if (S.vid) { $("vpick").options[0].value = S.vid; $("vpick").options[0].textContent = S.vname || "Saved voice"; }
shapeTo(S.shape); voiceTo(S.voice); tab("say"); fillAds(); requestAnimationFrame(frame);
window.technoPage = { read: read, state: S, showing: function () { return show; }, bear: bear, stopShow: stop };
})();
