// Renders every reels/<name>/scene.html frame by frame into out/reels/<name>.mp4 (1080x1920, 30 fps) plus a cover PNG.
// A scene sets window.DURATION (seconds), window.setTime(t) (may return a promise) and optionally window.COVER_T.
// Usage: npm run reels [-- name-part ...]
import { join } from "node:path";
import { launch, pick, fileUrl, ensureDir, runFfmpeg, H264, ROOT, OUT } from "./lib.js";

const FPS = 30;
const names = pick("reels", "scene.html");
const browser = await launch();
const page = await browser.newPage({ viewport: { width: 1080, height: 1920 }, deviceScaleFactor: 1 });
const dir = ensureDir(join(OUT, "reels"));
for (const name of names) {
  await page.goto(fileUrl(join(ROOT, "reels", name, "scene.html")));
  await page.evaluate(() => document.fonts.ready);
  await page.waitForLoadState("networkidle");
  await page.waitForFunction(() => typeof window.setTime === "function" && window.DURATION > 0);
  const duration = await page.evaluate(() => window.DURATION);
  const frames = Math.round(duration * FPS);
  const { proc, done } = runFfmpeg(["-f", "image2pipe", "-framerate", String(FPS), "-c:v", "png", "-i", "-", ...H264, "-r", String(FPS), join(dir, `${name}.mp4`)], { stdin: true });
  for (let f = 0; f < frames; f++) {
    await page.evaluate((t) => window.setTime(t), f / FPS);
    const png = await page.screenshot({ type: "png" });
    if (!proc.stdin.write(png)) await new Promise((r) => proc.stdin.once("drain", r));
    if (f % 150 === 0) process.stdout.write(`${name}: ${f}/${frames}\r`);
  }
  proc.stdin.end();
  await done;
  const coverT = await page.evaluate(() => window.COVER_T ?? window.DURATION * 0.3);
  await page.evaluate((t) => window.setTime(t), coverT);
  await page.screenshot({ path: join(dir, `${name}-cover.png`) });
  console.log(`${name}: ${frames} frames, ${duration}s`);
}
await browser.close();
