// Reel 01 overlay, injected into the real landing page while it is recorded: big captions and the end card.
// It is laid out in 1080 x 1920 reel pixels and scaled to the 810 px wide viewport. window.__reel.set(t)
// draws the state at reel time t (seconds), so every frame is exact.
(() => {
  const S = 810 / 1080;
  const css = `
    html { scroll-behavior: auto !important; }
    #reel { position: fixed; left: 0; top: 0; width: 1080px; height: 1920px; transform: scale(${S}); transform-origin: 0 0;
      z-index: 2147483647; pointer-events: none; font-family: "Segoe UI Variable Display", "Segoe UI", Roboto, Arial, sans-serif; }
    #reel .cap { position: absolute; left: 80px; top: 300px; max-width: 860px; padding: 26px 38px 30px; border-radius: 30px;
      font-size: 74px; line-height: 1.08; font-weight: 800; letter-spacing: -.02em; color: #EEF2E6;
      background: rgba(10, 17, 6, .78); box-shadow: inset 0 0 0 2px rgba(197, 205, 182, .28), 0 24px 60px rgba(0, 0, 0, .45);
      white-space: nowrap; opacity: 0; will-change: transform, opacity; }
    #reel .cap b { color: #C5CDB6; font-weight: 800; }
    #reel .end { position: absolute; inset: 0; opacity: 0; display: flex; flex-direction: column; align-items: center; justify-content: center;
      padding: 250px 140px 380px 80px; text-align: center; color: #EEF2E6;
      background: radial-gradient(ellipse 80% 45% at 50% 42%, rgba(197, 205, 182, .12), transparent 70%),
                  linear-gradient(180deg, #24331A 0%, #1F2C13 45%, #0E1609 100%); }
    #reel .end img { width: 330px; height: 330px; border-radius: 22%; box-shadow: 0 30px 80px rgba(0, 0, 0, .55), 0 0 0 3px rgba(197, 205, 182, .25); }
    #reel .end h2 { margin: 54px 0 0; font-size: 104px; font-weight: 800; letter-spacing: -.03em; line-height: 1; }
    #reel .end p { margin: 34px 0 0; font-size: 66px; font-weight: 700; line-height: 1.15; color: #EEF2E6; }
    #reel .end .bio { display: inline-block; margin-top: 40px; padding: 18px 44px; border-radius: 999px; font-size: 64px; font-weight: 800;
      background: #C5CDB6; color: #1F2C13; }
    #reel .end .url { margin-top: 34px; font-size: 58px; font-weight: 700; letter-spacing: -.01em; color: #C5CDB6; }
  `;
  const style = document.createElement("style");
  style.textContent = css;
  document.head.appendChild(style);
  const root = document.createElement("div");
  root.id = "reel";
  document.body.appendChild(root);

  let caps = [], end = null, endAt = Infinity;
  const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);
  const ease = (t) => 1 - (1 - t) ** 3;

  window.__reel = {
    // captions: [{ from, to, html }], endAt: when the end card fades in. endHtml (optional) replaces the text
    // under the logo on the end card (reel 09 uses it).
    mount(captions, endTime, logoSrc, endHtml) {
      caps = captions.map((c) => {
        const el = document.createElement("div");
        el.className = "cap";
        el.innerHTML = c.html;
        if (c.top) el.style.top = c.top + "px";
        root.appendChild(el);
        return { ...c, el };
      });
      end = document.createElement("div");
      end.className = "end";
      end.innerHTML = `<img src="${logoSrc}" alt="">` +
        (endHtml ?? `<h2>Challengor</h2><p>Free on Android, iOS &amp; web</p><span class="bio">link in bio</span>`);
      root.appendChild(end);
      endAt = endTime;
      return end.querySelector("img").decode();
    },
    set(t) {
      for (const c of caps) {
        const a = ease(clamp01((t - c.from) / 0.4));
        const b = clamp01((c.to - t) / 0.3);
        const o = Math.min(a, b);
        c.el.style.opacity = o.toFixed(3);
        c.el.style.transform = `translateY(${((1 - a) * 28).toFixed(1)}px) scale(${(0.96 + 0.04 * a).toFixed(4)})`;
      }
      const e = clamp01((t - endAt) / 0.7);
      end.style.opacity = (e * e * (3 - 2 * e)).toFixed(3);
      const img = end.querySelector("img"), k = ease(clamp01((t - endAt - 0.1) / 0.9));
      img.style.transform = `scale(${(0.82 + 0.18 * k).toFixed(4)}) rotate(${(-25 * (1 - k)).toFixed(2)}deg)`;
      const rest = end.querySelectorAll("h2, p, .bio, .url");
      rest.forEach((el, i) => {
        const r = ease(clamp01((t - endAt - 0.35 - i * 0.15) / 0.6));
        el.style.opacity = r.toFixed(3);
        el.style.transform = `translateY(${((1 - r) * 30).toFixed(1)}px)`;
      });
    },
  };
})();
