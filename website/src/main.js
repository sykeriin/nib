import { startDrop } from "./drop.js";
import { startPhone } from "./phone.js";
import { startWater } from "./water.js";
import { firstSlip, hintFor, guard, parsePlan, compare } from "./logic.js";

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
const root = document.documentElement;
const guideEl = document.createElement("div");
guideEl.id = "guide";
guideEl.innerHTML = '<svg class="ink" aria-hidden="true"></svg><div class="spot guide-spot" data-mood="listen"></div>';
document.body.append(guideEl);
const guideSpot = $(".guide-spot", guideEl);
guideSpot.classList.remove("spot"); // only used when the drop is held here
const water = startWater($("#water"), reduced);
const drop = startDrop($("#ink3d"), reduced);
if (drop) root.classList.add("gl");

/* ---------- Nib on this page: number the real buttons, pick one, circle it ---------- */
const readout = $("#readout"), ASK = {
  demo: ['.hero a[href*="youtu"]', "Watch this one"],
  deck: ['.hero a[href*="presentation"]', "Tap this one"],
  inside: ['nav a[href="#inside"]', "It’s in here"],
  git: ["nav .nav-git", "Tap this one"],
};
let askTimers = [], askY = 0, pointing = false;
function clearGuide() {
  askTimers.forEach(clearTimeout); askTimers = [];
  if (!pointing) return;
  pointing = false;
  $$(".tag,.tell", guideEl).forEach((e) => e.remove());
  ink($(".ink", guideEl), []);
  drop?.hold(null);
  $(".hero-spot").dataset.mood = "listen";
}
function askPage(key) {
  clearGuide();
  pointing = true; askY = scrollY;
  const [q, words] = ASK[key], target = $(q), later = (ms, f) => askTimers.push(setTimeout(f, reduced ? 0 : ms));
  const all = $$("a,button").filter((e) => {
    const r = e.getBoundingClientRect();
    return r.width && r.top >= 0 && r.bottom <= innerHeight && !e.closest("#ask,.skip") && getComputedStyle(e).visibility !== "hidden";
  });
  if (!all.includes(target)) all.push(target);
  const n = all.indexOf(target) + 1;
  $(".hero-spot").dataset.mood = "think";
  readout.textContent = `Reading ${all.length} things you could tap`;
  all.forEach((e, i) => {
    const r = e.getBoundingClientRect(), t = document.createElement("span");
    t.className = "tag"; t.textContent = i + 1;
    t.style.cssText = `left:${Math.max(14, r.left)}px;top:${r.top + scrollY}px;--d:${i * 60}ms`;
    guideEl.append(t);
  });
  later(1000, () => { const c = document.createElement("code"); c.textContent = `{ "ink": "circle", "target": ${n} }`; readout.replaceChildren(c); });
  later(1700, () => {
    $$(".tag", guideEl).forEach((t, i) => { if (i !== n - 1) t.classList.add("out"); });
    const r = target.getBoundingClientRect(), b = { x: r.left, y: r.top + scrollY, w: r.width, h: r.height };
    ink($(".ink", guideEl), [["c", circlePath(b, 12)]]);
    const tell = document.createElement("p");
    tell.className = "tell"; tell.textContent = words;
    guideEl.append(tell);
    const total = 66 + tell.offsetWidth, x = clamp(b.x + b.w / 2 - total / 2, 16, root.clientWidth - total - 16), y = b.y + b.h + 30;
    tell.style.left = `${x + 66}px`; tell.style.top = `${y + 12}px`;
    guideSpot.style.left = `${x}px`; guideSpot.style.top = `${y}px`;
    $(".hero-spot").dataset.mood = "listen";
    // On a phone the buttons stack, so the words go beside the circle and the drop stays put.
    if (innerWidth < 481 && b.x + b.w + 20 + tell.offsetWidth < root.clientWidth - 4) { tell.style.left = `${b.x + b.w + 20}px`; tell.style.top = `${b.y + (b.h - tell.offsetHeight) / 2}px`; return; }
    drop?.hold(guideSpot);
    if (drop && !reduced) later(5200, () => { drop.hold(null); tell.style.left = `${b.x + b.w / 2 - tell.offsetWidth / 2}px`; });
  });
}
$$("[data-ask]").forEach((b) => b.addEventListener("click", () => askPage(b.dataset.ask)));
addEventListener("click", (e) => { if (pointing && !e.target.closest("[data-ask]")) clearGuide(); });
addEventListener("resize", clearGuide);
if (!reduced) setTimeout(() => { if (scrollY < 40 && !pointing && !document.activeElement?.closest?.("#ask")) askPage("demo"); }, 1800);

