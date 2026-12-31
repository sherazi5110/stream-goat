/*
 * What a Nuvio plugin finds around it: fetch, timers, URL, cheerio, crypto-js, axios, atob… QuickJS (computers) and V8
 * (phones and TVs) have the language only. Everything outside it is asked of the app through one function,
 * __host(operation, arguments as JSON) → text. A plugin has no other way out: no files, no app data.
 *
 * Nothing here waits: fetch and timers are promises the app settles later with __nuvio.fire(id), so a plugin's requests
 * really run side by side.
 */
(function (g) {
  'use strict';
  var native = g.__host;
  try { delete g.__host; } catch (e) { }
  function host(op) { return native(op, JSON.stringify(Array.prototype.slice.call(arguments, 1))); }

  g.global = g; g.window = g; g.self = g;
  if (typeof g.globalThis === 'undefined') g.globalThis = g;

  // ---------- waiting for the app ----------
  var waiting = {}, last = 0;
  function wait(fn) { waiting[++last] = fn; return last; }
  function fire(id) {
    var fn = waiting[id];
    if (!fn) return;
    delete waiting[id];
    fn(host('take', id));
  }

  // ---------- console ----------
  function show(v) {
    if (typeof v === 'string') return v;
    if (v instanceof Error) return v.message;
    try { var s = JSON.stringify(v); return s === undefined ? String(v) : s; } catch (e) { return String(v); }
  }
  function log(level) { return function () { host('log', level, Array.prototype.map.call(arguments, show).join(' ').slice(0, 2000)); }; }
  g.console = { log: log('I'), info: log('I'), debug: log('D'), trace: log('D'), warn: log('W'), error: log('E') };

  // ---------- timers ----------
  function timer(fn, ms, args, again) {
    var id = wait(function run() {
      if (again) { waiting[id] = run; host('timer', id, Math.max(ms, 10)); }
      if (typeof fn === 'function') fn.apply(g, args);
    });
    host('timer', id, Math.max(0, +ms || 0));
    return id;
  }
  g.setTimeout = function (fn, ms) { return timer(fn, +ms || 0, Array.prototype.slice.call(arguments, 2), false); };
  g.setInterval = function (fn, ms) { return timer(fn, +ms || 0, Array.prototype.slice.call(arguments, 2), true); };
  g.setImmediate = function (fn) { return timer(fn, 0, Array.prototype.slice.call(arguments, 1), false); };
  g.clearTimeout = g.clearInterval = g.clearImmediate = function (id) { if (waiting[id]) { delete waiting[id]; host('forget', id); } };
  if (typeof g.queueMicrotask === 'undefined') g.queueMicrotask = function (fn) { Promise.resolve().then(fn); };

  // ---------- text and bytes ----------
  var B64 = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';
  function bytesToB64(b) {
    var out = [], i = 0;
    for (; i + 2 < b.length; i += 3) out.push(B64[b[i] >> 2] + B64[(b[i] & 3) << 4 | b[i + 1] >> 4] + B64[(b[i + 1] & 15) << 2 | b[i + 2] >> 6] + B64[b[i + 2] & 63]);
    if (i + 1 === b.length) out.push(B64[b[i] >> 2] + B64[(b[i] & 3) << 4] + '==');
    else if (i + 2 === b.length) out.push(B64[b[i] >> 2] + B64[(b[i] & 3) << 4 | b[i + 1] >> 4] + B64[(b[i + 1] & 15) << 2] + '=');
    return out.join('');
  }
  var UNB64 = {};
  for (var n = 0; n < 64; n++) UNB64[B64[n]] = n;
  UNB64['-'] = 62; UNB64['_'] = 63;
  function b64ToBytes(text) {
    var s = String(text).replace(/[\s=]+/g, ''), out = new Uint8Array(s.length * 3 >> 2), o = 0, bits = 0, held = 0;
    for (var i = 0; i < s.length; i++) {
      var v = UNB64[s[i]];
      if (v === undefined) throw new Error('InvalidCharacterError');
      held = held << 6 | v; bits += 6;
      if (bits >= 8) { bits -= 8; out[o++] = held >> bits & 255; }
    }
    return out;
  }
  g.btoa = function (input) {
    var s = String(input), b = new Uint8Array(s.length);
    for (var i = 0; i < s.length; i++) { var c = s.charCodeAt(i); if (c > 255) throw new Error('InvalidCharacterError'); b[i] = c; }
    return bytesToB64(b);
  };
  g.atob = function (input) {
    var b = b64ToBytes(input), out = [];
    for (var i = 0; i < b.length; i += 4096) out.push(String.fromCharCode.apply(null, b.subarray(i, i + 4096)));
    return out.join('');
  };
  function asBytes(v) {
    if (v instanceof ArrayBuffer) return new Uint8Array(v);
    if (ArrayBuffer.isView(v)) return new Uint8Array(v.buffer, v.byteOffset, v.byteLength);
    return null;
  }
  g.TextEncoder = function () { this.encoding = 'utf-8'; };
  g.TextEncoder.prototype.encode = function (text) { return b64ToBytes(host('utf8', text === undefined ? '' : String(text))); };
  g.TextDecoder = function (label) { this.encoding = label || 'utf-8'; };
  g.TextDecoder.prototype.decode = function (data) { var b = data === undefined ? null : asBytes(data); return b ? host('text', bytesToB64(b), this.encoding) : ''; };
  g.crypto = {
    getRandomValues: function (array) { asBytes(array).set(b64ToBytes(host('random', array.byteLength))); return array; },
    randomUUID: function () { return host('uuid'); },
  };

  // ---------- addresses ----------
  function decode(s) { s = s.replace(/\+/g, ' '); try { return decodeURIComponent(s); } catch (e) { return s; } }
  function encode(s) { return encodeURIComponent(s).replace(/%20/g, '+').replace(/[!'()~]/g, function (c) { return '%' + c.charCodeAt(0).toString(16).toUpperCase(); }); }
  function URLSearchParams(init) {
    var list = this._list = [];
    if (init === undefined || init === null) return;
    if (init instanceof URLSearchParams) init._list.forEach(function (p) { list.push(p.slice()); });
    else if (typeof init === 'object' && typeof init[Symbol.iterator] === 'function') Array.from(init).forEach(function (p) { list.push([String(p[0]), String(p[1])]); });
    else if (typeof init === 'object') Object.keys(init).forEach(function (k) { list.push([k, String(init[k])]); });
    else String(init).replace(/^\?/, '').split('&').forEach(function (p) {
      if (!p) return;
      var i = p.indexOf('=');
      list.push(i < 0 ? [decode(p), ''] : [decode(p.slice(0, i)), decode(p.slice(i + 1))]);
    });
  }
  var SP = URLSearchParams.prototype;
  SP._changed = function () { if (this._url) { var s = this.toString(); this._url._search = s ? '?' + s : ''; } };
  SP.get = function (k) { var p = this._list.find(function (p) { return p[0] === String(k); }); return p ? p[1] : null; };
  SP.getAll = function (k) { return this._list.filter(function (p) { return p[0] === String(k); }).map(function (p) { return p[1]; }); };
  SP.has = function (k) { return this._list.some(function (p) { return p[0] === String(k); }); };
  SP.append = function (k, v) { this._list.push([String(k), String(v)]); this._changed(); };
  SP.delete = function (k) { this._list = this._list.filter(function (p) { return p[0] !== String(k); }); this._changed(); };
  SP.set = function (k, v) {
    var p = this._list.find(function (p) { return p[0] === String(k); });
    if (!p) return this.append(k, v);
    p[1] = String(v);
    this._list = this._list.filter(function (q) { return q === p || q[0] !== String(k); });
    this._changed();
  };
  SP.sort = function () { this._list.sort(function (a, b) { return a[0] < b[0] ? -1 : a[0] > b[0] ? 1 : 0; }); this._changed(); };
  SP.forEach = function (fn, self) { this._list.slice().forEach(function (p) { fn.call(self, p[1], p[0], this); }, this); };
  SP.keys = function () { return this._list.map(function (p) { return p[0]; })[Symbol.iterator](); };
  SP.values = function () { return this._list.map(function (p) { return p[1]; })[Symbol.iterator](); };
  SP.entries = SP[Symbol.iterator] = function () { return this._list.map(function (p) { return p.slice(); })[Symbol.iterator](); };
  SP.toString = function () { return this._list.map(function (p) { return encode(p[0]) + '=' + encode(p[1]); }).join('&'); };
  Object.defineProperty(SP, 'size', { get: function () { return this._list.length; } });
  g.URLSearchParams = URLSearchParams;

  function URL(address, base) {
    var parts = host('url', String(address), base === undefined ? '' : String(base));
    if (!parts) throw new TypeError('Invalid URL: ' + address);
    parts = JSON.parse(parts);
    this.protocol = parts.protocol; this.username = parts.username; this.password = parts.password;
    this.hostname = parts.hostname; this.port = parts.port; this.pathname = parts.pathname; this.hash = parts.hash;
    this._search = parts.search;
    this.searchParams = new URLSearchParams(parts.search);
    Object.defineProperty(this.searchParams, '_url', { value: this, enumerable: false });
  }
  Object.defineProperties(URL.prototype, {
    host: { get: function () { return this.hostname + (this.port ? ':' + this.port : ''); } },
    origin: { get: function () { return this.protocol + '//' + this.host; } },
    search: {
      get: function () { return this._search; },
      set: function (v) { v = String(v).replace(/^\?/, ''); this._search = v ? '?' + v : ''; this.searchParams._list = new URLSearchParams(v)._list; },
    },
    href: {
      get: function () {
        var user = this.username ? this.username + (this.password ? ':' + this.password : '') + '@' : '';
        return this.protocol + '//' + user + this.host + this.pathname + this._search + this.hash;
      },
      set: function (v) { var u = new URL(v); this.protocol = u.protocol; this.hostname = u.hostname; this.port = u.port; this.pathname = u.pathname; this.search = u.search; this.hash = u.hash; },
    },
  });
  URL.prototype.toString = URL.prototype.toJSON = function () { return this.href; };
  URL.canParse = function (a, b) { return !!host('url', String(a), b === undefined ? '' : String(b)); };
  g.URL = URL;

  // ---------- stopping a request ----------
  function abortError(reason) { if (reason instanceof Error) return reason; var e = new Error('The operation was aborted.'); e.name = 'AbortError'; return e; }
  function AbortSignal() { this.aborted = false; this.reason = undefined; this.onabort = null; this._on = []; }
  AbortSignal.prototype.addEventListener = function (type, fn) { if (type === 'abort') this._on.push(fn); };
  AbortSignal.prototype.removeEventListener = function (type, fn) { this._on = this._on.filter(function (f) { return f !== fn; }); };
  AbortSignal.prototype.throwIfAborted = function () { if (this.aborted) throw this.reason; };
  AbortSignal.prototype._abort = function (reason) {
    if (this.aborted) return;
    this.aborted = true; this.reason = abortError(reason);
    var self = this, all = this._on.slice();
    if (typeof this.onabort === 'function') all.push(this.onabort);
    all.forEach(function (fn) { try { fn.call(self, { type: 'abort', target: self }); } catch (e) { } });
  };
  AbortSignal.abort = function (reason) { var s = new AbortSignal(); s._abort(reason); return s; };
  AbortSignal.timeout = function (ms) {
    var s = new AbortSignal();
    g.setTimeout(function () { var e = new Error('The operation timed out.'); e.name = 'TimeoutError'; s._abort(e); }, ms);
    return s;
  };
  AbortSignal.any = function (signals) {
    var s = new AbortSignal();
    Array.from(signals).forEach(function (o) { if (o.aborted) s._abort(o.reason); else o.addEventListener('abort', function () { s._abort(o.reason); }); });
    return s;
  };
  g.AbortSignal = AbortSignal;
  g.AbortController = function () { this.signal = new AbortSignal(); };
  g.AbortController.prototype.abort = function (reason) { this.signal._abort(reason); };

  // ---------- fetch ----------
  function Headers(init) {
    this._map = {};
    var self = this;
    if (!init) return;
    if (init instanceof Headers) Object.keys(init._map).forEach(function (k) { self._map[k] = init._map[k]; });
    else if (Array.isArray(init)) init.forEach(function (p) { self.append(p[0], p[1]); });
    else Object.keys(init).forEach(function (k) { if (init[k] !== undefined && init[k] !== null) self.set(k, init[k]); });
  }
  var HP = Headers.prototype;
  HP.get = function (k) { var v = this._map[String(k).toLowerCase()]; return v === undefined ? null : v[1]; };
  HP.has = function (k) { return String(k).toLowerCase() in this._map; };
  HP.set = function (k, v) { this._map[String(k).toLowerCase()] = [String(k), String(v)]; };
  HP.append = function (k, v) { var had = this.get(k); this.set(k, had === null ? v : had + ', ' + v); };
  HP.delete = function (k) { delete this._map[String(k).toLowerCase()]; };
  HP.forEach = function (fn, self) { Object.keys(this._map).forEach(function (k) { fn.call(self, this._map[k][1], k, this); }, this); };
  HP.keys = function () { return Object.keys(this._map)[Symbol.iterator](); };
  HP.values = function () { var m = this._map; return Object.keys(m).map(function (k) { return m[k][1]; })[Symbol.iterator](); };
  HP.entries = HP[Symbol.iterator] = function () { var m = this._map; return Object.keys(m).map(function (k) { return [k, m[k][1]]; })[Symbol.iterator](); };
  HP.getSetCookie = function () { return this._cookies || []; };
  HP.raw = function () { var out = {}; this.forEach(function (v, k) { out[k] = [v]; }); if (this._cookies) out['set-cookie'] = this._cookies; return out; };
  g.Headers = Headers;

  function Response(id, r) {
    this.ok = r.ok; this.status = r.status; this.statusText = r.statusText; this.url = r.url; this.redirected = !!r.redirected;
    this.type = 'basic'; this.bodyUsed = false;
    this.headers = new Headers(r.headers);
    this.headers._cookies = r.cookies;
    this._id = id; this._text = r.body;
  }
  Response.prototype.text = function () { return Promise.resolve(this._text); };
  // Like Nuvio: a page that isn't JSON gives null, which plugins test for, instead of stopping them.
  Response.prototype.json = function () {
    if (!this._text) return Promise.resolve(null);
    try { return Promise.resolve(JSON.parse(this._text)); } catch (e) { g.console.error('fetch: not JSON: ' + this.url); return Promise.resolve(null); }
  };
  Response.prototype.arrayBuffer = function () { return Promise.resolve(b64ToBytes(host('bytes', this._id)).buffer); };
  Response.prototype.clone = function () { return this; };

  g.fetch = function (input, options) {
    options = options || {};
    var url = input && typeof input === 'object' && !(input instanceof URL) && input.url ? input.url : String(input);
    var signal = options.signal;
    if (signal && signal.aborted) return Promise.reject(abortError(signal.reason));
    var headers = new Headers(options.headers), body = options.body, kind = 'text';
    if (body === undefined || body === null) kind = 'none';
    else if (typeof body !== 'string') {
      var bytes = asBytes(body);
      if (bytes) { kind = 'base64'; body = bytesToB64(bytes); }
      else body = String(body);
    }
    var plain = [];
    Object.keys(headers._map).forEach(function (k) { plain.push(headers._map[k]); });
    return new Promise(function (done, failed) {
      var id = wait(function (answer) { done(new Response(id, JSON.parse(answer))); });
      if (signal) signal.addEventListener('abort', function () {
        if (!waiting[id]) return;
        delete waiting[id];
        host('forget', id);
        failed(abortError(signal.reason));
      });
      host('fetch', id, url, String(options.method || 'GET').toUpperCase(), plain, kind, kind === 'none' ? '' : body, options.redirect !== 'manual');
    });
  };

  // ---------- cheerio: pages, read by the app's own HTML reader ----------
  function wrap(doc, ids) { return new Cheerio(doc, ids); }
  function Cheerio(doc, ids) {
    Object.defineProperty(this, '_doc', { value: doc, enumerable: false });
    this._ids = ids;
    this.length = ids.length;
  }
  function one(self, i) { return wrap(self._doc, [self._ids[i]]); }
  function step(op) {
    return function (selector) { return wrap(this._doc, JSON.parse(host('dom', this._doc, op, this._ids, typeof selector === 'string' ? selector : ''))); };
  }
  function idsOf(v) { return v && v._ids ? v._ids : []; }
  var CP = Cheerio.prototype;
  ['find', 'children', 'next', 'nextAll', 'prev', 'prevAll', 'parent', 'parents', 'closest', 'siblings', 'contents'].forEach(function (op) { CP[op] = step(op); });
  CP.cheerio = '[cheerio object]';
  CP.text = function () { return this.length ? host('dom', this._doc, 'text', this._ids, '') : ''; };
  CP.html = function () { return this.length ? host('dom', this._doc, 'html', this._ids.slice(0, 1), '') : null; };
  CP.attr = function (name) {
    if (!this.length) return undefined;
    var all = this[0].attribs;
    if (name === undefined) return all;
    return Object.prototype.hasOwnProperty.call(all, name.toLowerCase()) ? all[name.toLowerCase()] : undefined;
  };
  CP.prop = function (name) { return name === 'tagName' ? (this.length ? this[0].name.toUpperCase() : undefined) : name === 'outerHTML' ? this.toString() : this.attr(name); };
  CP.data = function (name) {
    if (name === undefined) {
      var out = {}, all = this.length ? this[0].attribs : {};
      Object.keys(all).forEach(function (k) { if (k.indexOf('data-') === 0) out[k.slice(5).replace(/-(\w)/g, function (_, c) { return c.toUpperCase(); })] = value(all[k]); });
      return out;
    }
    var v = this.attr('data-' + name.replace(/[A-Z]/g, function (c) { return '-' + c.toLowerCase(); }));
    return v === undefined ? undefined : value(v);
  };
  function value(v) {
    if (v === 'true') return true; if (v === 'false') return false; if (v === 'null') return null;
    if (v !== '' && String(+v) === v) return +v;
    if (/^[\[{]/.test(v)) try { return JSON.parse(v); } catch (e) { }
    return v;
  }
  CP.val = function () { return this.length && this[0].name === 'textarea' ? this.text() : this.attr('value'); };
  CP.hasClass = function (c) { for (var i = 0; i < this.length; i++) if ((' ' + (this[i].attribs['class'] || '') + ' ').indexOf(' ' + c + ' ') >= 0) return true; return false; };
  CP.is = function (s) { return this.filter(s).length > 0; };
  CP.has = function (s) { return this.filter(function (i, el) { return wrap(el._doc, el._ids).find(s).length > 0; }); };
  CP.eq = function (i) { if (i < 0) i += this.length; return i >= 0 && i < this.length ? one(this, i) : wrap(this._doc, []); };
  CP.first = function () { return this.eq(0); };
  CP.last = function () { return this.eq(-1); };
  CP.slice = function (a, b) { return wrap(this._doc, this._ids.slice(a, b)); };
  CP.get = function (i) { return i === undefined ? this.toArray() : this.eq(i).length ? this.eq(i) : undefined; };
  CP.toArray = function () { var self = this; return this._ids.map(function (_, i) { return one(self, i); }); };
  CP.each = function (fn) { for (var i = 0; i < this.length; i++) { var el = one(this, i); if (fn.call(el, i, el) === false) break; } return this; };
  CP.map = function (fn) {
    var out = [];
    this.each(function (i, el) { var v = fn.call(el, i, el); if (Array.isArray(v)) out = out.concat(v); else if (v !== undefined && v !== null) out.push(v); });
    return listOf(out);
  };
  /** What map() gives: a list of values, with the few calls plugins use on it. */
  function listOf(values) {
    return {
      length: values.length,
      get: function (i) { return i === undefined ? values : values[i < 0 ? i + values.length : i]; },
      toArray: function () { return values; },
      each: function (fn) { values.forEach(function (v, i) { fn.call(v, i, v); }); return this; },
      map: function (fn) { return listOf(values.map(function (v, i) { return fn.call(v, i, v); }).filter(function (v) { return v !== undefined && v !== null; })); },
      filter: function (fn) { return listOf(values.filter(function (v, i) { return fn.call(v, i, v); })); },
      join: function (s) { return values.join(s); },
    };
  }
  CP.filter = function (by) {
    if (typeof by === 'string') return wrap(this._doc, JSON.parse(host('dom', this._doc, 'filter', this._ids, by)));
    var self = this;
    return wrap(this._doc, this._ids.filter(function (_, i) { var el = one(self, i); return typeof by === 'function' ? by.call(el, i, el) : idsOf(by).indexOf(self._ids[i]) >= 0; }));
  };
  CP.not = function (by) {
    var out = this.filter(by)._ids;
    return wrap(this._doc, this._ids.filter(function (id) { return out.indexOf(id) < 0; }));
  };
  CP.add = function (other) { var ids = this._ids.slice(); idsOf(typeof other === 'string' ? step('root').call(this).find(other) : other).forEach(function (id) { if (ids.indexOf(id) < 0) ids.push(id); }); return wrap(this._doc, ids); };
  CP.index = function () { return this.length ? this.first().prevAll().length : -1; };
  CP.end = function () { return this; };
  CP.clone = function () { return wrap(this._doc, JSON.parse(host('dom', this._doc, 'clone', this._ids, ''))); };
  CP.remove = function (s) { host('dom', this._doc, 'remove', (s ? this.filter(s) : this)._ids, ''); return this; };
  CP.toString = function () { return this.length ? host('dom', this._doc, 'outer', this._ids, '') : ''; };
  CP[Symbol.iterator] = function () { return this.toArray()[Symbol.iterator](); };
  // An element is also a list of itself here, so el.attribs, $(el)[0].name and el.data work on either.
  Object.defineProperties(CP, {
    attribs: { get: function () { return this.length ? JSON.parse(host('dom', this._doc, 'attribs', this._ids.slice(0, 1), '')) : {}; } },
    name: { get: function () { return this.length ? host('dom', this._doc, 'tag', this._ids.slice(0, 1), '') : undefined; } },
    tagName: { get: function () { return this.name; } },
  });
  for (var k = 0; k < 256; k++) (function (i) { Object.defineProperty(CP, i, { get: function () { return i < this.length ? one(this, i) : undefined; } }); })(k);

  var cheerio = {
    load: function (html) {
      var doc = +host('load', html === undefined || html === null ? '' : String(html));
      var root = wrap(doc, JSON.parse(host('dom', doc, 'root', [], '')));
      var $ = function (what, context) {
        if (what === undefined || what === null || what === '') return wrap(doc, []);
        if (what._ids) return what;
        if (typeof what !== 'string') return wrap(doc, []);
        if (/^\s*</.test(what)) return cheerio.load(what)('body').children();
        if (context) return (context._ids ? context : root.find(String(context))).find(what);
        return root.find(what);
      };
      $.root = function () { return root; };
      $.html = function (el) { return el === undefined ? root.html() : (el._ids ? el : root.find(String(el))).toString(); };
      $.text = function (el) { return (el === undefined ? root : el).text(); };
      return $;
    },
  };
  cheerio.default = cheerio;
  g.cheerio = cheerio;

  // ---------- axios, for the plugins that use it ----------
  function axiosWith(defaults) {
    function request(url, config) {
      if (typeof url === 'object') { config = url; url = config.url; }
      config = Object.assign({}, defaults, config);
      config.headers = Object.assign({}, defaults.headers, config.headers);
      if (config.baseURL && !/^https?:/i.test(url)) url = config.baseURL.replace(/\/$/, '') + '/' + String(url).replace(/^\//, '');
      if (config.params) { var q = new URLSearchParams(config.params).toString(); if (q) url += (url.indexOf('?') < 0 ? '?' : '&') + q; }
      var body = config.data;
      if (body && typeof body === 'object' && !(body instanceof URLSearchParams) && !asBytes(body)) {
        body = JSON.stringify(body);
        if (!new Headers(config.headers).has('content-type')) config.headers['Content-Type'] = 'application/json';
      }
      var signal = config.signal || (config.timeout ? AbortSignal.timeout(config.timeout) : undefined);
      return g.fetch(url, { method: config.method, headers: config.headers, body: body, signal: signal, redirect: config.maxRedirects === 0 ? 'manual' : 'follow' })
        .then(function (r) { return config.responseType === 'arraybuffer' ? r.arrayBuffer().then(function (b) { return [r, b]; }) : [r, r._text]; })
        .then(function (both) {
          var r = both[0], data = both[1];
          if (typeof data === 'string' && config.responseType !== 'text') try { data = JSON.parse(data); } catch (e) { }
          var headers = {};
          r.headers.forEach(function (v, name) { headers[name] = v; });
          if (r.headers.getSetCookie().length) headers['set-cookie'] = r.headers.getSetCookie();
          var response = { data: data, status: r.status, statusText: r.statusText, headers: headers, config: config, request: { responseURL: r.url, res: { responseUrl: r.url } } };
          if (config.validateStatus ? config.validateStatus(r.status) : r.ok) return response;
          var e = new Error(r.status ? 'Request failed with status code ' + r.status : 'Network Error');
          e.isAxiosError = true; e.config = config; if (r.status) e.response = response;
          throw e;
        });
    }
    ['get', 'delete', 'head', 'options'].forEach(function (m) { request[m] = function (url, config) { return request(url, Object.assign({}, config, { method: m })); }; });
    ['post', 'put', 'patch'].forEach(function (m) { request[m] = function (url, data, config) { return request(url, Object.assign({}, config, { method: m, data: data })); }; });
    request.request = request;
    request.defaults = defaults;
    request.create = function (more) { return axiosWith(Object.assign({}, defaults, more, { headers: Object.assign({}, defaults.headers, more && more.headers) })); };
    request.isAxiosError = function (e) { return !!(e && e.isAxiosError); };
    return request;
  }

  // ---------- require ----------
  var crypto;
  function cryptoJs() {
    if (!crypto) { var m = { exports: {} }; new Function('module', 'exports', host('crypto-js')).call(g, m, m.exports); crypto = m.exports; }
    return crypto;
  }
  Object.defineProperty(g, 'CryptoJS', { get: cryptoJs, set: function (v) { crypto = v; }, configurable: true });
  function require(name) {
    if (/^(cheerio|cheerio-without-node-native|react-native-cheerio)$/.test(name)) return cheerio;
    if (/^crypto-js(\/|$)/.test(name)) {
      var part = name.split('/')[1], C = cryptoJs();
      if (!part || part === 'index' || part === 'core') return C;
      var enc = { 'enc-utf8': 'Utf8', 'enc-hex': 'Hex', 'enc-base64': 'Base64', 'enc-latin1': 'Latin1', 'enc-utf16': 'Utf16' }[part];
      if (enc) return C.enc[enc];
      var key = Object.keys(C).find(function (k) { return k.toLowerCase() === part.replace(/-/g, '').toLowerCase(); });
      if (key) return C[key];
    }
    if (name === 'axios') { var a = axiosWith({ headers: {} }); a.default = a; return a; }
    if (/^(node-fetch|cross-fetch)$/.test(name)) { var f = g.fetch; f.default = f; return f; }
    throw new Error("Module '" + name + "' is not available");
  }
  g.require = require;

  // ---------- running the plugin ----------
  var plugin;
  g.__nuvio = {
    fire: fire,
    /** Runs the plugin's file (host('code')) and keeps what it exports. */
    load: function () {
      var setup = JSON.parse(host('setup'));
      g.SCRAPER_ID = setup.id; g.SCRAPER_SETTINGS = setup.settings; if (setup.tmdbKey) g.TMDB_API_KEY = setup.tmdbKey;
      var module = { exports: {} };
      new Function('module', 'exports', 'require', host('code') +
        '\n;if (typeof getStreams === "function" && module.exports && !module.exports.getStreams) module.exports.getStreams = getStreams;'
      ).call(g, module, module.exports, require);
      plugin = module.exports;
    },
    start: function () {
      var a = JSON.parse(host('setup'));
      Promise.resolve().then(function () {
        var fn = plugin && (plugin.getStreams || plugin.default && plugin.default.getStreams || typeof plugin.default === 'function' && plugin.default) || g.getStreams;
        if (typeof fn !== 'function') throw new Error('The plugin has no getStreams');
        return fn.call(plugin, a.tmdbId, a.type, a.season, a.episode);
      }).then(function (streams) {
        if (streams && !Array.isArray(streams)) streams = streams.streams || [];
        host('result', JSON.stringify(streams || []));
      }).catch(function (e) { host('failed', e && e.message ? String(e.message) : String(e)); });
    },
  };
})(globalThis);
