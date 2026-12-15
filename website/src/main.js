import { startDrop } from "./drop.js";
import { firstSlip, hintFor, guard, parsePlan, compare, helpFor } from "./logic.js";

const $ = (q, el = document) => el.querySelector(q), $$ = (q, el = document) => [...el.querySelectorAll(q)];
const reduced = matchMedia("(prefers-reduced-motion: reduce)").matches;
const NS = "http://www.w3.org/2000/svg";
const clamp = (v, a = 0, b = 1) => Math.max(a, Math.min(b, v));

if (window.NIB_GITHUB) $$("[data-github]").forEach((a) => { a.href = window.NIB_GITHUB; });

/* ---------- Ink, drawn the way the app draws it ---------- */
function boxIn(el, root) {
  let x = 0, y = 0, n = el;
  while (n && n !== root) { x += n.offsetLeft; y += n.offsetTop; n = n.offsetParent; }
  return { x, y, w: el.offsetWidth, h: el.offsetHeight };
}
function circlePath(b, pad) {
  const cx = b.x + b.w / 2, cy = b.y + b.h / 2, rx = b.w / 2 + pad, ry = b.h / 2 + pad, out = [];
  for (let i = 0; i <= 48; i++) {
    const a = ((-100 + (375 * i) / 48) * Math.PI) / 180, k = 1 + (0.1 * i) / 48;
    out.push(`${(cx + Math.cos(a) * rx * k).toFixed(1)} ${(cy + Math.sin(a) * ry * k).toFixed(1)}`);
  }
  return "M" + out.join("L");
}
function ink(svg, marks) {
  svg.replaceChildren(...marks.map(([cls, d]) => {
    const p = document.createElementNS(NS, "path");
    p.setAttribute("d", d); p.setAttribute("pathLength", "1"); p.setAttribute("class", cls);
    return p;
  }));
}
const tickPath = (x, y) => `M${x} ${y}l9 10 18-24`;

/* ---------- Drop ---------- */
const drop = startDrop($("#ink3d"), reduced);
if (drop) document.documentElement.classList.add("gl");
const moods = [["think", "Now it’s thinking. Watch the eyes."], ["done", "Done. You got it right."], ["danger", "Danger. Red is only for this."], ["unsure", "Not sure. It says so, and draws nothing."], ["listen", "Nib is listening. Give it a poke."]];
let mi = 0;
$(".hero-spot").addEventListener("click", (e) => {
  const [m, line] = moods[mi++ % moods.length];
  e.currentTarget.dataset.mood = m;
  $("#mood-line").textContent = line;
  drop?.hop();
});

/* ---------- Endless strips: fill the width, then wrap by one list ---------- */
const loops = $$(".loop").map((el) => {
  const list = $("ul", el), L = { el, list, speed: +el.dataset.speed, x: 0, hold: false, seen: false, w: 1 };
  L.fit = () => {
    L.w = list.offsetWidth;
    const need = Math.ceil(innerWidth / L.w) + 1;
    while (el.children.length < (reduced ? 1 : need)) {
      const c = list.cloneNode(true);
      c.setAttribute("aria-hidden", "true");
      el.append(c);
    }
  };
  const strip = el.parentElement;
  strip.addEventListener("pointerenter", (e) => { L.hold = e.pointerType === "mouse"; });
  strip.addEventListener("pointerleave", () => { L.hold = false; });
  new IntersectionObserver(([e]) => { L.seen = e.isIntersecting; }).observe(strip);
  return L;
});

