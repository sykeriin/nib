// One question, followed through the phone. A single stroke of ink leaves the volume key,
// goes down through every layer of Nib and comes back up as a circle on the real button.
import {
  WebGLRenderer, Scene, PerspectiveCamera, PMREMGenerator, Group, Mesh, Shape, ShapeGeometry, ExtrudeGeometry, TubeGeometry,
  BoxGeometry, CylinderGeometry, CatmullRomCurve3, Vector3, MeshPhysicalMaterial, MeshBasicMaterial, CanvasTexture, SRGBColorSpace,
  DirectionalLight, DoubleSide, NoToneMapping,
} from "three";
import { RoomEnvironment } from "three/examples/jsm/environments/RoomEnvironment.js";

const W = 2, H = 4.2, S = 1.25;
const C = { blue: "#3D5AFE", green: "#12B886", sun: "#FFC02E", night: "#161C3D", pale: "#B9C4FF", white: "#fff" };
// Front to back.
const LAYERS = ["ink", "app", "list", "rules", "gemma", "memory"];
const zOf = (i) => (2.5 - i) * S;
const SHARE = new Vector3(0, -1.5, 0);
const clamp = (v, a = 0, b = 1) => Math.max(a, Math.min(b, v)), mix = (a, b, t) => a + (b - a) * t, smooth = (t) => t * t * (3 - 2 * t);

// Where the camera is at each stop. span = how much of the world must fit, in units.
const STOPS = [
  { yaw: -0.95, pitch: 0.14, ex: 0, f: [0, 0, 0], span: [3, 4.5], on: null },
  { yaw: 0.72, pitch: 0.2, ex: 1, f: [0, 0.1, zOf(2)], span: [3.4, 4.6], on: 2 },
  { yaw: 0.5, pitch: 0.3, ex: 1, f: [0, 0.2, zOf(4)], span: [3, 4], on: 4 },
  { yaw: 0.86, pitch: 0.16, ex: 1, f: [0, 0, zOf(3)], span: [3.4, 4.6], on: 3 },
  { yaw: 0.34, pitch: 0.06, ex: 1, f: [0, 0, zOf(0)], span: [2.8, 4.7], on: 0 },
  { yaw: 0.8, pitch: 0.24, ex: 1, f: [0, 0, zOf(5)], span: [3.4, 4.6], on: 5 },
  { yaw: 0.84, pitch: 0.22, ex: 1, f: [0, 0, -0.5], span: [8.2, 5.6], on: null },
  { yaw: -0.5, pitch: 0.1, ex: 0, f: [0, 0, 0], span: [3.4, 5], on: null },
];
// Real parts of the phone: where to stand, and where to put the ring.
const PARTS = {
  key: { yaw: -1.1, pitch: 0.1, at: [1.06, 0.75, 0], r: 0.42, side: 1 },
  chip: { yaw: 0.35, pitch: 0.12, at: [0, 0.35, 0.3], r: 0.62, xray: 1 },
  screen: { yaw: 0.3, pitch: 0, at: [0, -1.5, 0.2], r: 0.36 },
  camera: { yaw: Math.PI - 0.45, pitch: 0.1, at: [0.42, 1.35, -0.3], r: 0.72, back: 1 },
  finger: { yaw: -0.25, pitch: -0.05, at: [0, -0.95, 0.2], r: 0.36, finger: 1 },
  haptic: { yaw: -0.4, pitch: 0.2, at: [-0.45, -1.35, 0.3], r: 0.4, xray: 1 },
  ir: { yaw: -0.3, pitch: 0.95, at: [0.35, 2.14, 0], r: 0.22, top: 1 },
};

