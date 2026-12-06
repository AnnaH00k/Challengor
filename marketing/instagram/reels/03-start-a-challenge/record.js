// Reel 03 – start a challenge in 20 seconds. The real web app in demo mode (docs/app/?demo, demo user Charlotte)
// at 390 x 844 CSS px, captured frame by frame on the virtual clock, then placed in a phone on the brand
// background (stage.html) with captions and a soft tap dot.
// Story: Explore → #advent → "Advent of loved ones" → Join → Today → tick "Tell a friend three things you like
// about them" (Chico, obviously) and the last open task → the day-complete celebration.
// Before the take, Charlotte's other tasks of today are ticked in the demo's own session storage (this tab
// only), so two ticks finish her day. Everything on screen is the real app.
import { join } from "node:path";
import fs from "node:fs";

const DURATION = 19;
const END_AT = 14.9;
const COVER_T = 11.6;     // celebration with confetti and its caption
const TODAY = "2026-12-04"; // the demo's "today" (its clock); used only to pick the tasks to pre-tick
const KEEP_OPEN = ["Stretch for 10 minutes"];

const CAPTIONS = [
  { from: -0.5, to: 2.3, html: "Start a challenge<br><b>in 20 seconds</b>" },
  { from: 2.55, to: 4.9, html: "Charlotte wants<br>a <b>cosy December</b>" },
  { from: 5.25, to: 7.5, html: "One tap.<br><b>She's in.</b>" },
  { from: 7.85, to: 10.45, html: "Today: tell Chico<br><b>three nice things</b>" },
  { from: 10.8, to: 14.6, html: "Day done.<br><b>Chico is still blushing.</b>" },
];

// Actions at reel time t (seconds), in app CSS px.
const ACTIONS = [
  { t: 1.3, tap: [150, 174] },                         // #advent
  { t: 2.7, drag: [[200, 650], [200, 150]], dur: 0.7 }, // scroll the advent list
  { t: 4.1, tap: [200, 430] },                         // Advent of loved ones
  { t: 5.4, tap: [195, 348] },                         // Join challenge
  { t: 6.9, tap: [28, 32] },                           // back
  { t: 7.8, tap: [45, 800] },                          // Today tab
  { t: 9.3, tap: [44, 527] },                          // Tell a friend three things you like about them
  { t: 10.4, tap: [44, 323] },                         // Stretch for 10 minutes → day complete
];

// Marks every task Charlotte has due today as done, except KEEP_OPEN (same shape the app stores).
function preTick(json) {
  const s = JSON.parse(json);
  const me = s.currentUserId;
  const day = Date.parse(TODAY + "T00:00:00Z");
  let t0 = day + 6 * 3600e3;
  for (const p of s.participations) {
    if (p.userId !== me || p.left || p.startDate > TODAY || p.endDate < TODAY) continue;
    const c = s.challenges.find((x) => x.id === p.challengeId);
    if (!c || c.deleted || c.trackingOnly) continue;
    const d = Math.round((day - Date.parse(p.startDate + "T00:00:00Z")) / 864e5);
    for (const t of s.tasks) {
      if (t.challengeId !== c.id || t.deleted || KEEP_OPEN.includes(t.title)) continue;
      if (t.dayIndex != null && Math.abs(t.dayIndex - d) > 1) continue;
      if (t.timed) {
        const mins = t.target || 30;
        s.timeEntries.push({ id: "reel-" + t.id, participationId: p.id, taskTemplateId: t.id, date: TODAY, startedAt: t0,
          durationMillis: mins * 60e3, manual: true, updatedAt: t0 + mins * 60e3, deleted: false, userId: me, description: "", untimed: false, billable: null });
        t0 += mins * 60e3 + 600e3;
      }
      s.completions = s.completions.filter((x) => !(x.participationId === p.id && x.taskTemplateId === t.id && x.date === TODAY));
      s.completions.push({ participationId: p.id, taskTemplateId: t.id, date: TODAY, done: true, updatedAt: day + 9 * 3600e3, amount: t.target ?? null });
    }
  }
  return JSON.stringify(s);
}

