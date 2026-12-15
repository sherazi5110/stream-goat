package io.github.sherazi5110.cloudstream

/**
 * Runs in every frame of one of "Your websites" (the page and the players it embeds from other sites) and tells the
 * app what the page's video player holds: its sources with their names (quality, language, server) and its subtitle
 * tracks with their languages. It reads the common web players (JW Player, Video.js, Plyr, Clappr, hls.js, dash.js)
 * and plain video elements, and pauses the page's video when the app plays it. It sends only addresses and names.
 */
internal object WebSniffScript {
    const val CHANNEL = "StreamGoatSniff"

    /** Runs first in the background browser: the reader then also starts the page's player (see JS). */
    const val AUTO = "window.__sgAuto = 1;"

    val JS = """
(function () {
  if (window.__sgSniff) return; window.__sgSniff = 1;
  var ch = window.StreamGoatSniff || window.StreamGoatSniffFallback;
  if (!ch) return;
  function send(o) { try { o.frame = location.href; o.title = (document.title || '').slice(0, 120); ch.postMessage(JSON.stringify(o)); } catch (e) {} }
  function abs(u) { try { return new URL(u, location.href).href; } catch (e) { return null; } }
  function add(list, u, label, type) { if (!u) return; u = abs(u); if (u && u.indexOf('blob:') !== 0 && u.indexOf('data:') !== 0) list.push({ url: u, label: label || '', type: type || '' }); }
  function sub(list, u, lang, label) { if (!u) return; u = abs(u); if (u && u.indexOf('blob:') !== 0) list.push({ url: u, lang: lang || '', label: label || '' }); }
  var last = '';
  function scan() {
    var s = [], t = [];
    try {
      document.querySelectorAll('video, audio').forEach(function (v) {
        add(s, v.currentSrc); add(s, v.getAttribute('src'));
        v.querySelectorAll('source').forEach(function (x) { add(s, x.getAttribute('src'), x.getAttribute('label') || x.getAttribute('title') || x.getAttribute('size') || x.getAttribute('res'), x.getAttribute('type')); });
        v.querySelectorAll('track').forEach(function (x) { if ((x.kind || 'subtitles') !== 'metadata' && x.kind !== 'chapters') sub(t, x.getAttribute('src'), x.srclang, x.label); });
      });
    } catch (e) {}
    try {
      if (window.jwplayer) {
        var p = window.jwplayer(), pl = p && p.getPlaylist ? p.getPlaylist() : null;
        (pl || []).forEach(function (it) {
          (it.sources || (it.file ? [{ file: it.file }] : [])).forEach(function (x) { add(s, x.file, x.label, x.type); });
          (it.tracks || it.captions || []).forEach(function (x) { if (x.file && x.kind !== 'thumbnails' && x.kind !== 'chapters') sub(t, x.file, x.language, x.label); });
        });
      }
    } catch (e) {}
    try {
      if (window.videojs && window.videojs.getPlayers) {
        var ps = window.videojs.getPlayers();
        Object.keys(ps).forEach(function (k) {
          var p = ps[k]; if (!p) return;
          var cs = p.currentSources ? p.currentSources() : [];
          (cs || []).forEach(function (x) { add(s, x.src, x.label, x.type); });
          var tt = p.remoteTextTracks ? p.remoteTextTracks() : null;
          if (tt) for (var i = 0; i < tt.length; i++) { if (tt[i].src) sub(t, tt[i].src, tt[i].language, tt[i].label); }
        });
      }
    } catch (e) {}
    try {
      (window.__sgLoaded || []).forEach(function (u) { add(s, u.url, '', u.type); });
    } catch (e) {}
    if (!s.length && !t.length) return;
    var key = JSON.stringify([s, t]);
    if (key === last) return;
    last = key;
    send({ sources: s, subs: t });
  }
  function remember(u, type) { (window.__sgLoaded = window.__sgLoaded || []).push({ url: String(u), type: type }); setTimeout(scan, 300); }
  // Players that fetch the stream themselves: what they're given to load.
  function hook() {
    try {
      var H = window.Hls;
      if (H && H.prototype && !H.prototype.__sg) {
        H.prototype.__sg = 1;
        var ls = H.prototype.loadSource;
        H.prototype.loadSource = function (u) { remember(u, 'hls'); return ls.apply(this, arguments); };
      }
    } catch (e) {}
    try {
      var D = window.dashjs && window.dashjs.MediaPlayer;
      if (D && !D.__sg) {
        D.__sg = 1;
        var make = D;
        window.dashjs.MediaPlayer = function () {
          var f = make.apply(this, arguments), cr = f.create;
          f.create = function () { var pl = cr.apply(this, arguments), init = pl.initialize, src = pl.attachSource;
            pl.initialize = function (v, u) { if (u) remember(u, 'dash'); return init.apply(this, arguments); };
            pl.attachSource = function (u) { if (u) remember(u, 'dash'); return src.apply(this, arguments); };
            return pl; };
          return f;
        };
      }
    } catch (e) {}
    try {
      if (window.Clappr && window.Clappr.Player && !window.Clappr.Player.__sg) {
        var C = window.Clappr.Player; window.Clappr.Player.__sg = 1;
        window.Clappr.Player = function (o) { try { if (o && o.source) remember(o.source, ''); (o && o.sources || []).forEach(function (x) { remember(x.source || x, ''); }); } catch (e) {} return new C(o); };
        window.Clappr.Player.prototype = C.prototype;
      }
    } catch (e) {}
  }
  if (ch.addEventListener) ch.addEventListener('message', function (e) {
    if (e.data === 'pause') try { document.querySelectorAll('video, audio').forEach(function (v) { v.pause(); }); } catch (x) {}
  });
  // In the background (finding a title's videos for the player): start the page's player, muted, so it loads its
  // stream; its big play button is pressed once, as a person would.
  if (window.__sgAuto) {
    var tries = 0, auto = setInterval(function () {
      try {
        document.querySelectorAll('video').forEach(function (v) { v.muted = true; var p = v.play && v.play(); if (p && p.catch) p.catch(function () {}); });
        var b = document.querySelector('.jw-icon-display, .jw-display-icon-container, .vjs-big-play-button, .plyr__control--overlaid, .play-button, .btn-play, [class*=play-btn], [aria-label="Play"], [title="Play"]');
        if (b && !b.__sg) { b.__sg = 1; b.click(); }
      } catch (e) {}
      if (++tries > 12) clearInterval(auto);
    }, 1500);
  }
  document.addEventListener('play', function () { setTimeout(scan, 600); }, true);
  document.addEventListener('loadedmetadata', function () { setTimeout(scan, 300); }, true);
  window.addEventListener('load', function () { hook(); setTimeout(scan, 1500); });
  var n = 0, timer = setInterval(function () { hook(); scan(); if (++n > 90) clearInterval(timer); }, 2000);
  hook();
})();
"""
}
