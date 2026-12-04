// Depth background: one fixed WebGL canvas behind the page with soft dots and bright stars spread through a deep
// space. The camera follows the mouse (strongly in the hero, lightly further down) and looks at a far point, so
// near dots shift more than far ones (real parallax). Scrolling moves the field up slowly. Still with reduced motion.
import * as THREE from "../vendor/three.module.min.js";

const BG = 0x1F2C13;

export function initDepth(reduced) {
    const canvas = document.createElement("canvas");
    canvas.className = "depth-bg";
    canvas.setAttribute("aria-hidden", "true");
    const renderer = new THREE.WebGLRenderer({ canvas, antialias: false, alpha: true, powerPreference: "low-power" });
    renderer.setClearColor(0x000000, 0);
    document.body.prepend(canvas);

    const scene = new THREE.Scene();
    scene.fog = new THREE.Fog(BG, 6, 34);
    const camera = new THREE.PerspectiveCamera(60, 1, 0.1, 60);
    camera.position.set(0, 0, 6);
    const target = new THREE.Vector3(0, 0, -14);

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

    // Two fields: many small sage dots, and a few larger warm ones closer to the camera.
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
    const sage = field(4200, 52, -34, 3, 0.085, 0xC5CDB6, 0.6);
    const stars = field(260, 26, -8, 3.5, 0.17, 0xF2F5EC, 0.85); // bright stars close by, they move the most
    const warm = field(140, 34, -16, 2, 0.16, 0xA94802, 0.5);
    group.add(sage, stars, warm);
    scene.add(group);

    let w = 0, h = 0;
    function resize() {
        w = innerWidth; h = innerHeight;
        renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 1.5));
        renderer.setSize(w, h, false);
        camera.aspect = w / h;
        camera.updateProjectionMatrix();
    }

    let mx = 0, my = 0, tmx = 0, tmy = 0, t = 0, last = 0, raf = 0;
    function draw() {
        const sy = scrollY;
        // In the hero the mouse swings the camera hard; further down it calms to a light parallax.
        const hero = 1 - Math.min(sy / innerHeight, 1);
        const amp = 1.4 + 3.6 * hero;
        camera.position.x = mx * amp;
        camera.position.y = -my * amp * 0.7;
        camera.lookAt(target);
        camera.rotation.z += mx * 0.08 * hero;
        group.position.y = sy * 0.0035;
        group.rotation.y = t * 0.01;
        warm.rotation.z = t * 0.006;
        renderer.render(scene, camera);
    }
    function frame(now) {
        const dt = Math.min(now - last, 100) / 1000;
        last = now;
        t += dt;
        const k = 1 - Math.pow(1 - 0.06, dt * 60);
        mx += (tmx - mx) * k;
        my += (tmy - my) * k;
        draw();
        raf = requestAnimationFrame(frame);
    }
    function start() {
        if (reduced || raf || document.hidden) return;
        last = performance.now();
        raf = requestAnimationFrame(frame);
    }
    function stop() { cancelAnimationFrame(raf); raf = 0; }

    addEventListener("resize", () => { resize(); draw(); });
    resize();
    draw();
    if (reduced) return;
    addEventListener("pointermove", (e) => { tmx = e.clientX / w - 0.5; tmy = e.clientY / h - 0.5; }, { passive: true });
    document.addEventListener("visibilitychange", () => (document.hidden ? stop() : start()));
    start();
}
