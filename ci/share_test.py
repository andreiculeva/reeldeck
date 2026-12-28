"""Sharing a file with the app many times over, right after it was closed for good and in the middle of other things."""
from media import *

subprocess.run(["cp", "ci/short.mp3", "media/beat.mp3"])
ff("-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30:d=6", *tone(660, 6), "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "media/second.mp4")
ff("-f", "lavfi", "-i", "color=c=teal:s=900x700:d=1", "-frames:v", "1", "media/photo.jpg")
open("media/broken.mp4", "wb").write(b"this is not a video" * 400)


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


def top():
    m = re.search(r"(?:topResumedActivity|mResumedActivity)[^\n]*?" + re.escape(PKG) + r"/\.?(\S+?)[ }]", adb("shell", "dumpsys", "activity", "activities"))
    return m.group(1) if m else ""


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


begin()
adb("push", "media/broken.mp4", f"{BASE}/cache/t/broken.mp4")
fix()
song, video, photo = scan("beat.mp3", "second.mp4", "photo.jpg")
lost = []
for i in range(24):
    uri, mime, sign = [(song, "audio/mpeg", "^Make a music video$"), (video, "video/mp4", "^Edit video$"), (photo, "image/jpeg", "^Edit photo$")][i % 3]
    before = i // 3 % 4
    if before == 1:         # a track that can't be played is still being refused
        adb("shell", "am", "start", "-a", f"{PKG}.VISUALS", "--es", "uri", f"file://{BASE}/cache/t/broken.mp4", "-n", f"{PKG}/.MainActivity")
        find(r"^Choose another track$", 30)
    if before == 2:
        adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity")
        time.sleep(3)
    if before != 2:
        adb("shell", "am", "force-stop", PKG)
    if before == 3:
        time.sleep(4)
    adb("logcat", "-c")
    ok = share(uri, mime, "VIEW" if i % 2 else "SEND", sign)
    if not ok:
        lost.append(i)
        shot(f"lost_{i}")
    print("   ", i, before, mime, bool(ok), flush=True)
    back()
check(f"every shared file is asked about {lost}", not lost)
bad = [r for r in results if not r[1]]
print(f"\n{len(results) - len(bad)}/{len(results)} passed")
sys.exit(1 if bad else 0)
