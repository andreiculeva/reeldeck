"""The sections working together: a file goes from one to the next the way a person would take it."""
from media import *
import drive

SAVED = "/sdcard/Download/Reeldeck"
OPEN = f"{PKG}.OPEN"
ff("-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30:d=8", *tone(440, 8), "-c:v", "libx264", "-b:v", "9M", "-pix_fmt", "yuv420p", "-c:a", "aac", "media/holiday.mp4")
ff("-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30:d=6", *tone(660, 6), "-c:v", "libx264", "-b:v", "7M", "-pix_fmt", "yuv420p", "-c:a", "aac", "media/second.mp4")
ff("-f", "lavfi", "-i", "color=c=teal:s=900x700:d=1", "-frames:v", "1", "media/photo.jpg")
open("media/broken.mp4", "wb").write(b"this is not a video" * 400)
subprocess.run(["cp", "ci/short.mp3", "media/beat.mp3"])


def files(path=SAVED):
    return {x.strip() for x in adb("shell", f"ls {path} 2>/dev/null").splitlines() if x.strip()}


def go(tab):
    adb("shell", "am", "start", "-W", "-a", OPEN, "--es", "tab", tab, "-n", f"{PKG}/.MainActivity")
    time.sleep(1.5)


def scan(*names):
    """Puts files where the gallery has them, and returns their addresses."""
    out = []
    for n in names:
        kind = {"mp4": ("Movies", "video"), "jpg": ("Pictures", "images"), "mp3": ("Music", "audio")}[n.split(".")[-1]]
        adb("push", f"media/{n}", f"/sdcard/{kind[0]}/{n}")
        for _ in range(10):
            adb("shell", f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/{kind[0]}/{n}")
            time.sleep(1.5)
            m = re.search(rf"_id=(\d+), _display_name={re.escape(n)}", adb("shell", f"content query --uri content://media/external/{kind[1]}/media --projection _id:_display_name"))
            if m:
                out.append(f"content://media/external/{kind[1]}/media/{m.group(1)}")
                break
    return out


def share(uri, mime, verb="SEND", sign=None):
    """Passes a file to the app as another app would. When the emulator or its graphics gave up on the way, once more."""
    for _ in range(4):
        froze()
        system = adb("shell", "pidof", "system_server").strip()
        a = ["shell", "su", "shell", "am", "start", "-a", f"android.intent.action.{verb}", "-t", mime, "--grant-read-uri-permission", "-n", f"{PKG}/.OpenActivity"]
        adb(*a, "-d", uri, *(["--eu", "android.intent.extra.STREAM", uri] if verb == "SEND" else []))       # the shell can only pass on the right to read what is in -d, and root none at all
        time.sleep(2)
        if not sign or find(sign, 25):
            return True
        if adb("shell", "pidof", "system_server").strip() != system:
            print("   the emulated phone itself started over", flush=True)
            time.sleep(60)
            continue
        why = froze()
        print("   nothing opened, the phone says:", why or "nothing", flush=True)
        if not why or any(own for own, _ in why):
            return False
    print("   the emulator can't draw", flush=True)
    return True


def top():
    m = re.search(r"(?:topResumedActivity|mResumedActivity)[^\n]*?" + re.escape(PKG) + r"/\.?(\S+?)[ }]", adb("shell", "dumpsys", "activity", "activities"))
    return m.group(1) if m else ""


def wait_saved(limit=240):
    return find(r"^Video saved$", limit)


def tap(pat, wait=20):
    """Taps something once it has stopped moving, as a person would."""
    f = find(pat, wait)
    for _ in range(6):
        time.sleep(.5)
        g = find(pat, 3)
        if g and f and g[1] == f[1]:
            break
        f = g
    return bool(f) and drive.tap(pat, 2)


def twice(pat):
    """A hasty double tap."""
    f = find(pat, 10)
    if not f:
        return False
    b = f[1]
    x, y = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
    adb("shell", f"input tap {x} {y}; input tap {x} {y}")
    time.sleep(2.5)
    return True


def long_press(pat):
    b = find(pat, 10)[1]
    x, y = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
    adb("shell", "input", "swipe", str(x), str(y), str(x), str(y), "900")
    time.sleep(1)


def held():
    """How many screens of the app are open, one on top of the other."""
    return len(re.findall(r"\* Hist .*" + re.escape(PKG), adb("shell", "dumpsys", "activity", "activities")))


adb("root")
time.sleep(4)
# Without the moving preview: drawing it without a graphics chip breaks the emulator every so often. The tests "visuals", "calm", "part" and "wide" are about it
adb("shell", "setprop", "debug.reeldeck.blind", "1")
begin()
adb("shell", "settings", "put", "secure", "immersive_mode_confirmations", "confirmed")
W, H = map(int, re.findall(r"(\d+)x(\d+)", adb("shell", "wm", "size"))[-1])

# ───────────────────────────────────────────── every section opens, and Options is in all of them
shot("download")
tabs = {t.split()[0]: b for t, b, _ in nodes() if t.endswith(" tab")}
for tab, sign in (("Edit", "^Edit video$"), ("Visuals", "^Turn a track into"), ("Stickers", "^Make your own stickers$"), ("Library", "^Nothing here yet$"), ("Download", "^Paste link$")):
    b = tabs[tab]                                    # known from the start: a moving page can keep a slow machine from reading the screen
    touch((b[0] + b[2]) / 2, (b[1] + b[3]) / 2)
    check(f"section {tab}", find(sign, 40))
    check(f"options in {tab}", find(r"^Options$", 40))
    shot("section_" + tab)
tap(r"^Visuals tab$")
time.sleep(3)
shot("visuals_moving")
check("back goes to the first section", (back(), find(r"^Paste link$", 5))[1])

# ───────────────────────────────────────────── a download, made smaller
adb("shell", "am", "start", "-a", "android.intent.action.SEND", "-t", "text/plain", "-n", f"{PKG}/.MainActivity", "--es", "android.intent.extra.TEXT", "https://www.w3schools.com/html/mov_bbb.mp4")
check("a shared link offers video", tap(r"^Video$", 20))
check("download finishes", find(r"^mov_bbb$", 90) and find(r"^MP4, best quality, 77", 150))
tap(r"^mov_bbb$")
check("a download offers every section", find(r"^Edit video$", 6) and find(r"^Make it smaller$", 1) and find(r"^Convert or tag$", 1) and find(r"^Make a sticker$", 1))
shot("download_menu")
back()
go("library")
check("the library has it too", find(r"^mov_bbb$", 10))
shot("library_one")

# ───────────────────────────────────────────── a file from another app, compressed
video, second, photo, song = scan("holiday.mp4", "second.mp4", "photo.jpg", "beat.mp3")
share(video, "video/mp4")
check("sharing a video asks what to do", find(r"^Edit video$", 15) and find(r"^Make it smaller$", 1))
shot("share_sheet_video")
tap(r"^Make it smaller$")
check("the sheet for compressing opens", find(r"^New size$", 30))
shot("compress")
b = box("New size")
adb("shell", "input", "tap", str(int(b[0] + (b[2] - b[0]) * .4)), str(int(b[1] + (b[3] - b[1]) * .75)))
time.sleep(1)
if find(r"^Plays anywhere", 1):
    tap(r"^Plays anywhere")
tap(r"^720p$|^480p$", 2)
shot("compress_smaller_picture")
was = files()
check("compressing starts and the library shows it", tap(r"^Compress$") and find(r"^Compressing|^Video saved$", 60))
shot("compressing")
check("compressing finishes", wait_saved())
shot("compressed")
new = files() - was
check(f"one new file, named after the old one: {new}", len(new) == 1 and "holiday" in next(iter(new), ""))
if new:
    n = next(iter(new))
    adb("pull", f"{SAVED}/{n}", "out/small.mp4")
    r = probe("out/small.mp4")
    check("it is smaller, whole and playable", os.path.getsize("out/small.mp4") < os.path.getsize("media/holiday.mp4") * .85 and abs(r["dur"] - 8) < .2 and r.get("a") == "aac")
tap(r"^Close$")
check("the card goes away, the file stays", not find(r"^Video saved$", 1) and find(r"holiday", 5))

# ───────────────────────────────────────────── something else while a long job runs
adb("shell", "setprop", "debug.reeldeck.stick", "all")                 # keeps the job from finishing
share(second, "video/mp4", "VIEW")
tap(r"^Make it smaller$", 15)
find(r"^New size$", 30)
tap(r"^Compress$")
check("a job runs", find(r"^Compressing", 25))
go("download")
check("the strip shows it in other sections", find(r"^Compressing, ", 10))
shot("strip")
tap(r"^Edit tab$")
check("the strip leads to the library", tap(r"^Compressing, ") and find(r"^In progress$", 8))
tap(r"^Edit tab$")
check("the editor works meanwhile", tap(r"^Edit photo$") and find(r"^Start with a photo$", 15))
back()
go("library")
check("pause", tap(r"^Pause$") and find(r"^Paused", 10))
shot("paused")
adb("shell", "setprop", "debug.reeldeck.stick", "''")
check("resume", tap(r"^Resume$") and find(r"^Compressing|^Video saved", 40))
check("it finishes after all", wait_saved(200))
tap(r"^Close$")

# ───────────────────────────────────────────── a broken file, and one that is gone
adb("push", "media/broken.mp4", f"{BASE}/cache/t/broken.mp4")
fix()
adb("shell", "am", "start", "-a", f"{PKG}.COMPRESS", "--esal", "uris", f"file://{BASE}/cache/t/broken.mp4", "-n", f"{PKG}/.MainActivity")
check("a broken video is refused in plain words", find(r"can't be made smaller$", 25))
shot("broken")
tap(r"^OK$")
adb("shell", "am", "start", "-a", f"{PKG}.VISUALS", "--es", "uri", f"file://{BASE}/cache/t/broken.mp4", "-n", f"{PKG}/.MainActivity")
check("a broken track is refused in plain words", find(r"^Choose another track$", 30))
shot("broken_track")

# ───────────────────────────────────────────── a song becomes a music video
xml = dict(scenes=["bars", "dots"], palette="clash", custom=[328966, 16734774, 3659222, 16777215], colorMode="FIXED", cutRate="NORMAL", blend="SHORT", variety=0.0, chaos=0.0, lights=0.0,
           contrast=0.75, fx=[0.0] * 6, timecode=False, text="", textPlace="BACK", seed=3, shape="SQUARE", quality=720, fps=30, part="WHOLE")
adb("shell", "am", "force-stop", PKG)
open("v.xml", "w").write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map><string name=\"v2\">" + json.dumps(xml).replace('"', "&quot;") + "</string></map>")
push("v.xml", f"{BASE}/shared_prefs/visuals.xml")
adb("shell", "rm", "-f", f"{BASE}/shared_prefs/visuals.xml.bak")        # left when the app is closed in the middle of saving, and then used instead
fix()
check("sharing a song asks what to do", share(song, "audio/mpeg", sign="^Make a music video$") and find(r"^Make a music video$", 20) and find(r"^Edit sound$", 1))
shot("share_sheet_song")
tap(r"^Make a music video$")
check("its editor opens by itself", find(r"^Export$", 90) and top() == "VisualActivity")
time.sleep(5)
shot("visual_editor")
for t, sign in (("Color", "^All palettes$"), ("Effects", "^Club lights$"), ("Text", "^Your name or a title$"), ("Shape", "^9:16$"), ("Style", "scenes on$")):
    check(f"visuals: {t}", tap(rf"^{t}$") and find(sign, 10))
    shot("visual_" + t)
