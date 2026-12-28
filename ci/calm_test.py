"""Leaving a moving preview, over and over: the app has to answer at once, whatever is being drawn."""
from media import *

begin()
adb("shell", "rm", "-f", "/data/anr/*")
own = []
for i in range(14):
    adb("shell", "am", "start", "-W", "-a", f"{PKG}.OPEN", "--es", "tab", "visuals", "-n", f"{PKG}/.MainActivity")
    time.sleep(12)
    back()
    t0 = time.time()
    ok = find(r"^Paste link$", 20)
    print("   ", i, bool(ok), f"{time.time() - t0:.1f} s", flush=True)
    for mine, notes in froze():
        print("   it stopped answering,", "by its own doing:" if mine else "waiting for the emulator's graphics:", notes, flush=True)
        own.append(mine)
    if not ok:
        shot(f"gone_{i}")
        tap(r"^OK$", 2)
check(f"never frozen by its own doing {own}", not any(own))
bad = [r for r in results if not r[1]]
print(f"\n{len(results) - len(bad)}/{len(results)} passed")
sys.exit(1 if bad else 0)
