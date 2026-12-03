// Background dots: one fixed canvas behind the page, 3 depth layers of sage dots that drift slowly
// and shift a little with the mouse and the scroll. Static with reduced motion.
export function initParticles(reduced) {
    const c = document.createElement("canvas");
    c.className = "dots-bg";
    c.setAttribute("aria-hidden", "true");
    document.body.prepend(c);
    const g = c.getContext("2d");
    if (!g) return;

    // r: radius, a: opacity, n: dots per 100k px², v: drift px/s, m: mouse shift px, s: scroll factor
    const layers = [
        { r: 0.7, a: 0.22, n: 7, v: 4, m: 4, s: 0.03 },
        { r: 1.1, a: 0.32, n: 4, v: 7, m: 10, s: 0.07 },
        { r: 1.7, a: 0.42, n: 1.6, v: 11, m: 20, s: 0.14 },
    ];
    let w = 0, h = 0, dpr = 1, raf = 0, last = 0, t = 0;
    let mx = 0, my = 0, tx = 0, ty = 0;

    function resize() {
        dpr = Math.min(window.devicePixelRatio || 1, 2);
        w = innerWidth; h = innerHeight;
        c.width = Math.round(w * dpr); c.height = Math.round(h * dpr);
        const area = (w * h) / 1e5;
        for (const L of layers) {
            const n = Math.min(Math.round(area * L.n), 400);
            L.dots = [];
            for (let i = 0; i < n; i++) {
                const ang = Math.random() * Math.PI * 2;
                L.dots.push({ x: Math.random() * w, y: Math.random() * h, vx: Math.cos(ang) * L.v, vy: Math.sin(ang) * L.v * 0.6 - L.v * 0.4 });
            }
        }
        draw();
    }

    function wrap(v, size) { return ((v % size) + size) % size; }

    function draw() {
        g.setTransform(dpr, 0, 0, dpr, 0, 0);
        g.clearRect(0, 0, w, h);
        const sy = scrollY;
        for (const L of layers) {
            g.fillStyle = "rgba(197,205,182," + L.a + ")";
            g.beginPath();
            const ox = mx * L.m, oy = my * L.m - sy * L.s;
            for (const d of L.dots) {
                const x = wrap(d.x + d.vx * t + ox, w + 20) - 10;
                const y = wrap(d.y + d.vy * t + oy, h + 20) - 10;
                g.moveTo(x + L.r, y);
                g.arc(x, y, L.r, 0, Math.PI * 2);
            }
            g.fill();
        }
    }

    function frame(now) {
        const dt = Math.min(now - last, 100) / 1000;
        last = now;
        t += dt;
        mx += (tx - mx) * 0.05; my += (ty - my) * 0.05;
        draw();
        raf = requestAnimationFrame(frame);
    }
    function start() {
        if (reduced || raf || document.hidden) return;
        last = performance.now();
        raf = requestAnimationFrame(frame);
    }
    function stop() { cancelAnimationFrame(raf); raf = 0; }

    addEventListener("resize", resize);
    resize();
    if (reduced) return;
    addEventListener("pointermove", (e) => { tx = e.clientX / w - 0.5; ty = e.clientY / h - 0.5; }, { passive: true });
    document.addEventListener("visibilitychange", () => (document.hidden ? stop() : start()));
    start();
}