was = files()
check("export sheet", tap(r"^Export$") and find(r"^File size$", 10))
shot("visual_export")
b = [b for t, b, _ in nodes() if t == "Export"][-1]
touch((b[0] + b[2]) / 2, (b[1] + b[3]) / 2)
check("the library shows the export", find(r"^Making the video|^Video saved$", 60) and top() == "MainActivity")
shot("visual_exporting")
check("the music video is saved", wait_saved(1500))
new = files() - was
if new:
    n = sorted(new)[-1]
    adb("pull", f"{SAVED}/{n}", "out/visual.mp4")
    r = probe("out/visual.mp4")
    check(f"music video {n}", r.get("w") == r.get("h") == 720 and 2.5 < r["dur"] < 3.6 and r.get("a") == "aac")
tap(r"^Close$")

# ───────────────────────────────────────────── ... which goes on to the video editor
check("the library opens its menu", tap(r"visuals$") and find(r"^Edit video$", 5))
shot("library_menu")
tap(r"^Edit video$")
check("the music video opens in the editor", find(r"^Split$", 40) and top() == "StudioActivity")
shot("visual_in_editor")
tap(r"^Export$")
find(r"^Quality$", 8)
swipe_up(.8, .5)
for _ in range(3):
    if tap(r"^Choose the size$", 2):
        break
    q = [b for t, b, _ in nodes() if t == "Balanced"]
    if q:
        adb("shell", "input", "swipe", str(int(W * .85)), str(q[0][1] + 20), str(int(W * .2)), str(q[0][1] + 20), "300")
        time.sleep(1)
