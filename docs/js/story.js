// Feature story played by scrolling (wide screens). The phone's whole pose is a pure function of the story
// progress p (0..1): eased keyframes for arrive → glow → 4 step changes, each with its own move (MOVES below).
// p itself is smoothed toward the
// scroll position each frame, so the phone never shakes. No randomness, no sin(scroll).
// The pose drives the Three.js phone (js/phone3d.js) when WebGL works, otherwise the CSS phone.
// Reduced motion: the phone stands still and the screens crossfade. Narrow screens: inline phones fly in.
const NAMES = ["Today", "Calendar", "Tracker", "Journey", "Explore"];

const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);
const seg = (p, a, b) => clamp01((p - a) / (b - a));
const lerp = (a, b, t) => a + (b - a) * t;
const bell = (t) => 4 * t * (1 - t);
const easeOutCubic = (t) => 1 - (1 - t) ** 3;
const easeInOutCubic = (t) => (t < 0.5 ? 4 * t * t * t : 1 - (-2 * t + 2) ** 3 / 2);
const easeOutBack = (t) => 1 + 2.70158 * (t - 1) ** 3 + 1.70158 * (t - 1) ** 2;
const smooth = (t) => t * t * (3 - 2 * t);

// Resting pose per step: a gentle lean that alternates, so no two still frames look the same.
const REST = [
    { rx: 2, ry: -6, rz: 0 },
    { rx: -2, ry: 7, rz: 1 },
    { rx: 3, ry: -5, rz: -1 },
    { rx: -1, ry: 6, rz: 1.2 },
    { rx: 2, ry: -7, rz: -0.8 },
];

