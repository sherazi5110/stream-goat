// node relay/build.mjs → relay/dist/worker.js: the Worker with the phone page inside it.
import { readFileSync, writeFileSync, mkdirSync } from "node:fs";
const here = new URL(".", import.meta.url);
const page = readFileSync(new URL("../android/app/src/main/assets/remote/index.html", here), "utf8");
const code = readFileSync(new URL("worker.js", here), "utf8").replace('"__PAGE__"', () => JSON.stringify(page));
mkdirSync(new URL("dist/", here), { recursive: true });
writeFileSync(new URL("dist/worker.js", here), code);
console.log("relay/dist/worker.js", code.length, "bytes");
