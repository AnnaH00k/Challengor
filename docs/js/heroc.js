// Hero: a 3D "C" built from stacked copies of img/logo.png with CSS translateZ.
// The logo has a dark square behind the C, so we key that out once on a canvas and use the result for every layer.
// It turns slowly on its own (±12°) and turns strongly toward the mouse (up to ±48°). It never reacts to scrolling.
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

    let tx = 0, ty = 0, mx = 0, my = 0, raf = 0, visible = true;
    addEventListener("pointermove", (e) => {
        const r = box.getBoundingClientRect();
        tx = Math.max(-1, Math.min(1, (e.clientX - (r.left + r.width / 2)) / (innerWidth / 2)));
        ty = Math.max(-1, Math.min(1, (e.clientY - (r.top + r.height / 2)) / (innerHeight / 2)));
    }, { passive: true });

    function frame(now) {
        mx += (tx - mx) * 0.06;
        my += (ty - my) * 0.06;
        const idle = 12 * Math.sin((now / 1000) * (Math.PI * 2 / 10)); // one slow swing every 10 s
        rot.style.transform = "translate3d(" + (mx * 28).toFixed(1) + "px," + (my * 20).toFixed(1) + "px,0) rotateX(" +
            (6 - my * 34).toFixed(2) + "deg) rotateY(" + (idle * (1 - Math.abs(mx)) + mx * 48).toFixed(2) + "deg) rotateZ(" + (mx * -6).toFixed(2) + "deg)";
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
