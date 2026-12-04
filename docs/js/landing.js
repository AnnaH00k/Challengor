// Landing page: the depth background (flat dots without WebGL), the 3D C in the hero, the scroll story, reveal on scroll and the live demo.
import { initParticles } from "./particles.js";
import { initHeroC } from "./heroc.js";
import { initStory } from "./story.js";

const root = document.documentElement;
const reduced = matchMedia("(prefers-reduced-motion: reduce)").matches;
if (!reduced) root.classList.add("motion");

// The Three.js depth background; the flat 2D dots if WebGL or the module is not available.
import("./depth3d.js").then((m) => m.initDepth(reduced)).catch(() => initParticles(reduced));
initHeroC(reduced);
initStory(reduced);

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
