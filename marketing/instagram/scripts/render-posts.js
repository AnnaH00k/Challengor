// Renders every posts/<name>/index.html: each <section class="slide"> becomes out/posts/<name>/<n>.png (1080x1350).
// Usage: npm run posts [-- name-part ...]
import { join } from "node:path";
import { launch, pick, fileUrl, ensureDir, ROOT, OUT } from "./lib.js";

const names = pick("posts", "index.html");
const browser = await launch();
const page = await browser.newPage({ viewport: { width: 1080, height: 1350 }, deviceScaleFactor: 1 });
for (const name of names) {
  await page.goto(fileUrl(join(ROOT, "posts", name, "index.html")));
  await page.evaluate(() => document.fonts.ready);
  await page.waitForLoadState("networkidle");
  const slides = await page.$$("section.slide");
  const dir = ensureDir(join(OUT, "posts", name));
  for (let i = 0; i < slides.length; i++) {
    await slides[i].screenshot({ path: join(dir, `${String(i + 1).padStart(2, "0")}.png`) });
  }
  console.log(`${name}: ${slides.length} slide(s)`);
}
await browser.close();
