// The 3D ink drop. It is drawn on one fixed canvas and flies between the
// `.spot` elements in the page, taking its size and mood from the nearest one.
import {
  WebGLRenderer, Scene, PerspectiveCamera, PMREMGenerator, LatheGeometry, Vector2, Vector3, Color, Mesh, Group,
  MeshPhysicalMaterial, MeshBasicMaterial, SphereGeometry, TubeGeometry, CatmullRomCurve3, DirectionalLight, NoToneMapping,
} from "three";
import { RoomEnvironment } from "three/examples/jsm/environments/RoomEnvironment.js";

const COLORS = { listen: "#2F4DFF", think: "#2F4DFF", wait: "#2F4DFF", done: "#0BAA79", danger: "#E5282B", unsure: "#6675AE" };
const ease = (t) => 1 - Math.pow(1 - t, 3);

export function startDrop(canvas, reduced) {
  let gl;
  try { gl = new WebGLRenderer({ canvas, alpha: true, antialias: true, powerPreference: "high-performance" }); }
  catch { return null; }
  gl.toneMapping = NoToneMapping;
  const scene = new Scene();
  scene.environment = new PMREMGenerator(gl).fromScene(new RoomEnvironment(), 0.3).texture;
  scene.environmentRotation.set(0.9, 2.2, 0); // keeps bright reflections off the face
  const sun = new DirectionalLight("#ffffff", 2.2);
  sun.position.set(-7, 8, -1);
  scene.add(sun);
  const DIST = 1800;
  const cam = new PerspectiveCamera(30, 1, 10, 6000);
  cam.position.z = DIST;

  // Teardrop profile, 2 units tall.
  const pts = [];
  for (let i = 0; i <= 90; i++) {
    const t = (i / 90) * Math.PI;
    pts.push(new Vector2(Math.max(0, 1.04 * Math.sin(t) * Math.pow(Math.sin(t / 2), 1.35)), Math.cos(t)));
  }
  const ink = new MeshPhysicalMaterial({ color: COLORS.listen, roughness: 0.42, clearcoat: 0.6, clearcoatRoughness: 0.34, envMapIntensity: 0.7 });
  const body = new Mesh(new LatheGeometry(pts.reverse(), 96), ink);
  const head = new Group();
  head.add(body);
  const white = new MeshBasicMaterial({ color: "#ffffff" });
  const eyeGeo = new SphereGeometry(1, 32, 24);
  const eyes = [-1, 1].map((side) => {
    const eye = new Mesh(eyeGeo, white);
    eye.userData.side = side;
    head.add(eye);
    return eye;
  });

  // The ink loop: a little more than one turn, and its ends don't meet.
  const ring = [];
  for (let i = 0; i <= 120; i++) {
    const a = ((-100 + (375 * i) / 120) * Math.PI) / 180, r = 1.28 + 0.1 * (i / 120) + 0.03 * Math.sin(a * 3);
    ring.push(new Vector3(Math.cos(a) * r, -Math.sin(a) * r * 0.97, 0.12 * Math.sin(a * 2)));
  }
  const loopGeo = new TubeGeometry(new CatmullRomCurve3(ring), 260, 0.042, 14);
  const loop = new Mesh(loopGeo, new MeshPhysicalMaterial({ color: "#2F4DFF", roughness: 0.3, clearcoat: 1, envMapIntensity: 0.4 }));
  const loopCount = loopGeo.index.count;
  const tilt = new Group();
  tilt.add(loop);

  const nib = new Group();
  nib.add(head, tilt);
  scene.add(nib);

  let w = 0, h = 0;
  function size() {
    const r = canvas.getBoundingClientRect();
    w = r.width; h = r.height;
    gl.setPixelRatio(Math.min(devicePixelRatio, w < 861 ? 1.75 : 2));
    gl.setSize(w, h, false);
    cam.aspect = w / h;
    cam.fov = (2 * Math.atan(h / 2 / DIST) * 180) / Math.PI;
    cam.updateProjectionMatrix();
  }
  size();
  addEventListener("resize", size);

  const look = { x: 0, y: 0, tx: 0, ty: 0 };
  addEventListener("pointermove", (e) => {
    look.mx = e.clientX; look.my = e.clientY;
  }, { passive: true });

  const spots = [...document.querySelectorAll(".spot")];
  let held = null, here = null, from = null, moved = -1e9, hop = -1e9, ringAt = 0, hadRing = false, wiped = false;
  const color = new Color(COLORS.listen), want = new Color();
  const place = (el) => {
    const r = el.getBoundingClientRect();
    return { x: r.left + r.width / 2, y: r.top + r.height / 2, s: r.height / 2 };
  };

  function frame(ms) {
    const mid = h / 2;
    let best = null, bestD = Infinity;
    if (held) best = held;
    else for (const el of spots) {
      const p = place(el);
      const d = Math.abs(p.y - mid);
      if (d < bestD) { bestD = d; best = el; }
    }
    if (best !== here) { from = here; here = best; moved = ms; }
    const to = place(here);
    const t = reduced || !from ? 1 : Math.min(1, (ms - moved) / 800), k = ease(t);
    let p = to;
    if (t < 1) {
      const a = place(from);
      p = { x: a.x + (to.x - a.x) * k, y: a.y + (to.y - a.y) * k, s: a.s + (to.s - a.s) * k };
    }
    if (p.y + p.s * 1.6 < 0 || p.y - p.s * 1.6 > h) {
      if (!wiped) { gl.clear(); wiped = true; }
      return;
    }
    wiped = false;

    const mood = here.dataset.mood || "listen";
    want.set(COLORS[mood]);
    color.lerp(want, reduced ? 1 : 0.14);
    ink.color.copy(color);

    const s = ms / 1000, still = reduced || mood === "danger";
    const bob = still ? 0 : Math.sin(s * 1.7) * 0.035;
    const ht = Math.min(1, (ms - hop) / 620), jump = ht < 1 && !reduced ? Math.sin(ht * Math.PI) * 0.3 : 0;
    const squash = ht < 1 && !reduced ? Math.sin(ht * Math.PI * 3) * 0.09 * (1 - ht) : 0;
    const pulse = mood === "listen" && !still ? Math.sin(s * 3) * 0.012 : 0;
    const fly = t < 1 ? Math.sin(t * Math.PI) : 0;
    nib.position.set(p.x - w / 2, h / 2 - p.y + (bob + jump) * p.s, 0);
    nib.scale.setScalar(p.s * 0.97);
    // Seen off-centre, the face would seem to look away. Turn it back to the viewer.
    nib.rotation.y = -Math.atan2(nib.position.x, DIST);
    nib.rotation.x = Math.atan2(nib.position.y, DIST);
    head.scale.set(1 - squash + pulse, 1 + squash + pulse + fly * 0.12, 1 - squash + pulse);

    if (look.mx != null && !reduced) {
      look.tx = Math.max(-1, Math.min(1, (look.mx - p.x) / (w * 0.4)));
      look.ty = Math.max(-1, Math.min(1, (look.my - p.y) / (h * 0.5)));
    } else if (!reduced) { look.tx = Math.sin(s * 0.5) * 0.35; look.ty = 0; }
    const ty = mood === "think" ? -0.9 : look.ty;
    look.x += (look.tx - look.x) * 0.09;
    look.y += (ty - look.y) * 0.09;
    head.rotation.set(look.y * 0.22, look.x * 0.34, -look.x * 0.07 + (t < 1 && from ? Math.sign(to.x - place(from).x) * -0.25 * fly : 0));

    const wide = mood === "danger" ? 1.32 : 1;
    const beat = s % 4.2, blink = !still && beat < 0.16 ? Math.max(0.08, Math.abs(beat / 0.08 - 1)) : 1;
    for (const eye of eyes) {
      const x = eye.userData.side * 0.27 + look.x * 0.1, y = -0.27 - look.y * 0.1;
      // The body near the eyes is close to a sphere of radius .79 centred at y = -.24.
      eye.position.set(x, y, Math.sqrt(Math.max(0.1, 0.79 * 0.79 - x * x - (y + 0.24) ** 2)) + 0.005);
      eye.scale.set(0.095 * wide, 0.155 * wide * (mood === "done" ? 0.8 : 1) * blink, 0.04);
      eye.rotation.y = Math.atan2(eye.position.x, eye.position.z);
    }

    const hasRing = here.hasAttribute("data-ring");
    if (hasRing && !hadRing) ringAt = ms;
    hadRing = hasRing;
    tilt.visible = hasRing;
    if (hasRing) {
      const g = reduced ? 1 : ease(Math.min(1, (ms - ringAt - 250) / 1300));
      loopGeo.setDrawRange(0, Math.max(0, Math.floor((loopCount * g) / 3) * 3));
      tilt.rotation.set(0.5 + (reduced ? 0 : Math.sin(s * 0.45) * 0.28) + look.y * 0.2, (reduced ? 0.25 : Math.sin(s * 0.6) * 0.5) + look.x * 0.2, 0.12);
    }
    gl.render(scene, cam);
  }
  return { frame, hold: (el) => { held = el; canvas.classList.toggle("over", !!el); }, hop: () => { hop = performance.now(); }, size };
}