function rounded(w, h, r) {
  const s = new Shape(), x = -w / 2, y = -h / 2;
  s.moveTo(x + r, y); s.lineTo(x + w - r, y); s.absarc(x + w - r, y + r, r, -Math.PI / 2, 0);
  s.lineTo(x + w, y + h - r); s.absarc(x + w - r, y + h - r, r, 0, Math.PI / 2);
  s.lineTo(x + r, y + h); s.absarc(x + r, y + h - r, r, Math.PI / 2, Math.PI);
  s.lineTo(x, y + r); s.absarc(x + r, y + r, r, Math.PI, Math.PI * 1.5);
  return s;
}
function sheet(w, h, r) {
  const g = new ShapeGeometry(rounded(w, h, r), 10), p = g.attributes.position, uv = g.attributes.uv;
  for (let i = 0; i < p.count; i++) uv.setXY(i, p.getX(i) / w + 0.5, p.getY(i) / h + 0.5);
  return g;
}
function loop(r, tube = 0.04) {
  const pts = [];
  for (let i = 0; i <= 90; i++) { const a = ((-100 + (375 * i) / 90) * Math.PI) / 180, k = r * (1 + (0.1 * i) / 90); pts.push(new Vector3(Math.cos(a) * k, -Math.sin(a) * k, 0)); }
  return new TubeGeometry(new CatmullRomCurve3(pts), 180, tube, 10);
}
function cut(geo, t) { const n = geo.index.count; geo.setDrawRange(0, Math.floor((n * clamp(t)) / 60) * 60); }

/* ---------- What each layer shows ---------- */
const TW = 800, TH = 1680;
function paint(draw) {
  const c = document.createElement("canvas"); c.width = TW; c.height = TH;
  const g = c.getContext("2d"); draw(g);
  const t = new CanvasTexture(c); t.colorSpace = SRGBColorSpace; t.anisotropy = 8; return t;
}
const serif = (px) => `700 ${px}px "Gabarito", sans-serif`, sans = (px, w = 600) => `${w} ${px}px "Onest", sans-serif`;
const fill = (g, c, x, y, w, h, r = 40) => { g.fillStyle = c; g.beginPath(); g.roundRect(x, y, w, h, r); g.fill(); };
const word = (g, t, x, y, f, c, align = "left") => { g.font = f; g.fillStyle = c; g.textAlign = align; g.fillText(t, x, y); };
const ART = {
  app(g) {
    fill(g, C.white, 0, 0, TW, TH);
    word(g, "Saturday", 60, 130, serif(64), C.night);
    g.save(); g.beginPath(); g.roundRect(50, 190, 700, 1010, 60); g.clip();
    fill(g, C.pale, 50, 190, 700, 1010);
    g.fillStyle = C.sun; g.beginPath(); g.arc(560, 420, 92, 0, 7); g.fill();
    g.fillStyle = C.blue; g.beginPath(); g.ellipse(230, 1180, 440, 290, 0, 0, 7); g.fill();
    g.fillStyle = C.green; g.beginPath(); g.ellipse(690, 1250, 380, 270, 0, 0, 7); g.fill();
    g.restore();
    const y = TH / 2 + (1.5 / H) * TH;
    g.lineWidth = 11; g.lineCap = g.lineJoin = "round"; g.strokeStyle = C.night;
    g.save(); g.translate(400, y); g.stroke(new Path2D("M0 22V-46M-26-22 0-48 26-22M-44 8V48H44V8")); g.restore();
    g.save(); g.translate(150, y); g.stroke(new Path2D("M0 46S-50 14-50-18A25 25 0 0 1 0-24 25 25 0 0 1 50-18C50 14 0 46 0 46Z")); g.restore();
    g.save(); g.translate(650, y); g.stroke(new Path2D("M-44-30H44M-16-30V-50H16V-30M-32-30-26 48H26L32-30")); g.restore();
  },
  list(g) {
    fill(g, "#DCE4FF", 0, 0, TW, TH);
    word(g, "What you can tap", 60, 150, serif(68), C.night);
    ["Back", "Like", "Share", "Delete", "More"].forEach((t, i) => {
      const y = 230 + i * 205, on = i === 2;
      fill(g, on ? C.blue : C.white, 50, y, 700, 170);
      word(g, i + 1, 100, y + 118, serif(96), on ? C.white : C.blue); word(g, t, 220, y + 110, sans(74), on ? C.white : C.night);
    });
    fill(g, "#BECBFB", 50, 1290, 700, 150); word(g, "Password box: skipped", 90, 1384, sans(54), C.night);
  },
  rules(g) {
    fill(g, C.green, 0, 0, TW, TH);
    word(g, "Before any ink", 60, 170, serif(76), C.night);
    ["On the list?", "Ink we know?", "Ten words max?", "No links?"].forEach((t, i) => {
      const y = 280 + i * 320;
      fill(g, "#0A7F5C", 50, y, 700, 260); word(g, t, 95, y + 155, sans(70), C.white);
      g.strokeStyle = C.white; g.lineWidth = 20; g.lineCap = g.lineJoin = "round"; g.stroke(new Path2D(`M620 ${y + 130}l30 34 58-76`));
    });
  },
  gemma(g) {
    fill(g, "#1C2766", 0, 0, TW, TH);
    g.strokeStyle = "#6F86F5"; g.lineWidth = 9; g.lineJoin = "round";
    const y0 = TH / 2 - (0.35 / H) * TH;
    for (let i = 0; i < 9; i++) {
      const d = i * 34 - 136;
      g.beginPath(); g.moveTo(400 + d, y0); g.lineTo(400 + d, y0 + 330 + Math.abs(d)); g.lineTo(400 + d * 2.2, y0 + 520 + Math.abs(d)); g.lineTo(400 + d * 2.2, TH); g.stroke();
      g.beginPath(); g.moveTo(400 + d, y0); g.lineTo(400 + d, y0 - 300 - Math.abs(d) * 0.6); g.lineTo(400 + d * 2.2, y0 - 420); g.lineTo(400 + d * 2.2, 0); g.stroke();
      g.beginPath(); g.moveTo(400, y0 + d); g.lineTo(110, y0 + d); g.lineTo(0, y0 + d * 1.8); g.moveTo(400, y0 + d); g.lineTo(690, y0 + d); g.lineTo(TW, y0 + d * 1.8); g.stroke();
    }
    word(g, "LiteRT-LM on the GPU", 400, 1560, sans(60), C.white, "center");
  },
  memory(g) {
    fill(g, C.sun, 0, 0, TW, TH);
    word(g, "On this phone", 60, 170, serif(76), C.night);
    [["You sent a photo", "to Leo"], ["You fixed a maths", "slip yourself"], ["You left a page that", "asked for a code"]].forEach((t, i) => {
      const y = 270 + i * 350; fill(g, i ? "#FFD97F" : C.white, 50, y, 700, 300);
      t.forEach((l, j) => word(g, l, 95, y + 130 + j * 82, sans(66), C.night));
    });
  },
  chip(g) {
    fill(g, C.blue, 0, 0, TW, TH, 0); g.save(); g.scale(1, TH / TW);
    word(g, "“3”", 400, 420, serif(330), C.white, "center"); word(g, "Gemma 4 E2B", 400, 640, sans(94), C.white, "center"); g.restore();
  },
  say(g) {
    fill(g, C.blue, 0, 0, TW, TH, 0); g.save(); g.scale(1, TH / TW / 0.28);
    word(g, "Tap the arrow", 400, 142, sans(92), C.white, "center"); g.restore();
  },
};

