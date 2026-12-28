"""Asks Nib settings questions and plays the person: does whatever Nib says, one thing at a time. Emulator only.

    python settings.py [home|settings|app|fix] [set] [first] [last]

home, settings, app: where the person is when they ask. fix: opens every page Nib can offer by itself.
Sets are in settings.tsv. "goal" is what Nib must circle within 8 moves, or the page it must open and call the right one.
"page X" in a goal is for a page the person reached by tapping X, which Nib then has to call the right one. "!X" at the end: never circle X.
The "phone" set is for things this emulator doesn't have.
A switch that is already as they want it must not be circled as the thing to tap: "=on" / "=off" in the goal means Nib has to say so.
No switch, slider or "Turn on" button is ever tapped, so no setting changes. "before" puts the phone in the state the question assumes.
"""
import csv, pathlib, re, subprocess, sys, time

WHERE = sys.argv[1] if len(sys.argv) > 1 else "home"
PART = sys.argv[2] if len(sys.argv) > 2 else "all"
FIRST, LAST = (int(x) for x in (sys.argv[3:5] or (0, 999)))
START = {"home": "input keyevent KEYCODE_HOME", "settings": "am start -a android.settings.SETTINGS", "app": "am start -n com.google.android.deskclock/com.android.deskclock.DeskClock"}


def adb(*a):
    return subprocess.run(["adb", "-e", *a], capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=40).stdout


def ask(q):
    adb("shell", f"am broadcast -n com.hush.nib/.AskReceiver --es q '{q}'")


def log():
    return [re.sub(r"^.*? [VDIWE] Nib\s*: ", "", x) for x in adb("logcat", "-d", "-s", "Nib").splitlines() if " Nib" in x]


CHANGES = [False]  # tapping what is circled would change a setting


def answer(page_open):
    """What Nib did next: (what, name, x, y)."""
    end = time.time() + 12
    while time.time() < end:
        time.sleep(0.25)
        lines = log()
        for i, x in enumerate(lines):
            if x.startswith("Circled: "):
                label, state, words = x[9:].split(" | ", 2)
                CHANGES[0] = bool(state) or label.startswith("Turn o")
                xy = next(y for y in reversed(lines[:i]) if y.startswith("Target: "))[8:].split(",")
                return "circled", label + (f"={state}" if "already" in words else ""), *xy
            if x.startswith("Opened: ") and not page_open: return "opened", x[8:]
            if x.startswith("Offered to open: "): return "offered", x[17:]
            if x.startswith("Said: "): return "said", x[6:]
            if x.startswith(("Asking if done", "Finished")): return "done", ""
    return "nothing", ""


def follow(question, goal):
    """The moves, and whether they got there."""
    path, there, tapped = [], False, ""
    goal, _, never = goal.partition(" !")
    for _ in range(9):
        a = answer(there or any(p.startswith("opened") for p in path[-1:]))
        path.append(" ".join(a[:2]).strip())
        if a[0] == "circled" and re.search(re.sub("=(on|off)", "", goal), a[1], re.I):  # the goal itself, right or wrong: never tapped
            return path, goal == "." or bool(re.search(goal, a[1], re.I)) and ("=" in goal) == ("=" in a[1])
        if a[0] == "circled" and (CHANGES[0] or never and re.search(never, a[1], re.I)): return path, False
        if a[0] == "said" and ("right page" in a[1] or a[1].startswith("Here ")): return path, there or bool(re.search(goal, tapped, re.I)) or goal == "."
        if a[0] in ("nothing", "done"): return path, False
        if a[0] == "opened":
            there = bool(re.search(goal, a[1], re.I))
            continue  # Nib looks at the new page by itself
        adb("logcat", "-c")
        if a[0] == "circled": tapped = "page " + a[1]; adb("shell", f"input tap {a[2]} {a[3]}")
        elif a[0] == "offered": ask("yes")
        elif "Swipe up" in a[1]: time.sleep(0.6); adb("shell", f"input swipe {W//2} {H*3//4} {W//2} {H//5} 250")
        elif "Swipe down" in a[1]: adb("shell", f"input swipe {W*9//10} 5 {W*9//10} {H//2} 250")
        elif "Scroll down" in a[1]: adb("shell", f"input swipe {W//2} {H*3//4} {W//2} {H//3} 300")
        elif "Go back" in a[1]: adb("shell", "input keyevent KEYCODE_BACK")
        else: return path, False
    return path, False


W, H = map(int, re.findall(r"(\d+)x(\d+)", adb("shell", "wm size"))[-1])
if WHERE == "fix":
    kt = (pathlib.Path(__file__).parents[2] / "app/src/main/java/com/hush/nib/Notice.kt").read_text(encoding="utf-8")
    rows = [{"question": "!fix " + f, "goal": ".", "before": ""} for f in re.findall(r'"([^"]+)"', re.search(r"val FIXES = setOf\((.*?)\)", kt, re.S)[1])][FIRST:LAST]
else:
    rows = [r for r in csv.DictReader(open(pathlib.Path(__file__).with_name("settings.tsv"), encoding="utf-8"), delimiter="\t") if PART in ("all", r["set"])][FIRST:LAST]
good, taps, began = 0, [], time.time()
for r in rows:
    ask("!stop")
    adb("shell", "am force-stop com.android.settings; am force-stop com.google.android.permissioncontroller; " + (r["before"] + "; " if r["before"] else "") + START.get(WHERE, START["home"]))
    time.sleep(1.2)
    adb("logcat", "-c"); ask(r["question"])
    path, ok = follow(r["question"], r["goal"])
    good += ok; taps.append(sum(not p.startswith("opened") for p in path))
    print("ok  " if ok else "MISS", r["question"], "->", " > ".join(path), flush=True)
ask("!stop")
print(f"## {WHERE}/{PART} {FIRST}: right {good} of {len(rows)}, moves on average {sum(taps)/max(1, len(taps)):.1f}, {(time.time() - began)/max(1, len(rows)):.1f} s each")
crash = adb("logcat", "-d", "-b", "crash"); print("CRASH\n" + crash[:800] if "com.hush.nib" in crash else "no crash")
