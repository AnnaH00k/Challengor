// Tiny, deterministic motion helper for reels (no CSS animations, no clocks).
// Every element is placed by its centre: style left/top in CSS, M.set() adds offsets, rotation, scale, opacity.
(function () {
  const clamp = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v));
  const lerp = (a, b, p) => a + (b - a) * p;
  const E = {
    linear: (p) => p,
    in: (p) => p * p * p,
    out: (p) => 1 - Math.pow(1 - p, 3),
    inOut: (p) => (p < 0.5 ? 4 * p * p * p : 1 - Math.pow(-2 * p + 2, 3) / 2),
    outQuint: (p) => 1 - Math.pow(1 - p, 5),
    inQuint: (p) => p * p * p * p * p,
    inOutQuint: (p) => (p < 0.5 ? 16 * Math.pow(p, 5) : 1 - Math.pow(-2 * p + 2, 5) / 2),
    outBack: (p) => { const c1 = 1.4, c3 = c1 + 1; return 1 + c3 * Math.pow(p - 1, 3) + c1 * Math.pow(p - 1, 2); },
  };
  // Eased progress of t between a and b (0 before, 1 after).
  const prog = (t, a, b, e = E.inOut) => (typeof e === "string" ? E[e] : e)(clamp((t - a) / (b - a)));

  const DEF = { x: 0, y: 0, z: 0, rx: 0, ry: 0, rz: 0, s: 1, o: 1 };
  // Keyframes: [{t, e?, ...props}], e = easing of the segment that ends at this key. Missing props carry over.
  function kf(t, keys) {
    const filled = [];
    let prev = { ...DEF };
    for (const k of keys) { prev = { ...prev, ...k }; filled.push(prev); }
    if (t <= filled[0].t) return filled[0];
    for (let i = 1; i < filled.length; i++) {
      const a = filled[i - 1], b = filled[i];
      if (t <= b.t) {
        const p = prog(t, a.t, b.t, keys[i].e || "inOut");
        const out = {};
        for (const key in b) out[key] = typeof b[key] === "number" && typeof a[key] === "number" ? lerp(a[key], b[key], p) : b[key];
        return out;
      }
    }
    return filled[filled.length - 1];
  }

  function set(el, s) {
    s = { ...DEF, ...s };
    el.style.transform = `translate(-50%, -50%) translate3d(${s.x}px, ${s.y}px, ${s.z}px) rotateX(${s.rx}deg) rotateY(${s.ry}deg) rotateZ(${s.rz}deg) scale(${s.s})`;
    el.style.opacity = s.o;
    el.style.visibility = s.o <= 0.001 ? "hidden" : "visible";
  }

  // Text beat: pops in at a (outBack, from below), leaves at b (quick lift and fade). b = null keeps it.
  function beat(el, t, a, b, { dy = 70, inDur = 0.4, outDur = 0.3, from = 0.9 } = {}) {
    const pin = prog(t, a, a + inDur, E.outBack);
    const pout = b == null ? 0 : prog(t, b - outDur, b, E.in);
    const shown = t >= a && (b == null || t < b);
    set(el, { y: (1 - pin) * dy - pout * 40, s: lerp(from, 1, pin), o: shown ? Math.min(clamp(pin * 1.6), 1 - pout) : 0 });
  }

  // A phone turn through 0..180 degrees: the screen changes at 90 so it never shows mirrored.
  const turn = (p) => { const a = p * 180; return { ry: a <= 90 ? a : a - 180, back: a > 90 }; };

  // Calls fn once every <img> on the page is decoded, so frames are never half-loaded.
  function ready(fn) {
    const go = async () => {
      await document.fonts.ready;
      await Promise.all([...document.images].map((i) => (i.complete && i.naturalWidth ? i.decode().catch(() => {}) : i.decode().catch(() => {}))));
      fn();
    };
    if (document.readyState === "complete") go(); else window.addEventListener("load", go);
  }

  // End card: logo, name, where to get it. Call M.endCard(t, t0) every frame; it builds itself once.
  function endCard(t, t0, logoSrc) {
    let el = document.getElementById("endcard");
    if (!el) {
      el = document.createElement("div");
      el.id = "endcard";
      el.className = "reel-end";
      el.innerHTML = `<img src="${logoSrc}" alt=""><div class="reel-end-name">Challengor</div>
        <div class="reel-end-line">Free on Android, iOS &amp; web</div><div class="reel-end-pill">link in bio</div>`;
      document.querySelector(".stage").appendChild(el);
    }
    const [logo, name, line, pill] = el.children;
    set(logo, { y: (1 - prog(t, t0, t0 + 0.5, E.outBack)) * 80, s: lerp(0.4, 1, prog(t, t0, t0 + 0.5, E.outBack)), rz: lerp(-90, 0, prog(t, t0, t0 + 0.6, E.outQuint)), o: prog(t, t0, t0 + 0.25) });
    beat(name, t, t0 + 0.25, null);
    beat(line, t, t0 + 0.5, null);
    beat(pill, t, t0 + 0.75, null);
    el.style.visibility = t >= t0 ? "visible" : "hidden";
  }

  // Gives a .phone real depth: a stack of rounded layers behind the screen (no filter on the phone, it would flatten it),
  // plus a shade (darkens the screen as it turns away) and a sheen (a light sweep). Call once; returns { shade, sheen }.
  function phone3d(el, { layers = 10, depth = 26 } = {}) {
    el.classList.add("phone3d");
    for (let i = layers; i >= 1; i--) {
      const s = document.createElement("div");
      s.className = "slab";
      s.style.transform = `translateZ(${(-depth * i) / layers}px)`;
      el.insertBefore(s, el.firstChild);
    }
    const shade = document.createElement("div"); shade.className = "shade";
    const sheen = document.createElement("div"); sheen.className = "sheen";
    el.append(shade, sheen);
    return { shade, sheen };
  }
  // Light for a phone3d: ry = its current turn in degrees, p = sheen sweep 0..1 (0 or 1 = hidden).
  function light(parts, ry, p = 0) {
    parts.shade.style.opacity = Math.min(0.75, Math.abs(Math.sin((ry * Math.PI) / 180)) * 0.9);
    const on = p > 0 && p < 1;
    parts.sheen.style.opacity = on ? Math.sin(p * Math.PI) * 0.9 : 0;
    parts.sheen.style.backgroundPosition = `${lerp(130, -30, p)}% 0`;
  }

  window.M = { clamp, lerp, E, prog, kf, set, beat, turn, ready, endCard, phone3d, light };
})();