export function startPhone(canvas, reduced) {
  let gl;
  try { gl = new WebGLRenderer({ canvas, alpha: true, antialias: true, powerPreference: "high-performance" }); } catch { return null; }
  gl.toneMapping = NoToneMapping;
  const scene = new Scene(), cam = new PerspectiveCamera(26, 1, 0.1, 100), rig = new Group(), inner = new Group();
  scene.environment = new PMREMGenerator(gl).fromScene(new RoomEnvironment(), 0.04).texture;
  const sun = new DirectionalLight("#ffffff", 1.6); sun.position.set(3, 5, 7); scene.add(sun, rig); rig.add(inner);

  /* Body */
  const metal = new MeshPhysicalMaterial({ color: "#A9B6F5", metalness: 0.7, roughness: 0.28, transparent: true });
  const glass = new MeshPhysicalMaterial({ color: "#12183A", roughness: 0.12, clearcoat: 1, transparent: true });
  const body = new Group(); inner.add(body);
  const shell = new Mesh(new ExtrudeGeometry(rounded(W + 0.02, H + 0.02, 0.28), { depth: 0.14, bevelThickness: 0.05, bevelSize: 0.05, bevelSegments: 5, curveSegments: 16 }), metal);
  shell.position.z = -0.07; body.add(shell);
  const front = new Mesh(sheet(W + 0.04, H + 0.04, 0.28), glass); front.position.z = 0.125; body.add(front);
  const back = new Mesh(sheet(W, H, 0.26), new MeshPhysicalMaterial({ color: "#8FA0F2", roughness: 0.35, clearcoat: 0.6, transparent: true }));
  back.rotation.y = Math.PI; back.position.z = -0.125; body.add(back);
  const key = new Mesh(new BoxGeometry(0.07, 0.62, 0.1), new MeshPhysicalMaterial({ color: C.blue, roughness: 0.25, clearcoat: 1, transparent: true }));
  key.position.set(1.075, 0.75, 0); body.add(key);
  const bump = new Mesh(new ExtrudeGeometry(rounded(0.98, 0.98, 0.3), { depth: 0.07, bevelThickness: 0.03, bevelSize: 0.03, bevelSegments: 4 }), metal);
  bump.position.set(0.42, 1.35, -0.22); body.add(bump);
  [[0.2, 1.57], [0.64, 1.57], [0.2, 1.13], [0.64, 1.13]].forEach(([x, y], i) => {
    const lens = new Mesh(new CylinderGeometry(i === 3 ? 0.08 : 0.17, i === 3 ? 0.08 : 0.17, 0.06, 40), i === 3 ? new MeshBasicMaterial({ color: "#fff", transparent: true }) : glass);
    lens.rotation.x = Math.PI / 2; lens.position.set(x, y, -0.27); body.add(lens);
  });
  const ir = new Mesh(new CylinderGeometry(0.045, 0.045, 0.03, 24), glass); ir.position.set(0.35, 2.155, 0); body.add(ir);
  const solids = []; body.traverse((o) => { if (o.material && !solids.includes(o.material)) solids.push(o.material); });

  /* Insides, only seen when the screen goes see-through */
  const guts = new Group(); inner.add(guts);
  const gChip = new Mesh(new BoxGeometry(0.72, 0.72, 0.08), new MeshPhysicalMaterial({ color: C.blue, roughness: 0.3, clearcoat: 1 })); gChip.position.set(0, 0.35, 0.16);
  const motor = new Mesh(new BoxGeometry(0.5, 0.24, 0.08), new MeshPhysicalMaterial({ color: "#E09A00", roughness: 0.5, envMapIntensity: 0.4 })); motor.position.set(-0.45, -1.35, 0.16);
  const board = new Mesh(sheet(W - 0.14, H - 0.14, 0.22), new MeshBasicMaterial({ color: "#1C2766" })); board.position.z = 0.128;
  guts.add(board, gChip, motor);

  /* Layers */
  const geo = sheet(W, H, 0.24), shadeGeo = sheet(W + 0.7, H + 0.7, 0.3);
  // A soft blue shadow, so white sheets stand out from pale water.
  const shade = paint((g) => { g.filter = "blur(44px)"; fill(g, "rgba(38,54,150,.5)", 110, 130, TW - 220, TH - 260, 80); });
  const layers = LAYERS.map((id, i) => {
    const m = id === "ink"
      ? new MeshBasicMaterial({ color: "#6F86FF", transparent: true, opacity: 0.16, side: DoubleSide, depthWrite: false })
      : new MeshBasicMaterial({ color: "#fff", transparent: true, side: DoubleSide });
    const mesh = new Mesh(geo, m), g = new Group(); g.add(mesh); inner.add(g);
    const sm = new MeshBasicMaterial({ map: shade, transparent: true, depthWrite: false }), shadow = new Mesh(shadeGeo, sm);
    shadow.position.set(0, -0.08, -0.03); g.add(shadow);
    return { id, g, m, sm, o: 1, i };
  });
  const chipMat = new MeshBasicMaterial({ transparent: true }), chipSide = new MeshPhysicalMaterial({ color: "#2238B8", roughness: 0.3, transparent: true });
  const chip = new Mesh(new BoxGeometry(1.06, 1.06, 0.2), [chipSide, chipSide, chipSide, chipSide, chipMat, chipSide]);
  chip.position.set(0, 0.35, 0.11); layers[4].g.add(chip);
  const sayMat = new MeshBasicMaterial({ transparent: true, side: DoubleSide });
  const say = new Mesh(sheet(1.5, 0.42, 0.18), sayMat); say.position.set(0, -0.72, 0.03); layers[0].g.add(say);
  const wet = new MeshPhysicalMaterial({ color: C.blue, roughness: 0.2, clearcoat: 1, emissive: C.blue, emissiveIntensity: 0.3, envMapIntensity: 0.35, transparent: true });
  const circle = new Mesh(loop(0.33, 0.045), wet); circle.position.copy(SHARE).setZ(0.05); layers[0].g.add(circle);

  function art() {
    layers.forEach((l) => { if (ART[l.id]) { l.m.map = paint(ART[l.id]); l.m.needsUpdate = true; } });
    chipMat.map = paint(ART.chip); sayMat.map = paint(ART.say); chipMat.needsUpdate = sayMat.needsUpdate = true;
  }
  art();
  document.fonts.ready.then(() => Promise.all([document.fonts.load(serif(40)), document.fonts.load(sans(40))])).then(art);

  /* The stroke */
  const way = [[1.1, 0.75, zOf(6)], [2.1, 1.3, zOf(4.6)], [2.1, 0.9, zOf(3)], [0.75, 0.2, zOf(2) + 0.1], [1.35, -0.1, zOf(2.9)], [0.3, 0.35, zOf(4) + 0.28], [-1.5, 0.2, zOf(3.6)], [-0.7, 0.35, zOf(3) + 0.12], [-1.35, -0.6, zOf(1.8)], [-1.1, -1.5, zOf(0.6)], [-0.06, -1.17, zOf(0) + 0.05]].map((p) => new Vector3(...p));
  const curve = new CatmullRomCurve3(way, false, "centripetal"), line = new Mesh(new TubeGeometry(curve, 500, 0.034, 10), wet);
  inner.add(line);
  const reach = [3, 5, 7, 10].map((n) => { let best = 0, bd = 1e9; for (let u = 0; u <= 1; u += 0.002) { const d = curve.getPointAt(u).distanceToSquared(way[n]); if (d < bd) { bd = d; best = u; } } return best; });
  const DRAW = [0, reach[0], reach[1], reach[2], 1, 1, 1, 0];

  /* The ring Nib puts round a real part */
  const ringGeo = loop(1, 0.05), ring = new Mesh(ringGeo, new MeshBasicMaterial({ color: C.sun, transparent: true, depthTest: false })); ring.renderOrder = 9; inner.add(ring);

  let w = 0, h = 0, part = "key", partAt = 0, pick = -1, cur = null;
  const drag = { on: false, x: 0, v: 0, yaw: 0 };
  function size() {
    const r = canvas.getBoundingClientRect(); w = r.width; h = r.height; if (!w) return;
    gl.setPixelRatio(Math.min(devicePixelRatio, w < 861 ? 1.75 : 2)); gl.setSize(w, h, false);
    const narrow = w < 861;
    cam.aspect = w / h; cam.setViewOffset(w, h, narrow ? 0 : -w * 0.23, narrow ? h * 0.2 : 0, w, h); cam.updateProjectionMatrix();
  }
  size(); addEventListener("resize", size);
  canvas.addEventListener("pointerdown", (e) => { drag.on = true; drag.x = e.clientX; canvas.setPointerCapture(e.pointerId); });
  canvas.addEventListener("pointermove", (e) => { if (drag.on) { drag.yaw += (e.clientX - drag.x) * 0.008; drag.x = e.clientX; } });
  ["pointerup", "pointercancel"].forEach((n) => canvas.addEventListener(n, () => { drag.on = false; }));

  const v = new Vector3();
  function frame(ms, f, labels) {
    const i = Math.min(STOPS.length - 2, Math.floor(f)), t = smooth(clamp((f - i - 0.22) / 0.56)), A = STOPS[i], B = STOPS[i + 1];
    const end = clamp((f - 6.5) * 2), P = PARTS[part], s = ms / 1000;
    const goal = {
      yaw: mix(A.yaw, mix(B.yaw, i === 6 ? P.yaw : B.yaw, 1), t), pitch: mix(A.pitch, i === 6 ? P.pitch : B.pitch, t), ex: mix(A.ex, B.ex, t),
      x: mix(A.f[0], B.f[0], t), y: mix(A.f[1], B.f[1], t), z: mix(A.f[2], B.f[2], t), sw: mix(A.span[0], B.span[0], t), sh: mix(A.span[1], B.span[1], t),
    };
    if (!cur || reduced) cur = { ...goal }; else for (const k in goal) cur[k] += (goal[k] - cur[k]) * 0.12;
    if (!drag.on) drag.yaw += (0 - drag.yaw) * 0.03;
    const ex = smooth(clamp(cur.ex)), narrow = w < 861;
    rig.rotation.set(cur.pitch, cur.yaw + drag.yaw + (reduced ? 0 : Math.sin(s * 0.6) * 0.04), 0);
    inner.position.set(-cur.x, -cur.y, -cur.z * ex);
    const k = 2 * Math.tan((cam.fov * Math.PI) / 360), rh = narrow ? 0.5 : 0.86, rw = narrow ? 0.94 : 0.52;
    cam.position.z = Math.max(cur.sh / (k * rh), cur.sw / (k * cam.aspect * rw));

    body.position.z = mix(0, zOf(6), ex);
    key.position.x = 1.075 - (f < 0.6 && !reduced ? 0.035 * (0.5 + 0.5 * Math.sin(s * 3)) : 0.02);
    const stop = Math.round(f), on = stop === 6 ? pick : STOPS[stop].on, xray = stop === 7 && P.xray ? 1 : 0;
    // The app slides up to meet the ink, so the ring lands exactly on Share.
    const meet = smooth(clamp(1.4 - Math.abs(f - 4) * 2));
    layers.forEach((l) => {
      l.g.position.z = mix(l.i === 0 ? 0.15 : l.i === 1 ? 0.135 : 0.02, l.i === 1 ? mix(zOf(1), zOf(0) - 0.06, meet) : zOf(l.i), ex);
      const hidden = ex < 0.02 && l.i > 1;
      let o = on == null || on < 0 ? 1 : l.i === on ? 1 : l.i === 1 && on === 0 ? 1 : l.i === on + 1 ? 0.1 : l.i > on ? 0 : 0.08; // layers behind fade out, so nothing sits under the words
      if (xray && l.i < 2) o = 0.04;
      l.o += (o - l.o) * (reduced ? 1 : 0.12);
      l.g.visible = !hidden && l.o > 0.01;
      l.m.opacity = l.i === 0 ? (f < 5.4 ? 0.06 : 0.22) * l.o * ex : l.o;
      l.sm.opacity = (l.i === 0 ? 0.3 * clamp(f - 5) : 1) * l.o * ex;
      l.m.depthWrite = l.i !== 0 && l.o > 0.6;
      if (l.i === 4) { chipMat.opacity = chipSide.opacity = l.o; chip.position.z = 0.11 + (on === 4 && !reduced ? 0.05 + Math.sin(s * 2.4) * 0.04 : 0); }
      if (l.i === 0) sayMat.opacity = l.o * clamp((f - 3.65) * 4) * (stop === 7 ? (part === "screen" ? 1 : 0) : 1), say.visible = sayMat.opacity > 0.02;
    });
    solids.forEach((m) => { m.opacity += ((xray ? (m === glass ? 0.06 : 0.5) : ex > 0.5 ? (on == null || on < 0 ? 1 : 0) : 1) - m.opacity) * (reduced ? 1 : 0.12); });
    guts.visible = stop === 7 && !!xray;
    cut(line.geometry, ex < 0.6 ? 0 : mix(DRAW[i], DRAW[i + 1], smooth(clamp((f - i - 0.2) / 0.7))));
    line.visible = ex > 0.6;
    cut(circle.geometry, f > 6.6 ? (part === "screen" ? (ms - partAt) / 800 : 0) : (f - 3.75) * 3);

    ring.visible = end > 0.6 && part !== "screen";
    if (ring.visible) {
      ring.position.set(...P.at); ring.scale.setScalar(P.r);
      ring.rotation.set(P.top ? -Math.PI / 2 : 0, P.side ? Math.PI / 2 : P.back ? Math.PI : 0, 0);
      cut(ringGeo, reduced ? 1 : (ms - partAt - 350) / 800);
    } else if (end <= 0.6) partAt = ms;
    gl.render(scene, cam);

    if (labels) {
      const show = clamp((f - 5.6) * 4) * clamp((6.5 - f) * 5);
      labels.forEach((el, n) => {
        v.set(0, n % 2 ? -H / 2 - 0.22 : H / 2 + 0.22, layers[n].g.position.z); inner.localToWorld(v); v.project(cam);
        el.style.transform = `translate(-50%,-50%) translate(${((v.x + 1) / 2 * w).toFixed(1)}px,${((1 - v.y) / 2 * h).toFixed(1)}px)`;
        el.style.opacity = show; el.style.visibility = show > 0.1 ? "visible" : "hidden";
      });
    }
  }
  return { frame, part: (n) => { part = n; partAt = performance.now(); drag.yaw = 0; }, pick: (n) => { pick = n; } };
}
