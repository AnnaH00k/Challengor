// The hero C in 3D: the logo's own brush stamp, stacked in thin layers for depth, in the depth scene (js/depth3d.js). It sits on the glass (z = 0) exactly where the
// hero's .c3d box is, so it lines up with the page.
// 1. Arrive: it draws itself like a turning loader while the page loads, then slows down and settles with its
//    opening on the right.
// 2. When the mouse comes close it tilts toward it and spins up into the same turn as the loader; when the mouse
//    leaves, it coasts and settles facing front again.
// 3. Step through (wide screens, motion allowed): the hero is pinned for one screen of scrolling. The text fades
//    out first, then the camera flies through the C's opening into the stars. Scrolling back plays it in reverse.
const SAGE = 0xC5CDB6;
const DEG = Math.PI / 180;
const TAU = Math.PI * 2;
// The logo's stamp, measured in img/logo-1024.png: the ring's centre in texture space, and the brush path from the
// blunt end on the right (-4°) counter-clockwise over the top to the frayed tail at the lower right (-60°).
const CX = 0.499, CY = 0.508;
const START = -4 * DEG, SPAN = 304 * DEG;
const PLANE = 2;                     // the whole image is 2 x 2 units...
const SIZE = PLANE * 0.72;           // ...and the stamp about 1.44 of it
const LAYERS = 16, DEPTH = 0.11;     // thickness from stacked copies, like a pressed stamp
const HEADER = 64;

const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);
const seg = (p, a, b) => clamp01((p - a) / (b - a));
const easeInOutCubic = (t) => (t < 0.5 ? 4 * t * t * t : 1 - (-2 * t + 2) ** 3 / 2);

// The logo with its dark square keyed out, so only the sage brush stamp stays (same key as js/heroc.js).
async function stampTexture(THREE) {
    const img = new Image();
    img.src = "img/logo-1024.png";
    await img.decode();
    const size = 1024;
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
    const tex = new THREE.CanvasTexture(c);
    tex.anisotropy = 4;
    return tex;
}

