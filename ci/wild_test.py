"""Thousands of random taps, swipes, turns and back presses. The app may neither crash nor freeze."""
from media import *
import io
from PIL import Image

ff("-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30:d=6", *tone(440, 6), "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "media/clip.mp4")
ff(*tone(330, 8), "media/song.mp3")
begin()
adb("shell", "setprop", "debug.reeldeck.blind", "1")               # drawing without a graphics chip would leave no time for anything else
# Something in every section, so that there is something to press
for n in ("clip.mp4", "song.mp3"):
    adb("shell", f"mkdir -p /sdcard/Download/Reeldeck; cp {BASE}/cache/t/{n} /sdcard/Download/Reeldeck/{n}")
adb("shell", "am", "start", "-a", f"{PKG}.VISUALS", "--es", "uri", f"file://{BASE}/cache/t/song.mp3", "-n", f"{PKG}/.MainActivity")
time.sleep(15)


def ours(out):
    """Whether the app froze by its own doing. On an emulator the drawing thread can wait seconds for the pretended
    graphics chip, and the main thread for the drawing thread, without a single line of the app being involved."""
    if "NOT RESPONDING: " + PKG not in out:
        return False
    part = lambda t: out[out.find(f'"{t}" '):][:6000].split("\n\n")[0] if f'"{t}" ' in out else ""
    return "at " + PKG in part("main") or "qemu_pipe" not in part("RenderThread")


starts = [("main", []), ("editor", ["studio"]), ("converter", ["convert"]), ("visuals", ["visuals"]), ("stickers", ["stickers"]), ("library", ["library"])]
for k, (name, how) in enumerate(starts * 2):
    adb("logcat", "-c")
    adb("shell", "am", "force-stop", PKG) if k % 3 == 2 else None
    f = f"file://{BASE}/cache/t/clip.mp4"
    if how == ["studio"]:
        studio("clip.mp4")
    elif how == ["convert"]:
        adb("shell", "am", "start", "-n", f"{PKG}/.EditorActivity", "--esal", "uris", f)
    elif how == ["visuals"]:
        adb("shell", "am", "start", "-a", f"{PKG}.VISUALS", "--es", "uri", f"file://{BASE}/cache/t/song.mp3", "-n", f"{PKG}/.MainActivity")
        time.sleep(12)
    else:
        adb("shell", "am", "start", "-a", f"{PKG}.OPEN", "--es", "tab", how[0] if how else "download", "-n", f"{PKG}/.MainActivity")
    time.sleep(4)
    for turn in range(4):
        out = adb("shell", "monkey", "-p", PKG, "-s", str(100 + k + 20 * turn), "--throttle", "90", "--pct-syskeys", "0", "--pct-touch", "65", "--pct-motion", "20", "--pct-nav", "0",
                  "--pct-majornav", "3", "--pct-rotation", "3", "--pct-appswitch", "4", "--pct-anyevent", "0", "--pct-trackball", "0", "--pct-flip", "0", "--pct-pinchzoom", "5",
                  "--ignore-security-exceptions", "-v", "1500", "2>&1", timeout=600)
        # Now and then another app or the pretended graphics chip gives up. That says nothing about this app
        if "Monkey finished" in out or PKG in adb("logcat", "-d", "-b", "crash") or ours(out):
            break
        print("again:", (re.findall(r"NOT RESPONDING: (\S+)|CRASH: (\S+)", out) or [out[-300:]])[0], flush=True)
        time.sleep(20)
    done = "Monkey finished" in out
    crash = adb("logcat", "-d", "-b", "crash")
    mine = PKG in crash and "FATAL" in crash
    frozen = ours(out)
    check(f"wild {name} {k}: {'crashed' if mine else 'frozen' if frozen else 'fine'}", done and not mine and not frozen)
    if not done or mine or frozen:
        i = out.find("// CRASH") if "// CRASH" in out else out.find("NOT RESPONDING")
        print(out[i:i + 1500] if i >= 0 else out[-1500:], flush=True)
        for t in ("main", "RenderThread", "preview"):
            j = out.find(f'"{t}" ')
            print(out[j:j + 3500].split("\n\n")[0] if j >= 0 else f"no trace of {t}", flush=True)
        open(f"shots/wild_{k}.txt", "w").write(out[-900000:] + "\n\n" + crash + "\n\n" + adb("logcat", "-d")[-200000:])
        adb("logcat", "-b", "crash", "-c")
    shot(f"wild_{name}_{k}")
    print("  ended on", " ".join(re.findall(r"mCurrentFocus=.*", adb("shell", "dumpsys", "window"))), [t for t, _, _ in nodes()][:8], flush=True)
    b = Image.open(io.BytesIO(adb("exec-out", "screencap", "-p", binary=True))).convert("L")
    if sum(i * v for i, v in enumerate(b.histogram())) / (b.width * b.height) < 4:
        print("  a black screen", flush=True)
        open(f"shots/black_{k}.txt", "w").write(adb("shell", "dumpsys", "activity", "top")[:60000] + "\n\n" + adb("logcat", "-d")[-200000:])
    adb("shell", "settings", "put", "system", "user_rotation", "0")
    adb("shell", "input", "keyevent", "HOME")
bad = [r for r in results if not r[1]]
print(f"\n{len(results) - len(bad)}/{len(results)} passed")
sys.exit(1 if bad else 0)
