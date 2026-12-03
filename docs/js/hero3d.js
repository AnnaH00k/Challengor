// 3D hero: an extruded brush-stroke "C" (like img/logo.png), a floating phone that shows a screenshot,
// and a soft particle field. Loaded by landing.js only on wide screens with motion allowed.
import * as THREE from "../vendor/three.module.min.js";

const SAGE = 0xC5CDB6;
const FOREST = 0x1F2C13;
const RUST = 0xA94802;

function roundedRect(w, h, r) {
    const s = new THREE.Shape();
    const x = -w / 2, y = -h / 2;
    s.moveTo(x + r, y);
    s.lineTo(x + w - r, y);
    s.quadraticCurveTo(x + w, y, x + w, y + r);
    s.lineTo(x + w, y + h - r);
    s.quadraticCurveTo(x + w, y + h, x + w - r, y + h);
    s.lineTo(x + r, y + h);
    s.quadraticCurveTo(x, y + h, x, y + h - r);
    s.lineTo(x, y + r);
    s.quadraticCurveTo(x, y, x + r, y);
    return s;
}

// The logo is an open ring drawn with a dry brush: it starts at the right, runs anticlockwise over
// the top and around the left, and thins out towards its end at the lower right.
function brushC() {
    const a0 = THREE.MathUtils.degToRad(8);
    const a1 = THREE.MathUtils.degToRad(306);
    const n = 140;
    let seed = 7;
    const rnd = () => ((seed = (seed * 16807) % 2147483647) / 2147483647);
    const outer = [], inner = [];
    for (let i = 0; i <= n; i++) {
        const t = i / n;
        const a = a0 + (a1 - a0) * t;
        let w = 0.36;
        if (t > 0.72) w *= 1 - 0.7 * Math.pow((t - 0.72) / 0.28, 1.3);
        if (t < 0.04) w *= 0.85 + 0.15 * (t / 0.04);
        const rough = t < 0.05 || t > 0.9 ? 0.06 : 0.012;
        const ro = 1 + w / 2 + (rnd() - 0.5) * rough;
        const ri = 1 - w / 2 + (rnd() - 0.5) * rough;
        outer.push(new THREE.Vector2(Math.cos(a) * ro, Math.sin(a) * ro));
        inner.push(new THREE.Vector2(Math.cos(a) * ri, Math.sin(a) * ri));
    }
    const shape = new THREE.Shape(outer.concat(inner.reverse()));
    const geo = new THREE.ExtrudeGeometry(shape, {
        depth: 0.22, bevelEnabled: true, bevelThickness: 0.035, bevelSize: 0.025, bevelSegments: 2, curveSegments: 4,
    });
    geo.center();
    return geo;
}

function screenGeometry(w, h, r) {
    const geo = new THREE.ShapeGeometry(roundedRect(w, h, r), 8);
    const pos = geo.attributes.position, uv = geo.attributes.uv;
    for (let i = 0; i < pos.count; i++) uv.setXY(i, pos.getX(i) / w + 0.5, pos.getY(i) / h + 0.5);
    return geo;
}

