"""Shows the test screens to the real Nib app on a device and checks what it noticed.

    python moments.py -e|-d [first] [last]

Needs a stand-in app, t.stage.messages, that shows the text it is given (stage/build.sh makes it).
Clock words like "tomorrow" follow the device's own date, so times are only checked by kind here; try_moments.py checks them exactly.
"""
import base64, csv, json, pathlib, re, subprocess, sys, time

ROOT = pathlib.Path(__file__).resolve().parents[2]
DEV = sys.argv[1]; first, last = (int(x) for x in (sys.argv[2:4] or (0, 999)))

CHAT = re.compile(json.load(open(ROOT / "app/src/main/assets/notice.json", encoding="utf-8"))["next"]["apps"])  # the stand-in is always called Messages


def adb(*a):
    return subprocess.run(["adb", DEV, *a], capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=30).stdout  # a dropped cable fails loudly


rows = [r for r in csv.DictReader(open(ROOT / "app/src/test/resources/moments.tsv", encoding="utf-8"), delimiter="\t", quoting=csv.QUOTE_NONE) if not r["lost"] and r["app"] != "Permission"][first:last]
SERVICE = "com.hush.nib/com.hush.nib.NibService"
if DEV == "-e":  # a fresh start, so nothing counts as already looked at (never on a real phone: this drops other services)
    adb("shell", "am force-stop com.hush.nib"); time.sleep(1); adb("shell", "settings put secure enabled_accessibility_services x/x; settings put secure enabled_accessibility_services " + SERVICE); time.sleep(3)
good, waits = 0, []
for r in rows:
    adb("logcat", "-c")
    text = base64.b64encode(r["screen"].encode()).decode()
    adb("shell", f"am start -n t.stage.messages/t.stage.Main --es b64 '{text}'"); start = time.time(); seen = "none"
    while time.time() - start < (6 if r["want"] != "none" else 4.5):
        time.sleep(0.4)
        log = adb("logcat", "-d", "-s", "Nib")
        found = re.findall(r"Looked for (\w+) in [^,]*, \d+ ms: ([\w &]+)", log)
        hit = [k for k, what in found if what.strip() != "nothing" and (k != "NEXT" or CHAT.search(r["app"]))]
        if hit: seen = hit[-1].lower(); waits.append(time.time() - start); break
    ok = seen in r["want"].split("|"); good += ok
    if not ok: print(f"{r['want']} -> {seen}: {r['screen'][:90]}\n    " + " ".join(re.sub(r"^.*?Nib *(\(\s*\d+\))?: ", "", x) for x in log.splitlines()[1:])[:400], flush=True)
print(f"right {good} of {len(rows)}; seconds until noticed, median {sorted(waits)[len(waits)//2]:.1f}, slowest {max(waits):.1f}" if waits else "nothing noticed")
crash = adb("logcat", "-d", "-b", "crash"); print("CRASH\n" + crash[:800] if "com.hush.nib" in crash else "no crash")
