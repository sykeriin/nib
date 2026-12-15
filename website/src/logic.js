// JavaScript ports of the app's own rules, so the demos behave like the Kotlin.
// Sources: MathCheck.kt, Guard.kt, Plan.kt, PriceCheck.kt, Memory.kt

/* ---------- MathCheck.kt ---------- */
function parseLinear(text) {
  const s = text.replace(/\s/g, "").replace(/−/g, "-").replace(/×/g, "*").toLowerCase();
  let i = 0;
  const need = (ok, why) => { if (!ok) throw new Error(why); };
  const digit = (c) => c >= "0" && c <= "9";
  function sum() {
    let v = product();
    while (s[i] === "+" || s[i] === "-") {
      const k = s[i++] === "+" ? 1 : -1;
      const r = product();
      v = { a: v.a + k * r.a, b: v.b + k * r.b };
    }
    return v;
  }
  function product() {
    let v = factor();
    while (i < s.length && ("*/(x".includes(s[i]) || digit(s[i]))) {
      const divide = s[i] === "/";
      if (s[i] === "*" || s[i] === "/") i++;
      const r = factor();
      if (divide) {
        need(r.a === 0 && r.b !== 0, "Can't divide by that");
        v = { a: v.a / r.b, b: v.b / r.b };
      } else {
        need(v.a === 0 || r.a === 0, "x squared isn't supported");
        v = { a: v.a * r.b + r.a * v.b, b: v.b * r.b };
      }
    }
    return v;
  }
  function factor() {
    need(i < s.length, "The line ends too early");
    if (s[i] === "-") { i++; const r = factor(); return { a: -r.a, b: -r.b }; }
    if (s[i] === "x") { i++; return { a: 1, b: 0 }; }
    if (s[i] === "(") {
      i++;
      const v = sum();
      need(s[i] === ")", "Missing )");
      i++;
      return v;
    }
    const start = i;
    while (i < s.length && (digit(s[i]) || s[i] === ".")) i++;
    const n = Number(s.slice(start, i));
    need(i > start && !Number.isNaN(n), "Can't read that");
    return { a: 0, b: n };
  }
  const v = sum();
  need(i === s.length, "Can't read that");
  return v;
}

export function solve(line) {
  const sides = line.split("=");
  if (sides.length !== 2) throw new Error("Need exactly one =");
  const l = parseLinear(sides[0]), r = parseLinear(sides[1]);
  if (Math.abs(l.a - r.a) <= 1e-9) throw new Error("No single answer");
  return (r.b - l.b) / (l.a - r.a);
}

export function firstSlip(lines) {
  const real = lines.map((value, index) => ({ value, index })).filter((l) => l.value.trim());
  const answers = real.map((l) => solve(l.value));
  for (let i = 1; i < answers.length; i++)
    if (Math.abs(answers[i] - answers[i - 1]) > 1e-6) return { index: real[i].index, before: real[i - 1].value };
  return null;
}

export function hintFor(before) {
  if (before.includes("(")) return "Look at the bracket. Did everything inside get multiplied?";
  if (before.includes("/")) return "What happens to every term when you divide?";
  if (/[-−]/.test(before)) return "Check the signs. What happens when a term crosses the equals sign?";
  return "What changed between this line and the one above it?";
}

/* ---------- Guard.kt ---------- */
const asksForCode = /\b(otp|one[- ]time (code|password)|verification code|\d[- ]digit code|cvv|(enter|your|share|confirm|atm|upi|card|secret|debit|new)\s+pin)\b/i;
const rushes = /\b(locked|suspended|blocked|within \d+ (minutes|hours)|immediately|urgent(ly)?|lose access)\b/i;

export function guard(text, fromMessage, knownSite) {
  const code = asksForCode.test(text), rush = rushes.test(text);
  return { code, rush, scam: !knownSite && code && (fromMessage || rush) };
}

/* ---------- Plan.kt ---------- */
const linkOrNumber = /(https?:|www\.|\.(com|in|org|net|co|io)\b|\d|@)/i;

function cleanSay(say, label) {
  const words = say.trim().split(/\s+/).filter(Boolean);
  if (!words.length || linkOrNumber.test(say))
    return label && !linkOrNumber.test(label) ? "Tap " + label : "Tap the circled thing";
  return words.slice(0, 10).join(" ");
}

/** Returns {plan} or {why}. The app draws nothing unless there is a plan. */
export function parsePlan(reply, targets) {
  const a = reply.indexOf("{"), b = reply.lastIndexOf("}");
  if (a < 0 || b <= a) return { why: "There's no JSON in that reply." };
  let json;
  try { json = JSON.parse(reply.slice(a, b + 1)); } catch { return { why: "That JSON is broken." }; }
  if (!Array.isArray(json.strokes) || typeof json.say !== "string") return { why: "It needs “say” and “strokes”." };
  const ids = targets.map((t) => t.id);
  const strokes = [];
  for (const s of json.strokes) {
    const ink = String(s?.ink ?? "").toUpperCase();
    if (!["CIRCLE", "ARROW", "STRIKE", "TICK"].includes(ink)) return { why: `“${s?.ink}” isn't an ink Nib knows.` };
    if (!ids.includes(s.target)) return { why: `There's no button ${s.target} on this screen.` };
    if (s.from != null && !ids.includes(s.from)) return { why: `There's no button ${s.from} to start from.` };
    if (ink === "ARROW" && s.from == null) return { why: "An arrow needs somewhere to start." };
    strokes.push({ ink, target: s.target, from: s.from });
  }
  const last = strokes[strokes.length - 1];
  return { plan: { say: cleanSay(json.say, last && targets.find((t) => t.id === last.target).label), strokes } };
}

/* ---------- PriceCheck.kt ---------- */
const money = (n) => n.toLocaleString("en-IN");
const kLabel = (n) => (n % 1000 === 0 ? n / 1000 + "K" : (n / 1000).toFixed(1) + "K");

export function compare(seen, saved, hasCard) {
  if (seen.size !== saved.size) return { kind: "unsure", title: "Not sure it's the same one", lines: ["Different size or version."] };
  const total = saved.price + saved.delivery - (hasCard ? saved.offer : 0);
  if (total >= seen.price) return { kind: "fair", title: "This looks like a fair price", lines: [`Best saved price: ${money(total)}.`] };
  const sum = `${money(saved.price)} + ${money(saved.delivery)} delivery${hasCard ? ` − ${money(saved.offer)} card offer` : ""} = ${money(total)}`;
  const seller = `${saved.seller}: ${saved.stars} stars, ${saved.returnDays} days to return, ${saved.warranty} year warranty`;
  const fine = saved.stars >= 4 && saved.returnDays >= 7 && saved.warranty >= 1;
  return fine
    ? { kind: "cheaper", title: `Same one, ${kLabel(total)} elsewhere`, lines: [sum, seller] }
    : { kind: "careful", title: "Cheaper, but I'd be careful", lines: [sum, seller] };
}

/* ---------- Memory.kt ---------- */
export const helpFor = (goes) => (goes >= 5 ? "words" : goes >= 2 ? "hint" : "draw");
