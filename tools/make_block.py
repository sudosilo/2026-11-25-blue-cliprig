# GREEN PHONE EDIT: builds ad-footer-block.html from the official creator seal.
import json, sys
seal_path, ads_path, out_path = sys.argv[1], sys.argv[2], sys.argv[3]
src = open(seal_path).read()
ads = json.load(open(ads_path))["ads"]

old_head = """       Drop this ONE block into any HTML page, anywhere before </body>.
       The only thing you edit is the CONFIG object on the next few lines."""
new_head = """       Drop this ONE block into any HTML page, anywhere before </body>.
       The only thing you edit is the CONFIG object on the next few lines.
       GREEN PHONE EDIT: the first visit each hour shows this official seal.
       Every other visit shows one ad from the shared ad list, a different
       one each time, in the same footer space."""
assert old_head in src
src = src.replace(old_head, new_head)

old_tail = """    var sealContainer = document.getElementById("mtgSealContainer") || document.body;
    sealContainer.appendChild(seal);"""
assert old_tail in src

ad_js = r'''
    /* ---------- GREEN PHONE EDIT: LAYER 3, the rotating ad footer ---------- */
    // The live ad list. cliprig publishes here, so every site picks up new ads
    // without touching the site itself.
    var ADS_URL = "https://raw.githubusercontent.com/sudosilo/2026-11-25-blue-cliprig/main/ad-footer/ads.json";
    // How long the official seal owns the footer after it shows.
    var SEAL_EVERY_MS = 60 * 60 * 1000;
    // Copy of the ad list from when this block was made, used until the live list arrives.
    var ADS_SNAPSHOT = __ADS__;
    var MOTIONS = ["bounce", "spin", "pulse", "float", "wiggle", "marquee"];

    function keep(k, v) {
      try {
        if (v === undefined) return window.localStorage.getItem(k);
        window.localStorage.setItem(k, v);
      } catch (e) {}
      return null;
    }

    function esc(s) {
      return String(s == null ? "" : s).replace(/[&<>"']/g, function (c) {
        return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c];
      });
    }

    function fullUrl(u) {
      u = String(u || "").trim();
      return /^https?:\/\//i.test(u) ? u : "https://" + u;
    }

    function hostOf(u) {
      var a = document.createElement("a");
      a.href = fullUrl(u);
      return a.hostname;
    }

    function usableAds(list) {
      if (!list || !list.length) return [];
      return list.filter(function (a) {
        return a && a.name && a.url && !a.off && hostOf(a.url) !== location.hostname;
      });
    }

    function savedAds() {
      try {
        var c = JSON.parse(keep("pjFooter.ads") || "null");
        if (c && c.length) return c;
      } catch (e) {}
      return ADS_SNAPSHOT;
    }

    function fetchLiveAds() {
      if (!window.fetch) return;
      fetch(ADS_URL, { cache: "no-store" })
        .then(function (r) { return r.ok ? r.json() : null; })
        .then(function (j) {
          var list = j && (j.ads || j);
          if (list && list.length) keep("pjFooter.ads", JSON.stringify(list));
        })
        .catch(function () {});
    }

    function pickAd() {
      var p = window.PJ_AD_PREVIEW;
      if (p === "seal") return null;
      if (p) return p;
      fetchLiveAds();
      var now = Date.now();
      var last = parseInt(keep("pjFooter.sealAt") || "0", 10) || 0;
      if (now - last >= SEAL_EVERY_MS || now < last) {
        keep("pjFooter.sealAt", String(now));
        return null;
      }
      var list = usableAds(savedAds());
      if (!list.length) return null;
      var n = parseInt(keep("pjFooter.next") || "0", 10) || 0;
      keep("pjFooter.next", String((n + 1) % list.length));
      return list[n % list.length];
    }

    function buildAd(ad) {
      var color = /^#[0-9a-fA-F]{3,8}$/.test(ad.color || "") ? ad.color : "#1e6bff";
      var motion = MOTIONS.indexOf(ad.motion) >= 0 ? ad.motion : "bounce";
      var icon = ad.icon || String(ad.name).charAt(0).toUpperCase();
      var f = document.createElement("footer");
      f.className = "mtg-seal pj-ad pj-ad-" + motion;
      f.style.setProperty("--pj", color);
      f.innerHTML = ''
        + '<a class="pj-ad-card" href="' + esc(fullUrl(ad.url)) + '" target="_blank" rel="noopener">'
        +   '<span class="pj-ad-stripes" aria-hidden="true"></span>'
        +   '<span class="pj-ad-icon" aria-hidden="true"><span class="pj-ad-glyph">' + esc(icon) + '</span></span>'
        +   '<span class="pj-ad-text">'
        +     '<span class="pj-ad-kicker">Also made in ' + esc(CONFIG.nation) + '</span>'
        +     '<span class="pj-ad-name">' + esc(ad.name) + '</span>'
        +     '<span class="pj-ad-tag"><span class="pj-ad-tag-in">' + esc(ad.tagline || "") + '</span></span>'
        +   '</span>'
        +   '<span class="pj-ad-go">' + esc(ad.cta || "Play") + ' ›</span>'
        + '</a>'
        + '<a class="pj-ad-home" href="' + CONFIG.site + '" target="_blank" rel="noopener">'
        +   'Certified export of ' + esc(CONFIG.nation) + '</a>';
      return f;
    }

    var adCss = ''
      + '.pj-ad{gap:8px;animation:pjIn .6s ease-out both;}'
      + '.pj-ad-card{position:relative;overflow:hidden;display:flex;align-items:center;gap:14px;'
      + 'width:100%;max-width:520px;box-sizing:border-box;padding:12px 14px;border-radius:14px;'
      + 'background:#fff;border:2px solid var(--pj);text-decoration:none;color:#2b2620;'
      + 'box-shadow:0 2px 10px rgba(43,38,32,.12);}'
      + '.pj-ad-stripes{position:absolute;top:0;bottom:0;left:-60px;right:0;pointer-events:none;opacity:.1;'
      + 'background:repeating-linear-gradient(135deg,transparent 0 18px,var(--pj) 18px 20px);'
      + 'animation:pjSlide 2.4s linear infinite;}'
      + '.pj-ad-icon{position:relative;flex:none;width:52px;height:52px;border-radius:50%;'
      + 'background:var(--pj);color:#fff;display:flex;align-items:center;justify-content:center;'
      + 'font:700 24px Georgia,"Times New Roman",serif;box-shadow:0 0 0 3px #fff,0 0 0 5px var(--pj);}'
      + '.pj-ad-glyph{display:block;line-height:1;}'
      + '.pj-ad-text{position:relative;flex:1;min-width:0;display:flex;flex-direction:column;'
      + 'line-height:1.25;text-align:left;}'
      + '.pj-ad-kicker{font-size:10px;letter-spacing:.8px;text-transform:uppercase;color:#6b6255;}'
      + '.pj-ad-name{font-family:Georgia,"Times New Roman",serif;font-size:18px;font-weight:700;color:#2b2620;}'
      + '.pj-ad-tag{font-size:13px;color:#4a443b;overflow:hidden;}'
      + '.pj-ad-tag-in{display:inline-block;}'
      + '.pj-ad-go{position:relative;flex:none;overflow:hidden;background:var(--pj);color:#fff;'
      + 'font-weight:700;font-size:14px;border-radius:999px;padding:8px 14px;}'
      + '.pj-ad-go::after{content:"";position:absolute;top:0;bottom:0;left:-60%;width:40%;'
      + 'background:linear-gradient(90deg,transparent,rgba(255,255,255,.75),transparent);'
      + 'transform:skewX(-20deg);animation:pjShine 2.6s ease-in-out infinite;}'
      + '.pj-ad-home{font-family:Georgia,"Times New Roman",serif;font-size:11px;letter-spacing:.5px;'
      + 'text-transform:uppercase;color:#7a2e28;}'
      + '.pj-ad-card:focus-visible,.pj-ad-home:focus-visible{outline:2px solid #7a2e28;outline-offset:3px;}'
      + '.pj-ad-bounce .pj-ad-glyph{animation:pjBounce 1.4s ease-in-out infinite;}'
      + '.pj-ad-spin .pj-ad-glyph{animation:pjSpin 4s linear infinite;}'
      + '.pj-ad-pulse .pj-ad-icon{animation:pjPulse 1.6s ease-in-out infinite;}'
      + '.pj-ad-float .pj-ad-card{animation:pjFloat 3s ease-in-out infinite;}'
      + '.pj-ad-wiggle .pj-ad-glyph{animation:pjWiggle 1.2s ease-in-out infinite;}'
      + '.pj-ad-marquee .pj-ad-tag{white-space:nowrap;}'
      + '.pj-ad-marquee .pj-ad-tag-in{padding-left:100%;animation:pjMarquee 9s linear infinite;}'
      + '@keyframes pjIn{from{opacity:0;transform:translateY(12px);}to{opacity:1;transform:none;}}'
      + '@keyframes pjSlide{from{transform:translateX(0);}to{transform:translateX(28.28px);}}'
      + '@keyframes pjShine{0%{left:-60%;}60%,100%{left:130%;}}'
      + '@keyframes pjBounce{0%,100%{transform:translateY(0);}40%{transform:translateY(-8px);}60%{transform:translateY(2px);}}'
      + '@keyframes pjSpin{from{transform:rotate(0);}to{transform:rotate(360deg);}}'
      + '@keyframes pjPulse{0%,100%{transform:scale(1);}50%{transform:scale(1.12);}}'
      + '@keyframes pjFloat{0%,100%{transform:translateY(0);}50%{transform:translateY(-4px);}}'
      + '@keyframes pjWiggle{0%,100%{transform:rotate(0);}25%{transform:rotate(-14deg);}75%{transform:rotate(14deg);}}'
      + '@keyframes pjMarquee{from{transform:translateX(0);}to{transform:translateX(-100%);}}'
      + '@media (prefers-reduced-motion: reduce){.pj-ad,.pj-ad *,.pj-ad *::after{animation:none !important;}'
      + '.pj-ad-marquee .pj-ad-tag-in{padding-left:0;}}';

    var adStyle = document.createElement("style");
    adStyle.textContent = adCss;
    head.appendChild(adStyle);

    var sealContainer = document.getElementById("mtgSealContainer") || document.body;
    var chosenAd = null;
    try { chosenAd = pickAd(); } catch (e) { chosenAd = null; }
    sealContainer.appendChild(chosenAd ? buildAd(chosenAd) : seal);'''

ad_js = ad_js.replace("__ADS__", json.dumps(ads))
src = src.replace(old_tail, ad_js.lstrip("\n"))
# GREEN PHONE EDIT: keep the block plain ASCII so it renders right on pages with no charset tag.
src = "".join(c if ord(c) < 128 else "\\u%04x" % ord(c) for c in src)
open(out_path, "w").write(src)
print("wrote", out_path)
