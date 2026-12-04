// Hero: a 3D "C" built from stacked copies of img/logo.png with CSS translateZ.
// The logo has a dark square behind the C, so we key that out once on a canvas and use the result for every layer.
// It turns slowly on its own (±12°). Only when the mouse comes close it tilts toward it, and it circles
// when the mouse touches it. It never reacts to scrolling.
const LAYERS = 14;
const GAP = 1.5; // px between layers

export function initHeroC(reduced) {
    const box = document.getElementById("c3d");
    if (!box) return;
    const rot = box.querySelector(".c3d-rot");
    const base = rot.querySelector("img");

    const src = new Image();
    src.src = base.getAttribute("src");
    src.decode().then(() => {
        const size = 512;
        const cv = document.createElement("canvas");
        cv.width = cv.height = size;
        const g = cv.getContext("2d");
        g.imageSmoothingQuality = "high";
        g.drawImage(src, 0, 0, size, size);
        const img = g.getImageData(0, 0, size, size);
        const p = img.data;
        // Background #1F2C13 (green 44) → transparent, sage #C5CDB6 (green 205) → opaque.
        for (let i = 0; i < p.length; i += 4) {
            let a = (p[i + 1] - 60) / (190 - 60);
            a = a < 0 ? 0 : a > 1 ? 1 : a;
            p[i] = 197; p[i + 1] = 205; p[i + 2] = 182; p[i + 3] = Math.round(a * 255);
        }
        g.putImageData(img, 0, 0);
        const url = cv.toDataURL("image/png");
        const frag = document.createDocumentFragment();
        for (let i = 0; i < LAYERS; i++) {
            const el = document.createElement("img");
            el.src = url;
            el.alt = "";
            const k = i / (LAYERS - 1); // 0 = back, 1 = front
            el.style.transform = "translateZ(" + ((i - (LAYERS - 1) / 2) * GAP).toFixed(2) + "px)";
            if (i < LAYERS - 1) el.style.filter = "brightness(" + (0.32 + 0.45 * k).toFixed(2) + ")";
            frag.appendChild(el);
        }
        rot.replaceChildren(frag);
        box.classList.add("ready");
    }).catch(() => box.classList.add("flat")); // keep the flat icon

    if (reduced) return;

    // When the mouse touches the C (a circle around its centre), it starts circling around its vertical axis.
    // It speeds up while the mouse stays on it; after the mouse leaves it slows down and settles facing front.
    const SPEED = 240; // degrees per second at full spin
    let tx = 0, ty = 0, mx = 0, my = 0, raf = 0, visible = true, last = 0;
    let over = false, spin = 0, vel = 0;
    addEventListener("pointermove", (e) => {
        const r = box.getBoundingClientRect();
        const cx = r.left + r.width / 2, cy = r.top + r.height / 2;
        const dx = e.clientX - cx, dy = e.clientY - cy, d = Math.hypot(dx, dy);
        // Only near the C: full tilt within its own size, fading out to nothing at 1.4× its width away.
        const near = Math.max(0, Math.min(1, (r.width * 1.4 - d) / (r.width * 0.9)));
        tx = Math.max(-1, Math.min(1, dx / (r.width * 0.6))) * near;
        ty = Math.max(-1, Math.min(1, dy / (r.width * 0.6))) * near;
        over = d < r.width * 0.46;
    }, { passive: true });
    document.addEventListener("pointerleave", () => { over = false; tx = ty = 0; });

    function frame(now) {
        const dt = Math.min(now - (last || now), 50) / 1000;
        last = now;
        mx += (tx - mx) * 0.06;
        my += (ty - my) * 0.06;
        if (over) {
            vel += (SPEED - vel) * Math.min(1, dt * 2.5);
        } else if (vel > 0) {
            // Coast down, then ease into the next full turn so it ends facing front.
            const rest = (360 - (spin % 360)) % 360;
            vel = Math.max(Math.min(vel * (1 - dt * 1.2), rest * 2.2 + 8), 0);
            if (rest < 0.5 && vel < 12) { vel = 0; spin = Math.round(spin / 360) * 360; }
        }
        spin += vel * dt;
        const idle = 12 * Math.sin((now / 1000) * (Math.PI * 2 / 10)); // one slow swing every 10 s
        rot.style.transform = "rotateX(" + (6 - my * 22).toFixed(2) + "deg) rotateY(" + (idle + mx * 28 + spin).toFixed(2) + "deg)";
        raf = requestAnimationFrame(frame);
    }
    function sync() {
        const on = visible && !document.hidden;
        if (on && !raf) raf = requestAnimationFrame(frame);
        if (!on && raf) { cancelAnimationFrame(raf); raf = 0; }
    }
    new IntersectionObserver((es) => { visible = es[0].isIntersecting; sync(); }).observe(box);
    document.addEventListener("visibilitychange", sync);
}
