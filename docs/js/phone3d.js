// The real 3D phone for the feature story: a rounded body with a metal frame, a glass back with the logo and a
// camera bump, and a screen showing the full 1080 x 2160 screenshots. js/story.js sets its pose from the scroll
// (pose()); this module adds a smoothed tilt toward the mouse and draws it into the stage's canvas.
// pose.spin turns the phone around its own screen axis (after the tilt), so it can spin while lying back.
// pose.blend = { a, b, t } crossfades screen a into screen b (t 0..1) as a pure function of the scroll.
// The pose uses the CSS phone's px units, so the 3D phone sits exactly where the CSS phone would.
import * as THREE from "../vendor/three.module.min.js";

const SAGE = 0xC5CDB6;
const RUST = 0xA94802;
const DEG = Math.PI / 180;
const PERSPECTIVE = 1500; // px, like the stage's CSS perspective

// Model units: the screen is 1 wide and 2 high, like the screenshots. Bezels match the CSS phone.
const SW = 1, SH = 2, BZ = 0.042, BT = 0.09;
const PW = SW + 2 * BZ, PH = SH + BT + BZ;
const R = 0.16, SR = 0.07;
const D = 0.075; // thickness without bevel
const BEV = 0.018;
const FRONT = D / 2 + BEV;

function roundedRect(w, h, r, cx = 0, cy = 0) {
    const s = new THREE.Shape();
    const x = cx - w / 2, y = cy - h / 2;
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

// A flat rounded rectangle whose UVs cover it 0..1, so an image fills it whole.
function plane(w, h, r) {
    const geo = new THREE.ShapeGeometry(roundedRect(w, h, r), 12);
    const pos = geo.attributes.position, uv = geo.attributes.uv;
    for (let i = 0; i < pos.count; i++) uv.setXY(i, pos.getX(i) / w + 0.5, pos.getY(i) / h + 0.5);
    return geo;
}

function canvasTexture(w, h, draw) {
    const c = document.createElement("canvas");
    c.width = w; c.height = h;
    draw(c.getContext("2d"), w, h);
    const tex = new THREE.CanvasTexture(c);
    tex.colorSpace = THREE.SRGBColorSpace;
    return tex;
}

// The logo has a dark square behind the C: key it out so only the sage brush stroke stays.
async function keyedLogo() {
    const img = new Image();
    img.src = "img/logo.png";
    await img.decode();
    const size = 256;
    const c = document.createElement("canvas");
    c.width = c.height = size;
    const g = c.getContext("2d");
    g.drawImage(img, 0, 0, size, size);
    const data = g.getImageData(0, 0, size, size);
    const p = data.data;
    for (let i = 0; i < p.length; i += 4) {
        let a = (p[i + 1] - 60) / (190 - 60);
        a = a < 0 ? 0 : a > 1 ? 1 : a;
        p[i] = 197; p[i + 1] = 205; p[i + 2] = 182; p[i + 3] = Math.round(a * 255);
    }
    g.putImageData(data, 0, 0);
    return c;
}

export async function createPhone({ canvas, stage, shots, reduced }) {
    const renderer = new THREE.WebGLRenderer({ canvas, antialias: true, alpha: true, powerPreference: "high-performance" });
    renderer.outputColorSpace = THREE.SRGBColorSpace;
    renderer.setClearColor(0x000000, 0);

    const scene = new THREE.Scene();
    const camera = new THREE.PerspectiveCamera(30, 1, 0.1, 100);

    scene.add(new THREE.HemisphereLight(0xe8eedd, 0x0b1207, 1.1));
    const key = new THREE.DirectionalLight(0xffffff, 2.6);
    key.position.set(-3, 4, 5);
    scene.add(key);
    const rim = new THREE.DirectionalLight(SAGE, 1.8);
    rim.position.set(4, 1, -3);
    scene.add(rim);
    const warm = new THREE.PointLight(RUST, 4, 0, 0);
    warm.position.set(3, -3, 2.5);
    scene.add(warm);

    // Body: front and back caps are dark glass, the sides a satin metal frame.
    const rig = new THREE.Group();
    rig.rotation.order = "ZXY"; // the same order as the CSS transform rotateZ() rotateX() rotateY()
    const phone = new THREE.Group(); // inside the rig: only pose.spin, around its own screen axis
    rig.add(phone);
    const bodyGeo = new THREE.ExtrudeGeometry(roundedRect(PW - 2 * BEV, PH - 2 * BEV, R - BEV), {
        depth: D, bevelEnabled: true, bevelThickness: BEV, bevelSize: BEV, bevelSegments: 4, curveSegments: 16,
    });
    bodyGeo.translate(0, 0, -D / 2);
    const glass = new THREE.MeshStandardMaterial({ color: 0x0c140a, roughness: 0.18, metalness: 0.2 });
    const metal = new THREE.MeshStandardMaterial({ color: 0x4a5c3a, roughness: 0.32, metalness: 0.75 });
    phone.add(new THREE.Mesh(bodyGeo, [glass, metal]));

    // Side buttons on the right edge.
    const btnMat = new THREE.MeshStandardMaterial({ color: 0x55683f, roughness: 0.3, metalness: 0.8 });
    for (const [y, h] of [[0.55, 0.32], [0.12, 0.2]]) {
        const b = new THREE.Mesh(new THREE.BoxGeometry(0.02, h, D * 0.55), btnMat);
        b.position.set(PW / 2 + 0.006, y, 0);
        phone.add(b);
    }

    // Screen: two layers so a swap can crossfade (the dive and lay-flat moves, and reduced motion).
    const loader = new THREE.TextureLoader();
    const maxAniso = renderer.capabilities.getMaxAnisotropy();
    const textures = shots.map((src) => new Promise((resolve, reject) => loader.load(src, (tex) => {
        tex.colorSpace = THREE.SRGBColorSpace;
        tex.anisotropy = Math.min(16, maxAniso);
        tex.minFilter = THREE.LinearMipmapLinearFilter;
        resolve(tex);
    }, undefined, reject)));
    const screenGeo = plane(SW, SH, SR);
    const screenY = (BZ - BT) / 2;
    const screenA = new THREE.Mesh(screenGeo, new THREE.MeshBasicMaterial({ color: 0xffffff, toneMapped: false }));
    const screenB = new THREE.Mesh(screenGeo, new THREE.MeshBasicMaterial({ color: 0xffffff, transparent: true, opacity: 0, toneMapped: false }));
    screenA.position.set(0, screenY, FRONT + 0.001);
    screenB.position.set(0, screenY, FRONT + 0.002);
    screenA.renderOrder = 1; screenB.renderOrder = 2;
    phone.add(screenA, screenB);

    // A faint diagonal reflection on the glass, plus the camera island.
    const sheenTex = canvasTexture(64, 128, (g, w, h) => {
        const grad = g.createLinearGradient(0, 0, w, h);
        grad.addColorStop(0, "rgba(255,255,255,0.22)");
        grad.addColorStop(0.35, "rgba(255,255,255,0.05)");
        grad.addColorStop(0.5, "rgba(255,255,255,0)");
        g.fillStyle = grad;
        g.fillRect(0, 0, w, h);
    });
    const sheen = new THREE.Mesh(plane(SW, SH, SR), new THREE.MeshBasicMaterial({ map: sheenTex, transparent: true, opacity: 0.5, depthWrite: false }));
    sheen.position.set(0, screenY, FRONT + 0.003);
    sheen.renderOrder = 3;
    const island = new THREE.Mesh(plane(SW * 0.26, BT * 0.42, BT * 0.21), new THREE.MeshBasicMaterial({ color: 0x000000 }));
    island.position.set(0, PH / 2 - BT * 0.51, FRONT + 0.004);
    island.renderOrder = 4;
    phone.add(sheen, island);

    // Back: a green glass panel with the logo, and a camera bump with two lenses.
    const logo = await keyedLogo().catch(() => null);
    const backTex = canvasTexture(256, 512, (g, w, h) => {
        const grad = g.createLinearGradient(0, 0, w, h);
        grad.addColorStop(0, "#34462a");
        grad.addColorStop(0.5, "#19240f");
        grad.addColorStop(1, "#0d1508");
        g.fillStyle = grad;
        g.fillRect(0, 0, w, h);
        if (logo) { const s = w * 0.32; g.globalAlpha = 0.9; g.drawImage(logo, (w - s) / 2, (h - s) / 2, s, s); }
    });
    const back = new THREE.Mesh(plane(PW - 0.02, PH - 0.02, R - 0.01), new THREE.MeshStandardMaterial({ map: backTex, roughness: 0.25, metalness: 0.15 }));
    back.rotation.y = Math.PI;
    back.position.z = -FRONT - 0.001;
    phone.add(back);

    const bumpGeo = new THREE.ExtrudeGeometry(roundedRect(0.36, 0.6, 0.11), { depth: 0.025, bevelEnabled: true, bevelThickness: 0.01, bevelSize: 0.01, bevelSegments: 3, curveSegments: 10 });
    const bump = new THREE.Mesh(bumpGeo, new THREE.MeshStandardMaterial({ color: 0x0b1207, roughness: 0.2, metalness: 0.4 }));
    bump.rotation.y = Math.PI;
    bump.position.set(PW / 2 - 0.28, PH / 2 - 0.42, -FRONT);
    phone.add(bump);
    const lensGeo = new THREE.CylinderGeometry(0.085, 0.085, 0.03, 32);
    const lensMat = new THREE.MeshStandardMaterial({ color: 0x050805, roughness: 0.05, metalness: 0.9 });
    const ringMat = new THREE.MeshStandardMaterial({ color: 0x5d6b4c, roughness: 0.3, metalness: 0.9 });
    for (const dy of [0.14, -0.14]) {
        const ring = new THREE.Mesh(new THREE.CylinderGeometry(0.1, 0.1, 0.026, 32), ringMat);
        const lens = new THREE.Mesh(lensGeo, lensMat);
        for (const m of [ring, lens]) {
            m.rotation.x = Math.PI / 2;
            m.position.set(PW / 2 - 0.28, PH / 2 - 0.42 + dy, -FRONT - 0.035 - (m === lens ? 0.004 : 0));
            phone.add(m);
        }
    }
    scene.add(rig);

    // Glow behind the phone when it lights up. It does not turn with the phone, so it never covers the screen.
    const glowTex = canvasTexture(128, 128, (g, w) => {
        const grad = g.createRadialGradient(w / 2, w / 2, 0, w / 2, w / 2, w / 2);
        grad.addColorStop(0, "rgba(197,205,182,0.9)");
        grad.addColorStop(0.45, "rgba(197,205,182,0.25)");
        grad.addColorStop(1, "rgba(197,205,182,0)");
        g.fillStyle = grad;
        g.fillRect(0, 0, w, w);
    });
    const glow = new THREE.Mesh(new THREE.PlaneGeometry(PW * 1.7, PH * 1.3), new THREE.MeshBasicMaterial({
        map: glowTex, transparent: true, opacity: 0, depthWrite: false, blending: THREE.AdditiveBlending,
    }));
    scene.add(glow);

    // Wait for the first screenshot; upload the rest ahead so a swap never stutters.
    const loaded = [];
    loaded[0] = await textures[0];
    screenA.material.map = loaded[0];
    screenA.material.needsUpdate = true;
    textures.forEach((p, i) => p.then((tex) => { loaded[i] = tex; renderer.initTexture(tex); }).catch(() => {}));

    // Layout: px → model units, from the CSS phone's box inside the stage.
    const cssPhone = document.getElementById("ph");
    let k = 1, baseX = 0, baseY = 0;
    function layout() {
        const w = canvas.clientWidth, h = canvas.clientHeight;
        if (!w || !h || !cssPhone.offsetHeight) return false;
        renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
        renderer.setSize(w, h, false);
        k = PH / cssPhone.offsetHeight;
        baseX = (cssPhone.offsetLeft + cssPhone.offsetWidth / 2 - w / 2) * k;
        baseY = -(cssPhone.offsetTop + cssPhone.offsetHeight / 2 - h / 2) * k;
        const dist = PERSPECTIVE * k;
        camera.position.set(0, 0, dist);
        camera.aspect = w / h;
        camera.fov = 2 * Math.atan((h * k) / 2 / dist) / DEG;
        camera.near = dist * 0.05; camera.far = dist * 4;
        camera.updateProjectionMatrix();
        return true;
    }

    // State: the pose from story.js, the mouse tilt, and the screen crossfade.
    let pose = { tx: 0, ty: 0, rz: 0, rx: 0, ry: 0, spin: 0, sc: 1, dark: 0, glow: 0, screen: 0, blend: null, still: true };
    let current = 0, fade = 1;
    let mx = 0, my = 0, tmx = 0, tmy = 0;
    let active = true, onScreen = true, raf = 0, last = 0, dirty = true;

    const setMap = (mesh, tex) => {
        if (!tex || mesh.material.map === tex) return;
        mesh.material.map = tex;
        mesh.material.needsUpdate = true;
    };

    // Motion: the screens follow the pose exactly (A below, B on top at the blend's t).
    // Reduced motion: a new screen fades in over time on B, then moves down to A.
    function screens(dt) {
        if (!pose.still) {
            fade = 1;
            const b = pose.blend;
            if (b && loaded[b.a] && loaded[b.b]) {
                setMap(screenA, loaded[b.a]);
                setMap(screenB, loaded[b.b]);
                screenB.material.opacity = b.t;
            } else {
                setMap(screenA, loaded[pose.screen]);
                screenB.material.opacity = 0;
            }
            current = pose.screen;
            return;
        }
        if (pose.screen !== current && loaded[pose.screen]) {
            if (fade < 1) setMap(screenA, screenB.material.map); // finish the last fade at once
            current = pose.screen;
            setMap(screenB, loaded[current]);
            screenB.material.opacity = 0;
            fade = 0;
        }
        if (fade < 1) {
            fade = Math.min(1, fade + dt * 1.8);
            screenB.material.opacity = fade;
            if (fade === 1) {
                setMap(screenA, screenB.material.map);
                screenB.material.opacity = 0;
            }
        }
    }

    function draw(dt) {
        screens(dt || 0);
        const f = 1 - pose.dark;
        screenA.material.color.setRGB(f, f, f);
        screenB.material.color.setRGB(f, f, f);

        // CSS y points down, so x and z rotations flip sign; the mouse adds up to ±16° / ±10°.
        rig.position.set(baseX + pose.tx * k, baseY - pose.ty * k, 0);
        rig.rotation.set(-pose.rx * DEG + my * 10 * DEG, pose.ry * DEG + mx * 16 * DEG, -pose.rz * DEG);
        rig.scale.setScalar(pose.sc);
        phone.rotation.z = -(pose.spin || 0) * DEG;
        glow.position.set(rig.position.x, rig.position.y + screenY, -0.5);
        glow.material.opacity = pose.glow;
        // The reflection slides with the turn, like light moving over glass.
        sheen.material.opacity = 0.25 + 0.35 * Math.abs(Math.sin(rig.rotation.y + rig.rotation.x * 0.5 + 0.6));
        renderer.render(scene, camera);
        dirty = false;
    }

    const running = () => active && onScreen && !document.hidden;
    function frame(now) {
        raf = 0;
        if (!running()) return;
        const dt = Math.min((now - last) / 1000, 0.05);
        last = now;
        const kk = 1 - Math.pow(1 - 0.08, dt * 60);
        mx += (tmx - mx) * kk;
        my += (tmy - my) * kk;
        const moving = Math.abs(tmx - mx) > 1e-4 || Math.abs(tmy - my) > 1e-4 || fade < 1;
        if (dirty || moving) draw(dt);
        if (moving) kick();
    }
    function kick() {
        if (running() && !raf) {
            last = performance.now();
            raf = requestAnimationFrame(frame);
        }
    }

    if (!reduced) {
        addEventListener("pointermove", (e) => {
            const r = stage.getBoundingClientRect();
            tmx = Math.max(-1, Math.min(1, (e.clientX - (r.left + r.width / 2)) / (innerWidth / 2)));
            tmy = Math.max(-1, Math.min(1, (e.clientY - (r.top + r.height / 2)) / (innerHeight / 2)));
            kick();
        }, { passive: true });
    }
    new ResizeObserver(() => { if (layout()) { dirty = true; kick(); } }).observe(canvas);
    new IntersectionObserver((es) => { onScreen = es[0].isIntersecting; dirty = true; kick(); }).observe(stage);
    document.addEventListener("visibilitychange", () => { dirty = true; kick(); });
    layout();

    return {
        pose(p) { pose = p; dirty = true; kick(); },
        setActive(on) { active = on; if (on) { layout(); dirty = true; kick(); } },
    };
}
