"""Taps, looks and checks: shared by the emulator tests."""
import atexit, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

PKG = "io.github.andreiculeva.reeldeck"
os.makedirs("shots", exist_ok=True)
results, n = [], 0


def adb(*a, binary=False, timeout=90):
    try:
        r = subprocess.run(["adb", *a], capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired:                   # a long export can leave the emulator no time to answer
        print("   no answer:", " ".join(a)[:80], flush=True)
        return b"" if binary else ""
    if b"Exception" in r.stderr or b"Error" in r.stderr:
        print("   the phone says:", r.stderr.decode("utf-8", "replace")[:600], flush=True)
    return r.stdout if binary else r.stdout.decode("utf-8", "replace")


@atexit.register
def last_words():
    """However a test ends, what the phone had to say about it is kept."""
    try:
        open("shots/end.txt", "w").write(adb("logcat", "-d", "-b", "crash")[-100000:] + "\n\n" + adb("logcat", "-d", "-b", "main,system")[-1500000:])
    except OSError:
        pass


def shot(name):
    global n
    time.sleep(1)
    n += 1
    with open(f"shots/{n:02d}_{name}.png", "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", binary=True))


def nodes():
    for _ in range(4):
        adb("shell", "uiautomator", "dump", "/sdcard/u.xml")
        x = adb("shell", "cat", "/sdcard/u.xml")
        try:
            out = []
            for e in ET.fromstring(x[x.index("<?xml"):].strip()).iter("node"):
                b = list(map(int, re.findall(r"-?\d+", e.get("bounds", "0 0 0 0"))))
                if e.get("package") not in (PKG, "com.android.permissioncontroller", "android", "com.android.systemui", "com.android.documentsui", "com.google.android.documentsui"):
                    continue
                out.append((e.get("text") or e.get("content-desc") or "", b, e.get("class", "")))
            stuck = [b for t, b, _ in out if t == "Wait"]
            if stuck:                       # another app on the slow emulator froze: dismiss and look again
                b = stuck[0]
                adb("shell", "input", "tap", str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2))
                time.sleep(2)
                continue
            return out
        except Exception:
            time.sleep(1)
    return []


def find(pat, wait=20):
    end = time.time() + wait
    while True:
        for t, b, c in nodes():
            if re.search(pat, t) and b[2] > b[0] and b[3] > b[1]:
                return t, b
        if time.time() > end:
            return None
        time.sleep(1)


def tap(pat, wait=20):
    f = find(pat, wait)
    if not f:
        return False
    b = f[1]
    adb("shell", "input", "tap", str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2))
    time.sleep(1.5)
    return True


def tap_below(pat, above, wait=10):
    """Taps the first match that is further down than something else, as "Download" is also a title."""
    a = find(above, wait)
    for t, b, c in nodes():
        if a and re.search(pat, t) and b[1] >= a[1][3] and b[3] > b[1]:
            adb("shell", "input", "tap", str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2))
            time.sleep(1.5)
            return True
    return False


def stack(notes, thread):
    """One thread's part of what the phone wrote down when it closed an app that no longer answered."""
    return notes[notes.find(f'"{thread}" '):][:6000].split("\n\n")[0] if f'"{thread}" ' in notes else ""


def own_doing(notes):
    """Whether the app itself kept the main thread busy. Under load an emulator's pretended graphics chip takes many
    seconds, and then the main thread waits for Android's drawing thread (libhwui), or sits idle while the system can't
    get its window on screen (nativePollOnce), without a single line of the app being involved."""
    main = stack(notes, "main")
    return "at " + PKG in main or not ("libhwui.so" in main or "nativePollOnce" in main)


def froze():
    """Each time the phone closed the app because it no longer answered: (by its own doing, the stacks). Notes are thrown away once read."""
    out = []
    for f in adb("shell", "ls", "/data/anr").split():
        x = adb("shell", "cat", f"/data/anr/{f}")
        if f"Cmd line: {PKG}" in x:
            x = x[x.find(f"Cmd line: {PKG}"):]
            out.append((own_doing(x), stack(x, "main") + "\n\n" + stack(x, "RenderThread")))
            if not out[-1][0]:
                open("shots/gave_up", "w").close()          # see run.sh
        adb("shell", "rm", "-f", f"/data/anr/{f}")
    return out


def check(name, ok):
    results.append((name, bool(ok)))
    print(("PASS " if ok else "FAIL ") + name, flush=True)
    if not ok:
        shot("FAIL_" + re.sub(r"\W+", "_", name)[:40])
        print("   on screen:", [t for t, _, _ in nodes() if t][:40], flush=True)
        for own, notes in froze():
            print("   it stopped answering,", "by its own doing:" if own else "waiting for the emulator's graphics:", notes[:9000], flush=True)
    return ok


def share(url):
    adb("shell", "am", "start", "-a", "android.intent.action.SEND", "-t", "text/plain", "-n", f"{PKG}/.MainActivity",
        "--es", "android.intent.extra.TEXT", f"'{url}'")
    find(r"^Just put the link in the box$", 20)      # the home screen has a "Video" of its own


def swipe_up(frm=.75, to=.3):
    w, h = map(int, re.search(r"(\d+)x(\d+)", adb("shell", "wm", "size")).groups())
    adb("shell", "input", "swipe", str(w // 2), str(int(h * frm)), str(w // 2), str(int(h * to)), "300")
    time.sleep(1)


def write(text):
    """Typed in small helpings: Android throws away letters that have waited for a slow keyboard for ten seconds."""
    for i in range(0, len(text), 6):
        adb("shell", "input", "text", text[i:i + 6])


def back():
    adb("shell", "input", "keyevent", "BACK")
    time.sleep(1.2)


def launch(activity="MainActivity", *extra):
    adb("shell", "am", "start", "-n", f"{PKG}/.{activity}", *extra)
    time.sleep(2.5)


def group(name):
    """Opens one group on the Options screen."""
    for _ in range(4):
        if tap(rf"^{name}$", 1):
            return True
        swipe_up()
    return False


def tap_row(pat, desc):
    """Presses the button called desc on the row whose text matches pat."""
    ns = nodes()
    rows = [b for t, b, _ in ns if re.search(pat, t)]
    for r in rows:
        for t, b, _ in ns:
            if re.search(desc, t) and b[1] < r[3] + 60 and b[3] > r[1] - 60:
                adb("shell", "input", "tap", str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2))
                time.sleep(1.5)
                return True
    return False