/* ---------- The wall of text: every word falls except three ---------- */
const wall = $("#wall"), wallStage = $(".stage", wall), wallInk = $(".ink", wall), three = $$(".three h2 span", wall), threeLead = $(".three .lead", wall), wallSpot = $(".wall-spot", wall);
const wordsEl = $$(".essay i", wall);
let fallers = [], keys = [], wallOn = false;
if (!reduced) wall.classList.add("live");
function fitWall() {
  if (reduced) return;
  const k = parseFloat(getComputedStyle(wordsEl[0]).fontSize) / parseFloat(getComputedStyle(three[0]).fontSize);
  const from = wordsEl.filter((e) => "k" in e.dataset);
  fallers = wordsEl.filter((e) => !("k" in e.dataset)).map((el, i) => ({ el, d: ((i * 37) % 101) / 101, r: ((i * 53) % 61) - 30 }));
  keys = three.map((el, i) => {
    const a = boxIn(from[i], wallStage), b = boxIn(el, wallStage);
    from[i].style.opacity = 0;
    // line boxes differ in height, so line the words up by their centres
    return { el, k, x: a.x - b.x, y: a.y + a.h / 2 - (b.y + (b.h * k) / 2) };
  });
}
const smooth = (t) => t * t * (3 - 2 * t);
function frameWall(p) {
  for (const { el, d, r } of fallers) {
    const t = clamp((p - 0.1 - d * 0.28) / 0.22);
    el.style.transform = t ? `translate3d(0,${(t * t * 70).toFixed(1)}vh,0) rotate(${(r * t).toFixed(1)}deg)` : "";
    el.style.opacity = (1 - t * t).toFixed(3);
  }
  const g = smooth(clamp((p - 0.36) / 0.28));
  for (const { el, x, y, k } of keys) el.style.transform = `translate3d(${(x * (1 - g)).toFixed(1)}px,${(y * (1 - g)).toFixed(1)}px,0) scale(${(k + (1 - k) * g).toFixed(4)})`;
  threeLead.style.opacity = clamp((p - 0.68) / 0.08);
  wallSpot.style.transform = `translateY(${((1 - smooth(clamp((p - 0.5) / 0.2))) * 60).toFixed(1)}vh)`;
  const on = p > 0.64;
  if (on !== wallOn) {
    wallOn = on;
    wallSpot.dataset.mood = on ? "listen" : "wait";
    ink(wallInk, on ? [["c", circlePath(boxIn($(".three h2", wall), wallStage), innerWidth < 861 ? 10 : 26)]] : []);
    if (on) drop?.hop();
  }
}

/* ---------- Inside: one scroll takes the phone apart ---------- */
const trace = $("#trace");
if (!reduced) trace.classList.add("live"); // the canvas needs its size before three.js starts
const phone = reduced ? null : startPhone($("#phone3d"), reduced), steps = $$(".step", trace), labels = $$("#labels button"), clock = $("#clock"), clockN = $("b", clock);
const LAST = steps.length - 1, TIMES = [0, 0.1, 1.2, 1.2, 1.2, 1.2, 1.2, 1.2];
const LAYER = ["Ink: a see-through sheet over everything. InkView.kt", "Your app: untouched. Nib never changes it.", "Reader: turns the screen into a numbered list. NibService.kt", "Rules: plain code that can say no to the AI. Plan.kt", "Gemma 4 E2B: a 2.58 GB model, running on the phone’s GPU. Brain.kt", "Memory: plain sentences you can read and delete. Memory.kt"];
const PART = { chip: "The Snapdragon’s GPU runs Gemma. Moving it to the NPU is planned.", key: "Hold volume down to ask. The microphones do the rest.", screen: "Ink is drawn at the screen’s own 165 Hz.", camera: "For paper: homework, labels, signs.", finger: "A scam page only opens again with your fingerprint.", haptic: "A strong buzz comes with red ink.", ir: "Planned: “set it to 24” for the AC, by infrared." };
let traceF = 0;
if (phone) phone.part("chip");
else { $(".inside-head .lead").textContent = "Here is every step, inside the phone.";
  trace.classList.remove("live"); $("#parts").remove(); $("#layer-note").textContent = "The AI, the rules and the memory live here, not on a server."; }
