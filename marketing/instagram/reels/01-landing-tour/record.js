// Reel 01 – landing page tour. The real site (docs/index.html) in a 810 x 1440 viewport at 4/3 pixel ratio,
// so every screenshot is exactly 1080 x 1920. Wide layout (>= 760 px), so the hero pins and the camera flies
// through the 3D C, then the 3D phone tells the feature story. The scroll follows a smooth path with short
// holds at each story step; the page's own smoothing runs on the virtual clock, so nothing shakes.
import { join } from "node:path";

const DURATION = 23;
const END_AT = 19.2;      // end card fades in
const COVER_T = 1.4;      // hero with the hook caption

const CAPTIONS = [
  { from: -0.5, to: 2.25, html: "Your next <b>challenge</b><br>starts here" },
  { from: 2.55, to: 5.0, html: "Step through <b>the C</b>" },
  { from: 6.7, to: 8.65, html: "Charlotte's whole day,<br><b>one checklist</b>" },
  { from: 9.35, to: 11.15, html: "Lectures, runs,<br>startup shifts. <b>Sorted.</b>" },
  { from: 11.85, to: 13.65, html: "Startup hours,<br><b>tracked to the minute</b>" },
  { from: 14.35, to: 16.15, html: "From wheezing 5k<br>to <b>marathon prep</b>" },
  { from: 16.85, to: 18.95, html: "Next one? Chico<br>has ideas. <b>Uh-oh.</b>" },
];

export async function record(kit) {
  const { browser, newPage, BASE, FPS, encoder, smoothPath, mp4, cover, folder } = kit;
  const page = await newPage(browser, { viewport: { width: 810, height: 1440 }, deviceScaleFactor: 1080 / 810 });
  await page.goto(BASE, { waitUntil: "load" });
  const root = await page.evaluate(() => document.documentElement.className);
  // The 3D C portal, the 3D phone and every story screenshot must be ready before the clock starts.
  await page.waitForFunction(() => {
    const c = document.documentElement.classList;
    return c.contains("gl-c") && c.contains("portal-on") && c.contains("story-on") && document.getElementById("stage").classList.contains("gl");
  }, null, { timeout: 60000 });
  await page.evaluate(async () => {
    await document.fonts.ready;
    const imgs = [...document.images].filter((i) => i.closest("#story") || i.closest(".lp-hero") || i.closest(".site-header"));
    const wait = (ms) => new Promise((ok) => setTimeout(ok, ms));
    await Promise.race([Promise.all(imgs.map((i) => i.decode().catch(() => {}))), wait(8000)]);
  });
  await page.waitForTimeout(2500); // the hd textures of the 3D phone
  await page.addScriptTag({ path: join(folder, "overlay.js") });
  await page.evaluate(([caps, endAt, logo]) => window.__reel.mount(caps, endAt, logo), [CAPTIONS, END_AT, BASE + "img/logo-1024.png"]);
  console.log("01: page ready", root);

  // Scroll stops, measured on the page: end of the C flight and the resting spot of each story step
  // (between its two turns, the step text centred).
  const m = await page.evaluate(() => {
    const docTop = (el) => el.getBoundingClientRect().top + scrollY;
    const portal = document.getElementById("portal"), hero = document.querySelector(".lp-hero");
    const travel = portal.offsetHeight - hero.offsetHeight;
    return {
      flyEnd: docTop(portal) - 64 + travel,
      steps: [...document.querySelectorAll("#story .step")].map(docTop),
      max: document.documentElement.scrollHeight - innerHeight,
    };
  });
  console.log("01: stops", JSON.stringify(m));
  const s = m.steps;
  const keys = [
    { t: 0, y: 0 }, { t: 2.0, y: 0, hold: true },
    // Through the C. The camera's zoom lives in the middle of the pinned stretch (the C is hidden from 62 %
    // of it on), so that part gets the most time; the empty stars after it go by quickly, until the phone rises in.
    { t: 2.9, y: m.flyEnd * 0.3 },
    { t: 4.4, y: m.flyEnd * 0.62 },
    { t: 6.9, y: s[0], hold: true }, { t: 8.3, y: s[0], hold: true },
    { t: 10.0, y: s[1], hold: true }, { t: 10.8, y: s[1], hold: true },
    { t: 12.5, y: s[2], hold: true }, { t: 13.3, y: s[2], hold: true },
    { t: 15.0, y: s[3], hold: true }, { t: 15.8, y: s[3], hold: true },
    { t: 17.5, y: s[4], hold: true }, { t: DURATION, y: s[4] },
  ];
  const path = smoothPath(keys);

  // Pre-roll on the virtual clock: the C finishes drawing itself and settles facing front.
  await page.evaluate(async () => {
    window.__vt.start();
    for (let i = 0; i < 360; i++) { window.__vt.step(1000 / 60); if (i % 20 === 0) await window.__vt.realFrame(1); }
    await window.__vt.realFrame(2);
  });

  const every = Number(process.env.REEL_STEP || 1); // REEL_STEP=6 for a quick preview
  const enc = encoder(mp4);
  const frames = Math.round(DURATION * FPS);
  for (let f = 0; f < frames; f++) {
    const t = f / FPS;
    await page.evaluate(async ([y, t]) => {
      scrollTo(0, y);
      await window.__vt.realFrame(1);          // scroll events and observers fire
      window.__vt.step(1000 / 60);
      window.__vt.step(1000 / 60);
      window.__reel.set(t);
      await window.__vt.realFrame(2);
    }, [path(t), t]);
    if (f % every === 0) await enc.write(await page.screenshot({ type: "png" }));
    if (f % 60 === 0) process.stdout.write(`01: frame ${f}/${frames}\r`);
  }
  await enc.close();

  // Cover: the hero with the hook caption.
  await page.evaluate(async (t) => { scrollTo(0, 0); await window.__vt.realFrame(1); for (let i = 0; i < 120; i++) window.__vt.step(1000 / 60); window.__reel.set(t); await window.__vt.realFrame(2); }, COVER_T);
  await page.screenshot({ path: cover, type: "png" });
  await page.context().close();
}
