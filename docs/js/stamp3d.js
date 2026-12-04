// The logo's own brush stamp in 3D, shared by the hero C (js/portalc.js) and the finale C (js/finalec.js):
// the keyed logo texture stacked in thin layers for depth, with a shader that reveals the stroke along the brush
// path like a loader. The group's origin is the ring's centre, so it turns around it.
const DEG = Math.PI / 180;
// The logo's stamp, measured in img/logo-1024.png: the ring's centre in texture space, and the brush path from the
// blunt end on the right (-4°) counter-clockwise over the top to the frayed tail at the lower right (-60°).
const CX = 0.499, CY = 0.508;
const START = -4 * DEG, SPAN = 304 * DEG;
const PLANE = 2;                     // the whole image is 2 x 2 units...
export const SIZE = PLANE * 0.72;    // ...and the stamp's outer ring about 1.44 of it
const LAYERS = 16, DEPTH = 0.11;     // thickness from stacked copies, like a pressed stamp

// The logo with its dark square keyed out, so only the sage brush stamp stays (same key as js/heroc.js).
// Loaded once and shared.
let texture = null;
function stampTexture(THREE) {
    texture ??= (async () => {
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
    })();
    return texture;
}

// Returns { group, uniforms }: uniforms.reveal (0..1, how much of the stroke is drawn), uniforms.glow (0..1).
export async function buildStamp(THREE, { reveal = 0 } = {}) {
    const map = await stampTexture(THREE);
    // One shader for every layer: the stamp with crisp edges, darker toward the back, and an angle mask that
    // reveals the stroke along the brush path.
    const uniforms = { map: { value: map }, reveal: { value: reveal }, glow: { value: 0 } };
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
    const group = new THREE.Group();
    for (let i = 0; i < LAYERS; i++) {
        const k = i / (LAYERS - 1); // 0 = back, 1 = front
        const m = new THREE.ShaderMaterial({
            uniforms: { ...uniforms, shade: { value: i === LAYERS - 1 ? 1 : 0.3 + 0.45 * k } },
            vertexShader, fragmentShader, side: THREE.DoubleSide,
        });
        const layer = new THREE.Mesh(geo, m);
        // The ring's centre (not the image's) is the pivot.
        layer.position.set((0.5 - CX) * PLANE, (0.5 - CY) * PLANE, (k - 0.5) * DEPTH);
        group.add(layer);
    }
    return { group, uniforms };
}