const press = (list, el) => list.forEach((b) => b.setAttribute("aria-pressed", b === el));
labels.forEach((b, i) => b.addEventListener("click", () => {
  const off = b.getAttribute("aria-pressed") === "true";
  press(labels, off ? null : b);
  phone?.pick(off ? -1 : i);
  $("#layer-note").textContent = off ? "The AI, the rules and the memory live here, not on a server. Tap a layer." : LAYER[i];
}));
const partBtns = $$("#parts button");
partBtns.forEach((b) => b.addEventListener("click", () => { press(partBtns, b); phone?.part(b.dataset.part); $("#part-note").textContent = PART[b.dataset.part]; }));
press(labels, null); press(partBtns, partBtns[0]);
$("#part-note").textContent = phone ? PART.chip : "Volume key, microphones, cameras, fingerprint reader, buzzer, 165 Hz screen and the Snapdragon’s GPU. Infrared is planned.";
function frameTrace(ms, p) {
  const f = p * LAST, small = innerWidth < 861;
  traceF = f;
  steps.forEach((el, i) => {
    const d = f - i, o = clamp(1.9 - Math.abs(d) * 3.4) * (i === 0 && d < 0 ? 1 : 1);
    el.style.opacity = o.toFixed(3);
    el.style.visibility = o > 0.01 ? "visible" : "hidden";
    el.style.transform = `translate3d(0,${(-d * (small ? 60 : 190)).toFixed(1)}px,0)${small ? "" : " translateY(-50%)"}`;
    el.classList.toggle("on", o > 0.6);
  });
  const i = Math.min(LAST - 1, Math.floor(f)), t = clamp((f - i - 0.15) / 0.7);
  clockN.textContent = (TIMES[i] + (TIMES[i + 1] - TIMES[i]) * t).toFixed(1);
  clock.style.opacity = clamp((5.5 - f) * 3);
  phone.frame(ms, f, labels);
}

/* ---------- Playground ---------- */
const pSpot = $("#play-spot"), tabs = $$("[role=tab]"), moodOf = {};
let openTab = "maths";
const mood = (tab, m) => {
  const changed = moodOf[tab] !== m;
  moodOf[tab] = m;
  if (tab !== openTab) return;
  pSpot.dataset.mood = m;
  if (changed && (m === "done" || m === "danger")) drop?.hop();
};
function setTab(b, focus) {
  openTab = b.id.slice(2);
  tabs.forEach((t) => { const on = t === b; t.setAttribute("aria-selected", on); t.tabIndex = on ? 0 : -1; $(`#p-${t.id.slice(2)}`).hidden = !on; });
  if (focus) b.focus();
  ({ maths: checkMaths, price: checkPrice, scam: checkGuard, reply: checkReply })[openTab]();
  pSpot.dataset.mood = moodOf[openTab];
  drop?.hop();
}
tabs.forEach((b, i) => {
  b.addEventListener("click", () => setTab(b));
  b.addEventListener("keydown", (e) => {
    const to = { ArrowRight: i + 1, ArrowLeft: i - 1, Home: 0, End: tabs.length - 1 }[e.key];
    if (to == null) return;
    e.preventDefault(); setTab(tabs.at(to % tabs.length), true);
  });
});