export function initStory(reduced) {
    const story = document.getElementById("story");
    if (!story) return;
    const root = document.documentElement;
    const $ = (s) => story.querySelector(s);
    const wide = matchMedia("(min-width: 760px)");
    const steps = [...story.querySelectorAll(".step")];
    const stage = document.getElementById("stage");
    const ph = document.getElementById("ph");
    const screen = document.getElementById("ph-screen");
    const shots = [...screen.querySelectorAll("img")];
    const dark = $(".ph-dark");
    const glow = $(".ph-glow");
    const shadow = $(".floor-shadow");
    const sheen = $(".floor-sheen");
    const head = $(".stage-head");
    const label = $(".stage-label");
    const num = document.getElementById("stage-num");
    const name = document.getElementById("stage-name");
    const dots = [...story.querySelectorAll(".stage-dots i")];

    let mode = "";
    let K = null;
    let gl = null; // the Three.js phone, once loaded
    let start = 0, end = 1, sw = 0, sh = 0, swing = 0, layScale = 0.8;
    let ps = 0, last = 0, raf = 0, onScreen = false, shown = -1;

    const docTop = (el) => el.getBoundingClientRect().top + scrollY;
    const progress = () => clamp01((scrollY - start) / (end - start));

    function measure() {
        const vh = innerHeight;
        const top = docTop(story);
        // Start while the story is still entering at the bottom, so the phone rises in as the C flight ends.
        start = top - 0.9 * vh;
        end = top + story.offsetHeight - 0.5 * vh;
        const P = (y) => (y - start) / (end - start);
        K = {
            arrive: [0, P(top)],
            light: [P(top), P(top + 0.28 * vh)],
            // Turn i is centred on the moment the top of step i+1 crosses the middle of the viewport.
            turns: steps.slice(1).map((s) => {
                const b = docTop(s) - 0.5 * vh;
                return [P(b - 0.35 * vh), P(b + 0.35 * vh)];
            }),
        };
        sw = stage.clientWidth; sh = stage.clientHeight;
        // Keep every move inside the stage (it clips): the swing goes at most to the edge, and the lay-flat spin
        // shrinks the phone so its diagonal fits the width.
        const pw = ph.offsetWidth || 1, phh = ph.offsetHeight || 1;
        swing = Math.max(0, Math.min(0.25 * sw, (sw - pw) / 2 - 12));
        layScale = Math.min(0.85, (sw / 2 - 12) / (0.54 * Math.hypot(pw, phh)));
    }

    // One move per step change. t is the move's progress (0..1), e = easeInOutCubic(t); o is the pose to change.
    // The screen swaps at t = 0.5: while the back faces you (flip, swing) or under a crossfade, then the move
    // returns the blend's t (dive, lay-flat spin). Every move ends in whole turns, so it ends facing you.
    const MOVES = [
        // Today → Calendar: a forward flip over X with a small lift, like turning a page.
        (t, e, o) => {
            o.rx += 360 * e;
            o.ty -= 0.07 * sh * bell(e);
            o.sc *= 1 - 0.05 * bell(e);
        },
        // Calendar → Tracker: a swing. It travels sideways and back while making a full yaw (0 → 180 → 360), so
        // the back with the logo is in front at the far point, where the screen swaps. It banks into the swing.
        (t, e, o) => {
            o.ry += 360 * e;
            o.tx += swing * bell(e);
            o.rz += 5 * Math.sin(2 * Math.PI * e);
        },
        // Tracker → Journey: a dive. It grows toward you without turning; the screens crossfade at the peak.
        (t, e, o) => {
            const k = bell(e);
            o.sc *= 1 + 0.2 * k;
            o.ty -= 0.035 * sh * k;
            return smooth(seg(t, 0.4, 0.6));
        },
        // Journey → Explore: lays back flat (top away), spins once around its own screen axis while lying, and
        // stands up again. The screens crossfade halfway through the spin.
        (t, e, o) => {
            const lay = easeInOutCubic(seg(t, 0, 0.3)) - easeInOutCubic(seg(t, 0.7, 1));
            o.rx += 65 * lay;
            o.spin += 360 * easeInOutCubic(seg(t, 0.15, 0.85));
            o.sc *= lerp(1, layScale, lay);
            o.ty += 0.03 * sh * lay;
            return smooth(seg(t, 0.42, 0.58));
        },
    ];

    function showIndex(idx) {
        if (idx === shown) return;
        shown = idx;
        shots.forEach((img, i) => (img.style.opacity = i === idx ? "1" : "0"));
        num.textContent = String(idx + 1).padStart(2, "0");
        name.textContent = NAMES[idx];
        label.classList.remove("swap");
        void label.offsetWidth; // restart the label animation
        label.classList.add("swap");
        dots.forEach((d, i) => { d.classList.toggle("on", i === idx); d.classList.toggle("done", i < idx); });
        steps.forEach((s, i) => s.classList.toggle("is-active", i === idx));
    }

    function turnIndex(p) {
        let idx = 0;
        K.turns.forEach(([a, b], i) => { if (seg(p, a, b) >= 0.5) idx = i + 1; });
        return idx;
    }

    function renderStill(p) {
        const idx = turnIndex(p);
        showIndex(idx);
        if (gl) gl.pose({ tx: 0, ty: 0, rz: 0, rx: 0, ry: 0, spin: 0, sc: 1, dark: 0, glow: 0.25, screen: idx, blend: null, still: true });
    }

    function render(p) {
        let tx = 0, ty = 0, rz = 0, rx = 0, ry = 0, sc = 1;

        // 1. Arrive: rise in from the lower right, turning, then fall onto the surface with one small bounce.
        const a = seg(p, K.arrive[0], K.arrive[1]);
        const fly = easeOutCubic(seg(a, 0, 0.62));
        const fall = seg(a, 0.62, 1);
        const lift = 0.1 * sh;
        tx = (1 - fly) * sw * 0.75;
        if (a < 0.62) ty = lerp(sh * 0.95, -lift, fly);
        else if (fall < 0.7) ty = -lift * (1 - (fall / 0.7) ** 2);
        else ty = -lift * 0.14 * bell((fall - 0.7) / 0.3);
        const spin = 1 - easeOutBack(a);
        rz = 32 * spin; ry = -55 * spin; rx = 18 * spin;
        const land = clamp01(1 - Math.abs(ty) / (0.3 * sh)) * clamp01(1 - tx / (0.4 * sw));

        // 2. Landing glow. The screen already shows Today while the phone flies in, so it is never black.
        const l = seg(p, K.light[0], K.light[1]);
        const darkO = 0;
        const glowO = l < 0.5 ? bell(l) : Math.max(bell(l), 0.25);

        // 3. Steps: the resting lean eases from step to step, and each step change plays its own move.
        // Only a running move adds to the pose; a finished one ended in whole turns, so it adds nothing.
        const o = { tx, ty, rz: rz + REST[0].rz, rx: rx + REST[0].rx, ry: ry + REST[0].ry, spin: 0, sc };
        let blend = null;
        K.turns.forEach(([t0, t1], i) => {
            const t = seg(p, t0, t1), e = easeInOutCubic(t);
            const r0 = REST[i], r1 = REST[i + 1];
            o.rx += (r1.rx - r0.rx) * e; o.ry += (r1.ry - r0.ry) * e; o.rz += (r1.rz - r0.rz) * e;
            if (t <= 0 || t >= 1) return;
            const mix = MOVES[i](t, e, o);
            if (mix !== undefined) blend = { a: i, b: i + 1, t: mix };
        });

        const idx = turnIndex(p);
        if (gl) {
            gl.pose({ ...o, dark: darkO, glow: glowO, screen: idx, blend, still: false });
        } else {
            ph.style.transform = "translate3d(" + o.tx.toFixed(1) + "px," + o.ty.toFixed(1) + "px,0) rotateZ(" + o.rz.toFixed(2) +
                "deg) rotateX(" + o.rx.toFixed(2) + "deg) rotateY(" + o.ry.toFixed(2) + "deg) rotateZ(" + o.spin.toFixed(2) +
                "deg) scale(" + o.sc.toFixed(4) + ")";
            dark.style.opacity = darkO.toFixed(3);
            glow.style.opacity = glowO.toFixed(3);
        }
        shadow.style.transform = "translateX(" + (o.tx * 0.5).toFixed(1) + "px) scale(" + (0.3 + 0.7 * land).toFixed(3) + ")";
        shadow.style.opacity = land.toFixed(3);
        sheen.style.opacity = ((1 - darkO) * land * 0.9).toFixed(3);
        head.style.opacity = seg(l, 0, 0.6).toFixed(3);
        showIndex(idx);
        // CSS phone: the same crossfade on its images (later images lie on top).
        if (!gl) shots.forEach((img, i) => {
            img.style.opacity = blend ? (i === blend.a ? "1" : i === blend.b ? blend.t.toFixed(3) : "0") : i === idx ? "1" : "0";
        });
    }

    function tick(now) {
        raf = 0;
        const p = progress();
        const dt = Math.min(64, now - last || 16.7);
        last = now;
        if (mode === "still") { renderStill(p); return; }
        const k = 1 - Math.pow(1 - 0.15, dt / 16.7);
        ps = Math.abs(p - ps) > 0.2 ? p : ps + (p - ps) * k;
        if (Math.abs(p - ps) < 1e-5) ps = p;
        render(ps);
        if (onScreen && ps !== p) raf = requestAnimationFrame(tick);
    }

    function kick() {
        if (raf || mode === "narrow" || !K) return;
        if (!onScreen) return;
        last = performance.now();
        raf = requestAnimationFrame(tick);
    }

    function clearMotion() {
        ph.style.transform = "";
        [dark, glow, shadow, sheen, head].forEach((el) => { el.style.opacity = ""; el.style.transform = ""; });
    }

    function redraw() {
        if (mode === "still") renderStill(ps); else if (mode === "motion") render(ps);
    }

    // Load the Three.js phone the first time the stage is used. If WebGL fails, the CSS phone stays.
    let glTried = false;
    function loadGl() {
        if (glTried) return;
        glTried = true;
        const canvas = document.getElementById("ph3d");
        const urls = shots.map((img) => "img/hd/" + img.getAttribute("src").split("/").pop());
        import("./phone3d.js?v=20261204c")
            .then((m) => m.createPhone({ canvas, stage, shots: urls, reduced }))
            .then((phone) => {
                gl = phone;
                stage.classList.add("gl");
                clearMotion();
                redraw();
            })
            .catch((e) => console.warn("3D phone unavailable, using the CSS phone", e));
    }

    function setMode() {
        const m = !wide.matches ? "narrow" : reduced ? "still" : "motion";
        if (m === mode) return;
        mode = m;
        root.classList.toggle("story-on", m !== "narrow");
        root.classList.toggle("still", m === "still");
        cancelAnimationFrame(raf); raf = 0;
        clearMotion();
        if (gl) gl.setActive(m !== "narrow");
        if (m === "narrow") return;
        loadGl();
        measure();
        ps = progress();
        shown = -1;
        redraw();
    }

    // Narrow screens: each inline phone flies in once when it scrolls into view.
    const flyIo = new IntersectionObserver((es) => {
        for (const e of es) if (e.isIntersecting) { e.target.classList.add("in"); flyIo.unobserve(e.target); }
    }, { rootMargin: "0px 0px -12% 0px" });
    story.querySelectorAll(".step-shot").forEach((el) => flyIo.observe(el));

    new IntersectionObserver((es) => {
        onScreen = es[0].isIntersecting;
        if (onScreen) kick();
        else if (mode === "motion" && K) { ps = progress(); render(ps); }
    }).observe(story);

    addEventListener("scroll", kick, { passive: true });
    let resizeRaf = 0;
    const remeasure = () => {
        if (resizeRaf) return;
        resizeRaf = requestAnimationFrame(() => {
            resizeRaf = 0;
            if (mode === "narrow" || !mode) return;
            measure(); redraw(); kick();
        });
    };
    addEventListener("resize", remeasure);
    new ResizeObserver(remeasure).observe(story);
    wide.addEventListener("change", setMode);
    setMode();
}