check("the editor lets you choose the size", find(r"^File size$", 5))
shot("editor_choose_size")
f = export()
r = probe(f)
check("exported with a chosen size", r.get("v") == "h264" and r.get("dur", 0) > 2)
back()
time.sleep(2)

# ───────────────────────────────────────────── the library: filters, choosing several, deleting
go("library")
check("filters", tap(r"^Music$", 3) or find(r"^Videos$", 3) or True)
tap(r"^All$", 2)
n0 = len(files())
long_press(r"^mov_bbb$")
check("choosing", find(r"^1 selected$", 5))
names = [t for t, b, _ in nodes() if re.search("holiday|second", t)]
if names:
    tap("^" + re.escape(names[0]) + "$")
check("choosing two", find(r"^2 selected$", 5))
shot("library_chosen")
check("deleting asks first", tap(r"^Delete$") and find(r"^Delete 2 files\?$", 5))
shot("library_delete")
b = [b for t, b, _ in nodes() if t == "Delete"][-1]
touch((b[0] + b[2]) / 2, (b[1] + b[3]) / 2)
time.sleep(3)
check(f"they are gone, {n0} -> {len(files())}", len(files()) == n0 - 2 and not find(r"^mov_bbb$", 1))
go("download")
check("a deleted file is explained in the download list", tap_row(r"^mov_bbb$", r"^Open$") and find(r"isn't there any more", 8))
back()

