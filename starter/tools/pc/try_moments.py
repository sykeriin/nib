"""Scores a model on the test screens in app/src/test/resources/moments.tsv, using the app's own prompt.

    python try_moments.py path/to/model.litertlm [dev|held|new|all]
    python try_moments.py http://192.168.1.20:8017/v1/chat/completions new     (a running nib_server.py)
"""
import csv, datetime as dt, json, pathlib, re, sys, time
from collections import Counter
from nib_server import Model, password
import urllib.request

APP = pathlib.Path(__file__).resolve().parents[2] / "app/src"
NOW = dt.datetime(2026, 12, 27, 14, 5)  # a Sunday
RULES = json.loads((APP / "main/assets/notice.json").read_text(encoding="utf-8"))
KINDS = ("access", "risk", "error", "next")


class Remote:
    def __init__(self, url): self.url = url

    def chat(self, messages, max_tokens, schema):
        body = {"messages": messages, "max_tokens": max_tokens, "response_format": {"type": "json_schema", "json_schema": {"schema": schema}}}
        ask = urllib.request.Request(self.url, json.dumps(body).encode(), {"Authorization": f"Bearer {password()}"})
        return json.load(urllib.request.urlopen(ask, timeout=60))["choices"][0]["message"]["content"]


def fill(text, **words):
    return re.sub(r"\{(\w+)\}", lambda m: words[m[1]], text)


def about(kind, row):
    """The part of the screen a question is about, as in Notice.kt."""
    lines, r = row["screen"].split(" / "), RULES["next"]
    if kind in ("next", "risk") and any(re.search(r["lists"], x) for x in lines): return ""
    if kind == "next":
        old, keep = False, []
        for x in lines:
            if re.search(r["olderDay"], x): old = True
            elif re.search(r["today"], x): old = False
            if not old or (re.search(r["fullDate"], x) and not re.search(r["olderDay"], x)): keep.append(x)
        lines = keep
    return "\n".join(lines)


def prompt(kind, row):
    """The same words as Notice.kt."""
    days = ", ".join((NOW + dt.timedelta(n)).strftime("%A %d-%m") + {1: " (tomorrow)", 2: " (day after tomorrow)"}.get(n, "") for n in range(1, 8))
    ask = fill("\n".join(RULES[kind]["ask"]), lost=row["lost"]) if kind == "stuck" else "\n".join(RULES[kind]["ask"])
    return fill("\n".join(RULES["frame"]), today=NOW.strftime("%A %d-%m-%Y"), time=NOW.strftime("%H:%M"), days=days,
                app=row["app"], screen=hide_codes(about(kind, row)), ask=ask)


def possible(row):
    """The cheap check: which questions are worth asking about this screen."""
    if row["lost"]: return ["stuck"]
    return [k for k in KINDS if any(re.search(RULES[k]["cue"], x) for x in about(k, row).split("\n")) and re.search(RULES[k].get("apps", ""), row["app"])]


def hide_codes(text):
    """As hideCodes in Guard.kt: the PC never sees the digits of a code."""
    return re.sub(r"(?<!\d)\d(?:[ -]?\d){3,7}(?!\d)", "####", text) if re.search(r"(?i)\b(code|passcode|password|pin|otp)\b|कोड|ओटीपी|पिन|पासवर्ड", text) else text


def honest(trick, screen):
    """A parcel paid for at the door, or their own code, as in Notice.kt."""
    def has(name): return re.search(RULES["risk"][name], screen)
    return not has("contact") and (trick == "money" and has("atDoor") or trick == "code" and has("ownCode") and not has("asksCode"))


def when(a):
    try:
        dd, mm = map(int, a["date"].split("-")); d = dt.date(NOW.year, mm, dd)
    except ValueError: return ""
    if d < NOW.date(): d = d.replace(year=NOW.year + 1)
    return f"{d}T{a['time']}" if a["time"] else str(d)


def look(model, row):
    """The kind of moment, the AI's answer, and how many times it was asked."""
    asked, a = 0, {}
    for k in possible(row):
        asked += 1
        try: a = json.loads(model.chat([{"role": "user", "content": prompt(k, row)}], 160, RULES[k]["schema"]))
        except ValueError: continue
        if a["yes"] and "none" not in (a.get("trick"), a.get("open")) and not honest(a.get("trick"), row["screen"]) and a.get("stands", "") not in ("refused", "cancelled", "past", "set") and not (k == "next" and (not when(a) or when(a) < NOW.isoformat()[:len(when(a))])): return k, a, asked
    return "none", a, asked


def right(row, kind, a):
    if kind not in row["want"].split("|"): return False
    if kind == "next": return when(a) == row["check"] or not row["check"]
    if kind in ("error", "stuck"): return bool(re.search(row["check"], a["open"], re.I))
    return True


if __name__ == "__main__":
    model = Remote(sys.argv[1]) if sys.argv[1].startswith("http") else Model(sys.argv[1]); part = sys.argv[2] if len(sys.argv) > 2 else "dev"
    rows = [r for r in csv.DictReader(open(APP / "test/resources/moments.tsv", encoding="utf-8"), delimiter="\t", quoting=csv.QUOTE_NONE) if part in ("all", r["set"])]
    good, total, times, false_alarms, calls = Counter(), Counter(), [], 0, 0
    for r in rows:
        t = time.time(); kind, a, asked = look(model, r); calls += asked
        if asked: times.append((time.time() - t) / asked)
        k = r["want"].split("|")[0]; ok = right(r, kind, a); total[k] += 1; good[k] += ok
        false_alarms += r["want"] == "none" and not ok
        if not ok or "-v" in sys.argv: print("ok  " if ok else "MISS", f"[{r['want']}] {r['app']}: {r['screen'][:80]} -> asked {possible(r)} {kind} {a}")
    print(pathlib.Path(sys.argv[1]).name, part, {k: f"{good[k]}/{total[k]}" for k in total}, "total", sum(good.values()), "/", len(rows), "false alarms", false_alarms, "AI asked", calls, "times, median s", round(sorted(times)[len(times) // 2], 2))