/* ---------- Maths ---------- */
const linesEl = $("#lines"), inputs = $$("input", linesEl), note = $("#maths-note");
let mTimer;
function checkMaths() {
  const vals = inputs.map((i) => i.value), svg = $(".ink", linesEl);
  const textWidth = (i) => {
    const c = (checkMaths.c ||= document.createElement("canvas").getContext("2d")), cs = getComputedStyle(inputs[i]);
    c.font = `${cs.fontWeight} ${cs.fontSize} "Noto Serif"`;
    return { w: Math.min(c.measureText(vals[i]).width, inputs[i].clientWidth - 40), pad: parseFloat(cs.paddingLeft) };
  };
  const last = vals.findLastIndex((v) => v.trim());
  note.className = "big";
  try {
    if (last < 0) throw new Error("Write a line first");
    const slip = firstSlip(vals);
    if (slip) {
      const b = boxIn(inputs[slip.index], linesEl), t = textWidth(slip.index);
      ink(svg, [["c", circlePath({ x: b.x + t.pad, y: b.y + 12, w: t.w, h: b.h - 24 }, 9)]]);
      note.textContent = hintFor(slip.before);
      mood("maths", "wait");
    } else if (last === 0) {
      ink(svg, []);
      note.textContent = "Good start. What’s your next line?";
      mood("maths", "listen");
    } else {
      const b = boxIn(inputs[last], linesEl), t = textWidth(last);
      ink(svg, [["tick", tickPath(b.x + t.pad + t.w + 22, b.y + b.h / 2)]]);
      note.textContent = "Every line agrees. You found it yourself.";
      note.classList.add("ok");
      mood("maths", "done");
    }
  } catch (e) {
    ink(svg, []);
    note.textContent = `I can’t check this one. ${e.message}.`;
    mood("maths", "unsure");
  }
}
inputs.forEach((i) => i.addEventListener("input", () => { clearTimeout(mTimer); mood("maths", "think"); mTimer = setTimeout(checkMaths, 450); }));
$$("[data-set]").forEach((b) => b.addEventListener("click", () => { b.dataset.set.split("|").forEach((v, i) => { inputs[i].value = v; }); checkMaths(); }));

/* ---------- Price ---------- */
const saved = { size: "1 TB", price: 10900, delivery: 100, offer: 1000, seller: "Boltkart", returnDays: 10, warranty: 1 };
const pick = (n) => $(`input[name=${n}]:checked`).value;
function checkPrice() {
  const seen = { price: +$("#p-seen").value, size: pick("size") };
  const v = compare(seen, { ...saved, stars: +pick("stars") }, !!pick("card"));
  $("#p-out").textContent = seen.price.toLocaleString("en-IN");
  $("#verdict").dataset.k = v.kind;
  mood("price", { fair: "done", unsure: "unsure", careful: "unsure" }[v.kind] || "wait");
  $(".v-title").textContent = v.title;
  $(".v-sum").textContent = v.lines[0] || "";
  $(".v-seller").textContent = v.lines[1] || "";
}
$(".knobs").addEventListener("input", checkPrice);