/* ---------- Ink dripping from one section into the next ---------- */
const drips = [];
if (!reduced) {
  const fills = { why: "#3D5AFE", moments: "#fff", maths: "#B9C4FF", price: "#fff", danger: "#FFC53D", anything: "#14161C", inside: "#3D5AFE", reply: "#2A2E39", memory: "#fff", tuesday: "#B9C4FF", hardware: "#fff", status: "#14161C", end: "#12B886" };
  Object.entries(fills).forEach(([id, fill], n) => {
    const svg = document.createElementNS(NS, "svg"), path = document.createElementNS(NS, "path");
    svg.setAttribute("class", "drip"); svg.setAttribute("viewBox", "0 0 1200 100"); svg.setAttribute("preserveAspectRatio", "none"); svg.setAttribute("aria-hidden", "true");
    path.setAttribute("fill", fill);
    svg.append(path);
    const sec = document.getElementById(id);
    sec.prepend(svg);
    drips.push({ svg, sec, path, n });
  });
}
function drawDrip({ path, n }, k) {
  const count = innerWidth < 861 ? 5 : 9, step = 1200 / count;
  let d = "M0 0H1200V6";
  for (let i = count - 1; i >= 0; i--) {
    const seed = Math.abs(Math.sin((i + 1) * 12.9 + n * 7.7)), len = 10 + k * (14 + 72 * seed * seed);
    const r = (i + 1) * step, l = i * step, c = l + step / 2, half = step * (0.16 + 0.1 * seed);
    d += `C${r - step * 0.16} 6 ${c + half} 8 ${c + half} ${len * 0.62}C${c + half} ${len * 1.12} ${c - half} ${len * 1.12} ${c - half} ${len * 0.62}C${c - half} 8 ${l + step * 0.16} 6 ${l} 6`;
  }
  path.setAttribute("d", d + "Z");
}

/* ---------- Phone: three moments, and the first one can be tapped ---------- */
const face = $(".face"), phone = $("#phone"), faceInk = $(".ink", face), say = $(".say", face), subs = $$("#scr-stuck .sub"), screens = $$(".scr", face), beats = $$(".beats li");
let beat = 0, sub = 0;
function drawPhone() {
  say.className = "say";
  if (beat === 0) {
    const s = subs[sub], hit = $(".hit", s);
    say.textContent = s.dataset.say;
    if (sub === 3) say.classList.add("green");
    ink(faceInk, hit ? [["c", circlePath(boxIn(hit, face), 7)]] : []);
  } else if (beat === 1) {
    say.textContent = "Same one, 10K elsewhere";
    ink(faceInk, [["c", circlePath(boxIn($("#scr-buy .hit"), face), 9)]]);
  } else {
    say.textContent = "Stop. Your bank will never ask for this code.";
    say.classList.add("red");
    const b = boxIn($("#scr-bank .hit"), face);
    ink(faceInk, [["strike", `M${b.x - 4} ${b.y + b.h * 0.85}C${b.x + b.w * 0.3} ${b.y + b.h * 0.2} ${b.x + b.w * 0.6} ${b.y + b.h} ${b.x + b.w + 4} ${b.y + 4}`]]);
  }
}
function setSub(n) { sub = n; subs.forEach((s, i) => s.classList.toggle("on", i === n)); drawPhone(); }
function setBeat(n) {
  if (n === beat) return;
  beat = n;
  beats.forEach((b, i) => b.classList.toggle("on", i === n));
  screens.forEach((s, i) => s.classList.toggle("on", i === n));
  drawPhone();
}
subs.forEach((s, i) => {
  $(".hit", s)?.addEventListener("click", () => { setSub(i + 1); const next = $("button", subs[i + 1]); next?.focus({ preventScroll: true }); });
  $(".again", s)?.addEventListener("click", () => setSub(0));
});

/* ---------- Architecture stack ---------- */
const stack = $("#stack"), slabs = $$(".slab", stack), parts = $$(".parts li");
let part = 0;
slabs[0].classList.add("on");
function setPart(n) {
  if (n === part) return;
  part = n;
  slabs.forEach((s, i) => s.classList.toggle("on", i === n));
  parts.forEach((s, i) => s.classList.toggle("on", i === n));
}

