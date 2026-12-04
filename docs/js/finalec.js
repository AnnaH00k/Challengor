// The way out, the bookend of the hero: the last section is pinned for a while (wide screens, motion allowed). As
// you scroll into it, the stars rush toward you and a second stamp C flies in from deep in the scene, turning like
// the loader and drawing its stroke, and lands on the glass around the final call. Then the heading and buttons
// fade in inside its ring, clear of the stroke. Everything is a function of the scroll progress, so scrolling
// back plays it in reverse. Otherwise (phones, reduced motion, no WebGL) the small CSS stamp paints itself once.
import { buildStamp, SIZE } from "./stamp3d.js?v=20261204c";

const SAGE = 0xC5CDB6;
const DEG = Math.PI / 180;
const TAU = Math.PI * 2;
const HEADER = 64;
const FAR = 16; // how deep the C starts, in world units behind the glass

const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);
const seg = (p, a, b) => clamp01((p - a) / (b - a));
const easeOutCubic = (t) => 1 - (1 - t) ** 3;
const smooth = (t) => t * t * (3 - 2 * t);

export async function createFinaleC(depth, { section, pin, box, body, reduced }) {
    const { THREE, scene } = depth;
    const root = document.documentElement;
    const fits = matchMedia("(min-width: 760px) and (min-height: 560px)");

    const { group: stamp, uniforms } = await buildStamp(THREE);
    stamp.scale.z = 0.3; // much bigger than the hero C, so a thinner stack keeps its edge clean
    const turn = new THREE.Group();
    turn.add(stamp);
    const tilt = new THREE.Group();
    tilt.add(turn);
    const halo = new THREE.Sprite(new THREE.SpriteMaterial({ map: depth.sprite, color: SAGE, transparent: true, opacity: 0, depthWrite: false, fog: false }));
    halo.scale.setScalar(SIZE * 1.7);
    halo.position.z = -0.4;
    const pivot = new THREE.Group();
    pivot.add(halo, tilt);
    pivot.visible = false;
    scene.add(pivot);

    let on = false;
    function setOn() {
        const v = !reduced && fits.matches;
        if (v === on) return;
        on = v;
        root.classList.toggle("finale-on", v);
        if (!v) { body.removeAttribute("style"); pivot.visible = false; depth.setRush(0); }
        dispatchEvent(new Event("resize"));
    }
    fits.addEventListener("change", setOn);
    setOn();

    let tx = 0, ty = 0, mx = 0, my = 0;
    addEventListener("pointermove", (e) => { tx = e.clientX / innerWidth - 0.5; ty = e.clientY / innerHeight - 0.5; }, { passive: true });

    let fs = -1, shownIn = -1;
    depth.onFrame((dt) => {
        if (!on) return;
        const { W, H, w, h } = depth.view();
        const r = section.getBoundingClientRect();
        if (r.top >= h) {
            if (pivot.visible) { pivot.visible = false; depth.setRush(0); }
            fs = 0;
            if (shownIn !== 0) { shownIn = 0; body.style.setProperty("--in", "0"); body.style.pointerEvents = "none"; }
            return;
        }

        // 0 when the section's top enters the window, 1 a little after it has been pinned.
        const travel = section.offsetHeight - pin.offsetHeight;
        const f = clamp01((h - r.top) / (h - HEADER + travel * 0.8));
        const k = 1 - Math.pow(1 - 0.12, dt * 60);
        fs = fs < 0 || !dt ? f : fs + (f - fs) * k;
        if (Math.abs(f - fs) < 1e-4) fs = f;

        const fly = easeOutCubic(seg(fs, 0, 0.72)); // 0 far away .. 1 landed on the glass
        const g = depth.glass();
        const b = box.getBoundingClientRect();
        const x = ((b.left + b.width / 2) / w - 0.5) * W;
        const y = -((b.top + b.height / 2) / h - 0.5) * H;
        pivot.visible = true;
        // Far away it stays on the line from the eye to its landing spot, so it always rises out of the section
        // (never over the text above) and only grows as it comes closer.
        const dz = FAR * (1 - fly), u = (g.D + dz) / g.D;
        pivot.position.set(g.x + g.hx + (x - g.hx) * u, g.y + g.hy + (y - g.hy) * u, g.z - dz);
        pivot.scale.setScalar((b.width * (H / h)) / SIZE);

        // Turning like the loader while it comes, one and a half turns that end exactly in the logo pose.
        turn.rotation.z = -(1 - fly) * TAU * 1.5;
        mx += (tx - mx) * Math.min(1, dt * 3);
        my += (ty - my) * Math.min(1, dt * 3);
        tilt.rotation.set((1 - fly) * 35 * DEG - my * 8 * DEG * fly, mx * 10 * DEG * fly, 0);
        uniforms.reveal.value = smooth(seg(fs, 0.04, 0.62));
        uniforms.glow.value = 0.55 * (1 - fly);
        halo.material.opacity = 0.14 * fly;
        depth.setRush(smooth(seg(fs, 0, 0.72)));

        // The text comes once the ring is around it.
        const tin = Math.round(smooth(seg(fs, 0.74, 0.94)) * 1000) / 1000;
        if (tin !== shownIn) {
            shownIn = tin;
            body.style.setProperty("--in", String(tin));
            body.style.pointerEvents = tin > 0.5 ? "" : "none"; // no clicks on half-faded buttons
        }
    });
}
