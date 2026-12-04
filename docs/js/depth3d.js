// Depth background: one fixed WebGL canvas behind the page with soft dots spread through a deep space.
// The browser window works like a pane of glass: the camera uses an off-axis ("window") projection and the mouse
// stands in for your head, so dots behind the glass shift with it and dots in front shift against it, while
// the glass itself (z = 0) stays put and lines up with the page. The hero C (js/portalc.js) lives in the same
// scene and calls setFly() to move the camera through its opening. Drawn once and kept still with reduced motion.
import * as THREE from "../vendor/three.module.min.js";

const BG = 0x1F2C13;
const D = 6;                                // eye to glass, in world units
const TAN = Math.tan((30 * Math.PI) / 180); // half of a 60° vertical field of view
const FLY = 14;                             // how far the camera travels through the C

const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);
const smooth = (t) => t * t * (3 - 2 * t);

export function initDepth(reduced) {
    const canvas = document.createElement("canvas");
    canvas.className = "depth-bg";
    canvas.setAttribute("aria-hidden", "true");
    const renderer = new THREE.WebGLRenderer({ canvas, antialias: true, alpha: true, powerPreference: "low-power" });
    renderer.outputColorSpace = THREE.SRGBColorSpace;
    renderer.setClearColor(0x000000, 0);
    renderer.localClippingEnabled = true; // the gallery (js/gallery3d.js) cuts its screens off at the text column
    document.body.prepend(canvas);

    const scene = new THREE.Scene();
    scene.fog = new THREE.Fog(BG, 6, 34);
    const camera = new THREE.PerspectiveCamera(60, 1, 0.1, 80);
    camera.position.set(0, 0, D);

    // A soft round dot.
    const dot = document.createElement("canvas");
    dot.width = dot.height = 64;
    const g = dot.getContext("2d");
    const grad = g.createRadialGradient(32, 32, 0, 32, 32, 32);
    grad.addColorStop(0, "rgba(255,255,255,1)");
    grad.addColorStop(0.35, "rgba(255,255,255,0.7)");
    grad.addColorStop(1, "rgba(255,255,255,0)");
    g.fillStyle = grad;
    g.fillRect(0, 0, 64, 64);
    const sprite = new THREE.CanvasTexture(dot);

    // Two fields: many small sage dots, and a few larger warm ones. They reach deep enough that the space
    // behind the C is still full after the camera has flown through it.
    function field(count, spread, zFrom, zTo, size, color, opacity) {
        const pts = new Float32Array(count * 3);
        for (let i = 0; i < count; i++) {
            pts[i * 3] = (Math.random() - 0.5) * spread;
            pts[i * 3 + 1] = (Math.random() - 0.5) * spread * 1.4;
            pts[i * 3 + 2] = zFrom + Math.random() * (zTo - zFrom);
        }
        const geo = new THREE.BufferGeometry();
        geo.setAttribute("position", new THREE.BufferAttribute(pts, 3));
        const mat = new THREE.PointsMaterial({
            color, size, map: sprite, transparent: true, opacity, depthWrite: false, sizeAttenuation: true, fog: true,
        });
        return new THREE.Points(geo, mat);
    }
    const group = new THREE.Group();
    const sage = field(2600, 46, -48, 3, 0.09, 0xC5CDB6, 0.58);
    const warm = field(120, 30, -30, 2, 0.16, 0xA94802, 0.45);
    group.add(sage, warm);
    scene.add(group);

    let w = 0, h = 0;
    function resize() {
        w = innerWidth; h = innerHeight;
        renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 1.5));
        renderer.setSize(w, h, false);
        camera.aspect = w / h;
    }

    // The glass at the start: H x W world units at z = 0, matching the viewport exactly.
    const view = () => { const H = 2 * D * TAN; return { W: H * (w / h), H, w, h }; };

    let fly = 0, aimX = 0, aimY = 0, rush = 0;
    let mx = 0, my = 0, tmx = 0, tmy = 0, t = 0, last = 0, raf = 0;
    const hooks = [];

    function place() {
        const { W, H } = view();
        const lat = smooth(clamp01(fly / 0.45)); // line up with the C's opening before going through
        const hx = mx * 1.7, hy = -my * 1.1;     // the "head", from the mouse
        camera.position.set(aimX * lat + hx, aimY * lat + hy, D - FLY * fly);
        camera.rotation.set(0, 0, 0);
        camera.updateMatrixWorld();
        // Off-axis frustum through a fixed window: the eye moves, the glass does not.
        const n = camera.near, k = n / D;
        camera.projectionMatrix.makePerspective((-W / 2 - hx) * k, (W / 2 - hx) * k, (H / 2 - hy) * k, (-H / 2 - hy) * k, n, camera.far);
        camera.projectionMatrixInverse.copy(camera.projectionMatrix).invert();
    }

    function draw(dt = 0) {
        for (const f of hooks) f(dt);
        place();
        if (!reduced) group.position.y = scrollY * 0.0035;
        group.position.z = rush * 9;
        group.rotation.y = t * 0.01;
        warm.rotation.z = t * 0.006;
        renderer.render(scene, camera);
    }
    function frame(now) {
        const dt = Math.min(now - last, 100) / 1000;
        last = now;
        t += dt;
        const k = 1 - Math.pow(1 - 0.04, dt * 60);
        mx += (tmx - mx) * k;
        my += (tmy - my) * k;
        draw(dt);
        raf = requestAnimationFrame(frame);
    }
    function start() {
        if (reduced || raf || document.hidden) return;
        last = performance.now();
        raf = requestAnimationFrame(frame);
    }
    function stop() { cancelAnimationFrame(raf); raf = 0; }

    // With reduced motion nothing animates, but the C still has to follow the page, so redraw on demand.
    let pending = 0;
    function request() {
        if (!reduced || pending) return;
        pending = requestAnimationFrame(() => { pending = 0; draw(); });
    }

    addEventListener("resize", () => { resize(); draw(); });
    resize();
    draw();
    if (reduced) {
        addEventListener("scroll", request, { passive: true });
    } else {
        addEventListener("pointermove", (e) => { tmx = e.clientX / w - 0.5; tmy = e.clientY / h - 0.5; }, { passive: true });
        document.addEventListener("visibilitychange", () => (document.hidden ? stop() : start()));
        start();
    }

    return {
        THREE, scene, sprite, view, request,
        onFrame(f) { hooks.push(f); request(); },
        // f: 0 (in front of the C) .. 1 (through it); x, y: the C's centre on the glass.
        setFly(f, x, y) { fly = f; aimX = x; aimY = y; },
        // r: 0..1, the stars rush toward the camera (the finale, js/finalec.js).
        setRush(r) { rush = r; },
        // Where the glass is now (after the fly-through it lies deeper), and the head offset. Objects that must
        // line up with the page are placed relative to this.
        glass() {
            const lat = smooth(clamp01(fly / 0.45));
            return { x: aimX * lat, y: aimY * lat, z: -FLY * fly, hx: mx * 1.7, hy: -my * 1.1, D };
        },
    };
}
