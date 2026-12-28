"""Scores how well the AI works out which phone setting someone means, with the app's own list (SettingsGuide.kt).

    python try_settings.py http://<PC address>:8017/v1/chat/completions [dev|held|inapp|all]
"""
import csv, json, pathlib, re, sys, time, urllib.request
from nib_server import password

APP = pathlib.Path(__file__).resolve().parents[2]
CODE = (APP / "app/src/main/java/com/hush/nib/SettingsGuide.kt").read_text(encoding="utf-8")
PLACES = re.findall(r'^    Place\("((?:[^"\\]|\\.)*)"', CODE, re.M)
OTHER = re.findall(r'^    "(.*)",$', CODE[CODE.index("val NOT_SETTINGS"):CODE.index("fun placePrompt")], re.M)
body = CODE[CODE.index("fun placePrompt"):CODE.index("fun parsePlace")]
LINES = [m[1].replace('\\"', '"') if m[1] is not None else "" for m in re.finditer(r'append(?:Line)?\((?:"((?:[^"\\]|\\.)*)")?\)', body)]  # the same words as the app


def prompt(question, where="the home screen"):
    out = []
    for x in LINES:
        if x == "${i + 1}. $p": out += [f"{i + 1}. {p}" for i, p in enumerate(OTHER + [f"Phone settings: {p}" for p in PLACES])]
        else: out.append(x.replace("${neutralise(question)}", question).replace("${neutralise(where)}", where))
    return "\n".join(out)


IN_AN_APP, THE_PHONE, WIPING = (re.search(rf'val {n} = Regex\("(.*)"\)', CODE)[1].replace("\\\\", "\\") for n in ("doneInAnApp", "alwaysThePhone", "wiping"))


def ask(url, question, where):
    if re.search(IN_AN_APP, question): return "none"
    msgs = [{"role": "system", "content": "You are Nib, a helper on a phone. You reply in exactly the format asked for, nothing else."}, {"role": "user", "content": prompt(question, where)}]
    r = urllib.request.Request(url, json.dumps({"messages": msgs, "max_tokens": 12}).encode(), {"Authorization": f"Bearer {password()}"})
    n = re.search(r"\d+", json.load(urllib.request.urlopen(r, timeout=60))["choices"][0]["message"]["content"])
    i = int(n[0]) - 1 - len(OTHER) if n else -1
    if not 0 <= i < len(PLACES) or (PLACES[i].startswith("Reset") and not re.search(WIPING, question)): return "none"
    return PLACES[i]


if __name__ == "__main__":
    part = sys.argv[2] if len(sys.argv) > 2 else "all"
    rows = [r for r in csv.DictReader(open(APP / "tools/pc/settings_questions.tsv", encoding="utf-8"), delimiter="\t") if part in ("all", r["set"]) and not re.search(THE_PHONE, r["question"])]  # those never reach the AI: SettingsGuideTest checks them
    good, start = 0, time.time()
    for r in rows:
        got = ask(sys.argv[1], r["question"], r["where"] or "the home screen"); ok = any(got.lower().startswith(w.lower()) for w in r["want"].split("|")); good += ok
        if not ok: print("MISS", r["question"], "-> wanted", r["want"], "got", got, flush=True)
    print(f"## {part}: {good} of {len(rows)}, {(time.time() - start) / len(rows):.2f} s each")
