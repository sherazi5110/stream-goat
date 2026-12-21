// Stream Goat phone remote: the relay between the TV app and the phone page, for when they aren't on the same Wi-Fi.
//
// GET /              the phone page: the app's android/app/src/main/assets/remote/index.html at a fixed commit
//                    (PAGE_URL; change the commit to update it)
// GET /ws?role=tv|phone&room=ID   a WebSocket into the room ID (one Durable Object per room)
//
// The relay only passes messages along. They are encrypted on the phone and the TV with a key that's only in the QR
// code after "#" (never sent to any server), so it can't read or change them.
import { DurableObject } from "cloudflare:workers";

const PAGE_URL = "https://raw.githubusercontent.com/sherazi5110/stream-goat/41b40b7313b7a7c126bad0bd3b0269100083a305/android/app/src/main/assets/remote/index.html";
let page = null;

async function loadPage() {
  if (page) return page;
  const r = await fetch(PAGE_URL, { cf: { cacheTtl: 86400, cacheEverything: true } });
  if (!r.ok) throw new Error("page " + r.status);
  return (page = await r.text());
}
const ROOM = /^[A-Za-z0-9_-]{16,64}$/;

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname === "/" || url.pathname === "/index.html") {
      let html;
      try { html = await loadPage(); } catch (e) { return new Response("The remote page couldn't load. Try again in a moment.", { status: 502 }); }
      return new Response(html, {
        headers: {
          "content-type": "text/html; charset=utf-8",
          "cache-control": "no-cache",
          "x-content-type-options": "nosniff",
          "x-frame-options": "DENY",
          "referrer-policy": "no-referrer",
        },
      });
    }
    if (url.pathname === "/ws") {
      const room = url.searchParams.get("room") || "";
      const role = url.searchParams.get("role");
      if (!ROOM.test(room) || (role !== "tv" && role !== "phone")) return new Response("Bad request", { status: 400 });
      if (request.headers.get("Upgrade") !== "websocket") return new Response("Expected a WebSocket", { status: 426 });
      return env.ROOMS.get(env.ROOMS.idFromName(room)).fetch(request);
    }
    return new Response("Not found", { status: 404 });
  },
};

export class Room extends DurableObject {
  async fetch(request) {
    const role = new URL(request.url).searchParams.get("role");
    const [client, server] = Object.values(new WebSocketPair());
    if (role === "tv") {
      // One TV per room: a reconnecting TV replaces the old connection.
      for (const old of this.ctx.getWebSockets("tv")) { try { old.close(1000, "replaced"); } catch (e) {} }
      this.ctx.acceptWebSocket(server, ["tv"]);
      this.tell("phone", { t: "tv", on: true });
    } else {
      if (this.ctx.getWebSockets("phone").length >= 10) return new Response("Too many phones", { status: 429 });
      this.ctx.acceptWebSocket(server, ["phone"]);
      server.send(JSON.stringify({ t: "tv", on: this.ctx.getWebSockets("tv").length > 0 }));
    }
    return new Response(null, { status: 101, webSocket: client });
  }

  webSocketMessage(ws, message) {
    if (typeof message !== "string" || message.length > 64 * 1024 || message.startsWith("{")) return;
    const [role] = this.ctx.getTags(ws);
    for (const other of this.ctx.getWebSockets(role === "tv" ? "phone" : "tv")) { try { other.send(message); } catch (e) {} }
  }

  webSocketClose(ws) {
    const [role] = this.ctx.getTags(ws);
    if (role === "tv" && this.ctx.getWebSockets("tv").every((w) => w === ws)) this.tell("phone", { t: "tv", on: false });
    try { ws.close(1000, "bye"); } catch (e) {}
  }

  webSocketError(ws) { this.webSocketClose(ws); }

  tell(role, note) {
    const text = JSON.stringify(note);
    for (const w of this.ctx.getWebSockets(role)) { try { w.send(text); } catch (e) {} }
  }
}