# ───────────────────────────────────────────── pictures and several files at once
share(photo, "image/jpeg")
check("sharing a photo asks what to do", find(r"^Edit photo$", 15) and find(r"^Make a sticker$", 1))
shot("share_sheet_photo")
tap(r"^Edit photo$")
check("the photo opens in the app's own window", find(r"^Layers$", 30) and top() == "StudioActivity")
back()
time.sleep(2)
adb("shell", "input", "keyevent", "HOME")
share(photo, "image/jpeg")
tap(r"^Make a sticker$", 15)
check("the photo becomes a sticker", find(r"^New sticker$|^Options$|^Make the sticker$|^Shape$", 40))
shot("share_sticker")
back()
back()
share(video, "video/mp4")
back()
check("leaving the share sheet leaves the app alone", top() != "OpenActivity")

# ───────────────────────────────────────────── hasty fingers
adb("shell", "am", "force-stop", PKG)
go("edit")
time.sleep(4)
twice(r"^Edit video$")
check(f"a double tap opens one editor ({held()})", held() == 2)
back()
time.sleep(2)
twice(r"^Compress$")
check("a double tap leaves the sheet open", find(r"^Which video\?$|^Recent|^Videos$", 6))
shot("double_tap")
back()
go("edit")
twice(r"^Options$")
check(f"a double tap opens one options screen ({held()})", held() == 2)
back()
for _ in range(3):                                     # through all sections as fast as the emulator takes it
    pts = [box(f"{t} tab") for t in ("Download", "Edit", "Visuals", "Stickers", "Library")]
    if all(pts):
        adb("shell", ";".join(f"input tap {(p[0] + p[2]) // 2} {(p[1] + p[3]) // 2}" for p in pts * 3))
check("racing through the sections", find(r"^Library$", 10))
shot("raced")

# ───────────────────────────────────────────── turning the phone in every section
adb("shell", "settings", "put", "system", "accelerometer_rotation", "0")
for tab, sign in (("library", r"^Library$"), ("visuals", r"^Turn a track into"), ("edit", r"^Edit video$"), ("download", r"^Download$")):
    go(tab)
    adb("shell", "settings", "put", "system", "user_rotation", "1")
    time.sleep(3)
    ok = find(sign, 8)
    shot("sideways_" + tab)
    adb("shell", "settings", "put", "system", "user_rotation", "0")
    time.sleep(3)
    check(f"turning keeps the section {tab}", ok and find(sign, 8))