/* ---------- Maths ---------- */
const linesEl = $("#lines"), inputs = $$("input", linesEl), note = $("#maths-note"), mSpot = $("#maths-spot");
let mTimer;
function checkMaths() {
  const vals = inputs.map((i) => i.value), svg = $(".ink", linesEl);
  const textWidth = (i) => {
    const c = (checkMaths.c ||= document.createElement("canvas").getContext("2d")), cs = getComputedStyle(inputs[i]);
    c.font = `${cs.fontWeight} ${cs.fontSize} "Noto Serif"`;
    return { w: Math.min(c.measureText(vals[i]).width, inputs[i].clientWidth - 40), pad: parseFloat(cs.paddingLeft) };
  };
  const last = vals.findLastIndex((v) => v.trim());
  note.className = "note";
  try {
    if (last < 0) throw new Error("Write a line first");
    const slip = firstSlip(vals);
    if (slip) {
      const b = boxIn(inputs[slip.index], linesEl), t = textWidth(slip.index);
      ink(svg, [["c", circlePath({ x: b.x + t.pad, y: b.y + 12, w: t.w, h: b.h - 24 }, 9)]]);
      note.textContent = hintFor(slip.before);
      mSpot.dataset.mood = "wait";
    } else if (last === 0) {
      ink(svg, []);
      note.textContent = "Good start. What’s your next line?";
      mSpot.dataset.mood = "listen";
    } else {
      const b = boxIn(inputs[last], linesEl), t = textWidth(last);
      ink(svg, [["tick", tickPath(b.x + t.pad + t.w + 22, b.y + b.h / 2)]]);
      note.textContent = "Every line agrees. You found it yourself.";
      note.classList.add("ok");
      if (mSpot.dataset.mood !== "done") drop?.hop();
      mSpot.dataset.mood = "done";
    }
  } catch (e) {
    ink(svg, []);
    note.textContent = `I can’t check this one. ${e.message}.`;
    note.classList.add("huh");
    mSpot.dataset.mood = "unsure";
  }
}
inputs.forEach((i) => i.addEventListener("input", () => { clearTimeout(mTimer); mSpot.dataset.mood = "think"; mTimer = setTimeout(checkMaths, 450); }));
$$("[data-set]").forEach((b) => b.addEventListener("click", () => { b.dataset.set.split("|").forEach((v, i) => { inputs[i].value = v; }); checkMaths(); }));

/* ---------- Price ---------- */
const saved = { size: "1 TB", price: 10900, delivery: 100, offer: 1000, seller: "Boltkart", returnDays: 10, warranty: 1 };
const pick = (n) => $(`input[name=${n}]:checked`).value;
function checkPrice() {
  const seen = { price: +$("#p-seen").value, size: pick("size") };
  const v = compare(seen, { ...saved, stars: +pick("stars") }, !!pick("card"));
  $("#p-out").textContent = seen.price.toLocaleString("en-IN");
  $("#verdict").dataset.k = v.kind;
  $(".v-title").textContent = v.title;
  $(".v-sum").textContent = v.lines[0] || "";
  $(".v-seller").textContent = v.lines[1] || "";
}
$(".knobs").addEventListener("input", checkPrice);
checkPrice();

/* ---------- Scam rule ---------- */
const gText = $("#g-text"), gMsg = $("#g-msg"), gKnown = $("#g-known"), alarm = $("#alarm");
function checkGuard() {
  const r = guard(gText.value, gMsg.checked, gKnown.checked), spot = $("#danger-spot");
  if (r.scam && spot.dataset.mood !== "danger") drop?.hop();
  spot.dataset.mood = r.scam ? "danger" : "unsure";
  alarm.classList.toggle("scam", r.scam);
  $(".a-title").textContent = r.scam ? "Stop. Your bank will never ask for this code." : "No red ink for this one";
  $(".a-why").textContent = r.scam
    ? r.rush ? "This page asks for a code, and it’s rushing you." : "This page asks for a code, and it came from a message."
    : gKnown.checked && r.code ? "It’s a site you trust, so asking for a code is normal."
    : r.rush ? "It’s rushing you, but it isn’t asking for a code. That doesn’t mean it’s safe."
    : r.code ? "It asks for a code, but nothing else looks off. That doesn’t mean it’s safe."
    : "It isn’t asking for a code. That doesn’t mean it’s safe.";
}
[gText, gMsg, gKnown].forEach((e) => e.addEventListener("input", checkGuard));
$$("[data-text]").forEach((b) => b.addEventListener("click", () => { gText.value = b.dataset.text; gMsg.checked = !!b.dataset.msg; gKnown.checked = false; checkGuard(); }));
checkGuard();

