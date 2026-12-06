// Reel 09 – a plain scroll through the whole landing page (docs/index.html), no captions. Same setup as reel 01:
// 810 x 1440 viewport at 4/3 pixel ratio, so every frame is 1080 x 1920, and the page's motion runs on the virtual
// clock. Top to bottom: hero, the flight through the C, the five story steps, the demo, more features, the fair
// deal, the FAQ and the finale where the stamp C flies back in. Then the end card: link in bio, challengor.app.
import { join } from "node:path";

const DURATION = 42.2;
const END_AT = 38.6;      // end card fades in
const GALLERY = [24.4, 28.4]; // the row of six screens scrolls sideways in this time
const COVER_T = 1.4;      // the hero, before any scrolling
const END_HTML = `<h2>Challengor</h2><span class="bio">link in bio</span><div class="url">challengor.app</div>`;

export async function record(kit) {
  const { browser, newPage, BASE, FPS, encoder, smoothPath, mp4, cover, folder } = kit;
  const page = await newPage(browser, { viewport: { width: 810, height: 1440 }, deviceScaleFactor: 1080 / 810 });
  await page.goto(BASE, { waitUntil: "load" });
  // The 3D C portal, the 3D phone, the finale C and the story screenshots must be ready before the clock starts.
  await page.waitForFunction(() => {
    const c = document.documentElement.classList;
    return c.contains("gl-c") && c.contains("portal-on") && c.contains("story-on") && c.contains("finale-on")
      && document.getElementById("stage").classList.contains("gl");
  }, null, { timeout: 60000 });
  await page.evaluate(async () => {
    await document.fonts.ready;
    // Lazy pictures further down would pop in during the scroll: load them all now.
    for (const i of document.images) i.loading = "eager";
    const wait = (ms) => new Promise((ok) => setTimeout(ok, ms));
    await Promise.race([Promise.all([...document.images].map((i) => i.decode().catch(() => {}))), wait(10000)]);
  });
  await page.waitForTimeout(2500); // the hd textures of the 3D phone
  // The overlay of reel 01, with no captions: only its end card.
  await page.addScriptTag({ path: join(folder, "..", "01-landing-tour", "overlay.js") });
  await page.evaluate(([endAt, logo, html]) => window.__reel.mount([], endAt, logo, html), [END_AT, BASE + "img/logo-1024.png", END_HTML]);
  console.log("09: page ready", await page.evaluate(() => document.documentElement.className));

  // Scroll stops, measured on the page (64 px is the sticky header).
  const m = await page.evaluate(() => {
    const docTop = (el) => el.getBoundingClientRect().top + scrollY;
    const top = (sel) => docTop(document.querySelector(sel)) - 64;
    const bottom = (sel) => { const el = document.querySelector(sel); return docTop(el) + el.offsetHeight - innerHeight; };
    const portal = document.getElementById("portal"), hero = document.querySelector(".lp-hero");
    const cta = document.getElementById("cta"), pin = cta.querySelector(".cta-pin");
    return {
      flyEnd: docTop(portal) - 64 + portal.offsetHeight - hero.offsetHeight,
      steps: [...document.querySelectorAll("#story .step")].map(docTop),
      // "Features – Everything you need to keep going", centred on the screen.
      introY: (() => { const el = document.querySelector(".story-intro"); return docTop(el) + el.offsetHeight / 2 - innerHeight / 2; })(),
      tryTop: top("#try"),
      // The gallery row low on the screen, with the feature list above it.
      galleryY: bottom("#gallery") + 220, galleryX: (() => {
        const g = document.getElementById("gallery");
        g.style.scrollSnapType = "none"; // so every frame can set an exact sideways position
        return g.scrollWidth - g.clientWidth;
      })(),
      dealTop: top("#pricing"), dealEnd: bottom("#pricing"), faqTop: top("#faq"),
      ctaTop: top("#cta"), ctaEnd: docTop(cta) - 64 + cta.offsetHeight - pin.offsetHeight,
      max: document.documentElement.scrollHeight - innerHeight,
    };
  });
  console.log("09: stops", JSON.stringify(m));
  const lim = (y) => Math.max(0, Math.min(m.max, y));
  const s = m.steps;
  const keys = [
    { t: 0, y: 0 }, { t: 2.0, y: 0, hold: true },
    // Through the C (same pacing as reel 01), a rest on "Everything you need to keep going", then the phone
    // story with a short rest on every step.
    { t: 2.9, y: m.flyEnd * 0.3 },
    { t: 4.4, y: m.flyEnd * 0.62 },
    { t: 5.9, y: lim(m.introY), hold: true }, { t: 7.7, y: lim(m.introY), hold: true },
    { t: 9.4, y: s[0], hold: true }, { t: 10.4, y: s[0], hold: true },
    { t: 11.8, y: s[1], hold: true }, { t: 12.5, y: s[1], hold: true },
    { t: 13.9, y: s[2], hold: true }, { t: 14.6, y: s[2], hold: true },
    { t: 16.0, y: s[3], hold: true }, { t: 16.7, y: s[3], hold: true },
    { t: 18.1, y: s[4], hold: true }, { t: 19.0, y: s[4], hold: true },
    // The rest of the page. At "Built for the long run" the page rests while the screens row scrolls sideways.
    { t: 21.0, y: lim(m.tryTop), hold: true }, { t: 22.2, y: lim(m.tryTop), hold: true },
    { t: 24.0, y: lim(m.galleryY), hold: true }, { t: GALLERY[1] + 0.4, y: lim(m.galleryY), hold: true },
    { t: 30.4, y: lim(m.dealTop), hold: true }, { t: 31.2, y: lim(m.dealTop), hold: true },
    ...(m.dealEnd > m.dealTop + 100 ? [{ t: 32.6, y: lim(m.dealEnd), hold: true }, { t: 33.0, y: lim(m.dealEnd), hold: true }] : []),
    { t: 34.4, y: lim(m.faqTop), hold: true }, { t: 34.8, y: lim(m.faqTop), hold: true },
    // The finale: the stamp C flies in around the final call while the section is pinned.
    { t: 35.8, y: lim(m.ctaTop) },
    { t: 37.8, y: lim(m.ctaEnd), hold: true }, { t: DURATION, y: lim(m.ctaEnd) },
  ];
  const path = smoothPath(keys);
  const side = smoothPath([{ t: GALLERY[0], y: 0 }, { t: GALLERY[1], y: m.galleryX }]);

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
    await page.evaluate(async ([y, x, t]) => {
      scrollTo(0, y);
      document.getElementById("gallery").scrollLeft = x;
      await window.__vt.realFrame(1);          // scroll events and observers fire
      window.__vt.step(1000 / 60);
      window.__vt.step(1000 / 60);
      window.__reel.set(t);
      await window.__vt.realFrame(2);
    }, [path(t), side(t), t]);
    if (f % every === 0) await enc.write(await page.screenshot({ type: "png" }));
    if (f % 60 === 0) process.stdout.write(`09: frame ${f}/${frames}\r`);
  }
  await enc.close();

  // Cover: the hero, no text.
  await page.evaluate(async (t) => { scrollTo(0, 0); await window.__vt.realFrame(1); for (let i = 0; i < 120; i++) window.__vt.step(1000 / 60); window.__reel.set(t); await window.__vt.realFrame(2); }, COVER_T);
  await page.screenshot({ path: cover, type: "png" });
  await page.context().close();
}