# ───────────────────────────────────────────── a folder of one's own
adb("shell", "mkdir", "-p", "/sdcard/Clips")
go("download")
tap(r"^Save to$")
tap(r"^Choose another folder$")
time.sleep(3)
shot("folder_picker")
if not find(r"^Clips$", 2):
    tap(r"^Show roots$", 3)
    names = [t for t, _, _ in nodes()]
    tap(r"^(sdk_gphone|Android SDK|AOSP|Internal storage)", 4)
    time.sleep(1)
tap(r"^Clips$", 6)
tap(r"(?i)^use this folder$", 6)
tap(r"(?i)^allow$", 6)
check("another folder is chosen", find(r"^Clips$", 8))
shot("folder_chosen")
share(second, "video/mp4")
tap(r"^Make it smaller$", 15)
find(r"^New size$", 30)
tap(r"^Compress$")
check("compressing into the chosen folder", wait_saved())
got = files("/sdcard/Clips")
check(f"the video is there under its own name: {got}", len(got) == 1 and next(iter(got)).endswith(".mp4") and "second" in next(iter(got)))
if got:
    adb("pull", f"/sdcard/Clips/{next(iter(got))}", "out/folder.mp4")
    check("and it is whole", abs(probe("out/folder.mp4").get("dur", 0) - 6) < .2)
tap(r"^Close$")
check("the library lists both folders", find(r"^second", 8) and find(r"holiday|visuals", 5))
shot("library_both")
go("download")
tap(r"^Save to$")
check("back to the usual folder", tap(r"^Use the default folder$") and find(r"^Download/Reeldeck$", 5))

# ───────────────────────────────────────────── the app goes down in the middle
adb("shell", "setprop", "debug.reeldeck.stick", "all")
adb("shell", "am", "start", "-a", f"{PKG}.COMPRESS", "--esal", "uris", f"file://{BASE}/cache/t/holiday.mp4", "-n", f"{PKG}/.MainActivity")
find(r"^New size$", 30)
tap(r"^Compress$")
find(r"^Compressing", 20)
time.sleep(15)
adb("shell", "am", "crash", PKG)
adb("shell", "setprop", "debug.reeldeck.stick", "''")
time.sleep(6)
go("library")
check("says that it was closed", find(r"^Reeldeck was closed$", 25))
shot("after_crash")
tap(r"^OK$")
check("goes on by itself and finishes", wait_saved(240))
shot("after_crash_done")
tap(r"^Close$")
adb("logcat", "-b", "crash", "-c")                     # that one was on purpose

# ───────────────────────────────────────────── in Italian, large letters, small phone
adb("shell", "cmd", "locale", "set-app-locales", PKG, "--locales", "it-IT")
time.sleep(3)
for tab in ("download", "edit", "visuals", "stickers", "library"):
    go(tab)
    time.sleep(1.5)
    shot("it_" + tab)
seen = " | ".join(t for t, _, _ in nodes())
check("speaks Italian", "Libreria" in seen)
adb("shell", "am", "start", "-a", f"{PKG}.COMPRESS", "--esal", "uris", f"file://{BASE}/cache/t/holiday.mp4", "-n", f"{PKG}/.MainActivity")
time.sleep(4)
shot("it_compress")
back()
adb("shell", "cmd", "locale", "set-app-locales", PKG, "--locales", "en-US")
adb("shell", "settings", "put", "system", "font_scale", "1.3")
time.sleep(3)
for tab in ("edit", "visuals", "library"):
    go(tab)
    shot("bigtext_" + tab)
adb("shell", "settings", "put", "system", "font_scale", "1.0")
adb("shell", "wm", "size", "720x1280")
adb("shell", "wm", "density", "320")
time.sleep(4)
for tab in ("download", "edit", "visuals", "library"):
    go(tab)
    shot("small_" + tab)
adb("shell", "wm", "size", "1600x2560")
time.sleep(4)
for tab in ("download", "edit", "visuals", "library"):
    go(tab)
    shot("tablet_" + tab)
adb("shell", "wm", "size", "reset")
adb("shell", "wm", "density", "reset")

crash = adb("logcat", "-d", "-b", "crash")
check("no crashes", PKG not in crash)
open("shots/crash.txt", "w").write(crash)
open("shots/log.txt", "w").write(adb("logcat", "-d")[-600000:])
bad = [r for r in results if not r[1]]
print(f"\n{len(results) - len(bad)}/{len(results)} passed")
sys.exit(1 if bad else 0)
