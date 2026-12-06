// Shared helpers: headless Chrome (or Edge) and ffmpeg from node_modules.
import { chromium } from "playwright-core";
import ffmpegPath from "ffmpeg-static";
import { spawn } from "node:child_process";
import { existsSync, mkdirSync, readdirSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

export const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "..");
export const OUT = join(ROOT, "out");
export const ffmpeg = ffmpegPath;

export async function launch() {
  for (const channel of ["chrome", "msedge"]) {
    try { return await chromium.launch({ channel, args: ["--allow-file-access-from-files", "--disable-web-security"] }); }
    catch { /* try the next browser */ }
  }
  throw new Error("Neither Chrome nor Edge found.");
}

export const fileUrl = (p) => pathToFileURL(p).href;
export const ensureDir = (d) => { mkdirSync(d, { recursive: true }); return d; };

// Folders under posts/ or reels/ that hold a given file, optionally filtered by name parts given on the command line.
export function pick(kind, file) {
  const base = join(ROOT, kind);
  const filters = process.argv.slice(2);
  return readdirSync(base, { withFileTypes: true })
    .filter((d) => d.isDirectory() && existsSync(join(base, d.name, file)))
    .map((d) => d.name)
    .filter((n) => !filters.length || filters.some((f) => n.includes(f)))
    .sort();
}

// Runs ffmpeg and resolves when it ends; rejects with its log on failure.
export function runFfmpeg(args, { stdin = false } = {}) {
  const p = spawn(ffmpeg, ["-y", "-loglevel", "error", ...args], { stdio: [stdin ? "pipe" : "ignore", "inherit", "pipe"] });
  let err = "";
  p.stderr.on("data", (d) => (err += d));
  const done = new Promise((ok, fail) => p.on("close", (c) => (c === 0 ? ok() : fail(new Error("ffmpeg failed: " + err)))));
  return { proc: p, done };
}

// Instagram-friendly H.264 settings.
export const H264 = ["-c:v", "libx264", "-preset", "slow", "-crf", "18", "-pix_fmt", "yuv420p", "-movflags", "+faststart"];
