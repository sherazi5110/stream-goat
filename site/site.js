// The website's own script: download tabs, and the newest version from GitHub.
(() => {
  const $ = s => document.querySelector(s), $$ = s => [...document.querySelectorAll(s)];
  const ua = navigator.userAgent;
  const os = /android/i.test(ua) ? "Android" : /iphone|ipad/i.test(ua) ? "iOS" : /windows/i.test(ua) ? "Windows" : /mac os x/i.test(ua) ? "Mac" : /linux|cros/i.test(ua) ? "Linux" : "";
  const isTv = /android/i.test(ua) && /\bTV\b|AFT|BRAVIA|Chromecast/i.test(ua);

  // Download tabs: the visitor's own device first; links such as #tv and #playprotect open what they point at.
  const tabs = $$(".tabs button");
  const open = (t, focus) => tabs.forEach(b => {
    const on = b.dataset.tab === t;
    b.setAttribute("aria-selected", on); b.tabIndex = on ? 0 : -1; $("#p-" + b.dataset.tab).hidden = !on;
    if (on && focus) b.focus();
  });
  if (tabs.length) {
    open(isTv ? "tv" : os === "iOS" ? "web" : os === "Android" || !os ? "phone" : "pc");
    tabs.forEach((b, i) => {
      b.addEventListener("click", () => open(b.dataset.tab));
      b.addEventListener("keydown", e => { const d = { ArrowRight: 1, ArrowLeft: -1 }[e.key]; if (d) open(tabs[(i + d + tabs.length) % tabs.length].dataset.tab, true); });
    });
    const label = $("#hero-download span");
    if (os && os !== "iOS") label.textContent = "Download for " + (isTv ? "TV" : os);
    if (os === "iOS") { label.textContent = "Open the web version"; $("#hero-download").href = "app/"; }
    const go = () => {
      const h = location.hash;
      if (h === "#tv") { open("tv"); $("#p-tv").scrollIntoView(); }
      if (h === "#playprotect") { $(h).open = true; $(h).scrollIntoView(); }
    };
    addEventListener("hashchange", go); go();
  }
  $$(".nav details a").forEach(a => a.addEventListener("click", () => { $(".nav details").open = false; }));
  document.addEventListener("click", e => { const m = $(".nav details"); if (m && !m.contains(e.target)) m.open = false; });

  // The page is written for one version, whose files stay on GitHub. When a newer one is out, its number and files
  // take over, so the buttons never point at a file that isn't there.
  const get = async (key, url) => {
    try { const c = JSON.parse(sessionStorage.getItem(key)); if (c && Date.now() - c.t < 6e5) return c.d; } catch (e) {}
    const r = await fetch(url); if (!r.ok) throw r;
    const d = await r.json();
    const keep = d.assets ? { tag_name: d.tag_name, published_at: d.published_at, assets: d.assets.map(a => ({ name: a.name, browser_download_url: a.browser_download_url })) } : { stargazers_count: d.stargazers_count };
    try { sessionStorage.setItem(key, JSON.stringify({ t: Date.now(), d: keep })); } catch (e) {}
    return keep;
  };
  const api = "https://api.github.com/repos/sherazi5110/stream-goat";
  const plain = n => n.replace(/\d+\.\d+\.\d+/, "#");
  get("sg-release", api + "/releases/latest").then(r => {
    const v = r.tag_name.replace(/^v/i, "");
    $$("[data-ver]").forEach(e => { e.textContent = v; });
    const when = $("#when"); if (when) when.textContent = new Date(r.published_at).toLocaleDateString("en-GB", { day: "numeric", month: "long", year: "numeric" });
    $$("a[data-file]").forEach(a => { const f = r.assets.find(x => plain(x.name) === plain(a.dataset.file)); if (f && f.browser_download_url.startsWith("https://github.com/")) a.href = f.browser_download_url; });
  }).catch(() => {});
  if ($("#stars")) get("sg-stars", api).then(r => { if (r.stargazers_count) $("#stars").textContent = r.stargazers_count.toLocaleString("en-US"); }).catch(() => {});
})();