export async function record(kit) {
  const { browser, newPage, BASE, FPS, encoder, fileUrl, mp4, cover, folder } = kit;
  const app = await newPage(browser, { viewport: { width: 390, height: 844 }, deviceScaleFactor: 2, hasTouch: true });
  const url = BASE + "app/?demo";
  await app.goto(url, { waitUntil: "load" });
  const ready = () => app.waitForFunction(() => {
    const s = sessionStorage.getItem("state_v2");
    return s && s.length > 100000;
  }, null, { timeout: 60000 });
  await ready();
  await app.waitForTimeout(2500);
  const state = await app.evaluate(() => sessionStorage.getItem("state_v2"));
  await app.evaluate((v) => sessionStorage.setItem("state_v2", v), preTick(state));
  await app.reload({ waitUntil: "load" });
  await ready();
  await app.waitForTimeout(3500);
  await app.mouse.click(242, 795);  // Explore tab, before the take
  await app.waitForTimeout(2000);

  const cdp = await app.context().newCDPSession(app);
  const touch = (type, pts) => cdp.send("Input.dispatchTouchEvent", { type, touchPoints: pts.map(([x, y]) => ({ x, y, id: 1 })) });

  const stage = await (await browser.newContext({ viewport: { width: 1080, height: 1920 }, deviceScaleFactor: 1 })).newPage();
  await stage.goto(fileUrl(join(folder, "stage.html")));
  await stage.evaluate(() => document.fonts.ready);
  const taps = ACTIONS.filter((a) => a.tap).map((a) => ({ t: a.t, x: a.tap[0], y: a.tap[1] }));
  await stage.evaluate((cfg) => window.setup(cfg), { captions: CAPTIONS, taps, endAt: END_AT });

  await app.evaluate(async () => {
    window.__vt.start();
    for (let i = 0; i < 30; i++) { window.__vt.step(1000 / 60); if (i % 10 === 0) await window.__vt.realFrame(1); }
    await window.__vt.realFrame(2);
  });

  const every = Number(process.env.REEL_STEP || 1);
  const enc = encoder(mp4);
  const frames = Math.round(DURATION * FPS);
  const ease = (x) => (x < 0.5 ? 4 * x * x * x : 1 - (-2 * x + 2) ** 3 / 2);
  let shot = null;
  for (let f = 0; f < frames; f++) {
    const t = f / FPS;
    // Input for this frame. Taps are press + release at once (real time passes between frames, so a slower
    // tap could count as a long press). A drag moves a little every frame.
    for (const a of ACTIONS) {
      const fa = Math.round(a.t * FPS);
      if (a.tap && f === fa) {
        await touch("touchStart", [a.tap]);
        await touch("touchEnd", []);
      }
      if (a.drag) {
        const n = Math.round(a.dur * FPS);
        const [[x0, y0], [x1, y1]] = a.drag;
        const at = (k) => [x0 + (x1 - x0) * ease(k / n), y0 + (y1 - y0) * ease(k / n)];
        if (f === fa) { await touch("touchStart", [at(0)]); await touch("touchMove", [at(1)]); }
        else if (f > fa && f <= fa + n) await touch("touchMove", [at(f - fa)]);
        if (f === fa + n + 1) await touch("touchEnd", []);
      }
    }
    await app.evaluate(async () => {
      window.__vt.step(1000 / 60);
      window.__vt.step(1000 / 60);
      await window.__vt.realFrame(2);
    });
    if (f % every !== 0) continue;
    // The app is hidden behind the end card once it is fully in: reuse the last frame there.
    if (t < END_AT + 0.8 || !shot) shot = (await app.screenshot({ type: "png" })).toString("base64");
    await stage.evaluate(([b64, t]) => window.show(b64, t), [shot, t]);
    const png = await stage.screenshot({ type: "png" });
    await enc.write(png);
    if (f === Math.round(COVER_T * FPS) - (Math.round(COVER_T * FPS) % every)) fs.writeFileSync(cover, png);
    if (f % 60 === 0) process.stdout.write(`03: frame ${f}/${frames}\r`);
  }
  await enc.close();

  await app.context().close();
  await stage.context().close();
}
