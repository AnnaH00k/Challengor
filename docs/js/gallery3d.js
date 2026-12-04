// "Built for the long run": six screens hang at different depths behind the glass, to the right of the text, and
// slide past sideways while the section is pinned (wide screens, motion allowed). The mouse "window" of
// js/depth3d.js gives them real parallax. They are cut off exactly at the text column (a clipping plane through
// the eye), so nothing ever covers the text. The captions are the gallery's own <figcaption>s, placed under each
// screen. Otherwise (narrow windows, or too short for the list; reduced motion; no WebGL) the gallery stays a normal swipe row.
const HEADER = 64;
const Z = [-0.5, 0.25, -1.1, 0.05, -0.8, 0.2]; // each screen's depth: behind (-) or in front of (+) the glass
const LIFT = [0.03, -0.04, 0.05, -0.03, 0.04, -0.05]; // a small up and down stagger, in screen heights

const clamp01 = (v) => (v < 0 ? 0 : v > 1 ? 1 : v);
const smooth = (t) => t * t * (3 - 2 * t);

// A screenshot with its dark bezel and round corners, sharp enough for 2x screens.
async function shotTexture(THREE, src) {
    const img = new Image();
    img.src = src;
    await img.decode();
    const W = 720, H = 1440, B = 14, R = 70;
    const c = document.createElement("canvas");
    c.width = W; c.height = H;
    const g = c.getContext("2d");
    g.fillStyle = "#1b2714";
    g.beginPath(); g.roundRect(0, 0, W, H, R); g.fill();
    g.save();
    g.beginPath(); g.roundRect(B, B, W - 2 * B, H - 2 * B, R - B); g.clip();
    g.fillStyle = "#1F2B13";
    g.fillRect(B, B, W - 2 * B, H - 2 * B);
    const s = Math.min((W - 2 * B) / img.naturalWidth, (H - 2 * B) / img.naturalHeight);
    const iw = img.naturalWidth * s, ih = img.naturalHeight * s;
    g.drawImage(img, (W - iw) / 2, (H - ih) / 2, iw, ih);
    g.restore();
    const tex = new THREE.CanvasTexture(c);
    tex.colorSpace = THREE.SRGBColorSpace;
    tex.anisotropy = 4;
    return tex;
}

export function createGallery(depth, { section, pin, stage, figures, reduced }) {
    const { THREE, scene } = depth;
    const root = document.documentElement;
    const fits = matchMedia("(min-width: 1024px)");

    const clip = new THREE.Plane();
    const geo = new THREE.PlaneGeometry(1, 2);
    const group = new THREE.Group();
    group.visible = false;
    scene.add(group);
    // Drawn last and on top of the stars, so no dot ever lands on a screenshot.
    const meshes = figures.map(() => {
        const m = new THREE.Mesh(geo, new THREE.MeshBasicMaterial({
            transparent: true, opacity: 0, fog: false, depthTest: false, depthWrite: false, clippingPlanes: [clip],
        }));
        m.renderOrder = 10;
        m.visible = false;
        group.add(m);
        return m;
    });

    let loading = false;
    function load() {
        if (loading) return;
        loading = true;
        figures.forEach((f, i) => shotTexture(THREE, f.dataset.shot).then((t) => {
            meshes[i].material.map = t;
            meshes[i].material.needsUpdate = true;
            meshes[i].visible = true;
        }).catch(() => {}));
    }

    // Pinned only when the feature list fits in the pinned window; otherwise the swipe row.
    const copy = section.querySelector(".more-copy");
    let on = false, self = false;
    function setOn() {
        if (self) return;
        let v = !reduced && fits.matches;
        if (v) {
            root.classList.add("more-on");
            v = copy.offsetHeight <= pin.clientHeight - 24;
        }
        root.classList.toggle("more-on", v);
        if (v === on) return;
        on = v;
        if (!v) figures.forEach((f) => f.removeAttribute("style"));
        self = true;
        dispatchEvent(new Event("resize")); // the page height changed: let the story measure again
        self = false;
    }
    addEventListener("resize", setOn);
    setOn();

    let ps = -1;
    depth.onFrame((dt) => {
        if (!on) { group.visible = false; return; }
        const { W, H, w, h } = depth.view();
        const r = section.getBoundingClientRect();
        if (r.top > h * 2.5 || r.bottom < -h) { group.visible = false; return; }
        load();
        if (r.top > h || r.bottom < 0) { group.visible = false; return; }

        // Progress through the pinned part, smoothed so the screens glide.
        const travel = section.offsetHeight - pin.offsetHeight;
        const p = travel > 0 ? clamp01((HEADER - r.top) / travel) : 0;
        const k = 1 - Math.pow(1 - 0.1, dt * 60);
        ps = ps < 0 || !dt ? p : ps + (p - ps) * k;
        if (Math.abs(p - ps) < 1e-4) ps = p;

        const g = depth.glass();
        group.position.set(g.x, g.y, g.z);
        group.visible = true;

        // The stage on the glass (world units, relative to the glass origin).
        const s = stage.getBoundingClientRect();
        const pr = pin.getBoundingClientRect();
        const px = H / h;                        // world units per CSS px at the glass
        const sh = Math.min(s.height * 0.64, s.width * 1.05) * px;
        const sw = sh / 2;
        const gap = sw * 1.34;
        const cx = ((s.left + s.width * 0.42) / w - 0.5) * W;
        const cy = -((s.top + s.height * 0.44) / h - 0.5) * H;
        const left = (s.left / w - 0.5) * W;

        // Cut off at the text column: the plane through the eye and the vertical line x = left on the glass.
        clip.setFromNormalAndCoplanarPoint(
            new THREE.Vector3(g.D, 0, left - g.hx).normalize(),
            new THREE.Vector3(g.x + left, g.y, g.z),
        );

        // Fade in as the section arrives, out as it leaves.
        const vis = smooth(clamp01((h - r.top) / (h * 0.6))) * smooth(clamp01(r.bottom / (h * 0.6)));
        const n = meshes.length;
        meshes.forEach((m, i) => {
            const q = i - ps * (n - 1);          // 0 = in the middle of the stage
            const near = Math.max(0, 1 - Math.abs(q));
            const x = cx + q * gap;
            const y = cy + LIFT[i] * sh;
            const z = Z[i] + 0.45 * smooth(near); // comes a little toward you as it passes the middle
            m.position.set(x, y, z);
            m.scale.setScalar(sw);
            m.rotation.y = -Math.max(-1.4, Math.min(1.4, q)) * 0.3; // turned toward the middle, like a curved wall
            m.material.opacity = vis;

            // Caption under the screen: project its bottom centre onto the glass, then to page pixels.
            const u = g.D / (g.D - z);
            const bx = g.hx + (x - g.hx) * u;
            const by = g.hy + (y - sh / 2 - g.hy) * u;
            const X = (bx / W + 0.5) * w;
            const Y = (0.5 - by / H) * h;
            const cw = (sw * u) / px;
            const fade = clamp01((X - cw / 2 - s.left) / 40) * clamp01((w - (X + cw / 2)) / 40);
            const f = figures[i];
            f.style.width = cw.toFixed(1) + "px";
            f.style.transform = `translate(${(X - cw / 2 - pr.left).toFixed(1)}px, ${(Y + 14 - pr.top).toFixed(1)}px)`;
            f.style.opacity = (vis * fade * (m.visible ? 1 : 0)).toFixed(3);
        });
    });
}