/* ---------- The model's reply ---------- */
const mini = $("#mini"), rJson = $("#r-json"), rSay = $("#r-say");
const targets = $$("[data-id]", mini).map((el) => ({ id: +el.dataset.id, label: el.textContent, el }));
function checkReply() {
  const { plan, why } = parsePlan(rJson.value, targets);
  rSay.classList.toggle("no", !plan);
  rSay.textContent = plan ? plan.say : `Nothing drawn. ${why}`;
  const box = (id) => boxIn(targets.find((t) => t.id === id).el, mini);
  ink($(".ink", mini), (plan?.strokes ?? []).flatMap((s) => {
    const b = box(s.target);
    if (s.ink === "CIRCLE") return [["c", circlePath(b, 8)]];
    if (s.ink === "STRIKE") return [["strike", `M${b.x - 8} ${b.y + b.h}L${b.x + b.w + 8} ${b.y}`]];
    if (s.ink === "TICK") return [["tick", tickPath(b.x + b.w / 2 - 12, b.y + b.h / 2)]];
    const a = box(s.from), x1 = a.x + a.w / 2, y1 = a.y + a.h + 6, x2 = b.x + b.w / 2, y2 = b.y - 8;
    if (s.from === s.target) return [["c", circlePath(b, 8)]];
    return [["a", `M${x1} ${y1}Q${x1} ${(y1 + y2) / 2 + 30} ${x2} ${y2}`], ["a", `M${x2 - 20} ${y2 - 6}L${x2} ${y2}L${x2 - 3} ${y2 - 21}`]];
  }));
}
rJson.addEventListener("input", checkReply);
$$("[data-reply]").forEach((b) => b.addEventListener("click", () => {
  const o = JSON.parse(b.dataset.reply), s = JSON.stringify(o.strokes[0]).replace(/([{:,])/g, "$1 ").replace("}", " }");
  rJson.value = `{\n  "say": ${JSON.stringify(o.say)},\n  "strokes": [\n    ${s}\n  ]\n}`;
  checkReply();
}));

/* ---------- Memory ---------- */
const help = { draw: ["It draws the circle straight away.", "listen"], hint: ["It gives a hint first, then draws after 5 seconds.", "think"], words: ["It only says a few words. She’s got this.", "done"] };
$("#g-range").addEventListener("input", (e) => {
  const n = +e.target.value, [line, mood] = help[helpFor(n)];
  $("#g-n").textContent = n; $("#g-w").textContent = n === 1 ? "photo" : "photos";
  $("#g-help").textContent = line;
  $("#mem-spot").dataset.mood = mood;
});
$$("#mem li").forEach((li) => {
  const b = $("button", li);
  b.setAttribute("aria-label", `Delete: ${$("span", li).textContent}`);
  b.addEventListener("click", () => {
    li.classList.add("gone");
    setTimeout(() => {
      const next = li.nextElementSibling || li.previousElementSibling;
      li.remove();
      if (next) $("button", next).focus({ preventScroll: true });
      $("#mem-note").textContent = $$("#mem li").length ? "Gone, for good. It was only ever on the phone." : "Nothing left. Nib starts fresh.";
    }, reduced ? 0 : 250);
  });
});

/* ---------- Entrances ---------- */
if (!reduced) {
  const io = new IntersectionObserver((es) => es.forEach((e) => { if (e.isIntersecting) { e.target.classList.add("in-view"); io.unobserve(e.target); } }), { rootMargin: "0px 0px -8% 0px" });
  const sets = [".hero-copy>*", ".why h2", ".why-mom,.why-kid", ".nums div", ".moments h2", ".maths-copy>:not(.spot)", ".lines input", ".price>h2,.verdict,.knobs", ".price-facts li", ".danger-copy>*", ".danger-more>*", ".any-head>*", ".inside h2", ".reply-head>*,.reply-ed", ".budget>*", ".mem-copy>*", ".mem-list", ".nudge li", "#tuesday h2", ".jobs li", ".light>*", ".status>h2,.status>.lead", ".cols>div", ".targets dl>div", ".faq details", ".close-copy>*", ".word"];
  sets.forEach((q) => $$(q).forEach((el, i) => { el.classList.add("rise"); el.style.setProperty("--d", `${(i % 6) * 75}ms`); io.observe(el); }));
}

/* ---------- One frame loop ---------- */
const pins = $$(".pin").map((el) => { el.style.setProperty("--hold", el.dataset.hold); return el; });
const wall = $(".wall");
let last = 0, phoneT = 0, stackT = 0, vel = 0, lastY = scrollY, px = 0;
addEventListener("pointermove", (e) => { px = e.clientX / innerWidth - 0.5; }, { passive: true });
const progress = (el) => { const r = el.getBoundingClientRect(); return clamp(-r.top / (r.height - innerHeight)); };

function tick(ms) {
  const dt = Math.min(0.05, (ms - last) / 1000); last = ms;
  const y = scrollY; vel += ((y - lastY) / Math.max(dt, 0.001) - vel) * 0.12; lastY = y;

  const a = progress(pins[0]), b = progress(pins[1]);
  setBeat(Math.min(2, Math.floor(a * 3)));
  setPart(Math.min(5, Math.floor(b * 6)));
  phoneT += (a - phoneT) * (reduced ? 1 : 0.1);
  stackT += (b - stackT) * (reduced ? 1 : 0.1);
  if (reduced) phone.style.transform = "rotateY(-14deg) rotateX(4deg)";
  else {
    const turn = -30 + 60 * phoneT + Math.sin(phoneT * Math.PI * 6) * 5;
    phone.style.transform = `rotateY(${(turn + px * 14).toFixed(2)}deg) rotateX(${(10 - 14 * phoneT).toFixed(2)}deg) rotateZ(${(3 - 6 * phoneT).toFixed(2)}deg)`;
  }
  const open = reduced ? 1 : clamp(stackT * 7 + 0.25), max = innerWidth < 861 ? innerHeight * 0.064 : innerHeight * 0.098;
  stack.style.setProperty("--gapz", `${(max * open).toFixed(1)}px`);
  stack.style.transform = `rotateX(${reduced ? 58 : (60 - 4 * stackT).toFixed(2)}deg) rotateZ(${reduced ? -36 : (-46 + 26 * stackT + px * 10).toFixed(2)}deg)`;

  if (!reduced) {
    const r = wall.getBoundingClientRect(), q = clamp((innerHeight * 0.78 - r.top) / (innerHeight * 0.5));
    wall.style.setProperty("--wipe", clamp((q - 0.2) * 2.2).toFixed(3));
    wall.style.setProperty("--arrows", clamp((q - 0.6) * 2.6).toFixed(3));
    for (const L of loops) if (L.seen) {
      L.x -= (L.hold ? 0 : L.speed + Math.min(500, Math.abs(vel) * 0.22)) * dt;
      if (L.x <= -L.w) L.x += L.w;
      L.el.style.transform = `translate3d(${L.x.toFixed(1)}px,0,0)`;
    }
    for (const d of drips) {
      const top = d.sec.getBoundingClientRect().top;
      if (top > -200 && top < innerHeight + 50) drawDrip(d, clamp(1.05 - top / innerHeight));
    }
  }
  drop?.frame(ms);
  requestAnimationFrame(tick);
}
function settle() { loops.forEach((L) => L.fit()); drawPhone(); checkMaths(); checkReply(); }
settle();
document.fonts.ready.then(settle);
let rz; addEventListener("resize", () => { clearTimeout(rz); rz = setTimeout(settle, 150); });
requestAnimationFrame(tick);
