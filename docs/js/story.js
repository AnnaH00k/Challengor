// Feature story played by scrolling (wide screens). The phone's whole pose is a pure function of the story
// progress p (0..1): eased keyframes for arrive → light up → 4 turns → finale. p itself is smoothed toward the
// scroll position each frame, so the phone never shakes. No randomness, no sin(scroll).
// Reduced motion: the phone stands still and the screens crossfade. Narrow screens: inline phones fly in.
const HEADER = 64; // sticky site header height
const NAMES = ["Today", "Calendar", "Tracker", "Journey", "Explore"];

const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);
const seg = (p, a, b) => clamp01((p - a) / (b - a));
const lerp = (a, b, t) => a + (b - a) * t;
const bell = (t) => 4 * t * (1 - t);
const easeOutCubic = (t) => 1 - (1 - t) ** 3;
const easeInCubic = (t) => t * t * t;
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
    const shots = [...screen.querySelectorAll("img:not(.ph-final)")];
    const finalImg = $(".ph-final");
    const dark = $(".ph-dark");
    const glow = $(".ph-glow");
    const shadow = $(".floor-shadow");
    const sheen = $(".floor-sheen");
    const head = $(".stage-head");
    const label = $(".stage-label");
    const num = document.getElementById("stage-num");
    const name = document.getElementById("stage-name");
    const dots = [...story.querySelectorAll(".stage-dots i")];
    const endEl = $(".story-end");
    const zoom = document.getElementById("zoom");
    const zbg = zoom.querySelector(".zoom-bg");
    const zimg = zoom.querySelector(".zoom-img");

    let mode = "";
    let K = null;
    let start = 0, end = 1, vw = 0, vh = 0, sw = 0, sh = 0;
    let ps = 0, last = 0, raf = 0, onScreen = false, shown = -1, zoomShown = false;

    const docTop = (el) => el.getBoundingClientRect().top + scrollY;
    const progress = () => clamp01((scrollY - start) / (end - start));

    function measure() {
        vw = innerWidth; vh = innerHeight;
        const top = docTop(story);
        start = top - 0.6 * vh;
        end = top + story.offsetHeight - 0.5 * vh;
        const P = (y) => (y - start) / (end - start);
        K = {
            arrive: [0, P(top)],
            light: [P(top), P(top + 0.28 * vh)],
            // Turn i is centred on the moment the top of step i+1 crosses the middle of the viewport.
            turns: steps.slice(1).map((s) => {
                const b = docTop(s) - 0.5 * vh;
                return [P(b - 0.3 * vh), P(b + 0.3 * vh)];
            }),
            fin: P(docTop(endEl) - 0.5 * vh),
        };
        sw = stage.clientWidth; sh = stage.clientHeight;
        zimg.style.width = (vh - HEADER) / 2 + "px";
        zimg.style.height = vh - HEADER + "px";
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

    function setZoom(on) {
        if (on === zoomShown) return;
        zoomShown = on;
        zoom.style.visibility = on ? "visible" : "hidden";
    }

    function renderStill(p) {
        showIndex(turnIndex(p));
    }

    function render(p) {
        // Read first (the screen's on-screen box for the finale), then write.
        const f = seg(p, K.fin, 1);
        const zoomOn = f > 0.2 && f < 0.95;
        const r0 = zoomOn ? screen.getBoundingClientRect() : null;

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

        // 2. Light up: dark screen → glow → Today.
        const l = seg(p, K.light[0], K.light[1]);
        let darkO = 1 - easeInOutCubic(seg(l, 0.3, 1));
        let glowO = l < 0.5 ? bell(l) : Math.max(bell(l), 0.25);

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

        // 4. Finale: tip toward the viewer and switch to Today, the screen grows out (zoom), the empty phone flies off.
        const tip = easeInOutCubic(seg(f, 0, 0.2));
        rx -= 14 * tip;
        sc *= 1 + 0.05 * tip;
        const off = easeInCubic(seg(f, 0.58, 0.8));
        ty -= off * sh * 1.4;
        rz -= 12 * off;
        darkO = Math.max(darkO, seg(f, 0.5, 0.58));
        glowO *= 1 - seg(f, 0.45, 0.58);

        ph.style.transform = "translate3d(" + tx.toFixed(1) + "px," + ty.toFixed(1) + "px,0) rotateZ(" + rz.toFixed(2) +
            "deg) rotateX(" + rx.toFixed(2) + "deg) rotateY(" + ry.toFixed(2) + "deg) scale(" + sc.toFixed(4) + ")";
        dark.style.opacity = darkO.toFixed(3);
        glow.style.opacity = glowO.toFixed(3);
        finalImg.style.opacity = tip.toFixed(3);
        shadow.style.transform = "translateX(" + (tx * 0.5).toFixed(1) + "px) scale(" + (0.3 + 0.7 * land * (1 - off)).toFixed(3) + ")";
        shadow.style.opacity = (land * (1 - off)).toFixed(3);
        sheen.style.opacity = ((1 - darkO) * land * 0.9).toFixed(3);
        head.style.opacity = (seg(l, 0, 0.6) * (1 - seg(f, 0, 0.15))).toFixed(3);
        showIndex(turnIndex(p));

        // The zoom copy: from the phone screen's box to the whole viewport, corners going to 0.
        setZoom(zoomOn);
        if (zoomOn) {
            const z = easeInOutCubic(seg(f, 0.2, 0.5));
            const x = lerp(r0.left, 0, z), y = lerp(r0.top, 0, z);
            const w = lerp(r0.width, vw, z), h = lerp(r0.height, vh, z);
            const rad = lerp(r0.width * 0.07, 0, z);
            const sx = w / vw, sy = h / vh;
            zbg.style.transform = "translate(" + x.toFixed(1) + "px," + y.toFixed(1) + "px) scale(" + sx.toFixed(4) + "," + sy.toFixed(4) + ")";
            zbg.style.borderRadius = (rad / sx).toFixed(1) + "px / " + (rad / sy).toFixed(1) + "px";
            // The image ends whole, full height below the header, centred.
            const ih = lerp(r0.height, vh - HEADER, z), s = ih / (vh - HEADER);
            const ix = lerp(r0.left + r0.width / 2, vw / 2, z) - ih / 4;
            const iy = lerp(r0.top, HEADER, z);
            zimg.style.transform = "translate(" + ix.toFixed(1) + "px," + iy.toFixed(1) + "px) scale(" + s.toFixed(4) + ")";
            zimg.style.borderRadius = (rad / s).toFixed(1) + "px";
            zoom.style.opacity = (1 - seg(f, 0.7, 0.92)).toFixed(3);
        }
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
        [dark, glow, finalImg, shadow, sheen, head].forEach((el) => { el.style.opacity = ""; el.style.transform = ""; });
        setZoom(false);
    }

    function setMode() {
        const m = !wide.matches ? "narrow" : reduced ? "still" : "motion";
        if (m === mode) return;
        mode = m;
        root.classList.toggle("story-on", m !== "narrow");
        root.classList.toggle("still", m === "still");
        cancelAnimationFrame(raf); raf = 0;
        clearMotion();
        if (m === "narrow") return;
        measure();
        ps = progress();
        shown = -1;
        if (m === "still") renderStill(ps); else render(ps);
    }

    // Narrow screens: each inline phone flies in once when it scrolls into view.
    const flyIo = new IntersectionObserver((es) => {
        for (const e of es) if (e.isIntersecting) { e.target.classList.add("in"); flyIo.unobserve(e.target); }
    }, { rootMargin: "0px 0px -12% 0px" });
    story.querySelectorAll(".step-shot").forEach((el) => flyIo.observe(el));

    new IntersectionObserver((es) => {
        onScreen = es[0].isIntersecting;
        if (onScreen) kick();
        else if (mode === "motion" && K) { ps = progress(); render(ps); setZoom(false); }
    }).observe(story);

    addEventListener("scroll", kick, { passive: true });
    let resizeRaf = 0;
    const remeasure = () => {
        if (resizeRaf) return;
        resizeRaf = requestAnimationFrame(() => {
            resizeRaf = 0;
            if (mode === "narrow" || !mode) return;
            measure(); kick();
        });
    };
    addEventListener("resize", remeasure);
    new ResizeObserver(remeasure).observe(story);
    wide.addEventListener("change", setMode);
    setMode();
}
