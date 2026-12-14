// Stream Goat: YouTube's phone site inside the app's YouTube tab.
//  - YouTube's own top bar (logo, second search, "Open App"), its row of topic chips (All, Music…) and its bottom bar
//    are hidden: the app's bar replaces them;
//  - its black page background is see-through, so the app's background shows behind the videos;
//  - a video you pick opens full screen.
(function () {
  if (window.__sgInline) return; window.__sgInline = true;
  var css =
    '#header-bar,ytm-mobile-topbar-renderer,header.mobile-topbar-header,.mobile-topbar-header,ytm-pivot-bar-renderer,' +
    'ytm-app-promo-renderer,ytm-promoted-sparkles-web-renderer,.open-app-button,ytm-companion-slot,ytm-statement-banner-renderer' +
    '{display:none!important}' +
    'html{--yt-spec-base-background:transparent!important;--yt-spec-general-background-a:transparent!important;' +
    '--yt-spec-brand-background-solid:transparent!important;--ytm-header-height:0px!important}' +
    'html,body,ytm-app,#app,.page-container,ytm-browse,ytm-search,ytm-watch,ytm-single-column-browse-results-renderer,' +
    'ytm-rich-grid-renderer,ytm-section-list-renderer,ytm-item-section-renderer,.watch-below-the-player,ytm-single-column-watch-next-results-renderer' +
    '{background:transparent!important;background-color:transparent!important}' +
    'ytm-app,#app,.page-container,ytm-browse{padding-top:0!important;margin-top:0!important}' +
    'ytm-feed-filter-chip-bar-renderer,ytm-chip-cloud-renderer,ytm-chip-cloud-chip-renderer,.chip-bar,' +
    '.feed-filter-chip-bar,ytm-search-filter-chip-bar-renderer,yt-chip-cloud-view-model{display:none!important}';
  function addStyle() {
    if (document.getElementById('sg-inline')) return;
    var s = document.createElement('style'); s.id = 'sg-inline'; s.textContent = css;
    (document.head || document.documentElement).appendChild(s);
  }
  if (document.documentElement) addStyle();
  document.addEventListener('DOMContentLoaded', addStyle);

  // Full screen: the tap (or OK on a remote) that picks a video allows it for a few seconds.
  var picked = 0;
  document.addEventListener('click', function (e) {
    var a = e.target && e.target.closest && e.target.closest('a[href]');
    if (a && a.href.indexOf('/watch') >= 0) picked = Date.now();
  }, true);
  setInterval(function () {
    if (!picked) return;
    if (Date.now() - picked > 4500) { picked = 0; return; }
    if (location.pathname !== '/watch' || document.fullscreenElement) return;
    var player = document.querySelector('#player-container-id') || document.querySelector('.html5-video-player');
    if (!player || !document.querySelector('video')) return;
    picked = 0;
    var button = document.querySelector('button.fullscreen-icon');
    try {
      if (button) button.click();
      else (player.requestFullscreen || player.webkitRequestFullscreen).call(player);
    } catch (e) {}
  }, 250);
})();
