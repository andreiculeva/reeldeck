"""Every screen on a tablet, on its side and upright. Mostly pictures to look at, with a few checks that nothing sticks out."""
from media import *
import drive

ff("-f", "lavfi", "-i", "mandelbrot=s=1280x720:r=30", "-f", "lavfi", "-i", "sine=frequency=330:sample_rate=44100", "-t", "8", "-c:v", "libx264", "-b:v", "8M", "-pix_fmt", "yuv420p", "-c:a", "aac", "media/holiday.mp4")
ff("-f", "lavfi", "-i", "testsrc2=s=1080x1920:r=30:d=5", *tone(440, 5), "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "media/upright.mp4")
ff("-f", "lavfi", "-i", "gradients=s=1600x1200:d=1:c0=orange:c1=purple:seed=4", "-frames:v", "1", "media/sunset.jpg")
ff("-f", "lavfi", "-i", "gradients=s=1000x1000:d=1:c0=teal:c1=navy:seed=9", "-frames:v", "1", "media/sea.jpg")
subprocess.run(["cp", "ci/short.mp3", "media/beat.mp3"])
SAVED = "/sdcard/Download/Reeldeck"


def turn(upright):
    adb("shell", "settings", "put", "system", "accelerometer_rotation", "0")
    adb("shell", "settings", "put", "system", "user_rotation", "1" if upright else "0")
    time.sleep(5)


def go(tab):
    adb("shell", "am", "start", "-W", "-a", f"{PKG}.OPEN", "--es", "tab", tab, "-n", f"{PKG}/.MainActivity")
    time.sleep(1.8)


def look(name):
    """A picture, and a word about anything that is cut off at the edge of the screen."""
    shot(way + "_" + name)
    from PIL import Image
    w, h = Image.open(sorted(f"shots/{f}" for f in os.listdir("shots") if f.endswith(".png"))[-1]).size
    out = [t for t, b, _ in nodes() if t and (b[0] < 0 or b[2] > w) and b[3] > b[1]]
    if out:
        print(f"   {way} {name}: over the edge: {out[:6]}", flush=True)


def tour(first):
    go("download")
    look("download")
    if tap(r"^Queue actions$", 3):
        look("download_menu")
        back()
    tap(r"^Quality$")
    look("choice")
    back()
    tap(r"^mov_bbb$|^holiday$", 3)
    look("download_item")
    back()
    adb("shell", "am", "start", "-n", f"{PKG}/.SettingsActivity")
    time.sleep(2)
    look("options")
    tap(r"^Saving files$")
    look("options_open")
    back()
    go("edit")
    look("edit")
    tap(r"^Actions for ", 3)
    look("project_menu")
    back()
    go("visuals")
    time.sleep(9)
    look("visuals")
    go("stickers")
    look("stickers")
    go("library")
    look("library")
    tap(r"^holiday$", 5)
    look("library_item")
    tap(r"^Make it smaller$")
    time.sleep(2)
    look("compress")
    if first:
        adb("shell", "setprop", "debug.reeldeck.stick", "all")
        tap(r"^Compress$")
        time.sleep(4)
    else:
        back()
    go("library")
    look("library_working")
    go("edit")
    look("strip")
    if first:
        go("library")
        tap(r"^Compressing", 5)
        look("job")
        tap(r"^Cancel$")
        adb("shell", "setprop", "debug.reeldeck.stick", "''")
    # the editor for videos
    studio("holiday.mp4", "upright.mp4")
    time.sleep(6)
    look("video")
    for t in ("Text", "Overlay", "Shapes"):
        if tool(t, 2):
            look("video_" + t.lower())
            back()
    b = box("Export")
    if b:
        touch((b[0] + b[2]) / 2, (b[1] + b[3]) / 2)
        look("video_export")
        back()
    tap(r"^Full screen$", 3)
    look("video_full")
    back()
    back()
    studio("sunset.jpg", "sea.jpg", kind="photo")
    time.sleep(5)
    look("photo")
    if tool("Draw", 2):
        look("photo_draw")
        back()
    if tool("Crop", 2):
        look("photo_crop")
        back()
    back()
    studio("beat.mp3", kind="audio")
    time.sleep(5)
    look("sound")
    back()
    adb("shell", "am", "start", "-n", f"{PKG}/.EditorActivity", "--esal", "uris", f"file://{BASE}/cache/t/holiday.mp4")
    time.sleep(8)
    look("convert")
    for t in ("Crop", "Adjust", "Format", "Tags", "Files"):
        tap(rf"^{t}$", 4)
        look("convert_" + t.lower())
        if t == "Crop" and find(r"^Free$", 1):
            back()
    back()
    adb("shell", "am", "start", "-a", f"{PKG}.VISUALS", "--es", "uri", f"file://{BASE}/cache/t/beat.mp3", "-n", f"{PKG}/.MainActivity")
    find(r"^Style$", 90)
    time.sleep(12)
    look("music")
    for t in ("Color", "Effects", "Text", "Shape"):
        tap(rf"^{t}$", 4)
        look("music_" + t.lower())
    b = box("Export")
    if b:
        touch((b[0] + b[2]) / 2, (b[1] + b[3]) / 2)
        time.sleep(2)
        look("music_export")
        back()
    back()
    adb("shell", "am", "start", "-n", f"{PKG}/.PackActivity", "--esal", "uris", f"file://{BASE}/cache/t/holiday.mp4")
    time.sleep(6)
    look("sticker_part")
    tap(r"^Use this part$", 5)
    time.sleep(3)
    look("sticker_new")
    if first:
        tap(r"^Make sticker$", 5)
        find(r"^Sticker ready$", 120)
        look("sticker_ready")
        tap(r"^Open the pack$", 3)
    else:
        back()
    time.sleep(2)
    look("pack")
    back()
    adb("shell", "am", "start", "-a", "android.intent.action.SEND", "-t", "text/plain", "-n", f"{PKG}/.MainActivity", "--es", "android.intent.extra.TEXT", "https://example.com/nothing-here")
    tap(r"^Video$", 10)
    if tap(r"^How to fix$|^Sign in$", 60):
        look("problem")
        back()
    adb("shell", "input", "keyevent", "BACK")


begin()
adb("shell", "settings", "put", "secure", "immersive_mode_confirmations", "confirmed")
# files in the library that belong to the app: it makes them itself
adb("shell", "am", "start", "-a", "android.intent.action.SEND", "-t", "text/plain", "-n", f"{PKG}/.MainActivity", "--es", "android.intent.extra.TEXT", "https://www.w3schools.com/html/mov_bbb.mp4")
tap(r"^Video$", 20)
find(r"^MP4, best quality, 77", 120)
for f, fmt in (("holiday.mp4", None), ("upright.mp4", None), ("beat.mp3", None)):
    adb("shell", "am", "start", "-n", f"{PKG}/.EditorActivity", "--esal", "uris", f"file://{BASE}/cache/t/{f}")
    time.sleep(6)
    tap(r"^Convert$|^Save$|^Convert 1 file$", 8)
    find(r"^Saved as", 150)
    back()
way = "side"
turn(False)
tour(True)
way = "upright"
turn(True)
tour(False)
crash = adb("logcat", "-d", "-b", "crash")
check("no crash", PKG not in crash)
if PKG in crash:
    print(crash[:3000])
bad = [r for r in results if not r[1]]
sys.exit(1 if bad else 0)