export async function createHero({ canvas, stage, steps, firstShot }) {
    const renderer = new THREE.WebGLRenderer({ canvas, antialias: true, alpha: true, powerPreference: "low-power" });
    renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
    renderer.outputColorSpace = THREE.SRGBColorSpace;

    const scene = new THREE.Scene();
    const camera = new THREE.PerspectiveCamera(35, 1, 0.1, 60);
    camera.position.set(0, 0, 8);

    scene.add(new THREE.AmbientLight(0xffffff, 0.7));
    const key = new THREE.DirectionalLight(0xffffff, 2.4);
    key.position.set(3, 4, 6);
    scene.add(key);
    const warm = new THREE.PointLight(RUST, 1.6, 0, 0);
    warm.position.set(-4, -3, 3);
    scene.add(warm);

    // The C.
    const cMat = new THREE.MeshStandardMaterial({ color: SAGE, roughness: 0.75, metalness: 0.05, transparent: true });
    const logo = new THREE.Mesh(brushC(), cMat);
    logo.scale.setScalar(1.3);
    scene.add(logo);

    // The phone.
    const phone = new THREE.Group();
    const bodyGeo = new THREE.ExtrudeGeometry(roundedRect(1.3, 2.62, 0.2), {
        depth: 0.1, bevelEnabled: true, bevelThickness: 0.03, bevelSize: 0.03, bevelSegments: 3, curveSegments: 10,
    });
    bodyGeo.center();
    const body = new THREE.Mesh(bodyGeo, new THREE.MeshStandardMaterial({ color: 0x0b1207, roughness: 0.35, metalness: 0.6 }));
    phone.add(body);

    const loader = new THREE.TextureLoader();
    const cache = new Map();
    const load = (src) => {
        if (!cache.has(src)) {
            cache.set(src, new Promise((resolve, reject) => loader.load(src, (tex) => {
                tex.colorSpace = THREE.SRGBColorSpace;
                tex.anisotropy = Math.min(8, renderer.capabilities.getMaxAnisotropy());
                resolve(tex);
            }, undefined, reject)));
        }
        return cache.get(src);
    };

    const sGeo = screenGeometry(1.18, 2.36, 0.14);
    const screenA = new THREE.Mesh(sGeo, new THREE.MeshBasicMaterial({ color: 0xffffff }));
    const screenB = new THREE.Mesh(sGeo, new THREE.MeshBasicMaterial({ color: 0xffffff, transparent: true, opacity: 0 }));
    screenA.position.z = 0.082;
    screenB.position.z = 0.084;
    screenA.material.map = await load(firstShot);
    screenA.material.needsUpdate = true;
    phone.add(screenA, screenB);
    scene.add(phone);

    // Particles.
    const count = 700;
    const pts = new Float32Array(count * 3);
    for (let i = 0; i < count; i++) {
        pts[i * 3] = (Math.random() - 0.5) * 18;
        pts[i * 3 + 1] = (Math.random() - 0.5) * 12;
        pts[i * 3 + 2] = -7 + Math.random() * 8;
    }
    const pGeo = new THREE.BufferGeometry();
    pGeo.setAttribute("position", new THREE.BufferAttribute(pts, 3));
    const particles = new THREE.Points(pGeo, new THREE.PointsMaterial({
        color: SAGE, size: 0.035, transparent: true, opacity: 0.5, depthWrite: false,
    }));
    scene.add(particles);

    // Screen swaps.
    let current = firstShot, fade = 1, wobble = 0;
    async function show(src) {
        if (src === current) return;
        current = src;
        const tex = await load(src);
        if (src !== current) return;
        screenB.material.map = tex;
        screenB.material.needsUpdate = true;
        fade = 0;
        wobble = 1;
    }
    steps.forEach((s) => load(s.dataset.shot).catch(() => {}));

    const hero = stage.querySelector(".lp-hero");
    const stepIo = new IntersectionObserver((entries) => {
        for (const e of entries) if (e.isIntersecting) show(e.target.dataset.shot);
    }, { rootMargin: "-45% 0px -45% 0px" });
    steps.forEach((s) => stepIo.observe(s));
    new IntersectionObserver((entries) => {
        if (entries[0].isIntersecting) show(firstShot);
    }, { rootMargin: "-45% 0px -45% 0px" }).observe(hero);

    // Input.
    let mx = 0, my = 0, tx = 0, ty = 0;
    addEventListener("pointermove", (e) => {
        tx = (e.clientX / innerWidth) * 2 - 1;
        ty = (e.clientY / innerHeight) * 2 - 1;
    }, { passive: true });

    function resize() {
        const w = canvas.clientWidth, h = canvas.clientHeight;
        if (!w || !h) return;
        renderer.setSize(w, h, false);
        camera.aspect = w / h;
        camera.updateProjectionMatrix();
    }
    addEventListener("resize", resize);
    resize();

    // Render loop, paused when the stage is off screen or the tab is hidden.
    let active = true, onScreen = true, raf = 0, last = performance.now(), time = 0;
    const running = () => active && onScreen && !document.hidden;
    function frame(now) {
        raf = 0;
        if (!running()) return;
        const dt = Math.min((now - last) / 1000, 0.05);
        last = now;
        time += dt;

        mx += (tx - mx) * 0.06;
        my += (ty - my) * 0.06;
        const sy = scrollY;
        const p = Math.min(Math.max(sy / Math.max(hero.offsetHeight, 1), 0), 1);
        const viewW = 2 * Math.tan(THREE.MathUtils.degToRad(camera.fov / 2)) * camera.position.z * camera.aspect;
        const baseX = viewW * 0.24;

        if (fade < 1) {
            fade = Math.min(fade + dt * 2.5, 1);
            screenB.material.opacity = fade;
            if (fade === 1) {
                screenA.material.map = screenB.material.map;
                screenA.material.needsUpdate = true;
                screenB.material.opacity = 0;
            }
        }
        wobble = Math.max(wobble - dt * 1.6, 0);

        phone.position.set(baseX, Math.sin(time * 0.9) * 0.06 - 0.05, 0.4);
        phone.rotation.set(
            my * 0.16 + Math.sin(time * 0.6) * 0.02,
            -0.32 + mx * 0.32 + Math.sin(sy * 0.0016) * 0.14 + Math.sin(wobble * Math.PI) * 0.35,
            0.03,
        );

        logo.position.set(baseX - 0.2 + p * 0.5, 0.3 + p * 1.6, -2.2 - p * 2.2);
        logo.rotation.set(my * 0.25 + p * 0.15, mx * 0.35 + p * 0.3, sy * 0.0007 + Math.sin(time * 0.4) * 0.03);
        cMat.opacity = 1 - p * 0.75;

        particles.rotation.y = time * 0.015 + mx * 0.05;
        particles.position.y = sy * 0.0012;

        renderer.render(scene, camera);
        raf = requestAnimationFrame(frame);
    }
    function kick() {
        if (running() && !raf) {
            last = performance.now();
            raf = requestAnimationFrame(frame);
        }
    }
    new IntersectionObserver((entries) => { onScreen = entries[0].isIntersecting; kick(); }).observe(stage);
    document.addEventListener("visibilitychange", kick);

    resize();
    kick();

    return {
        setActive(on) {
            active = on;
            if (on) { resize(); kick(); }
        },
    };
}
