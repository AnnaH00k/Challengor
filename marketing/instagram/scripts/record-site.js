// Screen-recorded reels: the real landing page and the real web app demo, captured frame by frame.
// Serves the repo's docs/ folder on a local port (the web app needs http, not file://), then runs every
// reels/<name>/record.js. Each one exports `record(kit)` and writes out/reels/<name>.mp4 + <name>-cover.png.
//
// Frames are deterministic: an init script replaces requestAnimationFrame and performance.now with a virtual
// clock, so every captured frame is exactly 1/30 s later for the page's JS motion (Three.js, scroll smoothing,
// Compose animations), however long a screenshot takes. CSS animations and transitions follow the same clock.
// Usage: npm run record [-- name-part ...]
import http from "node:http";
import { readFile } from "node:fs/promises";
import { existsSync } from "node:fs";
import { extname, join, normalize, resolve } from "node:path";
import { pathToFileURL } from "node:url";
import { launch, pick, ensureDir, runFfmpeg, fileUrl, H264, ROOT, OUT } from "./lib.js";

export const FPS = 30;
const DOCS = resolve(ROOT, "..", "..", "docs");
const PORT = 8731;
const BASE = `http://127.0.0.1:${PORT}/`;

// ---------- a tiny static server for docs/ ----------
const TYPES = {
  ".html": "text/html; charset=utf-8", ".js": "text/javascript", ".mjs": "text/javascript", ".css": "text/css",
  ".png": "image/png", ".jpg": "image/jpeg", ".jpeg": "image/jpeg", ".svg": "image/svg+xml", ".webp": "image/webp",
  ".wasm": "application/wasm", ".json": "application/json", ".ttf": "font/ttf", ".otf": "font/otf",
  ".woff": "font/woff", ".woff2": "font/woff2", ".xml": "application/xml", ".txt": "text/plain", ".mp4": "video/mp4",
};
function serve() {
  const root = normalize(DOCS);
  const server = http.createServer(async (req, res) => {
    let p = decodeURIComponent(new URL(req.url, BASE).pathname);
    if (p.endsWith("/")) p += "index.html";
    const file = normalize(join(root, p));
    if (!file.startsWith(root)) { res.writeHead(403); return res.end(); }
    try {
      const body = await readFile(file);
      res.writeHead(200, { "content-type": TYPES[extname(file).toLowerCase()] || "application/octet-stream", "cache-control": "no-store" });
      res.end(body);
    } catch { res.writeHead(404); res.end(); }
  });
  return new Promise((ok) => server.listen(PORT, "127.0.0.1", () => ok(server)));
}

// ---------- the virtual clock, injected before any page script ----------
// Until __vt.start() the page runs on real time (so it can load). After it, rAF callbacks wait in a queue and
// run only in __vt.step(ms), with performance.now() and the rAF timestamp both on the virtual clock.
const VIRTUAL_TIME = `(() => {
  const realRAF = window.requestAnimationFrame.bind(window);
  const realNow = performance.now.bind(performance);
  let virtual = false, vt = 0, nextId = 1;
  const queue = new Map(), cancelled = new Set();
  window.requestAnimationFrame = (cb) => {
    const id = nextId++;
    if (virtual) { queue.set(id, cb); return id; }
    realRAF(() => {
      if (cancelled.has(id)) return;
      if (virtual) queue.set(id, cb); else cb(realNow());
    });
    return id;
  };
  window.cancelAnimationFrame = (id) => { cancelled.add(id); queue.delete(id); };
  performance.now = () => (virtual ? vt : realNow());
  const seen = new WeakMap();
  function syncCss() {
    for (const a of document.getAnimations()) {
      let s = seen.get(a);
      if (s === undefined) { s = vt; seen.set(a, s); a.pause(); }
      const t = vt - s;
      const end = a.effect && a.effect.getComputedTiming ? a.effect.getComputedTiming().endTime : 0;
      if (Number.isFinite(end) && t >= end) { try { a.finish(); } catch (e) { a.currentTime = end; } }
      else a.currentTime = t;
    }
  }
  window.__vt = {
    start() { if (!virtual) { vt = realNow(); virtual = true; } },
    get now() { return vt; },
    step(ms) {
      vt += ms;
      const cbs = [...queue.values()];
      queue.clear();
      for (const cb of cbs) { try { cb(vt); } catch (e) { console.error(e); } }
      syncCss();
    },
    realFrame: (n = 1) => new Promise((ok) => { const f = () => (--n <= 0 ? ok() : realRAF(f)); realRAF(f); }),
  };
})();`;

