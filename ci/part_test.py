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
    find(r"^Which part\?$", 30)
    seen, black, t0 = None, False, time.time()
    while time.time() - t0 < 45:
        shot(name)
        im = Image.open(f"shots/{drive.n:02d}_{name}.png").convert("RGB")
        c = im.getpixel((im.width // 2, im.height // 4))
        print(f"   {time.time() - t0:.1f} s: {c}", flush=True)
        black |= c == (0, 0, 0)
        if c and max(c) > 60:
            seen = time.time() - t0
            break
    time.sleep(12)
    shot(name + "_later")
    im = Image.open(f"shots/{drive.n:02d}_{name}_later.png").convert("RGB")
    check(f"{name}: and it stays", max(im.getpixel((im.width // 2, im.height // 4))) > 60)
    print(adb("logcat", "-d", "-s", "Studio", "AndroidRuntime"), flush=True)
    check(f"{name}: the first picture is there soon ({seen})", seen and seen < 25)
    check(f"{name}: never a black box", not black)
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

# the moving picture fills its card, also when the page comes back from behind another one
for k in range(3):
    adb("shell", "am", "start", "-W", "-a", f"{PKG}.OPEN", "--es", "tab", "visuals", "-n", f"{PKG}/.MainActivity")
    time.sleep(9)
    shot(f"card_{k}")
    im = Image.open(f"shots/{drive.n:02d}_card_{k}.png").convert("RGB")
    d = im.width / 1280                      # the picture on this tablet: from 112 to 754 across, from 90 to 451 down
    part_of = lambda x0, y0, x1, y1: max(max(c) for c in im.crop([int(v * d) for v in (x0, y0, x1, y1)]).resize((40, 40)).getdata())
    check(f"the picture fills its card {k}", part_of(130, 95, 740, 160) > 12 or part_of(660, 110, 748, 440) > 12)
    adb("shell", "am", "start", "-n", f"{PKG}/.SettingsActivity")
    time.sleep(4)
    back()
    time.sleep(4)
    shot(f"card_back_{k}")
    im = Image.open(f"shots/{drive.n:02d}_card_back_{k}.png").convert("RGB")
    check(f"and after coming back {k}", part_of(130, 95, 740, 160) > 12 or part_of(660, 110, 748, 440) > 12)
bad = [r for r in results if not r[1]]
print(f"\n{len(results) - len(bad)}/{len(results)} passed")
sys.exit(1 if bad else 0)
