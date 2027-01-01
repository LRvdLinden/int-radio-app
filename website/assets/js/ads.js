// Tunr (webspeler en Windows-app): advertenties (tunr-beheer/docs/CONTRACT.md, Advertenties). Lijst van {stats.url}/functions/v1/ads, beheerd in
// beheer.tunr.online. Plekken: discover (1200×300), player (1200×200), library (1200×300). Geen id, cookie of
// tracking: alleen een weergave (?view=, max. 1× per 10 min) en een klik (doorstuurlink) tellen anoniem. Een GIF beweegt gewoon (img).
// T.ads.slot(spot) geeft de HTML van de plek; na het laden worden lege plekken op de pagina gevuld.
(function () {
  var T = window.T = window.T || {};
  var picks = {}, loadedAt = 0, busy = false, REFRESH = 15 * 60 * 1000;
  var esc = function (s) { return T.esc ? T.esc(s) : String(s); };
  var https = function (u) { return typeof u === 'string' && /^https:\/\/[^\s"'<>]+$/.test(u); };

  function banner(ad) {
    var lab = T.t ? T.t('ad.label') : 'Ad';
    var ratio = ad.w > 0 && ad.h > 0 ? ad.w / ad.h : 4;
    return '<a class="adban" data-id="' + esc(ad.id) + '" href="' + esc(ad.url) + '" target="_blank" rel="noopener sponsored" style="aspect-ratio:' + ratio.toFixed(4) + '" aria-label="' + esc(ad.title ? lab + ': ' + ad.title : lab) + '">' +
      '<img src="' + esc(ad.image) + '" alt="" loading="lazy" decoding="async" referrerpolicy="no-referrer"></a>';
  }
  function slot(spot) {
    var ad = picks[spot];
    return '<div class="adslot" data-spot="' + esc(spot) + '">' + (ad ? banner(ad) : '') + '</div>';
  }
  // weergave tellen als de banner in beeld is: hoogstens 1× per 10 minuten per advertentie (anoniem, geen id)
  var lastViews = {}, io = null;
  function base() { return String(((window.TUNR || {}).stats || {}).url || '').trim().replace(/\/+$/, ''); }
  function view(id) {
    var b = base(), now = Date.now();
    if (!b || !id || (lastViews[id] && now - lastViews[id] < 600000)) return;
    lastViews[id] = now;
    var u = b + '/functions/v1/ads?view=' + encodeURIComponent(id);
    try { if (!(navigator.sendBeacon && navigator.sendBeacon(u))) fetch(u, { method: 'POST', credentials: 'omit', keepalive: true }).catch(function () {}); } catch (e) { /* genegeerd */ }
  }
  function watch() {
    var nodes = document.querySelectorAll('.adslot .adban');
    if (!('IntersectionObserver' in window)) { for (var i = 0; i < nodes.length; i++) view(nodes[i].getAttribute('data-id')); return; }
    io = io || new IntersectionObserver(function (es) {
      es.forEach(function (e) { if (e.isIntersecting && e.intersectionRatio >= 0.5) view(e.target.getAttribute('data-id')); });
    }, { threshold: [0.5] });
    for (var j = 0; j < nodes.length; j++) if (!nodes[j].__adw) { nodes[j].__adw = 1; io.observe(nodes[j]); }
  }
  if ('MutationObserver' in window) {
    var mo = new MutationObserver(function () { if (document.querySelector('.adslot .adban')) watch(); });
    var start = function () { mo.observe(document.body, { childList: true, subtree: true }); watch(); };
    if (document.body) start(); else document.addEventListener('DOMContentLoaded', start);
  }
  function fill() {
    var nodes = document.querySelectorAll('.adslot');
    for (var i = 0; i < nodes.length; i++) {
      var ad = picks[nodes[i].getAttribute('data-spot')];
      var want = ad ? ad.id : '';
      if (nodes[i].getAttribute('data-ad') === want) continue;
      nodes[i].setAttribute('data-ad', want);
      nodes[i].innerHTML = ad ? banner(ad) : '';
    }
  }
  function refresh() {
    var cfg = (window.TUNR || {}).stats || {};
    var root = String(cfg.url || '').trim().replace(/\/+$/, '');
    if (!root || busy || Date.now() - loadedAt < REFRESH) return;
    busy = true;
    fetch(root + '/functions/v1/ads', { credentials: 'omit', referrerPolicy: 'no-referrer' })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (j) {
        if (!j || !Array.isArray(j.ads)) return;
        loadedAt = Date.now();
        var by = {};
        j.ads.forEach(function (a) {
          if (!a || !a.id || !https(a.image) || !https(a.url)) return;
          (by[a.spot] = by[a.spot] || []).push(a);
        });
        var next = {};
        Object.keys(by).forEach(function (spot) {
          var cur = picks[spot], list = by[spot];
          var keep = cur && list.filter(function (a) { return a.id === cur.id && a.image === cur.image && a.url === cur.url; })[0];
          next[spot] = keep || list[Math.floor(Math.random() * list.length)];
        });
        picks = next;
        fill();
      })
      .catch(function () { /* genegeerd */ })
      .then(function () { busy = false; });
  }
  T.ads = { slot: slot, fill: fill, refresh: refresh };
  refresh();
  document.addEventListener('visibilitychange', function () { if (document.visibilityState === 'visible') refresh(); });
})();