export async function createPortalC(depth, { box, hero, portal, loadProgress, reduced }) {
    const { THREE, scene } = depth;
    const root = document.documentElement;
    const wide = matchMedia("(min-width: 760px)");
    const map = await stampTexture(THREE);

    // One shader for every layer: the stamp with crisp edges, darker toward the back, and an angle mask that
    // reveals the stroke along the brush path while it loads.
    const uniforms = { map: { value: map }, reveal: { value: reduced ? 1 : 0 }, glow: { value: 0 } };
    const vertexShader = "varying vec2 vUv; void main() { vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }";
    const fragmentShader = `
        uniform sampler2D map; uniform float reveal; uniform float glow; uniform float shade;
        varying vec2 vUv;
        void main() {
            vec4 t = texture2D(map, vUv);
            if (t.a < 0.5) discard;
            vec2 p = vUv - vec2(${CX}, ${CY});
            float a = mod(atan(p.y, p.x) - (${START.toFixed(5)}) + 6.28319, 6.28319);
            if (reveal < 1.0 && a > reveal * ${SPAN.toFixed(5)}) discard;
            vec3 c = t.rgb * shade;
            c = mix(c, vec3(0.93, 0.96, 0.88), glow * shade * 0.45);
            gl_FragColor = vec4(c, 1.0);
        }`;
    const geo = new THREE.PlaneGeometry(PLANE, PLANE);
    const spin = new THREE.Group();   // loader turn around the view axis
    for (let i = 0; i < LAYERS; i++) {
        const k = i / (LAYERS - 1); // 0 = back, 1 = front
        const m = new THREE.ShaderMaterial({
            uniforms: { ...uniforms, shade: { value: i === LAYERS - 1 ? 1 : 0.3 + 0.45 * k } },
            vertexShader, fragmentShader, side: THREE.DoubleSide,
        });
        const layer = new THREE.Mesh(geo, m);
        layer.position.z = (k - 0.5) * DEPTH;
        spin.add(layer);
    }
    // The ring's centre (not the image's) is the pivot.
    spin.children.forEach((l) => l.position.set((0.5 - CX) * PLANE, (0.5 - CY) * PLANE, l.position.z));

    const turn = new THREE.Group();   // holds the loader turn
    turn.add(spin);
    const tilt = new THREE.Group();   // mouse tilt and circling
    tilt.add(turn);
    const halo = new THREE.Sprite(new THREE.SpriteMaterial({ map: depth.sprite, color: SAGE, transparent: true, opacity: 0.16, depthWrite: false, fog: false }));
    halo.scale.setScalar(SIZE * 1.6);
    halo.position.z = -0.4;
    const pivot = new THREE.Group();  // where the .c3d box is, at its size
    pivot.add(halo, tilt);
    scene.add(pivot);

    // ---- state ----
    let shown = reduced ? 1 : 0;         // how much of the stroke is drawn (0..1)
    let zAng = 0, zVel = reduced ? 0 : 7; // loader turn, rad and rad/s
    let mx = 0, my = 0, tx = 0, ty = 0, over = false, idleT = 0;
    let fs = 0, pinned = false, gone = false;

    function setPinned() {
        const on = !reduced && wide.matches;
        if (on === pinned) return;
        pinned = on;
        root.classList.toggle("portal-on", on);
        dispatchEvent(new Event("resize")); // the page got taller: let the story measure again
    }
    wide.addEventListener("change", setPinned);
    setPinned();

    if (!reduced) {
        addEventListener("pointermove", (e) => {
            const r = box.getBoundingClientRect();
            const cx = r.left + r.width / 2, cy = r.top + r.height / 2;
            const dx = e.clientX - cx, dy = e.clientY - cy, d = Math.hypot(dx, dy);
            const near = clamp01((r.width * 1.4 - d) / (r.width * 0.9));
            tx = Math.max(-1, Math.min(1, dx / (r.width * 0.6))) * near;
            ty = Math.max(-1, Math.min(1, dy / (r.width * 0.6))) * near;
            over = d < r.width * 0.8 && fs < 0.05;
        }, { passive: true });
        document.addEventListener("pointerleave", () => { over = false; tx = ty = 0; });
    }

    depth.onFrame((dt) => {
        const { W, H, w, h } = depth.view();
        const r = box.getBoundingClientRect();
        if (!r.width) { pivot.visible = false; return; }

        // Fly-through progress from the pinned hero, smoothed so the camera never jumps.
        let f = 0;
        if (pinned) {
            const travel = portal.offsetHeight - hero.offsetHeight;
            f = travel > 0 ? clamp01((HEADER - portal.getBoundingClientRect().top) / travel) : 0;
        }
        const k = 1 - Math.pow(1 - 0.12, dt * 60);
        fs = Math.abs(f - fs) > 0.35 || !dt ? f : fs + (f - fs) * k;
        if (Math.abs(f - fs) < 1e-4) fs = f;
        const fly = easeInOutCubic(seg(fs, 0.12, 1));
        const out = seg(fs, 0, 0.3);
        hero.style.setProperty("--out", out.toFixed(3));
        hero.style.setProperty("--fly", fly.toFixed(3));
        if ((out > 0.99) !== gone) { gone = !gone; hero.classList.toggle("gone", gone); }

        // Place the C on the glass. While pinned, use the box's pinned spot, so the aim stays fixed even after
        // the hero has scrolled on.
        let top = r.top;
        if (pinned) top -= hero.getBoundingClientRect().top - HEADER;
        const x = ((r.left + r.width / 2) / w - 0.5) * W;
        const y = -((top + r.height / 2) / h - 0.5) * H;
        pivot.position.set(x, y, 0);
        pivot.scale.setScalar((r.width * 0.9 * (H / h)) / SIZE);
        depth.setFly(fly, x, y);
        pivot.visible = fly < 0.75;
        if (!pivot.visible) return;

        // 1. Loader: draw the stroke at most this fast, toward the real loading progress. Turn while loading or
        // while the mouse is close, then coast and settle facing front.
        const target = loadProgress();
        shown = reduced ? 1 : Math.min(target, shown + dt / 1.1);
        if (fs > 0.05) over = false; // no spinning by mouse once the fly-through has begun
        if (shown < 1 || over) {
            // Loading turns fast; the mouse only makes it turn slowly (about one turn every 3.5 s).
            const speed = shown < 1 ? 7 : 1.8;
            zVel += (speed - zVel) * Math.min(1, dt * (shown < 1 ? 3 : 1.5));
            zAng += zVel * dt;
        } else if (zVel > 0) {
            const rest = (TAU - (zAng % TAU)) % TAU;
            // Slow down, but never stall before the logo pose: keep a little speed until close, then ease in.
            zVel = Math.min(Math.max(zVel * (1 - dt * 1.1), 1.2), rest * 2.4 + 0.25);
            let step = zVel * dt;
            if (step >= rest) { step = rest; if (zVel < 1.2) zVel = 0; }
            zAng += step;
        }
        uniforms.reveal.value = shown;

        // 2. Mouse: tilt toward it when close.
        mx += (tx - mx) * Math.min(1, dt * 3.6);
        my += (ty - my) * Math.min(1, dt * 3.6);
        idleT += dt;
        const calm = 1 - fly; // face the camera squarely while flying through
        const idle = reduced ? -12 : 12 * Math.sin(idleT * (TAU / 10));
        tilt.rotation.set((6 - my * 22) * DEG * calm, (idle + mx * 28) * calm * DEG, 0);

        // 3. A half turn while flying through, like the loader turning once more.
        turn.rotation.z = -zAng - fly * Math.PI;
        halo.material.opacity = 0.16 * (1 - seg(fly, 0, 0.4)) * shown;
        // The stamp glows a little while it loads and again as you go through it.
        uniforms.glow.value = 0.35 * (1 - shown) + 0.6 * seg(fly, 0, 0.35);
    });

    return { done: () => shown >= 1 && zVel === 0 };
}
