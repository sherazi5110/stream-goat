// The app demo on the website: a working copy of Stream Goat's screens, with made-up titles, posters, channels and teams.
(function () {
  const app = document.getElementById("app"); if (!app) return;
  const M = [
    { id: "neon-odyssey", t: "Neon Odyssey", y: 2026, g: "Sci-fi, Action", r: 8.4, tm: 8.2, len: "2h 12m", c: "#ff4fd8", d: "A courier races across a city that never powers down to deliver one last memory before midnight." },
    { id: "silent-peak", t: "Silent Peak", y: 2025, g: "Thriller", r: 7.9, tm: 8.3, seasons: 2, c: "#e2f1ff", d: "Snowed in at a mountain lodge, six strangers find out that one of them already knows how the storm ends." },
    { id: "aurora", t: "Aurora", y: 2026, g: "Drama", r: 8.1, tm: 7.8, seasons: 1, c: "#7cf7d4", d: "A sky-watcher in the far north chases the lights, and the father who left to follow them." },
    { id: "gilded-cage", t: "The Gilded Cage", y: 2024, g: "Mystery", r: 7.6, tm: 8.0, len: "1h 58m", c: "#f5d27a", d: "A jeweller is locked inside her own vault with the one diamond everybody wants." },
    { id: "lost-kingdom", t: "The Lost Kingdom", y: 2025, g: "Fantasy, Adventure", r: 8.6, tm: 8.4, seasons: 3, c: "#ffd166", d: "An heir without a crown crosses the old maps to wake a kingdom asleep for a thousand years." },
    { id: "savanna-drifter", t: "Savanna Drifter", y: 2026, g: "Adventure", r: 7.4, tm: 7.7, len: "1h 47m", c: "#ffb347", d: "A balloon pilot drifts off course over the plains and into the wildest week of her life." },
    { id: "oceans-call", t: "Ocean's Call", y: 2025, g: "Documentary", r: 8.8, tm: 8.5, seasons: 1, c: "#9be7ff", d: "Seven seas, seven families, and the creatures they live beside." },
    { id: "galactic-frontier", t: "Galactic Frontier", y: 2026, g: "Sci-fi", r: 8.2, tm: 7.5, seasons: 2, c: "#c6ff3d", d: "The crew of a mining ship finds a signal at the edge of mapped space, and it knows their names." },
    { id: "grand-canyon-railway", t: "Grand Canyon Railway", y: 2024, g: "Western", r: 7.2, tm: 7.1, len: "2h 03m", c: "#ff8a4c", d: "One train, one canyon, and a gold shipment that three gangs mean to take." },
    { id: "city-of-shadows", t: "City of Shadows", y: 2025, g: "Crime, Noir", r: 8.0, tm: 8.4, seasons: 2, c: "#e8e8e8", d: "A detective who can't sleep works the cases the city wants forgotten." },
  ];
  const by = Object.fromEntries(M.map(m => [m.id, m]));
  const P = id => "posters/" + id + ".jpg";
  const FEAT = ["neon-odyssey", "lost-kingdom", "galactic-frontier", "aurora", "city-of-shadows"];
  const W = new Set(["gilded-cage", "grand-canyon-railway"]);
  const THEMES = {
    ocean: ["Ocean Glass", "Liquid glass", "#3b82f6", "#3b82f6", "#1f4fae", "#3a2a7a", "#6a1f55", "#fff"],
    aurora: ["Aurora Glass", "Liquid glass", "#8b5cf6", "#8b5cf6", "#2a1f7a", "#3b1d6e", "#0f5c6b", "#fff"],
    rose: ["Rose Glass", "Liquid glass", "#ec4899", "#ec4899", "#5a1a5e", "#3a1a5a", "#7a1f3f", "#fff"],
    matchday: ["Matchday", "Cinema", "#f97316", "#ef4444", "#3a1a0c", "#4a1438", "#6a1458", "#fff"],
    gold: ["Goat Gold", "Cinema", "#facc15", "#f59e0b", "#1b160b", "#0e0d10", "#1d1607", "#111"],
    crimson: ["Crimson Night", "Dark", "#e11d48", "#e11d48", "#1c0a10", "#120a0e", "#230a13", "#fff"],
    emerald: ["Emerald Black", "AMOLED black", "#10b981", "#10b981", "#000", "#000", "#000", "#fff"],
    deep: ["Deep Sea", "Midnight blue", "#3b82f6", "#3b82f6", "#0b1630", "#0a1226", "#0d1a3a", "#fff"],
  };
  const TABS = [["home", "Home"], ["live", "Live TV"], ["sports", "Sports"], ["mylist", "My list"], ["music", "Music"], ["pods", "Podcasts"], ["yt", "YouTube"]];
  const CH = [
    ["Goat News 24", "Italy", "#ef4444", "World Tonight", "Market Wrap"], ["Peak Sports", "Italy", "#2563eb", "Mountain Cup: Final", "Highlights"],
    ["Blue Planet HD", "Poland", "#0d9488", "Ocean's Call", "Reef Night"], ["Retro Cinema", "Poland", "#ea580c", "Grand Canyon Railway", "The Gilded Cage"],
    ["Kids Galaxy", "Greece", "#7c3aed", "Galactic Frontier", "Space Pals"], ["Wild Earth", "Greece", "#ca8a04", "Savanna Drifter", "Into the Plains"],
    ["Metro One", "UK", "#db2777", "City of Shadows", "Night Desk"], ["Aurora TV", "UK", "#059669", "Aurora", "Northern Skies"],
    ["Sol Noticias", "Spain", "#f59e0b", "Noticias 21h", "Deportes"], ["Kanal Acht", "Germany", "#475569", "Abendschau", "Krimi"],
    ["Raga Music", "India", "#be185d", "Top 20 Countdown", "Unplugged"], ["Ciné Rive", "France", "#1d4ed8", "Le Film du Soir", "Court-métrage"],
  ];
  const COUNTRIES = ["Italy", "Poland", "Greece", "UK", "Spain", "Germany", "India", "France"];
  const SPORTS = [["All", "🏟️", "#3b82f6,#60a5fa", 8], ["Football", "⚽", "#f97316,#ef4444", 0], ["Cricket", "🏏", "#22c55e,#0d9488", 6], ["Basketball", "🏀", "#f59e0b,#ea580c", 0],
    ["American football", "🏈", "#7c3aed,#9333ea", 1], ["Tennis", "🎾", "#84cc16,#16a34a", 0], ["Ice hockey", "🏒", "#38bdf8,#2563eb", 1], ["MMA", "🥊", "#ef4444,#b91c1c", 0]];
  const LIVE = [
    ["Cricket", "Live", "Summit Shield 2026/27", ["NOR", "Northvale"], ["HAR", "Harbor City"], "214 & 96/3\n188 (41 ov, target 123)"],
    ["Cricket", "Live Stumps", "Island Trophy", ["RIV", "Riverton"], ["CAP", "Cape Lions"], "147 & 0/0 (1 ov)\n127"],
    ["Ice hockey", "Live", "Northern League", ["FRO", "Frostbite"], ["GLA", "Glacier FC"], "2 : 1\n2nd period"],
    ["American football", "Live", "Coast Bowl", ["SUN", "Suncoast"], ["IRO", "Ironside"], "17 : 14\nQ3 08:12"],
  ];
  const LEAGUES = [["Goat Premier League", [["Northvale", "Harbor City", "2 : 1"], ["Riverton", "Cape Lions", "0 : 0"]]],
    ["Summit Tennis Open", [["A. Moreau", "K. Lind", "6-3 3-6 7-5"], ["J. Park / L. Rossi", "T. Berg / M. Silva", "4-6 6-4 1-0"]]],
    ["Coastal Basketball", [["Suncoast", "Ironside", "88 : 91"], ["Frostbite", "Glacier FC", "102 : 97"]]]];
  const SONGS = [["Midnight Avenue", "Luna Vale", "neon-odyssey", "3:41"], ["Snowline", "Aria Bloom", "silent-peak", "4:05"], ["Golden Hour Drive", "Sami Noor", "savanna-drifter", "3:12"],
    ["Northern Lights", "The Driftwoods", "aurora", "5:20"], ["Paper Crowns", "Kite & Co", "lost-kingdom", "2:58"], ["Deep Blue", "Marea", "oceans-call", "4:44"],
    ["Starfall", "Orbit Kids", "galactic-frontier", "3:33"], ["Rain on 5th", "Velvet Arcade", "city-of-shadows", "4:10"]];
  const MOODS = ["Energize", "Relax", "Feel good", "Party", "Commute", "Workout", "Romance", "Focus", "Sleep"];
  const POD = [["Cold Case Hours", "#1f2937,#475569", "True Crime", "Goat Audio"], ["Loud Together", "#fde047,#2563eb", "Society & Culture", "Open Mic"],
    ["The Rest Was Then", "#9f1239,#fecdd3", "History", "Old Maps Media"], ["Dusk Talks", "#22d3ee,#e879f9", "Relationships", "Dusk FM"],
    ["Popcorn Club", "#ff2e88,#ff5a1f", "TV & Film", "Goat Audio"], ["Late Signal", "#2f5bff,#22e4ff", "Fiction", "Night Owls"],
    ["Field Notes", "#16a34a,#c6ff3d", "Science", "Wild Ear"], ["Goat Talk", "#7c3aed,#c4b5fd", "Technology", "Stream Goat fans"]];
  const CONT = [[0, "Case 61: The Lighthouse Keeper", 12, "1:22:09 left"], [0, "Case 60: The Empty Train", 38, "1:03:04 left"], [4, "Ep. 190: Best films of the year", 6, "2:14:14 left"]];
  const CAPS = ["…and that's when the lighthouse went dark.", "Nobody saw the keeper leave that night.", "The logbook had one last line in it.", "We went back to the island to find out why."];
  const YT = [["neon-odyssey", "How we lit a whole city in neon", "Frame by Frame", "14:22"], ["oceans-call", "4K: one hour under the waves", "Deep Blue", "1:02:10"],
    ["lost-kingdom", "Building the castle, piece by piece", "Model Makers", "21:05"], ["galactic-frontier", "Every ship in Galactic Frontier, ranked", "Orbit Talk", "18:40"],
    ["aurora", "Northern lights cam", "Arctic Live", "LIVE"], ["savanna-drifter", "Flying a balloon at sunrise", "Sky Days", "9:51"],
    ["city-of-shadows", "Noir lighting in 10 minutes", "Film School", "10:03"], ["silent-peak", "Snowstorm sounds for sleep", "Calm Room", "LIVE"]];
  const SETS = [["ext", "Extensions", "Repositories, Stremio add-ons"], ["prov", "Providers", "Languages, media types, extension updates"], ["gen", "General", "Downloads, site addresses"],
    ["upd", "Updates and backup", "App updates, back up and restore"], ["prof", "Profiles", "Who's watching, kids, adult content"], ["look", "Appearance", "Theme, accent colour, layout"],
    ["play", "Player", "Sources, quality, subtitles, audio"], ["live", "Live TV", "M3U playlists, Xtream Codes, guides"], ["mus", "Music", "Charts for your country, background play"],
    ["yt", "YouTube", "Phone or TV look"], ["trk", "Tracking", "Sync what you watch"], ["hid", "Hidden content", "Titles you hid"], ["net", "Network", "DNS, proxy"]];
  const I = {
    menu: '<circle cx="12" cy="5" r="1.9"/><circle cx="12" cy="12" r="1.9"/><circle cx="12" cy="19" r="1.9"/>',
    bug: '<rect x="7" y="8" width="10" height="12" rx="5"/><path d="M9 8a3 3 0 0 1 6 0M3 13h4M17 13h4M4 19l3-2M20 19l-3-2M4 7l3 3M20 7l-3 3" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>',
    ohome: '<path d="M4 11l8-7 8 7v8a1.5 1.5 0 0 1-1.5 1.5H15V15H9v5.500H5.500A1.500 1.500 0 0 1 4 19z" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round"/>',
    otv: '<rect x="3" y="5" width="18" height="12" rx="2" fill="none" stroke="currentColor" stroke-width="2"/><path d="M9 20.500h6" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>',
    ears: '<path d="M4 15v-2a8 8 0 0 1 16 0v2" fill="none" stroke="currentColor" stroke-width="2"/><rect x="3" y="14" width="5" height="7" rx="2"/><rect x="16" y="14" width="5" height="7" rx="2"/>',
    ovid: '<rect x="3" y="5" width="18" height="14" rx="3" fill="none" stroke="currentColor" stroke-width="2"/><path d="M10 9l5 3-5 3z"/>',
    books: '<path d="M5 4v16M10 4v16M14.500 4.500l4.500 15" fill="none" stroke="currentColor" stroke-width="2.200" stroke-linecap="round"/>',
    sort: '<path d="M4 7h16M7 12h10M10 17h4" stroke="currentColor" stroke-width="2.200" stroke-linecap="round"/>',
    home: '<path d="M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z"/>',
    search: '<circle cx="10.5" cy="10.5" r="6.5" fill="none" stroke="currentColor" stroke-width="2.4"/><path d="M15.5 15.5L21 21" stroke="currentColor" stroke-width="2.6" stroke-linecap="round"/>',
    puzzle: '<path d="M10 3a2 2 0 0 1 4 0v2h4a1 1 0 0 1 1 1v4h-1a2 2 0 0 0 0 4h1v4a1 1 0 0 1-1 1h-4v-1a2 2 0 0 0-4 0v1H6a1 1 0 0 1-1-1v-4h1a2 2 0 0 0 0-4H5V6a1 1 0 0 1 1-1h4z"/>',
    gear: '<path d="M19.14 12.94a7.07 7.07 0 0 0 0-1.88l2.03-1.58a.5.5 0 0 0 .12-.64l-1.92-3.32a.5.5 0 0 0-.6-.22l-2.39.96a7 7 0 0 0-1.62-.94l-.36-2.54A.5.5 0 0 0 13.9 2h-3.84a.5.5 0 0 0-.49.42l-.36 2.54a7 7 0 0 0-1.62.94l-2.39-.96a.5.5 0 0 0-.6.22L2.68 8.48a.5.5 0 0 0 .12.64l2.03 1.58a7.07 7.07 0 0 0 0 1.88l-2.03 1.58a.5.5 0 0 0-.12.64l1.92 3.32c.13.22.39.3.6.22l2.39-.96c.5.38 1.04.7 1.62.94l.36 2.54c.05.24.25.42.49.42h3.84c.24 0 .44-.18.49-.42l.36-2.54a7 7 0 0 0 1.62-.94l2.39.96c.22.08.47 0 .6-.22l1.92-3.32a.5.5 0 0 0-.12-.64zM12 15.5A3.5 3.5 0 1 1 12 8.5a3.5 3.5 0 0 1 0 7z"/>',
    lib: '<rect x="3" y="6" width="14" height="14" rx="2"/><path d="M7 2h12a2 2 0 0 1 2 2v12" fill="none" stroke="currentColor" stroke-width="2"/><path d="M8 10l6 3-6 3z" fill="#000" opacity=".55"/>',
    play: '<path d="M7 4l13 8-13 8z"/>', pause: '<rect x="6" y="4" width="4" height="16" rx="1"/><rect x="14" y="4" width="4" height="16" rx="1"/>',
    back: '<path d="M15 5l-7 7 7 7" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/>',
    left: '<path d="M14 6l-6 6 6 6" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/>',
    right: '<path d="M10 6l6 6-6 6" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/>',
    down: '<path d="M7 10l5 5 5-5z"/>', mark: '<path d="M7 4h10v16l-5-4.500L7 20z" fill="none" stroke="currentColor" stroke-width="2" stroke-linejoin="round"/>', marked: '<path d="M7 4h10v16l-5-4.500L7 20z"/>', share: '<path d="M12 15V4M8 7.500l4-4 4 4M5 12v8h14v-8" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>', hide: '<path d="M3 12c2.500-4 5.500-6 9-6s6.500 2 9 6c-2.500 4-5.500 6-9 6s-6.500-2-9-6zM4 4l16 16" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>',
    plus: '<path d="M12 5v14M5 12h14" stroke="currentColor" stroke-width="2.6" stroke-linecap="round"/>',
    check: '<path d="M5 12l5 5 9-10" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round"/>',
    info: '<circle cx="12" cy="12" r="10"/><path d="M12 11v6M12 7.5v.5" stroke="#000" stroke-width="2.4" stroke-linecap="round" opacity=".6"/>',
    tune: '<path d="M3 6h10M17 6h4M3 12h4M11 12h10M3 18h12M19 18h2" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/><circle cx="15" cy="6" r="2"/><circle cx="9" cy="12" r="2"/><circle cx="17" cy="18" r="2"/>',
    compass: '<circle cx="12" cy="12" r="10"/><path d="M15.5 8.5l-2 5-5 2 2-5z" fill="#000" opacity=".6"/>',
    dl: '<path d="M12 3v11M7 10l5 5 5-5M5 20h14" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/>',
    refresh: '<path d="M20 12a8 8 0 1 1-2.3-5.6M20 4v5h-5" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/>',
    mic: '<rect x="9" y="2" width="6" height="12" rx="3"/><path d="M5 11a7 7 0 0 0 14 0M12 18v4" fill="none" stroke="currentColor" stroke-width="2"/>',
    trash: '<path d="M6 7h12l-1 14H7zM9 3h6l1 2h4v2H4V5h4z"/>', star: '<path d="M12 2l3 7 7 .6-5.4 4.7 1.7 7.2L12 17.7 5.7 21.5l1.7-7.2L2 9.6 9 9z"/>',
    heart: '<path d="M12 21s-8-5-8-11a5 5 0 0 1 8-4 5 5 0 0 1 8 4c0 6-8 11-8 11z"/>', shuffle: '<path d="M3 7h4l10 10h4M3 17h4l3-3M14 10l3-3h4M18 4l3 3-3 3M18 14l3 3-3 3" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>',
    prev: '<path d="M6 5h2v14H6zM20 5v14L9 12z"/>', next: '<path d="M16 5h2v14h-2zM4 5v14l11-7z"/>',
    repeat: '<path d="M4 11V8a2 2 0 0 1 2-2h13l-3-3M20 13v3a2 2 0 0 1-2 2H5l3 3" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>',
    sub: '<rect x="3" y="5" width="18" height="14" rx="2"/>', hist: '<path d="M12 4a8 8 0 1 1-8 8H2l3-3 3 3H6a6 6 0 1 0 6-6M12 8v4l3 2" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>',
    pl: '<path d="M3 6h12M3 11h12M3 16h7M15 14v6l5-3z" stroke="currentColor" stroke-width="2" stroke-linecap="round"/>',
    phone: '<rect x="7" y="2" width="10" height="20" rx="2" fill="none" stroke="currentColor" stroke-width="2"/>',
    file: '<path d="M6 2h8l5 5v15H6zM14 2v5h5" fill="none" stroke="currentColor" stroke-width="2"/>',
    globe: '<circle cx="12" cy="12" r="9" fill="none" stroke="currentColor" stroke-width="2"/><path d="M3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18" fill="none" stroke="currentColor" stroke-width="1.6"/>',
    people: '<circle cx="9" cy="8" r="3.5"/><circle cx="17" cy="9" r="2.5"/><path d="M2 20c0-4 3-6 7-6s7 2 7 6zM16 14c3 0 6 1.5 6 5h-5"/>',
    palette: '<path d="M12 3a9 9 0 0 0 0 18c1.5 0 2-1 2-2s-1-1.5-1-2.5 1-1.5 2-1.5h2a4 4 0 0 0 4-4c0-4.5-4-8-9-8z"/>',
    cloud: '<path d="M7 18a5 5 0 0 1-.5-10A6 6 0 0 1 18 9a4.5 4.5 0 0 1-.5 9z"/>', tv: '<rect x="2" y="6" width="20" height="13" rx="2"/><path d="M8 2l4 4 4-4" fill="none" stroke="currentColor" stroke-width="2"/>',
    note: '<path d="M9 18V5l11-2v13" fill="none" stroke="currentColor" stroke-width="2"/><circle cx="6.5" cy="18" r="2.5"/><circle cx="17.5" cy="16" r="2.5"/>',
    yt: '<rect x="2" y="5" width="20" height="14" rx="4"/><path d="M10 9l5 3-5 3z" fill="#000" opacity=".6"/>',
  };
  const ic = n => `<svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">${I[n] || ""}</svg>`;
  const esc = s => String(s).replace(/[&<>"]/g, c => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]));
  const SIZES = { phone: [390, 820, 14], tablet: [1200, 800, 24], tv: [1280, 720, 10] };

  const S = { dev: "tablet", theme: "ocean", tab: "home", over: null, stack: [], list: new Set(["aurora", "silent-peak", "lost-kingdom", "oceans-call", "city-of-shadows", "savanna-drifter"]),
    bi: 0, menu: null, find: false, pq: "", sort: "Date added", lastLive: "live", lastListen: "pods", from: null, favs: new Set([1]), playing: true, pos: 0, speed: 1, season: 1, src: "Cinemeta", modal: false, chan: 0, country: "All", sport: "All", day: new Date().getDay(), ml: "My list",
    song: 0, songOn: false, liked: new Set([0]), full: false, mtab: "Home", ptab: "Discover", topic: "All topics", fol: new Set([0, 2, 4]), saved: new Set([2]), ytOn: null, ytPlay: false, ytPos: 0, vid: 0, ysave: new Set(), hid: new Set(), ep: null, epOn: false, cc: false, ptab2: "Subtitles", ytSide: "For you", ytChip: "All",
    set: "look", setOpen: false, ext: "cs", q: "", recent: ["night drive"], poster: "Small", lang: "English", bgk: "Liquid glass",
    prefs: { anim: true, compact: true, who: true, adult: false, exo: true, skip: true, awake: true },
    repos: [["Goat Sample Repo", "Example extensions", "#7c3aed"], ["Public Domain Films", "Old films, free to watch", "#0d9488"], ["Community Repo", "Made by fans", "#ea580c"]],
    addons: [["Cinemeta", "v3.0 · movie, series · Catalogs of movies and series", true], ["Open Catalog", "v1.2 · movie, series · Trending lists from TMDB", true], ["Goat Trailers", "v1.0 · movie · Official trailers", false]] };
  const scr = document.getElementById("scr"), top = document.getElementById("top"), pnav = document.getElementById("pnav"), bgimg = document.getElementById("bgimg");
  const frame = document.getElementById("frame"), fit = document.getElementById("fit"), toastEl = document.getElementById("toast");
  const phone = () => S.dev === "phone";
  const view = () => S.stack[S.stack.length - 1] || { k: S.over || S.tab };
  let toastT;
  function toast(t) { toastEl.textContent = t; toastEl.classList.add("show"); clearTimeout(toastT); toastT = setTimeout(() => toastEl.classList.remove("show"), 1700); }
  const AV = '<span class="av">🧑🏽</span>';
  const btn = (go, inner, cls = "", label = "") => `<button class="${cls}" data-f data-go="${go}"${label ? ` aria-label="${label}"` : ""}>${inner}</button>`;
  const sw = on => `<span class="sw ${on ? "on" : ""}"></span>`;

  function card(id, o = {}) {
    const m = by[id];
    return `<button class="card" data-f data-go="details:${id}" aria-label="${esc(m.t)}"><div class="pi"><img src="${P(id)}" alt="" loading="lazy" draggable="false">${o.plain ? "" :
      `<span class="rt">★ ${m.r}</span><span class="tm">TMDB ${m.tm}</span>${W.has(id) ? '<span class="wt">WATCHED</span>' : ""}`}${o.extra || ""}</div><div class="t">${esc(m.t)}</div></button>`;
  }
  const row = (t, ids, o) => `<div class="rh">${t}<small>View all</small></div><div class="row">${ids.map(id => card(id, o)).join("")}</div>`;
  const movies = M.filter(m => !m.seasons).map(m => m.id), series = M.filter(m => m.seasons).map(m => m.id);

  // Home
  function heroIn() {
    const f = by[FEAT[S.bi]];
    return `<div class="kick">#${S.bi + 1} in Popular · ${f.seasons ? "Series" : "Movies"} · ${f.g}</div><div class="logo-t" style="color:${f.c}">${esc(f.t)}</div>
      <div class="hm"><span>${f.y}</span><span>${f.seasons ? f.seasons + (f.seasons > 1 ? " seasons" : " season") : f.len}</span><span>★ ${f.r}</span></div><p class="hd">${esc(f.d)}</p>
      <div class="hb">${btn("play:" + f.id, ic("play") + " Play", "pb")}${btn("details:" + f.id, ic("info") + " More info", "gb")}${btn("list:" + f.id, ic(S.list.has(f.id) ? "check" : "plus") + " My list", "gb")}</div>
      <div class="dots">${FEAT.map((_, i) => `<i class="${i === S.bi ? "on" : ""}"></i>`).join("")}</div>`;
  }
  // The phone's: the title in front with the next ones behind it at each side.
  function pheroIn() {
    const at = k => FEAT[(S.bi + k + FEAT.length) % FEAT.length], f = by[at(0)];
    return `<img class="sd l" src="${P(at(-1))}" alt="" draggable="false"><img class="sd r" src="${P(at(1))}" alt="" draggable="false">${btn("details:" + f.id, `<img src="${P(f.id)}" alt="" draggable="false"><b>${esc(f.t)}</b>`, "mid", esc(f.t))}`;
  }
  function home() {
    const rows = row("Popular · Movies", ["gilded-cage", ...movies.filter(x => x !== "gilded-cage"), "lost-kingdom", "aurora"]) + row("Popular · Series", series) + row("Featured · Movies", [...movies].reverse());
    return `<div class="hchips">${btn("modal", esc(S.src) + " ▾", "hc")}${btn("over:search", ic("search") + " Search here", "hc")}${btn("toast:Catalogs: choose the rows on Home", ic("tune") + " Catalogs", "hc")}${btn("toast:Discover: browse by genre", ic("compass") + " Discover", "hc")}</div>
      <div class="hero" id="hero">${heroIn()}</div>${rows}`;
  }
  function details(id) {
    const m = by[id], inList = S.list.has(id);
    let eps = "";
    if (m.seasons) {
      const names = ["Pilot", "The Signal", "Crossing", "Old Maps", "Midnight", "The Long Way"];
      eps = `<div class="rh">Episodes</div><div class="hs" style="margin-bottom:12px">${Array.from({ length: m.seasons }, (_, i) => btn("season:" + (i + 1), "Season " + (i + 1), "chip" + (S.season === i + 1 ? " on" : ""))).join("")}</div>
        <div class="eps">${names.map((n, i) => btn(`play:${id}:${S.season}:${i + 1}`, `<div class="th" style="background-image:url(${P(id)});background-position:center ${15 + i * 12}%"><i style="width:${S.season === 1 && i < 2 ? (i ? 40 : 100) : 0}%"></i></div><div><b>${i + 1}. ${n}</b><span class="mt">${38 + i * 3} min</span></div>`, "ep")).join("")}</div>`;
    }
    const more = M.filter(x => x.id !== id && !!x.seasons === !!m.seasons).map(x => x.id);
    return `${btn("back", ic("back") + " Back", "back")}<div class="det"><img src="${P(id)}" alt=""><div><div class="kick">${m.seasons ? "SERIES" : "MOVIE"} · ${m.g}</div><h2 style="color:${m.c}">${esc(m.t)}</h2>
      <div class="hm"><span>${m.y}</span><span>${m.seasons ? m.seasons + " seasons" : m.len}</span><span>★ ${m.r}</span><span>TMDB ${m.tm}</span></div><p class="hd" style="max-width:560px">${esc(m.d)}</p>
      <div class="hb">${btn("play:" + id, ic("play") + (m.seasons ? " Play S1 E2" : " Play"), "pb")}${btn("list:" + id, ic(inList ? "check" : "plus") + (inList ? " In my list" : " My list"), "gb")}${btn("toast:The trailer would play here", "Trailer", "gb")}${btn("toast:Downloading in the quality you chose", ic("dl") + " Download", "gb")}</div></div></div>
      ${eps}${row("More like this", more)}`;
  }
  const SUBS = ["Where were you when the lights went out?", "Every road out of the city leads back here.", "Then we go the long way.", "You don't get to choose the ending.", "Hold on. Something's moving out there."];
  function player(v) {
    const m = by[v.id], title = v.ch != null ? CH[v.ch][0] : v.title || (m.t + (v.s ? ` · S${v.s} E${v.e}` : ""));
    const sub = v.ch != null ? "Live TV · Now: " + CH[v.ch][3] : v.title ? "YouTube · " + v.by : "From your extension · 1080p · " + (S.prefs.exo ? "ExoPlayer" : "VLC");
    return `<div class="player"><div class="bg" style="background-image:url(${P(v.id)})"></div>
      <div class="ptop">${btn("back", ic("back"), "round", "Back")}<div><b style="font-size:16px">${esc(title)}</b><div class="mt">${esc(sub)}</div></div>${v.ch != null || v.live ? '<span class="live" style="margin-left:auto">● LIVE</span>' : ""}</div>
      <div class="pmid">${btn("seek:-10", ic("prev"), "round", "Back 10 seconds")}${btn("pp", ic(S.playing ? "pause" : "play"), "round big", "Play or pause")}${btn("seek:10", ic("next"), "round", "Forward 10 seconds")}</div>
      <div class="pbot"><div class="sub" id="sub">${v.ch != null || v.title ? "" : SUBS[0]}</div><div class="prog"><i id="bar" style="width:${S.pos}%"></i></div>
      <div class="prow"><span class="mt" id="tm"></span><div class="hs">${v.ch != null ? "" : btn("toast:Subtitles: English", "CC", "chip soft") + btn("toast:Audio: English 5.1", "Audio", "chip soft")}${btn("speed", S.speed + "×", "chip soft")}
      ${v.s && v.e < 6 ? btn(`play:${v.id}:${v.s}:${v.e + 1}`, "Next episode ›", "chip on") : ""}${v.ch == null && !v.title && S.prefs.skip ? btn("skip", "Skip intro", "chip soft") : ""}</div></div></div></div>`;
  }
  // Live TV
  function live() {
    const list = CH.map((c, i) => [c, i]).filter(([c]) => S.country === "All" || c[1] === S.country);
    const c = CH[S.chan], logo = (x, s = 48) => `<span class="lg" style="background:${x[2]};width:${s}px;height:${s}px">${x[0].split(" ").map(w => w[0]).join("").slice(0, 3)}</span>`;
    const chs = list.map(([x, i]) => btn("chan:" + i, `<span class="n">${i + 3}</span>${logo(x)}<div><b>${esc(x[0])}</b><span class="mt">${x[1]}</span></div>`, "chr" + (i === S.chan ? " on" : ""))).join("");
    const counts = c2 => CH.filter(x => x[1] === c2).length * 97 + c2.length * 7;
    return `<div class="ltool"><span class="chip soft dotg" style="padding:12px 16px">All sources ▾</span><div class="sbar">${ic("search")}<input placeholder="Search live channels" aria-label="Search live channels"></div>
      <span class="chip soft dotg" style="padding:10px 14px">694 of 2184 verified <span class="chip soft" style="padding:3px 10px;margin-left:6px">Scan</span></span>${btn("toast:Checking which channels work", ic("refresh"), "rb s", "Refresh")}</div>
      <div class="lt"><div class="pnl"><div class="ph"><span class="lbl2">Filters</span><span class="mt">Regions</span></div><span class="chip" style="align-self:flex-start;margin:4px 0 8px">🌍 All countries ▾</span>
      <div class="lst">${["All", ...COUNTRIES].map(k => btn("country:" + k, `<span>${k}</span><span class="mt" style="color:inherit">${k === "All" ? 2123 : counts(k)}</span>`, "fl" + (S.country === k ? " on" : ""))).join("")}</div></div>
      <div class="pnl"><div class="ph"><span class="lbl2">Channels</span><span class="mt">${list.length} channels</span></div><div class="lst">${chs}</div></div>
      <div class="pnl cdet"><div class="cdh">${logo(c, 60)}<div><b style="font-size:18px">${esc(c[0])}</b> <span class="live">● LIVE</span><div class="mt">CH ${S.chan + 3} · ${c[1]}</div></div></div>
      <div class="hb">${btn("fav", ic("star") + " Favourite", "gb")}${btn("watch:" + S.chan, ic("play") + " Watch now", "pb")}</div>
      <div class="prevw" style="background-image:url(${P(M[S.chan % 10].id)})"><span class="live">● LIVE</span></div>
      <div class="guide"><div><span>Now</span><span>${esc(c[3])}</span></div><div><span>21:00</span><span>${esc(c[4])}</span></div><div><span>22:30</span><span>Late Edition</span></div></div>
      <div class="rh" style="font-size:12px;opacity:.8"><span>Direct stream</span><button data-f data-go="toast:Stream address copied">Copy stream</button></div></div></div>`;
  }
  // Sports
  function sports() {
    const cards = SPORTS.map(([n, e, g, l]) => btn("sport:" + n, `${l ? `<span class="lvc">((•)) ${l} live</span>` : ""}<span class="em">${e}</span><b>${n}</b>`, "sc" + (S.sport === n ? " on" : ""))).join("").replace(/class="sc( on)?"/g, (m0) => m0);
    const styled = cards.replace(/data-go="sport:([^"]+)"/g, (m0, n) => `${m0} style="background:linear-gradient(135deg,${SPORTS.find(s => s[0] === n)[2]})"`);
    const lv = LIVE.filter(x => S.sport === "All" || x[0] === S.sport);
    const days = ["S", "M", "T", "W", "T", "F", "S"], d0 = new Date(); d0.setDate(d0.getDate() - d0.getDay());
    const shift = (S.day * 7 + 3) % LEAGUES.length;
    return `<div class="sph" style="display:flex;justify-content:space-between;align-items:flex-end"><div><small>Let's get started</small><h3>Choose the game</h3></div>${btn("toast:Scores updated", ic("refresh") + " Refresh", "gb", "Refresh")}</div>
      <div class="row">${styled}</div><div class="rh">Live now (${lv.length})</div><div class="row">${lv.map(x => btn("toast:The match page would open here", `<span class="lvc" style="margin:0 auto">((•)) ${x[1]}</span><div class="lg2">${x[2]}</div><div class="tms"><div class="tmc"><span>${x[3][0]}</span>${x[3][1]}</div><div class="scr2">${x[5]}</div><div class="tmc"><span>${x[4][0]}</span>${x[4][1]}</div></div>`, "mc")).join("") || '<p class="mt">No live games in this sport right now.</p>'}</div>
      <div class="sched">${btn("day:-1", ic("left"), "arw", "Earlier").replace('class="arw"', 'class="arw" style="left:16px"')}${btn("day:1", ic("right"), "arw", "Later").replace('class="arw"', 'class="arw" style="right:16px"')}
      <div>${d0.toLocaleDateString("en-US", { month: "long", year: "numeric" })}</div><h4>Match schedule</h4><div class="days">${days.map((x, i) => { const d = new Date(d0); d.setDate(d0.getDate() + i); return btn("pickday:" + i, `${x}<b>${d.getDate()}</b>`, "day" + (S.day === i ? " on" : "")); }).join("")}</div></div>
      ${[0, 1, 2].map(k => LEAGUES[(k + shift) % 3]).map(([n, ms]) => `<div class="lgl"><h5>${n}</h5>${ms.map(([a, b, s]) => `<div class="mr"><span class="b2">${a.slice(0, 3).toUpperCase()}</span><span class="vs">vs</span><span class="b2">${b.slice(0, 3).toUpperCase()}</span><span>${a} · ${b}</span><span class="sc2">${s}</span></div>`).join("")}</div>`).join("")}`;
  }
  // My list
  function mylist() {
    const ids = S.ml === "History" ? ["neon-odyssey", "gilded-cage", "grand-canyon-railway"] : S.ml === "My list" ? [...S.list] : [];
    return `<div class="hs">${["My list", "History", "Downloads", "Local files"].map(k => btn("ml:" + k, k, "chip" + (S.ml === k ? " on" : ""))).join("")}</div>
      ${S.ml === "My list" ? `<div class="hs" style="margin:14px 0">${btn("toast:Your main list", "My list · " + S.list.size, "chip on")}${btn("toast:Make another list, like Weekend or Kids", "+ New list", "chip")}</div>` : '<div style="height:14px"></div>'}
      ${ids.length ? `<div class="grid">${ids.map((id, i) => card(id, { plain: true, extra: S.ml === "My list" && i === ids.length - 1 ? '<span class="ra">Recently added</span>' : "" })).join("")}</div>` : `<p class="mt" style="font-size:15px">${S.ml === "Downloads" ? "Nothing downloaded yet. Press Download on a title." : "Videos on this device show here."}</p>`}`;
  }
  // Music
  const sq = (s, i) => btn("song:" + i, `<img class="cv" src="${P(s[2])}" alt="" style="object-position:center ${20 + i * 7}%"><b>${esc(s[0])}</b><span class="mt">${esc(s[1])}</span>`, "sq");
  function nowPlaying() {
    const s = SONGS[S.song];
    return `${phone() ? btn("mfull", ic("down"), "rb s", "Close") : `<div class="tabs3" style="grid-template-columns:1fr 1fr">${btn("toast:Up next", "Up next", "on")}${btn("toast:Lyrics would show here", "Lyrics")}</div>`}
      <img class="cv" src="${P(s[2])}" alt=""><h4>${esc(s[0])}</h4><div class="mt" style="font-size:14px">${esc(s[1])}</div>
      <div class="acts">${btn("like", ic("heart") + (S.liked.has(S.song) ? " Liked" : " Like"), S.liked.has(S.song) ? "on" : "")}${btn("toast:Saved to a playlist", ic("pl") + " Save")}${btn("toast:Playing a mix like this song", ic("refresh") + " Mix")}</div>
      <div class="sl"><i id="mbar" style="width:${S.pos}%"></i></div><div class="prow mt"><span id="mt1">0:00</span><span>${s[3]}</span></div>
      <div class="ctl">${btn("toast:Shuffle on", ic("shuffle"), "", "Shuffle")}${btn("msong:-1", ic("prev"), "", "Previous")}${btn("mpp", ic(S.songOn ? "pause" : "play"), "round big", "Play or pause")}${btn("msong:1", ic("next"), "", "Next")}${btn("toast:Repeat on", ic("repeat"), "", "Repeat")}</div>
      <div class="rh" style="justify-content:center;font-size:14px">UP NEXT</div><div class="ql">${[1, 2, 3].map(k => { const j = (S.song + k) % SONGS.length, x = SONGS[j]; return btn("song:" + j, `<img src="${P(x[2])}" alt=""><div><b>${esc(x[0])}</b><span class="mt">${esc(x[1])} · ${x[3]}</span></div>`, "qi"); }).join("")}</div>`;
  }
  function music() {
    const head = `<div class="mh"><span class="mi">${ic("play")}</span><h3>Music</h3><span class="seg2">${["Home", "Explore", "Library"].map(k => btn("mtab:" + k, k, S.mtab === k ? "on" : "")).join("")}</span>
      <span style="margin-left:auto;display:flex;gap:8px;align-items:center">${btn("over:search", ic("search"), "rb s", "Search")}${btn("toast:Charts updated", ic("refresh"), "rb s", "Refresh")}<span class="chip soft">YouTube Music ✓</span></span></div>
      <div class="hs" style="margin-bottom:6px">${MOODS.map(k => btn("toast:" + k + " mix", k, "chip soft")).join("")}</div>`;
    const rows = [["Top in Goatland", [0, 1, 2, 3, 4, 5]], ["Late Night Lounge", [7, 5, 1, 3, 6]], ["New & trending", [6, 4, 2, 0, 7]]]
      .map(([t, ix]) => `<div class="rh">${t}${btn("song:" + ix[0], "Play all", "chip soft")}</div><div class="row">${ix.map(i => sq(SONGS[i], i)).join("")}</div>`).join("");
    return `<div class="two"><div style="min-width:0">${head}${rows}</div><div class="pnl np">${nowPlaying()}</div></div>`;
  }
  // Podcasts
  const pcv = (p, cls = "cv") => `<span class="${cls}" style="background:linear-gradient(135deg,${p[1]})">${esc(p[0])}</span>`;
  const TOPICS = ["All topics", "True Crime", "History", "Society and Culture", "Health and Fitness", "Comedy", "News", "Technology"];
  const TCOL = ["#2e5bea", "#b3202c", "#8a4b08", "#6b38d1", "#c2410c", "#0e7490", "#15803d", "#a21c6a"];
  const TGEN = { "True Crime": "True Crime", History: "History", "Society and Culture": "Society & Culture", Technology: "Technology" };
  const DAYS = ["Today", "Yesterday", "Dec 27"];
  const topics = () => `<div class="tops">${TOPICS.map((t, i) => btn("topic:" + t, `${t}${S.topic === t ? ic("check") : ""}`, "").replace("<button", `<button style="background:${TCOL[i]}"`)).join("")}</div>`;
  const follow = i => btn("follow:" + i, S.fol.has(i) ? ic("check") + " Following" : "Follow", "flw" + (S.fol.has(i) ? " on" : ""));
  const shows = l => `<div class="shows">${l.map(i => { const p = POD[i]; return `<div class="shw">${btn("toast:" + p[0] + ": the show's episodes would open", `${pcv(p)}<b>${esc(p[0])}</b><span class="mt">${esc(p[2])}</span>`, "")}${follow(i)}</div>`; }).join("")}</div>`;
  const epRow = i => { const e = CONT[i], on = S.ep === i && S.epOn; return `<div class="epr">${btn("ep:" + i, `${pcv(POD[e[0]], "pcv")}<span class="g"><b>${esc(e[1])}</b><span class="mt">${DAYS[i]} · ${e[3]}</span><span class="pln"><i style="width:${e[2]}%"></i></span></span>`, "")}${btn("save:" + i, ic(S.saved.has(i) ? "marked" : "mark"), "svb" + (S.saved.has(i) ? " on" : ""), S.saved.has(i) ? "Remove from saved" : "Save")}${btn(on ? "ppod" : "ep:" + i, ic(on ? "pause" : "play"), "wpl", on ? "Pause" : "Play")}</div>`; };
  const nextC = i => { const e = CONT[i]; return btn("ep:" + i, `${pcv(POD[e[0]], "pcv")}<span class="g"><b>${esc(e[1])}</b><span class="mt">${esc(POD[e[0]][0])} · ${e[3]}</span></span>${ic("play")}`, "nxt"); };
  const resume = () => { const i = S.ep ?? 1, e = CONT[i], on = S.ep != null && S.epOn; return `<div class="prs"><div>${pcv(POD[e[0]], "pcv")}<span class="g"><small>${esc(POD[e[0]][0])}</small><b>${esc(e[1])}</b></span></div><div>${btn(S.ep != null ? "ppod" : "ep:" + i, ic(on ? "pause" : "play") + (on ? " Pause" : " Resume"), "pb")}<span class="g"><small>${e[3]}</small><span class="pln"><i style="width:${e[2]}%"></i></span></span></div></div>`; };
  const podBar = () => { if (S.ep == null) return ""; const e = CONT[S.ep], p = POD[e[0]];
    return `<div class="pbar2 ${phone() ? "ph2" : ""}">${pcv(p, "pcv")}<span class="g"><b>${esc(e[1])}</b><span class="mt">${phone() ? e[3] : esc(p[0])}</span></span>${phone() ? "" : `<span class="pln"><i id="pbar" style="width:${S.pos}%"></i></span>`}
      ${btn("seek:-15", "−15", "sk")}${btn("ppod", ic(S.epOn ? "pause" : "play"), "wpl", S.epOn ? "Pause" : "Play")}${btn("seek:30", "+30", "sk")}${phone() ? "" : btn("speed", S.speed + "×", "sk")}${phone() && S.epOn ? "" : btn("epclose", "✕", "sk", "Close the player")}</div>`; };
  const PT = ["Discover", "Following", "History"];
  const podRes = () => { const l = CONT.map((e, i) => [e, i]).filter(([e]) => hit(e[1]) || hit(POD[e[0]][0])), q = POD.map((p, i) => [p, i]).filter(([p]) => hit(p[0]) || hit(p[2]));
    return `<div class="rh">Results in podcasts</div>` + (l.length || q.length ? `<div class="prl">${l.map(([e, i]) => btn("ep:" + i, `${pcv(POD[e[0]], "pcv")}<span class="g"><b>${esc(e[1])}</b><span class="mt">${esc(POD[e[0]][0])}</span></span>`, "pep")).join("")}${q.map(([p]) => btn("toast:" + p[0] + ": the show's episodes would open", `${pcv(p, "pcv")}<span class="g"><b>${esc(p[0])}</b><span class="mt">Podcast · ${esc(p[2])}</span></span>`, "pep")).join("")}</div>` : none("No podcast with that name.")); };
  /** Discover, Following or History, the same parts on every screen. */
  function podBody() {
    const all = POD.map((_, i) => i), wide = !phone();
    const hist = `<div class="rh">History${btn("toast:The demo keeps its history", "Clear history", "")}</div><div class="eps">${[0, 1, 2].map(epRow).join("")}</div>`;
    const sv = `<div class="rh">Saved episodes</div>${S.saved.size ? `<div class="eps">${[...S.saved].map(wide ? nextC : epRow).join("")}</div>` : none("Press Save on an episode to keep it here.")}`;
    if (S.ptab === "History") return wide ? `<div class="two pt2"><div>${hist}</div><div>${sv}</div></div>` : hist + sv;
    const late = `<div class="rh">Latest episodes</div><div class="eps">${[2, 0, 1].map(wide ? nextC : epRow).join("")}</div>`;
    if (S.ptab === "Following") { const f = all.filter(i => S.fol.has(i)), sh = `<div class="rh">Shows you follow</div>${f.length ? shows(f) : none("Press Follow on a show to keep it here.")}`; return wide ? `<div class="two pt2"><div>${sh}</div><div>${late}</div></div>` : sh + late; }
    const t = S.topic, gen = t === "All topics" ? all : all.filter(i => POD[i][2] === (TGEN[t] || "")).concat(all.filter(i => i % 3 === t.length % 3 && POD[i][2] !== TGEN[t])).slice(0, 4);
    const list = `<div class="rh">${t === "All topics" ? "Featured shows" : t}</div>${shows(gen)}`, next = `<div class="rh">Next in line</div>`;
    return wide ? `<div class="two pt2"><div>${t === "All topics" ? `<div class="rh">Continue listening</div>${resume()}` : ""}${list}</div><div>${t === "All topics" ? `${next}<div class="eps">${[0, 2, 1].filter(i => i !== (S.ep ?? 1)).slice(0, 2).map(nextC).join("")}</div>` : ""}<div class="rh">Topics</div>${topics()}</div></div>`
      : `${t === "All topics" ? `${resume()}${next}<div class="row">${[0, 2, 1].filter(i => i !== (S.ep ?? 1)).slice(0, 2).map(nextC).join("")}</div>` : ""}<div class="rh">Topics</div>${topics()}${list}`;
  }
  const secs = (go, items, on, label) => `<div class="yseg">${btn("find", ic("search"), "yf", label)}${items.map(k => btn(go + ":" + k, k, k === on ? "on" : "")).join("")}</div>`;
  const wfind = (hint, res) => `<div class="yfind">${ic("search")}<input id="pq" placeholder="${hint}" aria-label="${hint}" value="${esc(S.pq)}">${btn("findend", "✕", "", "Close the search")}</div><div id="pres">${res}</div>`;
  const pods = () => (S.find ? wfind("Podcasts and episodes", podRes()) : `<div class="ybar">${secs("ptab", PT, S.ptab, "Search podcasts")}${S.dev === "tv" ? podBar() : ""}</div>${podBody()}`);
  // YouTube
  const ytMeta = (v, i) => `${esc(v[2])} · ${v[3] === "LIVE" ? (i * 37 % 400) + 40 + " watching" : (i * 37 % 900) + 20 + "K views · " + (i % 4 + 1) + "w ago"}`;
  const ytTh = v => `<div class="th" style="background-image:url(${P(v[0])})"><span class="${v[3] === "LIVE" ? "l" : ""}">${v[3]}</span></div>`;
  const ytGrid = l => `<div class="vg">${l.map(v => { const i = YT.indexOf(v); return btn("yt:" + i, `${ytTh(v)}<div class="ytc"><div><b>${esc(v[1])}</b><span class="mt">${ytMeta(v, i)}</span></div></div>`, "vc"); }).join("")}</div>`;
  const ytRes = () => { const l = YT.filter(v => hit(v[1]) || hit(v[2])); return `<div class="rh">Results in YouTube</div>` + (l.length ? `<div class="yres">${l.map(v => { const i = YT.indexOf(v); return btn("yt:" + i, `${ytTh(v)}<div><b>${esc(v[1])}</b><span class="mt">${ytMeta(v, i)}</span></div>`, "vc"); }).join("")}</div>` : none("No video with that name.")); };
  /** A video left playing: its player, in the row of the sections (or over the phone's bar). */
  function ytMini() {
    if (S.ytOn == null) return ""; const v = YT[S.ytOn];
    return `<div class="pbar2 ${phone() ? "ph2" : ""}">${btn("yt:" + S.ytOn, `<span class="yth" style="background-image:url(${P(v[0])})"></span>`, "", "Open the video")}<span class="g"><b>${esc(v[1])}</b><span class="mt">${esc(v[2])}</span><span class="pln"><i id="ybarl" style="width:${S.ytPos}%"></i></span></span>
      ${btn("yseek:-15", "−15", "sk")}${btn("ypp", ic(S.ytPlay ? "pause" : "play"), "wpl", S.ytPlay ? "Pause" : "Play")}${btn("yseek:30", "+30", "sk")}${btn("yclose", "✕", "sk", "Close the player")}</div>`;
  }
  function yt() {
    if (S.find) return wfind("Search YouTube", ytRes());
    const home = S.ytSide === "For you", chs = [...new Set(YT.map(v => v[2]))];
    const chips = `<div class="hs">${home ? ["All", "Film Club", "Nature", "Music", "Technology", "Live", "News", "Gaming", "Sports"].map(k => btn("ytchip:" + k, k, "chip" + (S.ytChip === k ? " on" : ""))).join("") : ""}</div>`, mini = ytMini();
    const bar = `<div class="ybar">${secs("ytside", ["For you", "Following", "History", "Playlists"], S.ytSide, "Search YouTube")}${mini || chips}${btn("toast:Feed updated", ic("refresh"), "rb", "Refresh")}${btn("toast:Your playlists, YouTube settings, Sign out", "👤 Film Club", "chip")}</div>${mini && home ? chips : ""}`;
    const pick = k => YT.filter((v, i) => k === "Live" ? v[3] === "LIVE" : i % 2 === k.length % 2);
    const body = !home ? ytGrid(S.ytSide === "History" ? YT.slice(3) : pick(S.ytSide)) : S.ytChip !== "All" ? ytGrid(pick(S.ytChip))
      : `<div class="rh">Popular now</div>${ytGrid(YT.slice(0, 4))}<div class="rh">Channels you watch</div><div class="ychs">${chs.slice(0, 4).map((c, i) => btn("toast:" + c + ": the channel's page would open", `<span class="avl">${c[0]}</span><span><b>${esc(c)}</b><span class="mt">${[6.35, 1.2, 0.84, 2.1][i]}M subscribers</span></span>`, "")).join("")}</div><div class="rh">Recommended</div>${ytGrid(YT.slice(4))}`;
    return bar + body;
  }
  // Settings
  function setSection(k) {
    const tg = (key, t, d) => btn("pref:" + key, `<div><b>${t}</b><small>${d}</small></div>${sw(S.prefs[key])}`, "tg");
    const chipsOf = (key, opts) => `<div class="chips">${opts.map(o => btn("opt:" + key + ":" + o, o, "chip" + (S[key] === o ? " on" : ""))).join("")}</div>`;
    const name = SETS.find(s => s[0] === k)[1];
    const head = phone() ? phHead(name, "", "setback") : `<h3>${name}</h3>`;
    if (k === "look") return `${head}${tg("anim", "Startup animation", "The short Stream Goat intro when the app opens (tap to skip).")}
      <div class="cap">Poster size</div>${chipsOf("poster", ["Small", "Medium", "Large"])}${tg("compact", "Compact episode cards", "Smaller episode cards on TVs and tablets, so more show at once.")}
      <div class="cap">Language</div>${chipsOf("lang", ["System default", "English", "اردو (Urdu)", "हिन्दी (Hindi)", "العربية (Arabic)", "Español (Spanish)", "Français (French)"])}
      <div class="cap">Themes</div><div class="thm">${Object.entries(THEMES).map(([key, t]) => btn("theme:" + key, `<i style="background:linear-gradient(90deg,${t[2]},${t[3]})"></i><b>${t[0]}</b><small>${t[1]}</small>`, "th2" + (S.theme === key ? " on" : ""))).join("")}</div>
      <div class="cap">Background</div>${chipsOf("bgk", ["Cinema", "Dark", "AMOLED black", "Midnight blue", "Liquid glass"])}
      <div class="cap">Accent colour</div><div class="acc">${["#facc15", "#e11d48", "#f97316", "#10b981", "#14b8a6", "#3b82f6", "#8b5cf6", "#ec4899"].map(c => btn("accent:" + c, "", THEMES[S.theme][2] === c ? "on" : "", "Accent colour").replace("<button", `<button style="background:${c}"`)).join("")}</div>`;
    if (k === "prof") return `${head}<div class="prow2">${AV}<div style="flex:1"><b>Sam (you)</b><div class="mt">Grown-up</div></div>${btn("toast:Edit name, avatar and PIN", "✎", "", "Edit")}</div>
      <div class="btns">${btn("toast:A new profile with its own list and history", ic("plus") + " Add profile", "ab p")}</div><div class="cap">Start</div>${tg("who", 'Ask "Who\'s watching?" at start', "Only with more than one profile.")}
      <div class="cap">Adult content</div>${tg("adult", "Show adult (NSFW) content", "For Sam only. Adult extensions are hidden until this is on.")}`;
    if (k === "play") return `${head}<div class="cap">Player</div><div class="chips">${btn("exo:1", "ExoPlayer", "chip" + (S.prefs.exo ? " on" : ""))}${btn("exo:0", "VLC", "chip" + (S.prefs.exo ? "" : " on"))}</div>
      ${tg("skip", "Skip intro", "A button to skip intros, recaps and credits.")}${tg("awake", "Keep the screen on", "While a video plays.")}`;
    if (k === "ext") return `${head}<p class="mt">Opens Extensions.</p>${btn("over:ext", "Open Extensions", "ab p")}`;
    return `${head}<p class="mt" style="font-size:14px">${SETS.find(s => s[0] === k)[2]}. This part of Settings isn't in the demo.</p>`;
  }
  const SICON = { ext: "puzzle", prov: "globe", gen: "tune", upd: "cloud", prof: "people", look: "palette", play: "play", live: "tv", mus: "note", yt: "yt", trk: "refresh", hid: "info", net: "globe" };
  function settings() {
    const list = SETS.map(([k, n]) => btn("set:" + k, ic(SICON[k]) +
      `<div>${n}</div>`, "si" + (S.set === k ? " on" : ""))).join("");
    return `<div class="setw"><div><h3 style="font-size:24px;margin:6px 0 14px">Settings</h3><div class="sl2">${list}</div></div><div class="sec">${setSection(S.set)}</div></div>`;
  }
  // Extensions
  function ext() {
    const seg = `<div class="seg2" style="background:rgba(255,255,255,.08);padding:5px;border-radius:999px;margin-bottom:16px">${btn("ext:cs", "CloudStream extensions", S.ext === "cs" ? "on acc" : "")}${btn("ext:st", "Stremio add-ons", S.ext === "st" ? "on acc" : "")}</div>`;
    if (S.ext === "st") return `<h3 style="font-size:24px;margin:6px 0 14px">Extensions</h3>${seg}<p class="mt">Add-ons are installed by the address of their manifest.json (or a stremio:// link). Streams from every add-on that has them play in the built-in player.</p>
      <div style="display:flex;gap:10px;margin:12px 0"><div class="sbar" style="border-radius:10px">${'<input placeholder="https://…/manifest.json" aria-label="Add-on address">'}</div>${btn("toast:Paste an add-on address first", ic("dl") + " Install", "ab p")}</div>
      ${btn("toast:Scan the QR code with your phone to send a link", ic("phone") + " Add from phone (no typing)", "ab")}<div style="height:14px"></div>
      ${S.addons.map((a, i) => `<div class="er"><span class="ic" style="background:${["#ef4444", "#0ea5e9", "#a855f7"][i % 3]}">${a[0][0]}</span><div><b>${esc(a[0])}</b><span class="mt">${esc(a[1])}</span></div><span class="r">${btn("addon:" + i, sw(a[2]), "", "On or off")}${btn("rmaddon:" + i, ic("trash"), "", "Remove")}</span></div>`).join("")}`;
    return `<h3 style="font-size:24px;margin:6px 0 14px">Extensions</h3>${seg}<div class="btns">${btn("toast:Paste a repository address or shortcode", ic("plus") + " Add repository", "ab p")}${btn("toast:Scan the QR code with your phone to send a link", ic("phone") + " Add from phone", "ab")}${btn("toast:Everything is up to date", ic("refresh") + " Update all", "ab")}${btn("toast:Pick a .cs3 file", ic("file") + " From file", "ab")}</div>
      <div class="rh">Repositories</div>${S.repos.map((r, i) => `<div class="er"><span class="ic" style="background:${r[2]}">${r[0][0]}</span><div><b>${esc(r[0])}</b><span class="mt">${esc(r[1])}</span></div><span class="r">${btn("rmrepo:" + i, ic("trash"), "", "Remove")}</span></div>`).join("")}
      <div class="rh">Installed · 3</div>${["Public Domain Films", "Classic Cartoons", "Goat Trailers"].map(n => `<div class="er"><div><b>${n}</b><span class="mt">v12 · ${n}</span></div><span class="r">${btn("toast:" + n + " settings", ic("gear"), "", "Settings")}${btn("toast:Hold to remove", ic("trash"), "", "Remove")}</span></div>`).join("")}`;
  }
  // Search
  function searchV() {
    const q = S.q.trim().toLowerCase(), res = q ? M.filter(m => (m.t + " " + m.g).toLowerCase().includes(q)) : [];
    return `<div class="sbig">${ic("search")}<input id="q" data-f placeholder="Search films, series, anime…" value="${esc(S.q)}" aria-label="Search" style="flex:1">${btn("toast:Listening… (voice search)", ic("mic"), "", "Voice search")}</div>
      <div style="display:flex;align-items:center;gap:10px;margin:14px 0"><span class="mt">Search in</span><span class="chip soft">▾ All extensions</span></div>
      <div id="res">${resultsHtml(q, res)}</div>`;
  }
  function resultsHtml(q, res) {
    if (q) return `<div class="rh">${res.length} results</div><div class="grid">${res.map(m => card(m.id)).join("") || '<p class="mt">Nothing found. Try "sci-fi".</p>'}</div>`;
    return `<div class="rh">Recent searches${btn("clearq", "Clear", "chip soft")}</div>${S.recent.map(r => btn("q:" + r, ic("hist") + `<span style="flex:1">${esc(r)}</span>`, "rs")).join("")}
      <div class="rh">Try</div><div class="hs">${["Sci-fi", "Mystery", "Fantasy", "Noir"].map(g => btn("q:" + g, g, "chip")).join("")}</div>`;
  }

  // The phone's own pages: five buttons at the bottom, Settings in the profile picture's menu.
  const SPOTS = [["home", "ohome", "Home", ["home"]], ["live", "otv", "Live", ["live", "sports"]], ["listen", "ears", "Listen", ["pods", "music"]], ["yt", "ovid", "YouTube", ["yt"]], ["lib", "books", "Library", ["mylist"]]];
  const me = btn("menu:profile", AV, "", "Profile and settings");
  const segs = (items, on) => `<div class="pseg">${items.map(([go, t]) => btn(go, t, t === on ? "on" : "")).join("")}</div>`;
  const pchips = (go, items, on) => `<div class="hs pch">${items.map(k => btn(go + ":" + k, k, "chip" + (k === on ? " on" : ""))).join("")}</div>`;
  function phHead(title, actions = "", backGo = "") {
    return `<div class="phd">${backGo ? btn(backGo, ic("back"), "pbk", "Back") : ""}<h3>${title}</h3>${actions}${backGo ? "" : me}</div>`;
  }
  const phFind = hint => `<div class="phd pfr"><label class="pfd">${ic("search")}<input id="pq" placeholder="${hint}" aria-label="${hint}" value="${esc(S.pq)}"></label>${btn("findend", "✕", "pbx", "Close search")}</div>`;
  const findB = label => btn("find", ic("search"), "rb", label);
  const hit = t => t.toLowerCase().includes(S.pq.trim().toLowerCase());
  const line = w => `<span class="pln"><i style="width:${w}%"></i></span>`;
  /** What the open page's search shows while typing. */
  function phFound() { return S.tab === "live" ? phChannels() : S.tab === "sports" ? phLeagues() : S.tab === "music" ? phSongs() : S.tab === "pods" ? podRes() : phVideos(); }
  const found = h => `<div id="pres">${h}</div>`;
  const none = t => `<p class="mt pno">${t}</p>`;

  function phHome() {
    const more = M.filter(m => !FEAT.includes(m.id) || m.id === "aurora").slice(0, 5);
    const wide = more.map((m, i) => btn("play:" + m.id, `<span class="th" style="background-image:url(${P(m.id)})">${line(20 + i * 17)}</span><b>${esc(m.t)}</b><span class="mt">${m.seasons ? `S1 E${i + 2} · ` : ""}${62 - i * 9} min left</span>`, "pcw")).join("");
    const pr = (t, ids) => `<div class="rh">${t}${btn("toast:" + t + ": every title", "View all", "")}</div><div class="row">${ids.map(id => card(id, { plain: true })).join("")}</div>`;
    return `<div class="phd">${btn("menu:profile", AV + '<span><small>Profile</small><b>Hello, Sam</b></span>', "phi", "Profile and settings")}${btn("dls", ic("dl"), "rb", "Downloads")}${btn("over:search", ic("search"), "rb", "Search")}</div>
      <div class="psrc">${btn("modal", `From <b>${esc(S.src)}</b> <i>▾</i>`, "")}<span>${btn("toast:Discover: browse by genre", ic("compass"), "rb s", "Discover")}${btn("toast:Catalogs: choose the rows on Home", ic("tune"), "rb s", "Catalogs")}</span></div>
      <div class="pcar" id="hero">${pheroIn()}</div><div class="pdots">${FEAT.map((_, i) => `<i class="${i === S.bi ? "on" : ""}"></i>`).join("")}</div>
      <div class="rh">Continue Watching</div><div class="row">${wide}</div>${pr("Popular films", ["gilded-cage", ...movies.filter(x => x !== "gilded-cage"), "lost-kingdom"])}${pr("Popular series", series)}`;
  }
  const liveSeg = () => segs([["tab:live", "TV"], ["tab:sports", "Sports"]], S.tab === "live" ? "TV" : "Sports");
  function phChannels() {
    const l = CH.map((c, i) => [c, i]).filter(([c, i]) => (S.country === "All" || (S.country === "★" ? S.favs.has(i) : c[1] === S.country)) && (hit(c[0]) || hit(c[3])));
    return `<div class="rh">${S.pq ? "Channels and programmes" : S.country === "All" ? "All channels" : S.country === "★" ? "Favourites" : S.country}<small>${l.length}</small></div>` + (l.map(([c, i]) => `<div class="pcn">${btn("chan:" + i,
      `<span class="lg" style="background:${c[2]}">${c[0].split(" ").map(w => w[0]).join("").slice(0, 3)}</span><span class="g"><b>${esc(c[0])}</b><span class="mt">${esc(c[3])} · ${7 + i * 11 % 48} min left</span>${line(90 - i * 23 % 75)}</span>`, "")}${btn("star:" + i, ic("star"), "pst" + (S.favs.has(i) ? " on" : ""), "Favourite")}</div>`).join("") || none("No channel or programme with that name."));
  }
  function phLive() {
    return `${S.find ? phFind("Search channels and programmes") : phHead("Live", findB("Search channels") + btn("menu:live", ic("menu"), "rb", "More"))}${liveSeg()}
      <div class="hs pch">${[["All", "All"], ["★", "★ Favourites"], ...COUNTRIES.map(c => [c, c])].map(([k, t]) => btn("country:" + k, t, "chip" + (S.country === k ? " on" : ""))).join("")}</div>${found(phChannels())}`;
  }
  const crest = n => `<span class="pcr" style="background:hsl(${[...n].reduce((a, c) => a + c.charCodeAt(0) * 7, 0) % 360} 45% 38%)">${n[0]}</span>`;
  function phLeagues() {
    const shift = (S.day * 7 + 3) % LEAGUES.length;
    return [0, 1, 2].map(k => LEAGUES[(k + shift) % 3]).map(([n, ms]) => [n, ms.filter(m => hit(n) || hit(m[0]) || hit(m[1]))]).filter(x => x[1].length).map(([n, ms]) => `<div class="plg"><h5>${n}</h5>${ms.map(([a, b, sc]) => { const p = sc.split(" : ");
      return `<div class="pmr"><span class="mt">Ended</span><span class="g"><span>${crest(a)}${a}</span><span>${crest(b)}${b}</span></span>${p.length === 2 ? `<span class="sc3">${p[0]}<br>${p[1]}</span>` : `<span class="sc3 s">${sc}</span>`}</div>`; }).join("")}</div>`).join("") || none("No league or team with that name.");
  }
  function phSports() {
    const lv = LIVE.filter(x => S.sport === "All" || x[0] === S.sport), d0 = new Date(); d0.setDate(d0.getDate() - d0.getDay());
    const cards = lv.map((x, i) => `<div class="plv"><span class="red">${x[1]}</span><span class="mt">${x[2]}</span><div class="t3"><span>${crest(x[3][1])}${x[3][1]}</span><b>${x[5]}</b><span>${crest(x[4][1])}${x[4][1]}</span></div>${btn("watch:" + (i + 1), ic("play") + " Watch live", "pb")}</div>`).join("");
    const days = `<div class="pwk">${["S", "M", "T", "W", "T", "F", "S"].map((x, i) => { const d = new Date(d0); d.setDate(d0.getDate() + i); return btn("pickday:" + i, `${x}<b>${d.getDate()}</b>`, S.day === i ? "on" : ""); }).join("")}</div>`;
    return `${S.find ? phFind("Search leagues and teams") : phHead("Live", findB("Search leagues and teams") + btn("toast:Scores updated", ic("refresh"), "rb", "Refresh"))}${liveSeg()}${pchips("sport", SPORTS.map(x => x[0]), S.sport)}
      ${S.find ? "" : `${cards ? `<div class="row">${cards}</div>` : none("No live games in this sport right now.")}${days}`}${found(phLeagues())}`;
  }
  const ltabs = () => `<div class="phd"><div class="lts">${[["pods", "Podcasts"], ["music", "Music"]].map(([k, t]) => btn("tab:" + k, t, S.tab === k ? "on" : "")).join("")}</div>${me}</div>`;
  const phPods = () => `${ltabs()}${S.find ? phFind("Podcasts and episodes") + found(podRes()) : secs("ptab", PT, S.ptab, "Search podcasts") + podBody()}`;
  const phSongs = () => SONGS.map((x, i) => [x, i]).filter(([x]) => hit(x[0]) || hit(x[1])).slice(0, S.pq ? 9 : 4).map(([x, i]) => btn("song:" + i, `<img src="${P(x[2])}" alt=""><span class="g"><b>${esc(x[0])}</b><span class="mt">${esc(x[1])} · ${x[3]}</span></span>${ic("menu")}`, "pep")).join("") || none("No song with that name.");
  function phMusic() {
    if (S.full) return `<div class="np" style="padding:0">${nowPlaying()}</div>`;
    const f = SONGS[2], rows = [["Top in Goatland", [0, 1, 2, 3, 4, 5]], ["Late Night Lounge", [7, 5, 1, 3, 6]]].map(([t, ix]) => `<div class="rh">${t}</div><div class="row">${ix.map(i => sq(SONGS[i], i)).join("")}</div>`).join("");
    return `${ltabs()}${S.find ? phFind("Search songs") : `${secs("mtab", ["Home", "Explore", "Library"], S.mtab, "Search songs")}
      <div class="pft"><img src="${P(f[2])}" alt=""><span class="g"><small>FEATURED</small><b>${esc(f[0])}</b><span class="mt">${esc(f[1])}</span>${btn("song:2", ic("play") + " Play", "pb")}</span></div><div class="rh">Quick picks${btn("song:0", "Play all", "")}</div>`}${found(phSongs())}${S.find ? "" : rows}
      ${S.songOn || S.pos ? `<div class="mini">${btn("mfull", `<img src="${P(SONGS[S.song][2])}" alt="">`, "", "Open the player")}<div style="flex:1;min-width:0"><b>${esc(SONGS[S.song][0])}</b><span class="mt">${esc(SONGS[S.song][1])}</span></div>${btn("mpp", ic(S.songOn ? "pause" : "play"), "", "Play or pause")}${btn("msong:1", ic("next"), "", "Next")}</div>` : ""}`;
  }
  const yMeta = (v, i) => `${esc(v[2])} · ${v[3] === "LIVE" ? i * 37 % 400 + 40 + " watching" : i * 37 % 900 + 20 + "K views"}`;
  const yMore = i => btn("vmenu:" + i, ic("menu"), "vmb", "More");
  const yBig = i => { const v = YT[i]; return `<div class="ybig">${btn("yt:" + i, ytTh(v), "", esc(v[1]))}<div class="ytc"><span class="avl">${v[2][0]}</span><span class="g"><b>${esc(v[1])}</b><span class="mt">${yMeta(v, i)}</span></span>${yMore(i)}</div></div>`; };
  const ySmall = (i, w) => { const v = YT[i]; return `<div class="ysm">${btn("yt:" + i, `<span class="th" style="background-image:url(${P(v[0])})"><span class="${v[3] === "LIVE" ? "l" : ""}">${v[3]}</span>${w ? line(w) : ""}</span><span class="g"><b>${esc(v[1])}</b><span class="mt">${yMeta(v, i)}</span></span>`, "")}${yMore(i)}</div>`; };
  const yAll = () => YT.map((_, i) => i).filter(i => !S.hid.has(i));
  const phVideos = () => { const l = yAll().filter(i => hit(YT[i][1]) || hit(YT[i][2])); return `<div class="rh">Results in YouTube</div>${l.length ? l.map(i => ySmall(i)).join("") : none("No video with that name.")}`; };
  function phYt() {
    const names = ["For you", "Following", "History", "Playlists"], all = yAll(), t = S.ytSide;
    const circles = `<div class="rh">Channels you watch</div><div class="row ycr">${[...new Set(YT.map(v => v[2]))].slice(0, 6).map((c, i) => btn("toast:" + c + ": the channel's page would open", `<span class="avl">${c[0]}</span><b>${esc(c)}</b><span class="mt">${[6.35, 1.2, 0.84, 2.1, 3.4, 0.5][i]}M</span>`, "")).join("")}</div>`;
    const shelf = (n, l) => l.length ? `<div class="rh">${n}</div><div class="row">${l.map(i => btn("yt:" + i, `${ytTh(YT[i])}<b>${esc(YT[i][1])}</b><span class="mt">${yMeta(YT[i], i)}</span>`, "ysh")).join("")}</div>` : "";
    const pick = all.filter(i => S.ytChip === "Live" ? YT[i][3] === "LIVE" : i % 2 === S.ytChip.length % 2);
    const body = t === "Following" ? `${circles}<div class="rh">New videos</div>${all.filter(i => i % 2).map(yBig).join("")}`
      : t === "History" ? `<div class="rh">Watched recently${btn("toast:The demo keeps its history", "Clear history", "")}</div>${all.slice(2).map((i, k) => ySmall(i, 82 - k * 13)).join("")}`
      : t === "Playlists" ? `<div class="rh">Your playlists</div>${["Watch later", "Film nights", "Calm evenings"].map((n, k) => btn("toast:" + n + ": its videos would open", `<span class="th" style="background-image:url(${P(YT[k * 2][0])})"></span><span class="g"><b>${n}</b><span class="mt">${12 + k * 9} videos</span></span>`, "ysm")).join("")}`
      : `<div class="hs pch">${["All", "Film Club", "Nature", "Music", "Technology", "Live"].map(k => btn("ytchip:" + k, k, "chip" + (S.ytChip === k ? " on" : ""))).join("")}</div>${S.ytChip !== "All" ? pick.map(yBig).join("") : `${all.slice(0, 1).map(yBig).join("")}${shelf("Nature and travel", all.filter(i => i % 2))}${circles}<div class="rh">Recommended</div>${all.filter(i => i && i % 2 === 0).map(yBig).join("")}`}`;
    return `${phHead("YouTube", btn("toast:Feed updated", ic("refresh"), "rb", "Refresh"))}${S.find ? phFind("Search YouTube") + found(phVideos()) : secs("ytside", names, t, "Search YouTube") + body}`;
  }
  function phLibrary() {
    const T = ["My list", "History", "Downloads", "Files"], now = S.ml === "Local files" ? "Files" : S.ml;
    const ids = now === "My list" ? [...S.list].sort((a, b) => S.sort === "Name" ? by[a].t.localeCompare(by[b].t) : S.sort === "Year" ? by[b].y - by[a].y : 0) : ["neon-odyssey", "gilded-cage", "grand-canyon-railway"];
    const body = now === "My list" ? `<div class="psr">${btn("menu:sort", ic("sort") + S.sort, "")}${btn("toast:Make another list, like Weekend or Kids", ic("plus") + " New list", "chip")}</div>${ids.length ? `<div class="grid">${ids.map(id => card(id, { plain: true })).join("")}</div>` : none("Nothing saved yet. Press My list on a title.")}`
      : now === "History" ? ids.map((id, i) => btn("details:" + id, `<img class="po" src="${P(id)}" alt=""><span class="g"><b>${esc(by[id].t)}</b><span class="mt">${["Today", "Yesterday", "Last week"][i]}</span>${line([64, 100, 100][i])}</span>${ic("play")}`, "pep")).join("")
      : none(now === "Downloads" ? "Nothing downloaded yet. Press Download on a title." : "Videos on this phone show here.");
    return `${phHead("Library", btn("over:search", ic("search"), "rb", "Search"))}${segs(T.map(t => ["ml:" + t, t]), now)}<div style="height:14px"></div>${body}`;
  }
  const phResults = (q, res) => q ? `<div class="rh">From your extensions<small>${res.length}</small></div>` + (res.map((m, i) => btn("details:" + m.id, `<img class="po" src="${P(m.id)}" alt=""><span class="g"><b>${esc(m.t)}</b><span class="mt">${m.seasons ? "Series" : "Film"} · ${m.y}</span><span class="tg">${["Cinemeta", "Open Catalog", "Goat Trailers"].slice(0, 1 + i % 3).map(x => `<i>${x}</i>`).join("")}</span></span>`, "pep")).join("") || none('Nothing found. Try "sci-fi".')) : resultsHtml(q, res);
  function phSearch() {
    const q = S.q.trim().toLowerCase();
    return `<div class="phd">${btn("back", ic("back"), "pbk", "Back")}<label class="pfd">${ic("search")}<input id="q" placeholder="Films, series, anime" value="${esc(S.q)}" aria-label="Search">${btn("toast:Listening… (voice search)", ic("mic"), "", "Voice search")}</label></div>
      <div class="hs pch"><span class="chip on">All</span>${btn("toast:Only CloudStream extensions", "CloudStream", "chip")}${btn("toast:Only Stremio add-ons", "Stremio", "chip")}</div><div id="res">${phResults(q, q ? M.filter(m => (m.t + " " + m.g).toLowerCase().includes(q)) : [])}</div>`;
  }
  function phSettings() {
    if (S.setOpen) return `<div class="sec">${setSection(S.set)}</div>`;
    const item = k => { const x = SETS.find(s => s[0] === k); return btn("set:" + k, ic(SICON[k]) + `<span class="g"><b>${x[1]}</b><small>${x[2]}</small></span>${ic("right")}`, "pit"); };
    const group = (t, ks) => `<div class="pgt">${t}</div><div class="pgr">${ks.map(item).join("")}</div>`;
    return `${phHead("Settings", "", "back")}${btn("set:prof", AV + `<span class="g"><b>Sam</b><small>Switch profile</small></span>${ic("right")}`, "pit solo")}
      ${btn("over:ext", ic("puzzle") + `<span class="g"><b>Extensions</b><small>Repositories, Stremio add-ons, Nuvio plugins</small></span>${ic("right")}`, "pit pex")}
      ${group("Sources", ["prov"])}${group("Watching and listening", ["play", "live", "mus", "yt", "trk"])}${group("Personal", ["look", "prof", "hid"])}${group("App", ["gen", "upd", "net"])}`;
  }
  function phExt() {
    const bin = (go, n) => btn(go, ic("trash"), "", "Remove " + n), T = { cs: "CloudStream", st: "Stremio", nu: "Nuvio" };
    const one = (n, d, c, end) => `<div class="prw"><span class="ic" style="background:${c}">${n[0]}</span><span class="g"><b>${esc(n)}</b><span class="mt">${esc(d)}</span></span>${end}</div>`;
    const body = S.ext === "cs" ? `<div class="rh">Repositories</div>${S.repos.map((r, i) => one(r[0], r[1], r[2], bin("rmrepo:" + i, r[0]))).join("") || none("No repositories yet.")}<div class="rh">Installed · 3<span class="two2">${btn("toast:Every extension answered", "Ping", "chip")}${btn("toast:Everything is up to date", "Update all", "chip")}</span></div>${["Public Domain Films", "Classic Cartoons", "Goat Trailers"].map((n, i) => one(n, `v12 · ${84 + i * 41} ms`, ["#0d9488", "#db2777", "#ea580c"][i], btn("toast:Hold to remove", ic("trash"), "", "Remove " + n))).join("")}`
      : S.ext === "st" ? `<div class="rh">Add-ons · ${S.addons.length}</div>${S.addons.map((a, i) => one(a[0], a[1], ["#ef4444", "#0ea5e9", "#a855f7"][i % 3], btn("addon:" + i, sw(a[2]), "", "On or off") + bin("rmaddon:" + i, a[0]))).join("")}`
      : `<div class="rh">Plugins</div>${none("Add a plugin repository by its address, then switch its plugins on.")}`;
    return `${phHead("Extensions", btn("menu:add", ic("plus") + " Add", "chip on"), "back")}${segs(Object.entries(T).map(([k, t]) => ["ext:" + k, t]), T[S.ext])}${body}`;
  }
  const phPages = { home: phHome, live: phLive, sports: phSports, mylist: phLibrary, music: phMusic, pods: phPods, yt: phYt, search: phSearch, ext: phExt, set: phSettings };
  function menuHtml() {
    if (S.menu === "video") { const i = S.vid, row = (go, n, t) => btn(go, ic(n) + t, "");
      return `<div class="pmenu sh" data-go="closemenu"><div><h5>${esc(YT[i][1])}</h5>${row("ysave:" + i, S.ysave.has(i) ? "marked" : "mark", S.ysave.has(i) ? "Remove from My list" : "Save to My list")}${row("toast:The video's link would be shared", "share", "Share")}${row("hidev:" + i, "hide", "Hide this video")}</div></div>`; }
    const it = (go, i, t) => btn(go, ic(i) + t, "");
    const M2 = { profile: btn("closemenu", AV + "<b>Sam</b>" + ic("check"), "") + "<hr>" + (phone() ? it("over:ext", "puzzle", "Extensions") : "") + it("toast:Tell us what went wrong", "bug", "Report a glitch") + it("toast:Manage profiles: add, edit, PIN", "people", "Manage profiles") + it("over:set", "gear", "Settings"),
      live: it("toast:Choose a playlist or all of them", "tv", "All sources") + it("toast:Channels and guide updated", "refresh", "Refresh") + it("toast:Checking which channels work", "check", "Check channels"),
      sort: ["Date added", "Name", "Year"].map(k => it("sort:" + k, S.sort === k ? "check" : "sort", k)).join(""),
      add: it("toast:Paste a repository address or shortcode", "plus", "Add repository") + it("toast:Scan the QR code with your phone to send a link", "phone", "Add from phone") + it("toast:Pick a .cs3 file", "file", "From file") };
    const left = S.menu === "sort" || (S.menu === "profile" && phone() && view().k === "home");
    return `<div class="pmenu ${left ? "l" : ""} ${S.menu === "sort" ? "low" : ""}" data-go="closemenu"><div>${M2[S.menu] || ""}</div></div>`;
  }

  // Frame: top bar (tablet, TV) and floating bar (phone)
  function renderChrome() {
    const v = view(), d = new Date();
    const when = d.toLocaleDateString("en-US", { weekday: "long", month: "long", day: "numeric" }) + " · " + d.toLocaleTimeString("en-US", { hour: "numeric", minute: "2-digit" });
    top.innerHTML = `<div class="bar"><span class="brand"><span class="goat"><img src="logo.svg" alt=""></span>Stream <i>Goat</i></span>${TABS.map(([k, t]) => btn("tab:" + k, t, "tb" + (!S.over && S.tab === k ? " on" : ""))).join("")}</div>
      <div class="right"><span class="clock">${when}</span>${btn("over:ext", ic("puzzle"), "rb" + (S.over === "ext" ? " on" : ""), "Extensions")}${btn("menu:profile", AV, "", "Profile and settings")}</div>`;
    const spot = S.over ? (S.over === "search" ? "home" : "") : SPOTS.find(x => x[3].includes(S.tab))[0];
    pnav.innerHTML = SPOTS.map(([k, n, t, tabs]) => btn("tab:" + (k === "live" ? S.lastLive : k === "listen" ? S.lastListen : tabs[0]), ic(n) + (spot === k ? `<span>${t}</span>` : ""), "pn" + (spot === k ? " on" : ""), t)).join("");
    const hidden = v.k === "player";
    top.style.display = hidden || phone() ? "none" : ""; pnav.style.visibility = hidden ? "hidden" : "";
    const bgId = v.k === "details" ? v.id : v.k === "home" && !phone() ? FEAT[S.bi] : null;
    bgimg.classList.toggle("on", !!bgId); if (bgId) bgimg.style.backgroundImage = `url(${P(bgId)})`;
  }
  let tick;
  function render(fresh) {
    const v = view();
    clearInterval(tick);
    const map = phone() ? phPages : { home, live, sports, mylist, music, pods, yt, search: searchV, ext, set: settings };
    scr.innerHTML = v.k === "details" ? details(v.id) : v.k === "player" ? player(v) : (map[v.k] || home)();
    if (S.modal) scr.insertAdjacentHTML("beforeend", "");
    // The player over the page: podcasts on phones and tablets, a video on phones (elsewhere it's in the sections' row).
    const dock = v.k === "pods" && S.dev !== "tv" ? podBar() : v.k === "yt" && phone() ? ytMini() : "";
    app.querySelectorAll(".modal, .pmenu, .dock").forEach(e => e.remove());
    if (dock) app.insertAdjacentHTML("beforeend", `<div class="dock">${dock}</div>`);
    scr.classList.toggle("dk", !!dock);
    if (S.modal) app.insertAdjacentHTML("beforeend", modalHtml());
    if (S.menu) app.insertAdjacentHTML("beforeend", menuHtml());
    renderChrome();
    if (fresh) scr.scrollTop = 0;
    if (v.k === "player" || (v.k === "music") || (v.k === "pods" && S.ep != null) || (v.k === "yt" && S.ytOn != null)) startTick(v);
    if (fresh && S.dev === "tv" && app.contains(document.activeElement)) (scr.querySelector("[data-f]") || top.querySelector("[data-f]"))?.focus({ preventScroll: true });
  }
  const fmt = s => { const h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60, x = Math.floor(s % 60); return (h ? h + ":" + String(m).padStart(2, "0") : m) + ":" + String(x).padStart(2, "0"); };
  let capI = 0;
  function startTick(v) {
    const total = v.k === "player" ? (v.ch != null ? 0 : v.title ? 860 : v.s ? 2700 : 7900) : v.k === "music" ? 230 : 5400;
    const show = () => {
      if (v.k === "yt") return;
      const bar = document.getElementById(v.k === "player" ? "bar" : v.k === "music" ? "mbar" : "pbar"); if (bar) bar.style.width = (v.ch != null ? 100 : S.pos) + "%";
      const t = document.getElementById(v.k === "player" ? "tm" : v.k === "music" ? "mt1" : "pt1"); if (t) t.textContent = v.ch != null ? "Live" : v.k === "music" ? fmt(total * S.pos / 100) : `${fmt(total * S.pos / 100)} / ${fmt(total)}`;
    };
    show();
    tick = setInterval(() => {
      if (v.k === "yt") { if (S.ytPlay) { S.ytPos = Math.min(100, S.ytPos + .03); const y = document.getElementById("ybarl"); if (y) y.style.width = S.ytPos + "%"; } return; }
      const on = v.k === "player" ? S.playing : v.k === "music" ? S.songOn : S.epOn; if (!on) return;
      S.pos = Math.min(100, S.pos + 0.3 * S.speed); show();
      if (Math.random() < .15) { const sub = document.getElementById(v.k === "player" ? "sub" : "cc"); if (sub && sub.textContent) sub.textContent = (v.k === "player" ? SUBS : CAPS)[++capI % 4]; }
    }, 250);
  }
  function modalHtml() {
    const list = [S.src === "Cinemeta" ? null : null, "Cinemeta", "Open Catalog", "Public Domain Films", "Goat Trailers", "Classic Cartoons"].filter(Boolean);
    return `<div class="modal" data-go="closemodal"><div class="mbox" data-stop><h4>Extensions</h4><input class="in2" placeholder="Find an extension" aria-label="Find an extension">
      <div class="hs" style="margin-bottom:8px">${["All", "Movies", "TV series", "Anime", "Livestreams"].map((k, i) => btn("toast:" + k, k, "chip" + (i ? "" : " on"))).join("")}</div>
      ${list.map((n, i) => btn("src:" + n, `<span class="ck">${n === S.src ? ic("check") : ""}</span><span style="flex:1">${esc(n)}</span>${i === 1 ? '<span style="color:var(--acc)">' + ic("star") + "</span>" : i > 1 ? ic("tune") : ""}`, "mi2")).join("")}
      <p class="mt" style="margin:10px 8px 0">Hold an extension to pin it to the top</p></div></div>`;
  }
  function push(v) { S.stack.push(v); render(true); }
  function back() {
    if (S.modal) { S.modal = false; render(); return; }
    if (S.menu) { S.menu = null; render(); return; }
    if (S.stack.length) { const o = S.stack.pop(); if (o.yt != null && !o.live) { S.ytOn = o.yt; S.ytPos = S.pos; S.ytPlay = S.playing; } render(true); }
    else if (phone() && S.full && S.tab === "music") { S.full = false; render(true); }
    else if (phone() && S.over === "set" && S.setOpen) { S.setOpen = false; render(true); }
    else if (S.find) { S.find = false; S.pq = ""; render(true); }
    else if (S.over) { S.over = S.from; S.from = null; render(true); }
    else if (S.tab !== "home") { S.tab = "home"; render(true); }
  }
  function refocus(go) { if (S.dev !== "tv") return; const f = app.querySelector(`[data-go="${CSS.escape(go)}"]`); if (f) f.focus({ preventScroll: true }); }
  // The phone app's flat colours: the blue design, turned to the theme's colour.
  const TONES = { bg: "#0A0E18", sf: "#141B2B", chip: "#1E2740", line: "#2C3857", soft: "#A0ABC2", link: "#6FA3FF", track: "#33405F", dot: "#59647F", ext: "#2450B8" };
  const KINDS = { Cinema: ["#0B1216", "#15212A", "#1F2E39", "#2B3C48"], Dark: ["#0C0C10", "#17171C", "#25252C", "#34343C"], "AMOLED black": ["#000", "#0B0B0D", "#17171B", "#2A2A30"] };
  const hsl = hex => { const [r, g, b] = [1, 3, 5].map(i => parseInt(hex.slice(i, i + 2), 16) / 255), x = Math.max(r, g, b), n = Math.min(r, g, b), d = x - n, l = (x + n) / 2;
    return [d ? 60 * (x === r ? ((g - b) / d + 6) % 6 : x === g ? (b - r) / d + 2 : (r - g) / d + 4) : 0, d ? d / (1 - Math.abs(2 * l - 1)) : 0, l]; };
  function phoneColours(acc, kind) {
    const [h] = hsl(acc), own = KINDS[kind], blue = Math.abs(h - 217) < 12;
    for (const [k, hex] of Object.entries(TONES)) { const [, s, l] = hsl(hex); app.style.setProperty("--p-" + k, blue ? hex : `hsl(${h.toFixed(0)} ${(s * 100).toFixed(0)}% ${(l * 100 * (k === "ext" && h > 30 && h < 190 ? .7 : 1)).toFixed(0)}%)`); }
    if (own) ["bg", "sf", "chip", "line"].forEach((k, i) => app.style.setProperty("--p-" + k, own[i]));
  }
  function setTheme(t) {
    const th = THEMES[t]; if (!th) return; S.theme = t;
    const s = app.style; s.setProperty("--acc", th[2]); s.setProperty("--acc2", th[3]); s.setProperty("--g1", th[4]); s.setProperty("--g2", th[5]); s.setProperty("--g3", th[6]); s.setProperty("--on", th[7]);
    phoneColours(th[2], th[1]);
    document.querySelectorAll(".swatches button").forEach(b => b.setAttribute("aria-pressed", b.dataset.theme === t));
  }

  app.addEventListener("click", e => {
    if (e.target.closest("[data-stop]") && !e.target.closest("[data-go]")) return;
    const el = e.target.closest("[data-go]"); if (!el || !app.contains(el)) return;
    if (S.menu && !["menu", "closemenu", "sort"].includes(el.dataset.go.split(":")[0])) { S.menu = null; app.querySelector(".pmenu")?.remove(); }
    const go = el.dataset.go, [a, b, c, d] = go.split(":"), rest = go.slice(a.length + 1);
    switch (a) {
      case "tab": S.tab = b; S.over = S.from = null; S.find = false; S.pq = ""; if (b === "live" || b === "sports") S.lastLive = b; if (b === "music" || b === "pods") S.lastListen = b; S.stack = []; S.full = false; render(true); break;
      case "over": if (S.over === b && !phone()) { S.over = null; } else { S.from = phone() && S.over === "set" && b === "ext" ? "set" : null; S.over = b; S.setOpen = false; } S.stack = []; render(true); break;
      case "details": S.season = 1; push({ k: "details", id: b }); break;
      case "play": S.pos = c ? 0 : 35; S.playing = true; if (view().k === "player") S.stack.pop(); push({ k: "player", id: b, s: c ? +c : by[b].seasons ? 1 : 0, e: d ? +d : by[b].seasons ? 2 : 0 }); break;
      case "yt": { const y = YT[+b]; S.pos = S.ytOn === +b ? S.ytPos : 0; S.epOn = false; S.ytOn = null; S.playing = true; push({ k: "player", id: y[0], title: y[1], by: y[2], yt: +b, live: y[3] === "LIVE" }); break; }
      case "watch": S.playing = true; push({ k: "player", id: M[+b % 10].id, ch: +b }); break;
      case "back": back(); break;
      case "list": S.list.has(b) ? S.list.delete(b) : S.list.add(b); toast(S.list.has(b) ? "Added to My list" : "Removed from My list"); if (view().k === "home") { const h = document.getElementById("hero"); if (h && !phone()) h.innerHTML = heroIn(); } else render(); refocus(go); break;
      case "season": S.season = +b; render(); refocus(go); break;
      case "pp": S.playing = !S.playing; el.innerHTML = ic(S.playing ? "pause" : "play"); break;
      case "seek": S.pos = Math.max(0, Math.min(100, S.pos + (+b / 20))); break;
      case "skip": S.pos = Math.max(S.pos, 4); toast("Intro skipped"); break;
      case "speed": S.speed = S.speed >= 2 ? 1 : S.speed + 0.5; el.textContent = S.speed + "×"; break;
      case "modal": S.modal = true; render(); app.querySelector(".mi2")?.focus({ preventScroll: true }); break;
      case "closemodal": S.modal = false; render(); break;
      case "src": S.src = rest; S.modal = false; toast("Home now shows " + rest); render(true); break;
      case "chan": S.chan = +b; if (phone()) { S.playing = true; push({ k: "player", id: M[+b % 10].id, ch: +b }); } else { render(); refocus(go); } break;
      case "country": S.country = b; render(); refocus(go); break;
      case "fav": toast("Added to Favourites"); break;
      case "sport": S.sport = rest; render(); refocus(go); break;
      case "day": S.day = (S.day + +b + 7) % 7; render(); refocus(go); break;
      case "pickday": S.day = +b; render(); refocus(go); break;
      case "ml": S.ml = rest; render(); refocus(go); break;
      case "mtab": S.mtab = b; if (b !== "Home") toast(b + " would open here"); render(); refocus(go); break;
      case "song": S.song = +b; S.songOn = true; S.pos = 0; render(); refocus(go); break;
      case "msong": S.song = (S.song + +b + SONGS.length) % SONGS.length; S.pos = 0; S.songOn = true; render(); refocus(go); break;
      case "mpp": S.songOn = !S.songOn; render(); refocus(go); break;
      case "mfull": S.full = !S.full; render(true); break;
      case "like": S.liked.has(S.song) ? S.liked.delete(S.song) : S.liked.add(S.song); render(); refocus(go); break;
      case "ptab": S.ptab = b; S.topic = "All topics"; render(); refocus(go); break;
      case "ptab2": S.ptab2 = rest; render(); refocus(go); break;
      case "ep": S.ep = +b; S.epOn = true; S.ytPlay = false; S.pos = CONT[+b][2]; render(); refocus(go); break;
      case "topic": S.topic = S.topic === rest ? "All topics" : rest; render(); refocus(go); break;
      case "follow": S.fol.has(+b) ? S.fol.delete(+b) : S.fol.add(+b); render(); refocus(go); break;
      case "save": S.saved.has(+b) ? S.saved.delete(+b) : S.saved.add(+b); toast(S.saved.has(+b) ? "Saved: it's under History" : "Removed from saved"); render(); refocus(go); break;
      case "ypp": S.ytPlay = !S.ytPlay; if (S.ytPlay) S.epOn = false; render(); refocus(go); break;
      case "yseek": S.ytPos = Math.max(0, Math.min(100, S.ytPos + +b / 9)); render(); refocus(go); break;
      case "yclose": S.ytOn = null; render(); break;
      case "vmenu": S.vid = +b; S.menu = "video"; render(); break;
      case "ysave": S.ysave.has(+b) ? S.ysave.delete(+b) : S.ysave.add(+b); toast(S.ysave.has(+b) ? "Saved to My list" : "Removed from My list"); S.menu = null; render(); break;
      case "hidev": S.hid.add(+b); S.menu = null; toast("Hidden"); render(); break;
      case "epclose": S.ep = null; S.epOn = false; render(); break;
      case "ppod": S.epOn = !S.epOn; if (S.epOn) S.ytPlay = false; render(); refocus(go); break;
      case "cc": S.cc = !S.cc; S.ptab2 = "Subtitles"; render(); refocus(go); break;
      case "ytside": S.ytSide = rest; render(); refocus(go); break;
      case "ytchip": S.ytChip = rest; render(); refocus(go); break;
      case "set": S.set = b; S.setOpen = true; render(true); refocus(go); break;
      case "setback": S.setOpen = false; render(true); break;
      case "pref": S.prefs[b] = !S.prefs[b]; render(); refocus(go); break;
      case "exo": S.prefs.exo = b === "1"; render(); refocus(go); break;
      case "opt": S[b] = go.split(":").slice(2).join(":"); render(); refocus(go); break;
      case "theme": setTheme(b); render(); refocus(go); break;
      case "accent": app.style.setProperty("--acc", rest); app.style.setProperty("--acc2", rest); phoneColours(rest, THEMES[S.theme][1]); render(); refocus(go); break;
      case "ext": S.ext = b; render(); refocus(go); break;
      case "addon": S.addons[+b][2] = !S.addons[+b][2]; render(); refocus(go); break;
      case "rmaddon": toast(S.addons.splice(+b, 1)[0][0] + " removed"); render(); break;
      case "rmrepo": toast(S.repos.splice(+b, 1)[0][0] + " removed"); render(); break;
      case "q": S.q = rest; render(); break;
      case "clearq": S.recent = []; render(); break;
      case "menu": S.menu = b; render(); break;
      case "closemenu": S.menu = null; render(); break;
      case "find": S.find = true; render(true); document.getElementById("pq")?.focus({ preventScroll: true }); break;
      case "findend": back(); break;
      case "dls": S.ml = "Downloads"; S.tab = "mylist"; S.over = null; render(true); break;
      case "star": S.favs.has(+b) ? S.favs.delete(+b) : S.favs.add(+b); toast(S.favs.has(+b) ? "Added to Favourites" : "Removed from Favourites"); render(); break;
      case "sort": S.sort = rest; S.menu = null; render(); break;
      case "toast": toast(rest); break;
    }
  });
  app.addEventListener("input", e => {
    if (e.target.id === "pq") { S.pq = e.target.value; document.getElementById("pres").innerHTML = phone() ? phFound() : S.tab === "pods" ? podRes() : ytRes(); return; }
    if (e.target.id !== "q") return;
    S.q = e.target.value; const q = S.q.trim().toLowerCase();
    document.getElementById("res").innerHTML = (phone() ? phResults : resultsHtml)(q, q ? M.filter(m => (m.t + " " + m.g).toLowerCase().includes(q)) : []);
  });
  app.addEventListener("keydown", e => { if (e.target.id === "q" && e.key === "Enter" && S.q.trim() && !S.recent.includes(S.q.trim())) S.recent.unshift(S.q.trim()); });

  // The hero turns by itself and swipes with a finger or the mouse.
  function slide(dir) {
    S.bi = (S.bi + dir + FEAT.length) % FEAT.length;
    const h = document.getElementById("hero"); if (!h || view().k !== "home") return;
    h.innerHTML = phone() ? pheroIn() : heroIn();
    scr.querySelectorAll(".pdots i").forEach((x, i) => x.classList.toggle("on", i === S.bi));
    renderChrome();
  }
  setInterval(() => { if (view().k === "home" && !S.modal && !app.matches(":hover") && !app.contains(document.activeElement)) slide(1); }, 6000);
  let sx = null, moved = false;
  app.addEventListener("pointerdown", e => { if (e.target.closest("#hero")) { sx = e.clientX; moved = false; } });
  app.addEventListener("pointermove", e => { if (sx != null && Math.abs(e.clientX - sx) > 8) moved = true; });
  app.addEventListener("pointerup", e => { if (sx == null) return; const dx = e.clientX - sx; sx = null; if (Math.abs(dx) > 40) slide(dx < 0 ? 1 : -1); });
  app.addEventListener("click", e => { if (moved) { moved = false; e.stopImmediatePropagation(); e.preventDefault(); } }, true);

  // TV: the arrow keys move between things, like the remote's D-pad.
  function move(dir) {
    const root = app.querySelector(".modal") || app;
    const els = [...root.querySelectorAll("[data-f]")].filter(e => e.offsetParent !== null || e.closest(".top"));
    const cur = document.activeElement;
    if (!root.contains(cur) || cur === app) { (els.find(e => scr.contains(e)) || els[0])?.focus({ preventScroll: true }); return; }
    const r = cur.getBoundingClientRect(), cx = r.left + r.width / 2, cy = r.top + r.height / 2;
    let best = null, bs = Infinity;
    for (const e of els) {
      if (e === cur) continue;
      const q = e.getBoundingClientRect(); if (!q.width) continue;
      const dx = q.left + q.width / 2 - cx, dy = q.top + q.height / 2 - cy;
      let main, side;
      if (dir === "ArrowRight") { if (q.left < r.right - 4 && dx <= 4) continue; main = dx; side = dy; }
      else if (dir === "ArrowLeft") { if (q.right > r.left + 4 && dx >= -4) continue; main = -dx; side = dy; }
      else if (dir === "ArrowDown") { if (q.top < r.bottom - 4 && dy <= 4) continue; main = dy; side = dx; }
      else { if (q.bottom > r.top + 4 && dy >= -4) continue; main = -dy; side = dx; }
      if (main <= 0) continue;
      const s = main + Math.abs(side) * 2.5; if (s < bs) { bs = s; best = e; }
    }
    if (best) { best.focus({ preventScroll: true }); best.scrollIntoView({ block: "nearest", inline: "nearest" }); }
  }
  app.tabIndex = -1;
  app.addEventListener("keydown", e => {
    if (e.target.tagName === "INPUT" && (e.key === "ArrowLeft" || e.key === "ArrowRight" || e.key === "Backspace")) return;
    if (e.key.startsWith("Arrow")) { e.preventDefault(); move(e.key); }
    else if (e.key === "Escape" || e.key === "Backspace") { e.preventDefault(); back(); if (S.dev === "tv") setTimeout(() => move("ArrowDown"), 0); }
  });
  app.addEventListener("mousedown", e => { if (S.dev === "tv" && !e.target.closest("[data-f]")) setTimeout(() => move("ArrowDown"), 0); });

  // Device and theme switches.
  function size() {
    const [w, h, p] = SIZES[S.dev], fw = w + 2 * p, fh = h + 2 * p, stand = S.dev === "tv" ? 50 : 0;
    const cs = getComputedStyle(fit.parentNode), avail = fit.parentNode.clientWidth - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight);
    const k = Math.min(1, avail / fw, (S.dev === "phone" ? 700 : 9999) / fh);
    app.style.width = w + "px"; app.style.height = h + "px";
    frame.style.transform = `scale(${k})`; fit.style.width = fw * k + "px"; fit.style.height = (fh + stand) * k + "px";
  }
  function setDev(d) {
    S.dev = d; app.dataset.dev = d; frame.dataset.dev = d; S.full = false; S.setOpen = false; S.menu = null; S.find = false; S.pq = "";
    document.querySelectorAll(".seg button").forEach(b => b.setAttribute("aria-pressed", b.dataset.dev === d));
    document.getElementById("hint").innerHTML = d === "tv"
      ? "Click the TV, then use <kbd>←</kbd> <kbd>↑</kbd> <kbd>→</kbd> <kbd>↓</kbd> like a remote, <kbd>Enter</kbd> to pick, <kbd>Esc</kbd> to go back. The mouse works too."
      : "Tap anything: it's a working demo with made-up titles, posters, channels and teams. No real videos play.";
    size(); render(true);
  }
  document.querySelectorAll(".seg button").forEach(b => b.addEventListener("click", () => setDev(b.dataset.dev)));
  document.querySelectorAll(".swatches button").forEach(b => b.addEventListener("click", () => { setTheme(b.dataset.theme); render(); }));
  addEventListener("resize", size);
  setTheme("ocean");
  setDev(innerWidth < 700 ? "phone" : "tablet");
})();
