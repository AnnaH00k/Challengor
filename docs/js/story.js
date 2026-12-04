// Hero and feature story (wide screens). The story starts at the top of the page, so the phone is in the hero.
// On load the phone flies in and lands (by time, ARRIVE_MS); after that its pose is a pure function of the scroll
// progress p (0..1): eased keyframes for 4 turns. p is smoothed toward the scroll position each frame, so the phone
// never shakes. No randomness, no sin(scroll).
// The pose drives the Three.js phone (js/phone3d.js) when WebGL works, otherwise the CSS phone.
// Reduced motion: the phone stands still and the screens crossfade. Narrow screens: inline phones fly in.
const NAMES = ["Today", "Calendar", "Tracker", "Journey", "Explore"];
const ARRIVE_MS = 1700;

const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);
const seg = (p, a, b) => clamp01((p - a) / (b - a));
const lerp = (a, b, t) => a + (b - a) * t;
const bell = (t) => 4 * t * (1 - t);
const easeOutCubic = (t) => 1 - (1 - t) ** 3;
const easeInOutCubic = (t) => (t < 0.5 ? 4 * t * t * t : 1 - (-2 * t + 2) ** 3 / 2);
const easeOutBack = (t) => 1 + 2.70158 * (t - 1) ** 3 + 1.70158 * (t - 1) ** 2;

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
    let start = 0, end = 1, sw = 0, sh = 0;
    let ps = 0, last = 0, raf = 0, onScreen = false, shown = -1;
    let arriveStart = 0; // set when the phone is ready; 0 = not started

    const docTop = (el) => el.getBoundingClientRect().top + scrollY;
    const progress = () => clamp01((scrollY - start) / (end - start));

    function measure() {
        const vh = innerHeight;
        const top = docTop(story);
        start = 0;
        end = top + story.offsetHeight - 0.5 * vh;
        const P = (y) => (y - start) / (end - start);
        K = {
            head: [P(0.15 * vh), P(0.5 * vh)], // the label and dots appear once you start scrolling
            // Turn i is centred on the moment the top of step i+1 crosses the middle of the viewport.
            turns: steps.slice(1).map((s) => {
                const b = docTop(s) - 0.5 * vh;
                return [P(b - 0.3 * vh), P(b + 0.3 * vh)];
            }),
        };
        sw = stage.clientWidth; sh = stage.clientHeight;
    }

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
        if (gl) gl.pose({ tx: 0, ty: 0, rz: 0, rx: 0, ry: 0, sc: 1, dark: 0, glow: 0.25, screen: idx, still: true });
    }

    function render(p) {
        let tx = 0, ty = 0, rz = 0, rx = 0, ry = 0, sc = 1;

        // 1. Arrive (on load, by time): rise in from the lower right, turning, then fall onto the surface with one
        // small bounce. The screen already shows Today, so it is never black.
        const a = arriveStart ? clamp01((performance.now() - arriveStart) / ARRIVE_MS) : 0;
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

        // 2. Landing glow: a flash as it lands, then a soft steady glow.
        const l = seg(a, 0.6, 1);
        const darkO = 0;
        const glowO = l < 0.5 ? bell(l) : Math.max(bell(l), 0.25);

        // 3. Steps: a full turn on the long axis per step; the screen swaps at 180°, while the back faces you.
        let turned = 0, turnBell = 0;
        for (const [t0, t1] of K.turns) {
            const t = seg(p, t0, t1);
            turned += easeInOutCubic(t);
            turnBell = Math.max(turnBell, bell(t));
        }
        ry += 360 * turned;
        ty -= 0.04 * sh * turnBell;
        sc *= 1 - 0.06 * turnBell;

        const idx = turnIndex(p);
        if (gl) {
            gl.pose({ tx, ty, rz, rx, ry, sc, dark: darkO, glow: glowO, screen: idx, still: false });
        } else {
            ph.style.transform = "translate3d(" + tx.toFixed(1) + "px," + ty.toFixed(1) + "px,0) rotateZ(" + rz.toFixed(2) +
                "deg) rotateX(" + rx.toFixed(2) + "deg) rotateY(" + ry.toFixed(2) + "deg) scale(" + sc.toFixed(4) + ")";
            dark.style.opacity = darkO.toFixed(3);
            glow.style.opacity = glowO.toFixed(3);
        }
        shadow.style.transform = "translateX(" + (tx * 0.5).toFixed(1) + "px) scale(" + (0.3 + 0.7 * land).toFixed(3) + ")";
        shadow.style.opacity = land.toFixed(3);
        sheen.style.opacity = ((1 - darkO) * land * 0.9).toFixed(3);
        head.style.opacity = seg(p, K.head[0], K.head[1]).toFixed(3);
        showIndex(idx);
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
        const arriving = arriveStart && performance.now() - arriveStart < ARRIVE_MS;
        if (onScreen && (ps !== p || arriving)) raf = requestAnimationFrame(tick);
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
        import("./phone3d.js")
            .then((m) => m.createPhone({ canvas, stage, shots: urls, reduced }))
            .then((phone) => {
                gl = phone;
                stage.classList.add("gl");
                clearMotion();
                startArrival();
            })
            .catch((e) => {
                console.warn("3D phone unavailable, using the CSS phone", e);
                startArrival();
            });
    }

    function startArrival() {
        if (arriveStart) return;
        arriveStart = performance.now();
        redraw();
        kick();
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