/* ---------- Scam rule ---------- */
const gText = $("#g-text"), gMsg = $("#g-msg"), gKnown = $("#g-known"), alarm = $("#alarm");
function checkGuard() {
  const r = guard(gText.value, gMsg.checked, gKnown.checked);
  mood("scam", r.scam ? "danger" : "unsure");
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

/* ---------- The model's reply ---------- */
const mini = $("#mini"), rJson = $("#r-json"), rSay = $("#r-say");
const targets = $$("[data-id]", mini).map((el) => ({ id: +el.dataset.id, label: el.textContent, el }));
function checkReply() {
  const { plan, why } = parsePlan(rJson.value, targets);
  rSay.classList.toggle("no", !plan);
  rSay.textContent = plan ? plan.say : `Nothing drawn. ${why}`;
  mood("reply", plan ? "listen" : "unsure");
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

/* ---------- The endless ring ---------- */
const ring = $("#ring"), drum = $(".drum", ring), N = 12;
let ringA = 0, ringV = 0, ringSeen = false, ringDrag = null, cards = $$("li", drum), ringR = 0;
if (!reduced) {
  cards.forEach((c) => { const d = c.cloneNode(true); d.setAttribute("aria-hidden", "true"); drum.append(d); });
  cards = $$("li", drum);
  ring.classList.add("live");
  new IntersectionObserver(([e]) => { ringSeen = e.isIntersecting; }).observe(ring);
  ring.addEventListener("pointerdown", (e) => { ringDrag = e.clientX; ringV = 0; ring.setPointerCapture(e.pointerId); });
  ring.addEventListener("pointermove", (e) => { if (ringDrag == null) return; const d = ((e.clientX - ringDrag) / ringR) * 57.3; ringA += d; ringV = d * 60; ringDrag = e.clientX; });
  ["pointerup", "pointercancel"].forEach((n) => ring.addEventListener(n, () => { ringDrag = null; }));
}
function fitRing() {
  if (reduced) return;
  const w = cards[0].offsetWidth;
  ringR = ((w + 26) * N) / (2 * Math.PI);
}
function frameRing(dt, push) {
  if (ringDrag == null) { ringV += (-9 - ringV) * 0.03; ringA += (ringV + clamp(push * -0.02, -60, 60)) * dt; }
  drum.style.transform = `translateZ(${-ringR}px) rotateX(-7deg) rotateY(${ringA.toFixed(2)}deg)`;
  cards.forEach((c, i) => {
    const a = (i * 360) / N, front = Math.cos(((a + ringA) * Math.PI) / 180);
    c.style.transform = `rotateY(${a}deg) translateZ(${ringR}px)`;
    c.style.opacity = clamp((front + 0.3) / 0.75).toFixed(2); // the far side fades into the water
  });
}

/* ---------- Entrances ---------- */
if (!reduced) {
  const io = new IntersectionObserver((es) => es.forEach((e) => { if (e.isIntersecting) { e.target.classList.add("in-view"); io.unobserve(e.target); } }), { rootMargin: "0px 0px -8% 0px" });
  ["h1,.hero-copy,.ask", ".inside-head>*", ".play-head h2,.tabs", ".next .in>*", ".close-copy>*"].forEach((q) => $$(q).forEach((el, i) => { el.classList.add("rise"); el.style.setProperty("--d", `${i * 90}ms`); io.observe(el); }));
}

/* ---------- One frame loop ---------- */
let last = 0, lastY = scrollY, vel = 0, wallT = 0, traceT = 0;
const near = (r) => r.top < innerHeight && r.bottom > 0;
const along = (r) => clamp(-r.top / (r.height - innerHeight));
function tick(ms) {
  const dt = Math.min(0.05, (ms - last) / 1000); last = ms;
  const y = scrollY; vel += ((y - lastY) / Math.max(dt, 0.001) - vel) * 0.1; lastY = y;
  if (pointing && Math.abs(y - askY) > innerHeight * 0.35) clearGuide();
  if (!reduced) {
    const a = wall.getBoundingClientRect(), b = trace.getBoundingClientRect();
    wallT += (along(a) - wallT) * 0.18; traceT += (along(b) - traceT) * 0.14;
    if (near(a)) frameWall(wallT);
    if (phone && near(b)) frameTrace(ms, traceT);
    if (ringSeen) frameRing(dt, vel);
  }
  if (!reduced) water?.frame(ms, y);
  drop?.frame(ms);
  requestAnimationFrame(tick);
}
function settle() { fitWall(); fitRing(); if (wallOn) { wallOn = false; } ({ maths: checkMaths, reply: checkReply })[openTab]?.(); }
const seen = $("#p-seen"), fillRange = () => seen.style.setProperty("--p", `${((seen.value - seen.min) / (seen.max - seen.min)) * 100}%`);
seen.addEventListener("input", fillRange); fillRange();
checkPrice(); checkGuard(); checkReply();
settle();
document.fonts.ready.then(settle);
let rz; addEventListener("resize", () => { clearTimeout(rz); rz = setTimeout(settle, 150); });
requestAnimationFrame(tick);