// Opens a page on the docs server with the virtual clock and no outside requests (no ads, no analytics).
async function newPage(browser, options) {
  const ctx = await browser.newContext({ reducedMotion: "no-preference", ...options });
  await ctx.addInitScript(VIRTUAL_TIME);
  await ctx.route("**/*", (r) => (r.request().url().startsWith(BASE) ? r.continue() : r.abort()));
  const page = await ctx.newPage();
  page.on("pageerror", (e) => console.warn("page error:", e.message));
  return page;
}

// Advances the page by one video frame (two 60 Hz ticks), lets it paint, and returns nothing.
async function stepFrame(page, substeps = 2) {
  await page.evaluate(async (n) => {
    for (let i = 0; i < n; i++) window.__vt.step(1000 / 60);
    await window.__vt.realFrame(2);
  }, substeps);
}

// ffmpeg reading PNG/JPEG frames from stdin into an Instagram-ready MP4.
function encoder(outFile) {
  const { proc, done } = runFfmpeg(["-f", "image2pipe", "-framerate", String(FPS), "-i", "-", ...H264, "-r", String(FPS), "-an", outFile], { stdin: true });
  return {
    async write(buf) { if (!proc.stdin.write(buf)) await new Promise((r) => proc.stdin.once("drain", r)); },
    async close() { proc.stdin.end(); await done; },
  };
}

// Smooth path through keyframes [{ t, y, hold }]: monotone cubic Hermite (Fritsch–Carlson), zero speed at holds
// and at both ends, so the camera never jerks or overshoots.
export function smoothPath(keys) {
  const n = keys.length;
  const d = [];
  for (let i = 0; i < n - 1; i++) d.push((keys[i + 1].y - keys[i].y) / (keys[i + 1].t - keys[i].t));
  const m = keys.map((k, i) => {
    if (i === 0 || i === n - 1 || k.hold) return 0;
    if (d[i - 1] * d[i] <= 0) return 0;
    const v = (d[i - 1] + d[i]) / 2;
    return Math.sign(v) * Math.min(Math.abs(v), 3 * Math.abs(d[i - 1]), 3 * Math.abs(d[i]));
  });
  return (t) => {
    if (t <= keys[0].t) return keys[0].y;
    if (t >= keys[n - 1].t) return keys[n - 1].y;
    let i = 0;
    while (t > keys[i + 1].t) i++;
    const h = keys[i + 1].t - keys[i].t, s = (t - keys[i].t) / h;
    const s2 = s * s, s3 = s2 * s;
    return (2 * s3 - 3 * s2 + 1) * keys[i].y + (s3 - 2 * s2 + s) * h * m[i] + (-2 * s3 + 3 * s2) * keys[i + 1].y + (s3 - s2) * h * m[i + 1];
  };
}

// ---------- run ----------
const names = pick("reels", "record.js");
if (!names.length) { console.log("No reels/<name>/record.js found."); process.exit(0); }
const server = await serve();
const browser = await launch();
const dir = ensureDir(join(OUT, "reels"));
const kit = { BASE, FPS, ROOT, OUT, DOCS, dir, browser, newPage, stepFrame, encoder, smoothPath, fileUrl, ensureDir, existsSync };
try {
  for (const name of names) {
    const t0 = Date.now();
    const mod = await import(pathToFileURL(join(ROOT, "reels", name, "record.js")).href);
    await mod.record({ ...kit, name, folder: join(ROOT, "reels", name), mp4: join(dir, `${name}.mp4`), cover: join(dir, `${name}-cover.png`) });
    console.log(`${name}: done in ${Math.round((Date.now() - t0) / 1000)} s`);
  }
} finally {
  await browser.close();
  server.close();
}
