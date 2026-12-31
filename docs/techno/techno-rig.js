// PURPLE PHONE EDIT: Techno, the stuffed bear puppet. One file, no libraries, reusable in any app.
//
// The rules that keep him easy to animate:
//  1. A pose is only a list of numbers. Leave any number out and it goes back to rest.
//  2. Every number is clamped, so no pose can break him.
//  3. Nothing jumps. Every number rides a spring, so any move can follow any other move.
//  4. Arms and legs are stuffed tubes with no elbows or knees. Say where the paw goes, the tube bends itself.
//  5. Each arm, the head, the face and the feet are separate, so moves can overlap.
//  6. Talking only touches the mouth, so he can talk through every move.
//  7. He always breathes and blinks.
//  8. Every shape is closed, flat and has the same thick outline, so he exports as clean vector art.
(function (root) {
"use strict";
var LINE = 15, INK = "#17233a";
var FURS = {
  tungsten: { fur: "#93a9c4", soft: "#f3ead9", inner: "#6d86a6" },
  honey: { fur: "#eab054", soft: "#fff1d2", inner: "#c98a2e" },
  cocoa: { fur: "#a9714b", soft: "#f4dfc8", inner: "#7f4f30" },
  snow: { fur: "#f1f4f8", soft: "#ffffff", inner: "#c4d3e6" }
};
// name: [rest, lowest, highest, spring]
var P = {
  x: [0, -900, 900, 90], y: [0, -420, 60, 260], rot: [0, -40, 40, 160], squash: [0, -.3, .35, 300],
  lean: [0, -28, 28, 170], turn: [1, -1, 1, 200],
  headX: [0, -45, 45, 200], headY: [0, -35, 45, 220], tilt: [0, -28, 28, 180], lookX: [0, -1, 1, 220], lookY: [0, -1, 1, 220],
  Lx: [-192, -345, 215, 260], Ly: [-190, -600, -60, 260], Lthumb: [0, 0, 1, 260], Lpoint: [0, 0, 1, 260], Lsize: [1, .8, 1.7, 220],
  Rx: [192, -215, 345, 260], Ry: [-190, -600, -60, 260], Rthumb: [0, 0, 1, 260], Rpoint: [0, 0, 1, 260], Rsize: [1, .8, 1.7, 220],
  LfootX: [-80, -190, 30, 300], LfootY: [0, -170, 0, 300], RfootX: [80, -30, 190, 300], RfootY: [0, -170, 0, 300],
  eyeL: [1, 0, 1.35, 700], eyeR: [1, 0, 1.35, 700], browY: [0, -1, 1, 300], browA: [0, -1, 1, 300],
  smile: [.65, -1, 1, 260], bulb: [0, 0, 1, 260], blush: [.35, 0, 1, 90],
  open: [0, 0, 1, 1500], wide: [0, 0, 1, 1100], round: [0, 0, 1, 1100], teeth: [0, 0, 1, 1100], tongue: [0, 0, 1, 1100]
};
var KEYS = Object.keys(P);
function clamp(v, a, b) { return v < a ? a : v > b ? b : v; }
function lerp(a, b, t) { return a + (b - a) * t; }
function rest() { var o = {}; KEYS.forEach(function (k) { o[k] = P[k][0]; }); return o; }
function sin(t, hz) { return Math.sin(t * Math.PI * 2 * hz); }

// Moods hold until the next one.
var MOODS = {
  happy: { browY: .25, browA: .12, smile: .8 },
  excited: { smile: 1, eyeL: 1.15, eyeR: 1.15, browY: .6, blush: .7 },
  calm: { smile: .3, eyeL: .75, eyeR: .75, browY: 0, blush: .2 },
  curious: { smile: .2, browY: .5, browA: .15, tilt: 7, eyeL: 1.15, eyeR: 1 },
  serious: { smile: -.1, browA: -.55, browY: -.25, eyeL: .85, eyeR: .85, blush: 0 },
  sad: { smile: -.75, browA: .8, browY: .25, eyeL: .8, eyeR: .8, headY: 16, blush: 0 },
  grumpy: { smile: -.7, browA: -1, browY: -.5, eyeL: .7, eyeR: .7, blush: .5 },
  shocked: { smile: -.2, browY: 1, eyeL: 1.35, eyeR: 1.35, blush: 0 },
  sleepy: { smile: .15, eyeL: .3, eyeR: .3, browY: -.2, headY: 14, blush: .3 },
  smug: { smile: .9, eyeL: .55, eyeR: .8, browA: -.3, browY: .1, tilt: -6 }
};
// d is how long the move lasts. f gets the seconds since it started and gives back only the numbers it cares about.
var MOVES = {
  wave: { name: "Wave", d: 1.9, f: function (t) { return { Rx: 262 + 42 * sin(t, 2.4), Ry: -545, tilt: -6, smile: 1, browY: .5 }; } },
  bigwave: { name: "Wave both", d: 2, f: function (t) { var s = 38 * sin(t, 2.2); return { Rx: 265 + s, Ry: -545, Lx: -265 + s, Ly: -545, smile: 1, browY: .6, y: -14 * Math.abs(sin(t, 1.1)) }; } },
  left: { name: "Point left", d: 1.8, f: function (t) { return { Lx: -345 - 8 * sin(t, 1.5), Ly: -385, Lpoint: 1, lookX: -.9, lean: -5, browY: .4 }; } },
  right: { name: "Point right", d: 1.8, f: function (t) { return { Rx: 345 + 8 * sin(t, 1.5), Ry: -385, Rpoint: 1, lookX: .9, lean: 5, browY: .4 }; } },
  up: { name: "Point up", d: 1.8, f: function (t) { return { Rx: 248, Ry: -575 - 14 * Math.abs(sin(t, 1.4)), Rpoint: 1, lookY: -.9, lookX: .3, browY: .7 }; } },
  down: { name: "Point down", d: 2, f: function (t) { var b = 16 * Math.abs(sin(t, 1.5)); return { Lx: -215, Ly: -140 + b, Rx: 215, Ry: -140 + b, Lpoint: 1, Rpoint: 1, lookY: .8, browY: .5, squash: .03 }; } },
  you: { name: "Point at you", d: 1.7, f: function (t) { return { Rx: 118, Ry: -300, Rsize: 1.5 + .08 * sin(t, 2), Rpoint: .0, lean: 3, browY: .4, headY: 8, smile: .95 }; } },
  thumbs: { name: "Thumbs up", d: 1.8, f: function (t) { return { Rx: 235, Ry: -415 - 10 * Math.abs(sin(t, 1.6)), Rthumb: 1, Rsize: 1.15, smile: 1, tilt: 5, eyeL: t > .5 && t < .95 ? 0 : 1 }; } },
  thumbs2: { name: "Two thumbs up", d: 1.9, f: function (t) { var b = 14 * Math.abs(sin(t, 1.6)); return { Rx: 235, Ry: -410 - b, Lx: -235, Ly: -410 - b, Rthumb: 1, Lthumb: 1, smile: 1, browY: .6 }; } },
  shrug: { name: "Shrug", d: 1.7, f: function (t) { return { Lx: -268, Ly: -372, Rx: 268, Ry: -372, tilt: 11, headY: 16, browY: .9, browA: .4, smile: 0, lookX: .3 }; } },
  clap: { name: "Clap", d: 1.8, f: function (t) { var g = 34 + 66 * Math.abs(sin(t, 1.7)); return { Lx: -g, Ly: -330, Rx: g, Ry: -330, smile: 1, y: -8 * Math.abs(sin(t, 1.7)) }; } },
  cheer: { name: "Cheer", d: 1.9, f: function (t) { var b = Math.abs(sin(t, 1.3)); return { Lx: -255, Ly: -545 - 40 * b, Rx: 255, Ry: -545 - 40 * b, y: -75 * b, squash: .1 - .16 * b, smile: 1, browY: .8, LfootX: -100, RfootX: 100, blush: .8 }; } },
  think: { name: "Think", d: 2.2, f: function (t) { return { Rx: 78, Ry: -372, Lx: -30, Ly: -262, lookX: -.55, lookY: -.7, tilt: -8, browA: -.25, browY: .4, smile: 0, bulb: .25 + .25 * sin(t, 3) }; } },
  idea: { name: "Idea", d: 1.8, f: function (t) { return { Rx: 250, Ry: -575, Rpoint: 1, bulb: 1, eyeL: 1.3, eyeR: 1.3, browY: 1, smile: 1, y: t < .35 ? -70 : 0, squash: t < .35 ? -.12 : 0 }; } },
  facepalm: { name: "Facepalm", d: 1.9, f: function (t) { return { Rx: 60, Ry: -545, headY: 20, headX: 6 * sin(t, 1.2), lookY: .5, eyeL: 0, eyeR: 0, smile: -.5, browA: .4 }; } },
  laugh: { name: "Laugh", d: 1.9, f: function (t) { return { Lx: -55, Ly: -225, Rx: 55, Ry: -225, eyeL: 0, eyeR: 0, smile: 1, open: .5 + .35 * sin(t, 4), headY: 9 * sin(t, 4), lookY: -.4, lean: -3, squash: .03 * sin(t, 4), blush: .9 }; } },
  nod: { name: "Nod", d: 1.1, f: function (t) { return { headY: 20 * Math.max(0, sin(t, 1.9)), lookY: .55 * Math.max(0, sin(t, 1.9)) }; } },
  no: { name: "Shake no", d: 1.3, f: function (t) { return { lookX: .8 * sin(t, 1.8), headX: 14 * sin(t, 1.8), browA: .3, smile: -.2 }; } },
  bow: { name: "Bow", d: 1.7, f: function (t) { return { headY: 45, lookY: 1, squash: .1, Rx: 25, Ry: -255, Lx: -285, Ly: -250, eyeL: 0, eyeR: 0, smile: .9 }; } },
  hips: { name: "Hands on hips", d: 2.2, f: function (t) { return { Lx: -132, Ly: -205, Rx: 132, Ry: -205, squash: -.03, smile: .9, browA: -.2, browY: .4 }; } },
  explain: { name: "Explain", d: 1.6, f: function (t) { return { Rx: 235, Ry: -330 - 26 * sin(t, 1.1), Lx: -165, Ly: -225, tilt: 4, browY: .3 }; } },
  explain2: { name: "Explain more", d: 1.6, f: function (t) { return { Lx: -235, Ly: -330 - 26 * sin(t, 1.1), Rx: 165, Ry: -225, tilt: -4, browY: .3 }; } },
  present: { name: "Ta da", d: 1.9, f: function (t) { return { Lx: -325, Ly: -400, Rx: 325, Ry: -400, smile: 1, browY: .7, squash: t < .2 ? .12 : -.03 }; } },
  big: { name: "So big", d: 1.7, f: function (t) { var g = clamp(t / .7, 0, 1); return { Lx: lerp(-50, -330, g), Rx: lerp(50, 330, g), Ly: -340, Ry: -340, eyeL: 1.2, eyeR: 1.2, browY: .8 }; } },
  small: { name: "So small", d: 1.7, f: function (t) { return { Lx: -46, Rx: 46, Ly: -330, Ry: -330, headY: 18, lookY: .6, eyeL: .6, eyeR: .6, browY: -.2, smile: .3 }; } },
  hug: { name: "Hug", d: 1.8, f: function (t) { return { Lx: 48, Ly: -315, Rx: -48, Ry: -270, eyeL: 0, eyeR: 0, tilt: 8 * sin(t, .7), smile: 1, blush: 1 }; } },
  flex: { name: "Flex", d: 1.9, f: function (t) { var b = 10 * sin(t, 2); return { Lx: -232, Ly: -500 + b, Rx: 232, Ry: -500 + b, Lsize: 1.15, Rsize: 1.15, browA: -.6, smile: .9, squash: .03 * sin(t, 2) }; } },
  salute: { name: "Salute", d: 1.6, f: function (t) { return { Rx: 172, Ry: -585, Lx: -150, Ly: -180, squash: -.05, browA: -.3, smile: .6 }; } },
  scared: { name: "Scared", d: 1.7, f: function (t) { return { Lx: -95, Ly: -430, Rx: 95, Ry: -430, eyeL: 1.35, eyeR: 1.35, browY: 1, browA: .8, smile: -.8, x: 7 * sin(t, 9), squash: .08 }; } },
  dance: { name: "Dance", d: 3.2, f: function (t) { var s = sin(t, 1), h = Math.abs(sin(t, 1)); return { lean: 10 * s, headX: 20 * s, tilt: -9 * s, y: -20 * h, Lx: -225, Ly: -370 - 130 * s, Rx: 225, Ry: -370 + 130 * s, LfootY: s > 0 ? -45 * h : 0, RfootY: s < 0 ? -45 * h : 0, smile: 1, squash: .05 - .09 * h }; } },
  jump: { name: "Jump", d: 1, f: function (t) { return t < .22 ? { squash: .3, Lx: -200, Rx: 200, Ly: -150, Ry: -150 } : t < .62 ? { y: -260, squash: -.18, Lx: -250, Rx: 250, Ly: -520, Ry: -520, LfootX: -110, RfootX: 110, smile: 1, eyeL: 1.2, eyeR: 1.2 } : { squash: .18 }; } },
  spin: { name: "Spin", d: 1.3, f: function (t) { return { turn: Math.cos(clamp(t / 1.05, 0, 1) * Math.PI * 4), y: -36 * Math.abs(sin(t, .95)), Lx: -245, Rx: 245, Ly: -340, Ry: -340, smile: 1 }; } },
  walkin: { name: "Walk in", d: 2.1, hard: true, f: function (t) { return walk(t, -780 * (1 - clamp(t / 1.75, 0, 1)), t < 1.75); } },
  walkout: { name: "Walk out", d: 2.4, hard: true, stay: { x: 900 }, f: function (t) { return walk(t, 900 * clamp(t / 2.1, 0, 1), true); } },
  pop: { name: "Pop up", d: 1.2, hard: true, f: function (t) { return t < .05 ? { y: 60, squash: .35 } : { y: t < .4 ? -110 : 0, squash: t < .4 ? -.15 : 0, Lx: -250, Rx: 250, Ly: -480, Ry: -480, smile: 1, eyeL: 1.2, eyeR: 1.2 }; } }
};
function walk(t, x, on) {
  if (!on) return { x: x };
  var s = sin(t, 1.7), h = Math.abs(s);
  return { x: x, y: -16 * h, lean: 4, lookX: .6, tilt: 5 * s, LfootX: -80 + 50 * s, RfootX: 80 - 50 * s, LfootY: s > 0 ? -48 * h : 0, RfootY: s < 0 ? -48 * h : 0, Lx: -178 - 40 * s, Rx: 178 - 40 * s, Ly: -200, Ry: -200, squash: .04 - .06 * h };
}

// ---- the puppet ----
function Techno(opt) {
  opt = opt || {};
  this.fur = FURS[opt.fur] ? opt.fur : "tungsten";
  this.v = rest(); this.s = {}; var s = this.s;
  KEYS.forEach(function (k) { s[k] = 0; });
  this.reset();
}
Techno.prototype.reset = function () {
  this.v = rest(); var s = this.s; KEYS.forEach(function (k) { s[k] = 0; });
  this.t = 0; this.acts = []; this.moodName = "happy"; this.moodAt = 0; this.stay = {}; this.nextBlink = 1.6; this.blink = -1; this.ear = 0; this.earV = 0;
  this.mouth = null; this.rem = 0; this.seed = 7;
};
Techno.prototype.rand = function () { this.seed = (this.seed * 16807) % 2147483647; return this.seed / 2147483647; };
Techno.prototype.mood = function (n) { if (MOODS[n]) this.moodName = n; };
Techno.prototype.play = function (n) {
  if (MOODS[n]) { this.mood(n); return true; }
  var m = MOVES[n]; if (!m) return false;
  if (m.hard) { // entrances start from where the move starts, not from a glide
    var first = m.f(0), v = this.v, s = this.s; this.stay = {};
    ["x", "y", "squash"].forEach(function (k) { if (first[k] != null) { v[k] = first[k]; s[k] = 0; } });
  }
  this.acts.push({ m: m, at: this.t });
  if (this.acts.length > 6) this.acts.shift();
  return true;
};
// Speech sends mouth numbers here every frame, or null for quiet.
Techno.prototype.say = function (m) { this.mouth = m; };
Techno.prototype.step = function (dt) {
  this.rem += Math.min(dt, .25);
  while (this.rem >= 1 / 120) { this.rem -= 1 / 120; this.tick(1 / 120); }
};
Techno.prototype.tick = function (dt) {
  var self = this, t = (this.t += dt), g = rest(), k, mood = MOODS[this.moodName];
  for (k in mood) g[k] = mood[k];
  for (k in this.stay) g[k] = this.stay[k];
  // breathing
  g.squash += .012 * sin(t, .33); g.headY += 3 * sin(t, .33); g.Ly += 4 * sin(t, .33); g.Ry += 4 * sin(t, .33); g.tilt += 1.6 * sin(t, .13);
  this.acts = this.acts.filter(function (a) {
    var u = t - a.at;
    if (u >= a.m.d) { if (a.m.stay) self.stay = a.m.stay; return false; }
    var w = a.m.hard ? 1 : clamp(u / .16, 0, 1) * clamp((a.m.d - u) / .22, 0, 1), o = a.m.f(u);
    for (var q in o) g[q] = lerp(g[q], o[q], w);
    return true;
  });
  if (this.mouth) { // talking: only the mouth, plus a small bob
    for (k in this.mouth) g[k] = this.mouth[k];
    g.headY -= 7 * (this.mouth.open || 0);
  }
  if (this.blink < 0 && t > this.nextBlink) this.blink = t;
  if (this.blink >= 0) { if (t - this.blink < .11) { g.eyeL = 0; g.eyeR = 0; } else { this.blink = -1; this.nextBlink = t + 1.4 + this.rand() * 3; } }
  var v = this.v, s = this.s, px = v.x + v.headX;
  KEYS.forEach(function (n) {
    var r = P[n], kk = r[3], goal = clamp(isFinite(g[n]) ? g[n] : r[0], r[1], r[2]);
    s[n] += ((goal - v[n]) * kk - s[n] * 1.45 * Math.sqrt(kk)) * dt;
    v[n] += s[n] * dt;
    var pad = (r[2] - r[1]) * .06;
    if (v[n] < r[1] - pad) { v[n] = r[1] - pad; s[n] = 0; } else if (v[n] > r[2] + pad) { v[n] = r[2] + pad; s[n] = 0; }
  });
  var ev = clamp(((v.x + v.headX - px) / dt) * -.02 + s.tilt * -.05, -16, 16); // floppy ears and bulb
  this.earV += ((ev - this.ear) * 260 - this.earV * 13) * dt; this.ear += this.earV * dt;
};

// ---- drawing: builds a list of flat shapes, used by both the canvas and the SVG export ----
function n(v) { return Math.round(v * 10) / 10; }
function ell(cx, cy, rx, ry) { rx = Math.max(.1, rx); ry = Math.max(.1, ry); return "M" + n(cx - rx) + " " + n(cy) + "A" + n(rx) + " " + n(ry) + " 0 1 0 " + n(cx + rx) + " " + n(cy) + "A" + n(rx) + " " + n(ry) + " 0 1 0 " + n(cx - rx) + " " + n(cy) + "Z"; }
function hex(cx, cy, r) { var d = "", i; for (i = 0; i < 6; i++) d += (i ? "L" : "M") + n(cx + r * Math.cos(i * Math.PI / 3)) + " " + n(cy + r * Math.sin(i * Math.PI / 3)); return d + "Z"; }
function rr(x, y, w, h, r) { return "M" + n(x + r) + " " + n(y) + "H" + n(x + w - r) + "Q" + n(x + w) + " " + n(y) + " " + n(x + w) + " " + n(y + r) + "V" + n(y + h - r) + "Q" + n(x + w) + " " + n(y + h) + " " + n(x + w - r) + " " + n(y + h) + "H" + n(x + r) + "Q" + n(x) + " " + n(y + h) + " " + n(x) + " " + n(y + h - r) + "V" + n(y + r) + "Q" + n(x) + " " + n(y) + " " + n(x + r) + " " + n(y) + "Z"; }
function shape(d, fill, sw, stroke) { return { d: d, fill: fill, sw: sw == null ? LINE : sw, stroke: stroke || INK }; }
function line(d, w, c, dash) { return { d: d, fill: null, sw: w, stroke: c || INK, dash: dash }; }
function group(m, kids, clip) { return { m: m, kids: kids, clip: clip }; }
function rotAt(deg, cx, cy, tx, ty) { var a = deg * Math.PI / 180, c = Math.cos(a), s = Math.sin(a); return [c, s, -s, c, cx - c * cx + s * cy + (tx || 0), cy - s * cx - c * cy + (ty || 0)]; }
// Several overlapping parts that read as one outlined shape.
function blob(parts, fur) {
  var out = [];
  parts.forEach(function (p) { out.push(p.w ? line(p.d, p.w + LINE * 2, INK) : shape(p.d, INK, LINE * 2)); });
  parts.forEach(function (p) { out.push(p.w ? line(p.d, p.w, fur) : { d: p.d, fill: fur, sw: 0 }); });
  return out;
}
function limb(sx, sy, hx, hy, len, side) {
  var dx = hx - sx, dy = hy - sy, d = Math.hypot(dx, dy) || 1, max = len * 1.12;
  if (d > max) { hx = sx + dx / d * max; hy = sy + dy / d * max; dx = hx - sx; dy = hy - sy; d = max; }
  var bulge = Math.sqrt(Math.max(0, len * len - d * d)) * .62, nx = -dy / d, ny = dx / d;
  var dot = nx * side + ny * .75; bulge *= clamp(dot * 2.2, -1, 1);
  var cx = sx + dx / 2 + nx * bulge, cy = sy + dy / 2 + ny * bulge;
  return { d: "M" + n(sx) + " " + n(sy) + "Q" + n(cx) + " " + n(cy) + " " + n(hx) + " " + n(hy), hx: hx, hy: hy, a: Math.atan2(hy - cy, hx - cx) };
}
function arm(v, L, C) {
  var side = L ? -1 : 1, k = L ? "L" : "R", l = limb(108 * side, -338, v[k + "x"], v[k + "y"], 236, side), z = v[k + "size"];
  var parts = [{ d: l.d, w: 66 }], pt = v[k + "point"], th = v[k + "thumb"], r = 47 * z;
  if (pt > .05) { var e = r + 40 * pt; parts.push({ d: "M" + n(l.hx) + " " + n(l.hy) + "L" + n(l.hx + Math.cos(l.a) * e) + " " + n(l.hy + Math.sin(l.a) * e), w: 34 }); }
  if (th > .05) parts.push({ d: "M" + n(l.hx - side * 20) + " " + n(l.hy) + "L" + n(l.hx - side * 33) + " " + n(l.hy - r - 17 * th), w: 42 });
  parts.push({ d: ell(l.hx, l.hy, r, r) });
  var out = blob(parts, C.fur);
  if (z > 1.2) out.push({ d: ell(l.hx, l.hy + 8 * z, 21 * z, 17 * z), fill: C.soft, sw: 0 }, { d: ell(l.hx - 19 * z, l.hy - 15 * z, 7 * z, 7 * z), fill: C.soft, sw: 0 }, { d: ell(l.hx, l.hy - 23 * z, 7 * z, 7 * z), fill: C.soft, sw: 0 }, { d: ell(l.hx + 19 * z, l.hy - 15 * z, 7 * z, 7 * z), fill: C.soft, sw: 0 });
  else if (th > .5) out.push(line("M" + n(l.hx + side * 6) + " " + n(l.hy - 13) + "h" + side * 27 + "M" + n(l.hx + side * 6) + " " + n(l.hy + 3) + "h" + side * 29 + "M" + n(l.hx + side * 6) + " " + n(l.hy + 19) + "h" + side * 25, 7)); // curled fingers
  else out.push(line("M" + n(l.hx - 13) + " " + n(l.hy + 14) + "v14M" + n(l.hx + 13) + " " + n(l.hy + 14) + "v14", 7)); // paw stitches
  return out;
}
function leg(v, L, C) {
  var side = L ? -1 : 1, k = L ? "L" : "R", fx = v[k + "footX"], fy = v[k + "footY"] - 38, l = limb(60 * side, -150, fx, fy, 122, side);
  return blob([{ d: l.d, w: 78 }, { d: ell(l.hx + side * 9, l.hy, 66, 40) }], C.fur).concat([{ d: ell(l.hx + side * 13, l.hy + 7, 34, 20), fill: C.soft, sw: 0 }]);
}
function eye(x, y, open, v, mirror) {
  if (open < .16) return [line("M" + n(x - 22) + " " + n(y + 5) + "Q" + n(x) + " " + n(y - (v.smile > 0 ? 20 : -16)) + " " + n(x + 22) + " " + n(y + 5), 11)];
  var ry = 29 * Math.min(1.2, open), rx = 20 + 3 * Math.max(0, open - 1);
  return [{ d: ell(x, y, rx, ry), fill: INK, sw: 0 }, { d: ell(x + 6 + v.lookX * 4, y - ry * .38, 7.5, Math.min(7.5, ry * .4)), fill: "#fff", sw: 0 }];
}
function mouthShapes(v, cx, cy, C) {
  var w = 33 + 20 * v.wide - 14 * v.round + 7 * Math.max(0, v.smile), s = v.smile * (1 - .55 * v.round), op = v.open;
  var y0 = cy - s * 9, up = cy + s * 15 - op * 9 * v.round, lo = cy + s * 15 + op * 88;
  if (op < .07) return [line("M" + n(cx - w) + " " + n(y0) + "Q" + n(cx) + " " + n(cy + s * 21) + " " + n(cx + w) + " " + n(y0), 11)];
  var d = "M" + n(cx - w) + " " + n(y0) + "Q" + n(cx) + " " + n(up) + " " + n(cx + w) + " " + n(y0) + "C" + n(cx + w * .95) + " " + n(lo * .75 + y0 * .25) + " " + n(cx + w * .55) + " " + n(lo * .88 + y0 * .12) + " " + n(cx) + " " + n(lo * .88 + y0 * .12) + "S" + n(cx - w * .95) + " " + n(lo * .75 + y0 * .25) + " " + n(cx - w) + " " + n(y0) + "Z";
  var low = lo * .88 + y0 * .12, kids = [{ d: ell(cx, low + 9 - 20 * v.tongue, w * .72, 25), fill: "#e8697a", sw: 0 }];
  if (v.teeth > .2) kids.push({ d: rr(cx - w, y0 - 14, w * 2, 26 + 8 * v.teeth, 4), fill: "#fff", sw: 0 });
  return [{ d: d, fill: "#5c1f33", sw: 0 }, group(null, kids, d), { d: d, fill: null, sw: 10, stroke: INK }];
}
Techno.prototype.shapes = function () {
  var v = this.v, C = FURS[this.fur], all = [];
  var sx = (1 + v.squash * .75) * (Math.abs(v.turn) < .06 ? .06 * (v.turn < 0 ? -1 : 1) : v.turn), sy = 1 - v.squash;
  all = all.concat(leg(v, true, C), leg(v, false, C));
  // body, belly, tool belt, tungsten hex nut
  var bodyD = "M0 -392C92 -392 142 -300 146 -214C150 -122 88 -88 0 -88C-88 -88 -150 -122 -146 -214C-142 -300 -92 -392 0 -392Z";
  var up = [
    { d: bodyD, fill: C.fur, sw: 0 },
    group(null, [
      { d: ell(v.lookX * 10, -262, 88, 104), fill: C.soft, sw: 0 },
      line("M" + n(v.lookX * 10) + " -352V-200", 6, C.inner, "13 11"),
      line("M-175 -178Q0 -128 175 -178", 52 + LINE * 1.4, INK), line("M-175 -178Q0 -128 175 -178", 52, "#1e6bff"),
      line("M-175 -190Q0 -140 175 -190", 6, "#8fbaff", "14 11")
    ], bodyD),
    { d: bodyD, fill: null, sw: LINE, stroke: INK },
    shape(hex(v.lookX * 14, -154, 33), "#dfe7f1", 11), shape(ell(v.lookX * 14, -154, 13, 13), "#ffd23f", 8)
  ];
  // head
  var hx = v.headX, hy = v.headY - 528, fx = v.lookX * 46, fy = v.lookY * 26, glow = v.bulb;
  var ear = function (side, wob) {
    var ex = side * 142 - v.lookX * 14, ey = -122 - v.lookY * 6;
    return group(rotAt(wob, side * 110, -90), [shape(ell(ex, ey, 60, 58), C.fur), { d: ell(ex + v.lookX * 5, ey + 5, 31, 30), fill: C.inner, sw: 0 }]);
  };
  var bx = -v.lookX * 8, bulb = [];
  if (glow > .12) for (var i = 0; i < 5; i++) { var a = (-150 + i * 30) * Math.PI / 180, r1 = 68, r2 = 68 + 34 * glow; bulb.push(line("M" + n(bx + Math.cos(a) * r1) + " " + n(-226 + Math.sin(a) * r1) + "L" + n(bx + Math.cos(a) * r2) + " " + n(-226 + Math.sin(a) * r2), 12, "#ffb800")); }
  bulb.push(shape("M" + n(bx - 19) + " -188C" + n(bx - 20) + " -202 " + n(bx - 40) + " -210 " + n(bx - 40) + " -234A40 40 0 1 1 " + n(bx + 40) + " -234C" + n(bx + 40) + " -210 " + n(bx + 20) + " -202 " + n(bx + 19) + " -188Z", glow > .3 ? "#ffd23f" : "#eaf3ff", 12),
    line("M" + n(bx - 13) + " -200L" + n(bx - 11) + " -232L" + n(bx) + " -218L" + n(bx + 11) + " -232L" + n(bx + 13) + " -200", 7, glow > .3 ? "#e86a00" : "#6d86a6"),
    shape(rr(bx - 25, -194, 50, 44, 8), "#aab8ca", 12), line("M" + n(bx - 22) + " -174H" + n(bx + 22), 7));
  var headD = "M0 -164C118 -164 196 -98 196 0C196 104 112 152 0 152C-112 152 -196 104 -196 0C-196 -98 -118 -164 0 -164Z";
  var by = -72 + fy - v.browY * 20, ba = v.browA * 15, mzY = 66 + fy, jaw = v.open * 16, face = [
    line("M" + n(v.lookX * 30) + " -170Q" + n(v.lookX * 56) + " -110 " + n(v.lookX * 50) + " -88", 6, C.inner, "13 11"),
    { d: ell(-122 + fx, 48 + fy, 27, 18), fill: "#ff8b94", sw: 0, o: v.blush }, { d: ell(122 + fx, 48 + fy, 27, 18), fill: "#ff8b94", sw: 0, o: v.blush },
    { d: ell(fx * 1.15, mzY + jaw * .5, 92, 66 + jaw), fill: C.soft, sw: 0 }
  ].concat(eye(-74 + fx, -10 + fy, v.eyeL, v), eye(74 + fx, -10 + fy, v.eyeR, v), [
    line("M" + n(-100 + fx) + " " + n(by - ba * -1) + "L" + n(-54 + fx) + " " + n(by - ba), 13), line("M" + n(54 + fx) + " " + n(by - ba) + "L" + n(100 + fx) + " " + n(by + ba), 13)
  ], mouthShapes(v, fx * 1.2, mzY + 25, C), [
    { d: "M" + n(fx * 1.35 - 30) + " " + n(mzY - 40) + "Q" + n(fx * 1.35) + " " + n(mzY - 58) + " " + n(fx * 1.35 + 30) + " " + n(mzY - 40) + "Q" + n(fx * 1.35 + 24) + " " + n(mzY - 8) + " " + n(fx * 1.35) + " " + n(mzY - 6) + "Q" + n(fx * 1.35 - 24) + " " + n(mzY - 8) + " " + n(fx * 1.35 - 30) + " " + n(mzY - 40) + "Z", fill: INK, sw: 0 },
    { d: ell(fx * 1.35 - 9, mzY - 38, 8, 5), fill: "#fff", sw: 0 }
  ]);
  up.push(group(rotAt(v.tilt, 0, 130, hx, hy), [ear(-1, this.ear), ear(1, this.ear), group(rotAt(this.ear * .8, 0, -160), bulb), { d: headD, fill: C.fur, sw: 0 }, group(null, face, headD), { d: headD, fill: null, sw: LINE, stroke: INK }]));
  up = up.concat(arm(v, true, C), arm(v, false, C));
  all.push(group(rotAt(v.lean, 0, -150), up));
  var R = rotAt(v.rot, 0, 0);
  return group([R[0] * sx, R[1] * sx, R[2] * sy, R[3] * sy, v.x, v.y], all);
};
function paint(c, s) {
  if (s.kids) {
    c.save(); if (s.m) c.transform(s.m[0], s.m[1], s.m[2], s.m[3], s.m[4], s.m[5]);
    if (s.clip) c.clip(new Path2D(s.clip));
    for (var i = 0; i < s.kids.length; i++) paint(c, s.kids[i]);
    c.restore(); return;
  }
  var p = new Path2D(s.d); if (s.o != null) c.globalAlpha *= s.o;
  if (s.fill) { c.fillStyle = s.fill; c.fill(p); }
  if (s.sw) { c.lineWidth = s.sw; c.strokeStyle = s.stroke; c.setLineDash(s.dash ? s.dash.split(" ").map(Number) : []); c.stroke(p); }
  if (s.o != null) c.globalAlpha /= s.o || 1;
}
// x, y is where his feet stand. scale 1 is 830 tall.
Techno.prototype.draw = function (c, x, y, scale, shadow) {
  c.save(); c.translate(x, y); c.scale(scale, scale); c.lineJoin = "round"; c.lineCap = "round";
  if (shadow) { var k = clamp(1 + this.v.y / 500, .4, 1); c.fillStyle = "rgba(23,35,58,.2)"; c.beginPath(); c.ellipse(this.v.x, 4, 175 * k, 24 * k, 0, 0, 7); c.fill(); }
  paint(c, this.shapes()); c.restore();
};
function svg(s, id) {
  if (s.kids) {
    var pre = "", at = s.m ? ' transform="matrix(' + s.m.map(function (q) { return Math.round(q * 1e4) / 1e4; }).join(" ") + ')"' : "";
    if (s.clip) { var c = "c" + (++id.n); pre = '<clipPath id="' + c + '"><path d="' + s.clip + '"/></clipPath>'; at += ' clip-path="url(#' + c + ')"'; }
    return pre + "<g" + at + ">" + s.kids.map(function (k) { return svg(k, id); }).join("") + "</g>";
  }
  return '<path d="' + s.d + '" fill="' + (s.fill || "none") + '"' + (s.sw ? ' stroke="' + s.stroke + '" stroke-width="' + n(s.sw) + '"' + (s.dash ? ' stroke-dasharray="' + s.dash + '"' : "") : "") + (s.o != null ? ' opacity="' + Math.round(s.o * 100) / 100 + '"' : "") + "/>";
}
Techno.prototype.svg = function () {
  var x = this.v.x;
  return '<svg xmlns="http://www.w3.org/2000/svg" viewBox="' + n(x - 460) + ' -1000 920 1040" stroke-linecap="round" stroke-linejoin="round">' + svg(this.shapes(), { n: 0 }) + "</svg>";
};
root.Techno = Techno; Techno.MOVES = MOVES; Techno.MOODS = MOODS; Techno.FURS = FURS; Techno.PARTS = P; Techno.INK = INK;
})(typeof window !== "undefined" ? window : globalThis);
