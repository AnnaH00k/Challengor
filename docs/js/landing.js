// Landing page: reveal on scroll, demo tabs, and the 3D hero on wide screens.
// Three.js is only loaded (dynamic import) on wide screens with motion allowed and WebGL available.
import { initDemos } from "./demos.js";

const root = document.documentElement;
const reducedMotion = matchMedia("(prefers-reduced-motion: reduce)");
const wide = matchMedia("(min-width: 760px)");

if (!reducedMotion.matches) root.classList.add("motion");

// Reveal elements as they scroll into view.
const reveals = document.querySelectorAll(".reveal");
if ("IntersectionObserver" in window && root.classList.contains("motion")) {
    const io = new IntersectionObserver((entries) => {
        for (const e of entries) {
            if (e.isIntersecting) { e.target.classList.add("in"); io.unobserve(e.target); }
        }
    }, { rootMargin: "0px 0px -10% 0px" });
    reveals.forEach((el) => io.observe(el));
} else {
    reveals.forEach((el) => el.classList.add("in"));
}

// Demo tabs (WAI-ARIA tabs pattern: arrow keys move between tabs).
const tabs = [...document.querySelectorAll('.try-tabs [role="tab"]')];
function selectTab(tab, focus) {
    for (const t of tabs) {
        const on = t === tab;
        t.setAttribute("aria-selected", String(on));
        t.tabIndex = on ? 0 : -1;
        document.getElementById(t.getAttribute("aria-controls")).hidden = !on;
    }
    if (focus) tab.focus();
}
tabs.forEach((t, i) => {
    t.addEventListener("click", () => selectTab(t, false));
    t.addEventListener("keydown", (e) => {
        let j = null;
        if (e.key === "ArrowRight") j = (i + 1) % tabs.length;
        else if (e.key === "ArrowLeft") j = (i - 1 + tabs.length) % tabs.length;
        else if (e.key === "Home") j = 0;
        else if (e.key === "End") j = tabs.length - 1;
        if (j !== null) { e.preventDefault(); selectTab(tabs[j], true); }
    });
});

initDemos({ reducedMotion: reducedMotion.matches });

// 3D hero.
function webglAvailable() {
    try {
        const c = document.createElement("canvas");
        return !!(window.WebGLRenderingContext && (c.getContext("webgl2") || c.getContext("webgl")));
    } catch (e) {
        return false;
    }
}

let hero = null;
let loading = false;

async function maybeStart3d() {
    const ok = wide.matches && !reducedMotion.matches;
    if (!ok) {
        if (hero) hero.setActive(false);
        root.classList.remove("has-3d");
        root.classList.add("no-3d");
        return;
    }
    if (hero) {
        hero.setActive(true);
        root.classList.remove("no-3d");
        root.classList.add("has-3d");
        return;
    }
    if (loading) return;
    if (!webglAvailable()) { root.classList.add("no-3d"); return; }
    loading = true;
    try {
        const mod = await import("./hero3d.js");
        hero = await mod.createHero({
            canvas: document.getElementById("stage-canvas"),
            stage: document.getElementById("stage"),
            steps: [...document.querySelectorAll(".step[data-shot]")],
            firstShot: "img/01-today.jpg",
        });
        root.classList.remove("no-3d");
        root.classList.add("has-3d");
    } catch (err) {
        console.warn("3D hero not available:", err);
        root.classList.add("no-3d");
    } finally {
        loading = false;
    }
}

wide.addEventListener("change", maybeStart3d);
reducedMotion.addEventListener("change", () => {
    root.classList.toggle("motion", !reducedMotion.matches);
    maybeStart3d();
});

// Start after the page has painted, so the 3D code never delays the first view.
if ("requestIdleCallback" in window) requestIdleCallback(maybeStart3d, { timeout: 1500 });
else setTimeout(maybeStart3d, 300);
