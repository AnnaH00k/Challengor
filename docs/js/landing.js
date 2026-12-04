// Landing page: the depth background with the 3D hero C (flat dots and a CSS C without WebGL), the scroll story, reveal on scroll and the live demo.
import { initParticles } from "./particles.js";
import { initHeroC } from "./heroc.js";
import { initStory } from "./story.js";

const root = document.documentElement;
const reduced = matchMedia("(prefers-reduced-motion: reduce)").matches;
if (!reduced) root.classList.add("motion");

// What the hero loader waits for: the first sharp screenshot, the logo stamp and the page itself.
const decode = (src) => { const i = new Image(); i.src = src; return i.decode(); };
const loads = [
    decode("img/hd/01-today.jpg"),
    decode("img/logo-1024.png"),
    new Promise((r) => (document.readyState === "complete" ? r() : addEventListener("load", r, { once: true }))),
];
let loaded = 0;
loads.forEach((p) => p.catch(() => {}).finally(() => loaded++));

// The Three.js depth background with the 3D hero C in it. Without WebGL: the flat 2D dots and the CSS C.
let depth = null;
import("./depth3d.js")
    .then((m) => { depth = m.initDepth(reduced); return import("./portalc.js"); })
    .then((m) => m.createPortalC(depth, {
        box: document.getElementById("c3d"),
        hero: document.querySelector(".lp-hero"),
        portal: document.getElementById("portal"),
        loadProgress: () => loaded / loads.length,
        reduced,
    }))
    .then(() => root.classList.add("gl-c"))
    .catch((e) => {
        console.warn("3D hero unavailable", e);
        if (!depth) initParticles(reduced);
        initHeroC(reduced);
    });
initStory(reduced);

// Header: the logo stamp fills along its brush stroke as you scroll down the page.
const markFill = document.getElementById("mark-fill");
let markRaf = 0;
function fillMark() {
    markRaf = 0;
    const max = document.documentElement.scrollHeight - innerHeight;
    const p = max > 0 ? Math.min(1, Math.max(0, scrollY / max)) : 1;
    markFill.style.setProperty("--a", (p * 360).toFixed(1) + "deg");
}
const queueMark = () => { if (!markRaf) markRaf = requestAnimationFrame(fillMark); };
addEventListener("scroll", queueMark, { passive: true });
addEventListener("resize", queueMark);
fillMark();

// Final call: the stamp paints itself once when it comes into view.
const ctaMark = document.getElementById("cta-mark");
if ("IntersectionObserver" in window && !reduced) {
    const io = new IntersectionObserver((es) => {
        if (!es[0].isIntersecting) return;
        io.disconnect();
        const img = ctaMark.querySelector("img");
        img.decode().catch(() => {}).then(() => ctaMark.classList.add("in"));
    }, { rootMargin: "0px 0px -15% 0px" });
    io.observe(ctaMark);
} else {
    ctaMark.classList.add("in");
}

// Reveal elements as they scroll into view.
const reveals = document.querySelectorAll(".reveal");
if ("IntersectionObserver" in window && !reduced) {
    const io = new IntersectionObserver((entries) => {
        for (const e of entries) {
            if (e.isIntersecting) { e.target.classList.add("in"); io.unobserve(e.target); }
        }
    }, { rootMargin: "0px 0px -10% 0px" });
    reveals.forEach((el) => io.observe(el));
} else {
    reveals.forEach((el) => el.classList.add("in"));
}

// Live demo: the real web app (about 16 MB) loads only after a click. It renders at 390 x 844 CSS px,
// so it uses its phone layout, and is scaled down to fit the frame. Narrow screens open it full screen.
const DEMO_URL = "app/?demo";
const startBtn = document.getElementById("demo-start");
const demoScreen = document.getElementById("demo-screen");
const loading = document.getElementById("demo-loading");
const narrow = matchMedia("(max-width: 759.98px)");

function fitDemo() {
    const frame = demoScreen.querySelector("iframe");
    if (frame) frame.style.transform = "scale(" + demoScreen.clientWidth / 390 + ")";
}

startBtn.addEventListener("click", () => {
    if (narrow.matches) { location.href = DEMO_URL; return; }
    if (demoScreen.querySelector("iframe")) return;
    const frame = document.createElement("iframe");
    frame.src = DEMO_URL;
    frame.title = "Challengor live demo";
    frame.width = "390";
    frame.height = "844";
    loading.hidden = false;
    frame.addEventListener("load", () => { loading.hidden = true; demoScreen.classList.add("live"); }, { once: true });
    demoScreen.appendChild(frame);
    fitDemo();
    startBtn.disabled = true;
    startBtn.querySelector("span").textContent = "Demo running";
});
new ResizeObserver(fitDemo).observe(demoScreen);
