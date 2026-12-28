"""How soon the first picture is there on a large screen, by itself and right after the most demanding screen of the app."""
from media import *
import drive
from PIL import Image

ff("-f", "lavfi", "-i", "mandelbrot=s=1280x720:r=30", "-f", "lavfi", "-i", "sine=frequency=330:sample_rate=44100", "-t", "8", "-c:v", "libx264", "-b:v", "8M", "-pix_fmt", "yuv420p", "-c:a", "aac", "media/holiday.mp4")
subprocess.run(["cp", "ci/short.mp3", "media/beat.mp3"])
begin()
for f in ("holiday.mp4", "beat.mp3"):
    adb("push", "media/" + f, f"{BASE}/cache/t/{f}")
fix()


def busy(name):
    print(name, adb("shell", "top", "-H", "-b", "-n", "1", "-m", "14"), flush=True)


def part(name):
    adb("logcat", "-c")
    adb("shell", "am", "start", "-n", f"{PKG}/.PackActivity", "--esal", "uris", f"file://{BASE}/cache/t/holiday.mp4")
    seen, t0 = None, time.time()
    while time.time() - t0 < 45:
        shot(name)
        im = Image.open(f"shots/{drive.n:02d}_{name}.png").convert("RGB")
        c = im.getpixel((im.width // 2, im.height // 4))
        print(f"   {time.time() - t0:.1f} s: {c}", flush=True)
        if c and max(c) > 60:
            seen = time.time() - t0
            break
    time.sleep(12)
    shot(name + "_later")
    im = Image.open(f"shots/{drive.n:02d}_{name}_later.png").convert("RGB")
    check(f"{name}: and it stays", max(im.getpixel((im.width // 2, im.height // 4))) > 60)
    print(adb("logcat", "-d", "-s", "Studio", "AndroidRuntime"), flush=True)
    check(f"{name}: the first picture is there soon ({seen})", seen and seen < 12)
    back()
    back()


part("alone")
adb("shell", "am", "start", "-a", f"{PKG}.VISUALS", "--es", "uri", f"file://{BASE}/cache/t/beat.mp3", "-n", f"{PKG}/.MainActivity")
find(r"^Style$", 90)
time.sleep(12)
shot("visuals")
back()
time.sleep(3)
busy("after leaving")
part("after visuals")
# typing a link, with the keyboard still on its way, then again
for i in range(4):
    adb("logcat", "-c")
    adb("shell", "am", "start", "-W", "-a", f"{PKG}.OPEN", "--es", "tab", "download", "-n", f"{PKG}/.MainActivity")
    time.sleep(2)
    tap(r"^Paste a link|^https:")
    t0 = time.time()
    adb("shell", "input", "text", "https://example.com/a-link-being-typed")
    t1 = time.time()
    ok = find(r"a-link-being-typed$", 25)
    shot(f"typed_{i}")
    check(f"typing {i} arrives whole", ok)
    print(f"   typing took {t1 - t0:.1f} s, read after {time.time() - t1:.1f} s, now:", [t for t, _, _ in nodes() if t.startswith("http")], flush=True)
    log = adb("logcat", "-d", "-b", "main,system,events")
    for x in log.splitlines():
        if re.search(r"InputDispatcher|InputReader|EventHub|onfig.*hang|wm_relaunch|input_focus|input_interaction|imf_|ImeTracker|InputMethodManager|am_anr|Skipped|InputTransport|stale|ropp(ed|ing)", x) and "CCodec" not in x and "IPCThread" not in x:
            print("     ", x[:220], flush=True)
    tap(r"^Clear$")
    back()
bad = [r for r in results if not r[1]]
print(f"\n{len(results) - len(bad)}/{len(results)} passed")
sys.exit(1 if bad else 0)
