// The phone remote's public address, https://stream-goat-remote.pages.dev: a Cloudflare Pages project that hands
// every request (the page and the /ws WebSocket) to the relay Worker through a service binding named RELAY, so the
// link has no account name in it. Deployed as a Pages "advanced mode" _worker.js with no other files; the project's
// settings bind RELAY to the stream-goat-remote Worker.
export default { fetch(request, env) { return env.RELAY.fetch(request); } };
