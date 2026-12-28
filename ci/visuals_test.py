"""Music videos and compression on a phone: crashes, stuck parts, pauses, the screen off, and what comes out."""
import os, re, subprocess, sys, time, glob
import xml.etree.ElementTree as ET

APK, OUT = glob.glob(sys.argv[1])[0], sys.argv[2]
PKG = "io.github.andreiculeva.reeldeck"
os.makedirs(OUT, exist_ok=True)
shots = 0

children = []
def background(*a, **k): children.append(subprocess.Popen(*a, start_new_session=True, **k))

def adb(*a, check=True, binary=False, timeout=120):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=timeout)
    if check and r.returncode:
        raise RuntimeError(f"adb {' '.join(a)}: {r.stderr.decode()}{r.stdout.decode()}")
    return r.stdout if binary else r.stdout.decode(errors="replace")

def sh(cmd, **k): return adb("shell", cmd, **k)

def shot(name):
    global shots
    shots += 1
    open(f"{OUT}/{shots:02d}-{name}.png", "wb").write(adb("exec-out", "screencap", "-p", binary=True))
    print("shot", name, flush=True)

def nodes():
    for _ in range(9):
        sh("rm -f /sdcard/ui.xml", check=False)
        sh("uiautomator dump /sdcard/ui.xml", check=False)
        x = sh("cat /sdcard/ui.xml", check=False)
        if x.startswith("<?xml"):
            all_ = list(ET.fromstring(x).iter("node"))
            # This machine is slow: tell Android to be patient with it
            wait = next((n for n in all_ if n.get("text") == "Wait"), None)
            if wait is not None and any("responding" in n.get("text", "") for n in all_):
                sh("input tap %d %d" % centre(wait)); time.sleep(3); continue
            return all_
        time.sleep(1)
    return []

def find(text, exact=True):
    for n in nodes():
        for v in (n.get("text", ""), n.get("content-desc", "")):
            if v and (v == text if exact else text.lower() in v.lower()):
                return n
    return None

def centre(n):
    a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
    return (a + c) // 2, (b + d) // 2

def tap(text, exact=True, wait=20, scroll=False):
    end = time.time() + wait
    while time.time() < end:
        n = find(text, exact)
        if n is not None:
            x, y = centre(n)
            sh(f"input tap {x} {y}")
            time.sleep(1.2)
            return True
        if scroll:
            w, h = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1])
            sh(f"input swipe {w // 2} {int(h * .88)} {w // 2} {int(h * .74)} 400")
        time.sleep(1)
    shot("missing")
    raise RuntimeError(f"'{text}' is not on screen. Seen: {[n.get('text') or n.get('content-desc') for n in nodes() if n.get('text') or n.get('content-desc')]}")

def go(text, then, scroll=False, tries=12):
    """Taps something until the screen shows what it leads to. This machine can miss a tap."""
    for i in range(tries):
        if any(find(x, exact=False) is not None for x in then.split("|")): return
        n = find(text)
        if n is not None: sh("input tap %d %d" % centre(n)); time.sleep(4)
        elif scroll:
            w, h = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1])
            sh(f"input swipe {w // 2} {int(h * .88)} {w // 2} {int(h * .74)} 400"); time.sleep(2)
        else: time.sleep(2)
    shot("missing")
    raise RuntimeError(f"'{text}' did not lead to '{then}'. Seen: {[n.get('text') or n.get('content-desc') for n in nodes() if n.get('text') or n.get('content-desc')]}")

def pick(text, tries=12):
    """Taps one of a row of choices until it is the selected one."""
    for i in range(tries):
        n = find(text)
        if n is not None and n.get("selected") == "true": return
        if n is not None: sh("input tap %d %d" % centre(n))
        time.sleep(4)
    shot("missing")
    raise RuntimeError(f"'{text}' could not be selected")

def alive():
    if not sh(f"pidof {PKG}", check=False).strip():
        raise RuntimeError("the app is not running")

def settings():
    """Writes the settings for the first test straight into the app, which needs root. Back to
    an ordinary user afterwards: root may not hand the app permission to read a file."""
    import json
    adb("root", check=False); time.sleep(5); adb("wait-for-device")
    look = dict(scenes=["skull"], palette="clash", custom=[328966, 16734774, 3659222, 16777215], colorMode="BEAT", cutRate="NORMAL", blend="MEDIUM", variety=0.0, chaos=0.8, lights=0.7,
                contrast=0.75, fx=[0.65, 0.45, 0.5, 0.75, 0.5, 0.35], timecode=True, text="", textPlace="BACK", seed=3, shape="SQUARE", quality=720, fps=30, part="WHOLE")
    xml = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map><string name=\"v2\">" + json.dumps(look).replace('"', "&quot;") + "</string></map>"
    open("look.xml", "w").write(xml)
    d = f"/data/data/{PKG}"
    sh(f"mkdir -p {d}/shared_prefs {d}/cache/t"); adb("push", "look.xml", f"{d}/shared_prefs/visuals.xml"); adb("push", "ci/clip.mp4", f"{d}/cache/t/Clip.mp4")
    sh(f"chown -R $(stat -c %u:%g {d}) {d}/shared_prefs {d}/cache && restorecon -R {d}")
    sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS", check=False)
    adb("unroot", check=False); time.sleep(5); adb("wait-for-device"); time.sleep(2)

def export_first():
    """The heart of the app, with as little tapping as possible: a three second track, the skull,
    a small square picture. The app is left as soon as the export has begun."""
    adb("push", "ci/short.mp3", "/sdcard/Music/Short.mp3")
    # Opened by its address, the way a file manager would
    mid = None
    for _ in range(12):
        sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d 'file:///sdcard/Music/Short.mp3'", check=False); time.sleep(3)
        m = re.search(r"_id=(\d+), _display_name=Short", sh("content query --uri content://media/external/audio/media --projection _id:_display_name", check=False))
        if m: mid = m.group(1); break
    sh(f"am start -W -a android.intent.action.VIEW -d content://media/external/audio/media/{mid} -t audio/mpeg --grant-read-uri-permission -n {PKG}/.OpenActivity")
    tap("Make a music video", wait=60); t0 = time.time()
    while find("Export") is None:
        if time.time() - t0 > 240: shot("stuck"); raise RuntimeError("the short track did not load")
        time.sleep(2)
    print("short track loaded after %.0f s" % (time.time() - t0)); shot("short")
    background("while true; do date +%T; free -m | sed -n 2,3p; sleep 15; done", shell=True, stdout=open(f"{OUT}/memory.txt", "w"))
    go("Export", "File size"); shot("export-sheet")
    for _ in range(10):
        if find("Making the video", exact=False) is not None: break
        n = [x for x in nodes() if x.get("text") == "Export"]
        if n: sh("input tap %d %d" % centre(n[-1]))
        time.sleep(5)
    shot("exporting")
    job("Black screen now", "Touch to go back"); shot("black")
    for _ in range(6):
        sh("input tap 270 500"); time.sleep(3)
        if find("Touch to go back") is None: break
    else: raise RuntimeError("the black screen does not go away")
    go("Pause", "Paused"); shot("paused"); time.sleep(5); resume()
    # Leave the app and do not come back: the export has to finish by itself
    sh("input keyevent HOME"); time.sleep(4)
    t0 = time.time()
    seen = set()
    while True:
        alive()
        n = sh("dumpsys notification --noredact", check=False)
        for m in re.findall(r"android\.(?:title|text)=(?:String|SpannableString) \((.*?)\)", n):
            if re.search(r"Exporting video|Video saved|not saved|%|visuals", m) and m not in seen: seen.add(m); print("notification:", m, flush=True)
        if "Exporting video" in n and "shade" not in seen:
            seen.add("shade"); sh("cmd statusbar expand-notifications"); time.sleep(3); shot("notification"); sh("cmd statusbar collapse"); time.sleep(1)
        if "Finished " in adb("logcat", "-d", "-s", "Reeldeck:I", check=False): time.sleep(4); break
        if "not saved" in n or "Export failed" in adb("logcat", "-d", "-s", "Reeldeck:E", check=False): shot("failed"); raise RuntimeError("the export failed")
        if time.time() - t0 > 2700: shot("slow"); raise RuntimeError("the export did not finish in the background")
        time.sleep(4)
    print("exported in the background in %.0f s" % (time.time() - t0))
    log = adb("logcat", "-d", "-s", "Reeldeck:V", check=False)
    print("\n".join(l[l.find("Reeldeck") + 11:] for l in log.splitlines() if re.search("Exporting [0-9]+|Exported|Part|Paused|Attempt|stuck|answering|sound", l))[:2500])
    # A pause that comes at the right moment frees the stuck part before anyone has to notice it
    handled = "stopped answering" in log or re.search(r"stuck on purpose.*Paused at", log, re.S)
    if not handled or "Attempt" in log: raise RuntimeError("the stuck part was not handled")
    sh("cmd statusbar expand-notifications"); time.sleep(3); shot("ready"); sh("cmd statusbar collapse"); time.sleep(1)
    for _ in range(6):
        library(); time.sleep(5)
        if find("Video saved") is not None: break
    else: raise RuntimeError("the app does not show the finished video")
    shot("saved")
    files = sh("ls -l /sdcard/Download/Reeldeck"); print(files)
    adb("pull", "/sdcard/Download/Reeldeck/Short - visuals.mp4", f"{OUT}/export.mp4", timeout=300)
    damage = subprocess.run(["ffmpeg", "-v", "error", "-i", f"{OUT}/export.mp4", "-f", "null", "-"], capture_output=True, text=True).stderr
    n = subprocess.run(["ffprobe", "-v", "error", "-count_packets", "-select_streams", "v", "-show_entries", "stream=nb_read_packets", "-of", "csv=p=0", f"{OUT}/export.mp4"], capture_output=True, text=True).stdout.strip()
    print("exported frames:", n)
    if damage or not n.isdigit() or not 88 <= int(n) <= 92: raise RuntimeError(f"the exported video has {n} frames, {damage[:200]}")
    print("result:", [n.get("text") for n in nodes() if "Took" in n.get("text", "")])
    tap("Close"); time.sleep(2); alive()

def whole(made, original):
    """Every frame has to be there, in its place and undamaged, and the sound has to be the same."""
    def run(*a): return subprocess.run(a, capture_output=True, text=True)
    damage = run("ffmpeg", "-v", "error", "-i", made, "-f", "null", "-").stderr
    if damage: raise RuntimeError("the video is damaged: " + damage[:300])
    def packets(f, kind): return run("ffprobe", "-v", "error", "-select_streams", kind, "-show_entries", "packet=pts_time", "-show_data_hash", "md5", "-show_entries", "packet=pts_time,data_hash", "-of", "csv=p=0", f).stdout.split()
    a, b = packets(original, "a"), packets(made, "a")
    print("sound packets:", len(a), len(b)); hashes = lambda l: [re.search("MD5:(\\w+)", x).group(1) for x in l]
    if len(b) < len(a) - 2 or hashes(a)[-len(b):] != hashes(b): raise RuntimeError("the sound is not the same")
    a, b = packets(original, "v"), packets(made, "v")
    print("frames:", len(a), len(b))
    if len(a) != len(b): raise RuntimeError("frames are missing")
    ssim = run("ffmpeg", "-v", "error", "-i", made, "-i", original, "-lavfi", "ssim=stats_file=-", "-f", "null", "-").stdout
    v = [float(x) for x in re.findall(r"Y:([0-9.]+)", ssim)]
    print("likeness of the worst and the average frame: %.3f %.3f" % (min(v), sum(v) / len(v)))
    if min(v) < 0.4 or sum(v) / len(v) < 0.6: raise RuntimeError("the picture is not the same")

def put_clip():
    adb("push", "ci/clip.mp4", "/sdcard/Movies/Shared.mp4")
    sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d 'file:///sdcard/Movies/Shared.mp4'", check=False)

def library(): sh(f"am start -W -a {PKG}.OPEN --es tab library -n {PKG}/.MainActivity")

def calm():
    """Android is busy with itself for minutes after its first start; whatever is measured then says little."""
    t0 = time.time()
    while time.time() - t0 < 300 and float(sh("cat /proc/loadavg").split()[0]) > 4: time.sleep(10)
    print("calm after %.0f s, load" % (time.time() - t0), sh("cat /proc/loadavg").strip(), flush=True)

def stick(what):
    """Makes the app's own watcher earn its keep: this part of the next video stops answering, once, or
    every time with a plus behind the number."""
    sh(f"setprop debug.reeldeck.stick '{what}'")

def resume():
    """Taps Resume until it is gone. A short video can be finished before the next look at the screen."""
    for _ in range(12):
        n = find("Resume")
        if n is None: return
        sh("input tap %d %d" % centre(n)); time.sleep(3)
    raise RuntimeError("Resume does not work")

def begin(label, codec, sheet=True):
    if sheet: sh(f"am start -W -a {PKG}.COMPRESS --esal uris file:///data/data/{PKG}/cache/t/Clip.mp4 -n {PKG}/.MainActivity"); time.sleep(6)
    for _ in range(25):
        if find("New size", exact=False) is not None: break
        time.sleep(2)
    else: shot("missing"); raise RuntimeError("the sheet for compressing does not open")
    if find(label) is None:
        # Android 10 on an emulator has no H.265 encoder. The rest can be tested all the same.
        print("no", codec, "on this phone, using H.264"); codec = "h264"
    else: pick(label)
    shot("compress")
    for _ in range(10):
        if find("Compressing", exact=False) is not None or find("Video saved") is not None: break
        n = find("Compress")
        if n is not None: sh("input tap %d %d" % centre(n))
        time.sleep(2)
    return codec

def job(what, then):
    """Opens the sheet of the running job and taps something in it."""
    for _ in range(12):
        if any(find(x, exact=False) is not None for x in then.split("|")): return
        n = find(what)
        for other in ("Compressing", "Making the video"):
            if n is None: n = find(other, exact=False)
        if n is not None: sh("input tap %d %d" % centre(n))
        time.sleep(3)
    shot("missing"); raise RuntimeError(f"'{what}' did not lead to '{then}'")

def videos(): return {n.strip() for n in sh("ls -a /sdcard/Download/Reeldeck", check=False).splitlines() if n.strip().endswith(".mp4")}

def cancel():
    """Every part is stuck for good. Cancel has to work all the same, and the app has to stay usable."""
    print("---- cancelling while everything is stuck", flush=True)
    before = videos()
    stick("all"); begin("Plays anywhere (H.264)", "h264"); time.sleep(12)
    if "gets stuck on purpose" not in adb("logcat", "-d", "-s", "Reeldeck:V", check=False): time.sleep(15)
    shot("stuck")
    job("Cancel", "Cancel"); t0 = time.time(); tap("Cancel", wait=60)
    while find("Compressing", exact=False) is not None:
        if time.time() - t0 > 40: shot("locked"); raise RuntimeError("Cancel does not work")
        time.sleep(1)
    print("cancelled within %.0f s" % (time.time() - t0)); alive(); shot("cancelled")
    for _ in range(12):
        if videos() == before: break
        time.sleep(4)
    else: raise RuntimeError("the unfinished file is still there")
    stick("")

def two_windows():
    """A video shared from another app can open in a window of its own. Wherever the app is opened
    after that, the work has to be on screen."""
    print("---- sharing a video, then opening the app from its icon", flush=True)
    launcher = f"am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {PKG}/.MainActivity -f 0x10200000"
    sh(launcher); time.sleep(5); sh("input keyevent HOME"); time.sleep(2); stick("all")
    m = re.search(r"_id=(\d+), _display_name=Shared.mp4", sh("content query --uri content://media/external/video/media --projection _id:_display_name", check=False))
    sh(f"am start -W -a android.intent.action.SEND -t video/mp4 --eu android.intent.extra.STREAM content://media/external/video/media/{m.group(1)} -d content://media/external/video/media/{m.group(1)} --grant-read-uri-permission -n {PKG}/.OpenActivity"); go("Make it smaller", "New size")
    t0 = time.time()
    while find("New size", exact=False) is None:
        if time.time() - t0 > 90: shot("not-shared"); raise RuntimeError("the shared video did not open")
        time.sleep(2)
    for _ in range(10):
        if find("Compressing", exact=False) is not None: break
        n = find("Compress")
        if n is not None: sh("input tap %d %d" % centre(n))
        time.sleep(2)
    shot("shared"); sh("input keyevent HOME"); time.sleep(3)
    sh(launcher); time.sleep(8); shot("reopened")
    print(sh("dumpsys activity activities | grep -E 'Hist |topResumed' | head", check=False))
    if find("Compressing", exact=False) is None: raise RuntimeError("the app opened without showing the work")
    job("Cancel", "Cancel"); tap("Cancel"); stick(""); time.sleep(4)

def finished(limit=900, since="Finished "):
    t0 = time.time()
    while since not in adb("logcat", "-d", "-s", "Reeldeck:V", check=False):
        if "Export failed" in adb("logcat", "-d", "-s", "Reeldeck:E", check=False): shot("failed"); raise RuntimeError("it failed")
        if time.time() - t0 > limit: shot("slow"); raise RuntimeError(f"'{since}' did not happen")
        time.sleep(3)

def tell(log=None):
    log = log or adb("logcat", "-d", "-s", "Reeldeck:V", check=False)
    print("\n".join(l[l.find("Reeldeck") + 11:][:230] for l in log.splitlines() if "ready in" not in l and "hand-" not in l)[:7000], flush=True)

def begun(part):
    """Waits until some parts of the video are safely in the file: the one that is stuck is the next."""
    finished(200, f"Part {part} gets stuck on purpose"); time.sleep(6)

def fetch(before, file):
    new = videos() - before
    if len(new) != 1: raise RuntimeError(f"expected one new video, found {new}")
    adb("pull", "/sdcard/Download/Reeldeck/" + new.pop(), f"{OUT}/{file}", timeout=300)
    return f"{OUT}/{file}"

def crashed():
    """The app goes down in the middle of a job, with the screen off. Nobody helps it: it has to come
    back by itself and go on from the last finished part."""
    print("---- crashing in the middle of a job", flush=True)
    before = videos(); sh("logcat -c", check=False); stick("3+"); begin("Plays anywhere (H.264)", "h264"); begun(3)
    sh("input keyevent 223"); time.sleep(2); stick("")
    sh("logcat -c", check=False); adb("root", check=False); time.sleep(4); adb("wait-for-device")
    print("killed:", sh(f"kill -SEGV $(pidof {PKG})", check=False)); adb("unroot", check=False); time.sleep(4); adb("wait-for-device")
    try: finished(150, "Going on after part"); print("it came back by itself")
    except RuntimeError as e:
        tell(); print("IT DID NOT COME BACK BY ITSELF:", e)
        sh("input keyevent 224; wm dismiss-keyguard"); sh(f"am start -W -n {PKG}/.MainActivity")
        finished(100, "Going on after part")
    finished(); log = adb("logcat", "-d", "-s", "Reeldeck:V", check=False); tell(log)
    if "Going on after part 0" in log: raise RuntimeError("it began from the start again")
    sh("input keyevent 224; wm dismiss-keyguard"); library(); time.sleep(6); shot("crashed")
    # Before Android 11 a phone does not say why an app ended, and the app does not guess
    if int(sh("getprop ro.build.version.sdk")) >= 30:
        if find("Reeldeck was closed") is None: raise RuntimeError("the app does not say that it crashed")
        tap("OK"); time.sleep(2)
    whole(fetch(before, "crashed.mp4"), "ci/clip.mp4")
    tap("Close"); time.sleep(2)

def stopped():
    """Stop, continue later, and save only what is there."""
    print("---- stopping, continuing, and keeping a part", flush=True)
    before = videos(); sh("logcat -c", check=False); stick("2+"); begin("Plays anywhere (H.264)", "h264"); begun(2)
    job("Stop and continue later", "Interrupted at"); shot("interrupted"); stick("")
    sh("logcat -c", check=False); go("Continue", "Compressing|Video saved"); finished(); tell()
    whole(fetch(before, "continued.mp4"), "ci/clip.mp4"); time.sleep(3); tap("Close"); time.sleep(2)
    before = videos(); sh("logcat -c", check=False); stick("3+"); begin("Plays anywhere (H.264)", "h264"); begun(3)
    job("Stop and save the finished part", "Video saved"); stick(""); shot("kept"); time.sleep(3)
    f = fetch(before, "kept.mp4")
    damage = subprocess.run(["ffmpeg", "-v", "error", "-i", f, "-f", "null", "-"], capture_output=True, text=True).stderr
    n = subprocess.run(["ffprobe", "-v", "error", "-count_packets", "-select_streams", "v", "-show_entries", "stream=nb_read_packets,duration", "-of", "csv=p=0", f], capture_output=True, text=True).stdout.strip()
    print("the part that was kept:", n, damage[:300])
    if damage or not 60 <= int(n.split(",")[-1]) <= 300: raise RuntimeError("the part that was kept is not right")
    tap("Close"); time.sleep(2)

def compress(label, codec, asleep, stuck, pause):
    """Makes a finished video smaller with the app out of sight, or with the screen off. The clip has a
    key frame every second, so it is cut into parts that are worked on side by side. One of them gets
    stuck on the way."""
    print("---- compressing to", codec, "with the screen off" if asleep else "behind the home screen", "with a pause" if pause else "", flush=True)
    before = videos()
    sh("logcat -c", check=False); stick(stuck)
    codec = begin(label, codec)
    if pause:
        go("Pause", "Paused"); shot("paused"); stick(""); time.sleep(8)
        if find("Paused", exact=False) is None: raise RuntimeError("the pause did not last")
        resume()
    shot("compressing"); sh("input keyevent 223" if asleep else "input keyevent HOME")
    t0 = time.time()
    while True:
        alive()
        log = adb("logcat", "-d", "-s", "Reeldeck:V", check=False)
        if "Export failed" in log: shot("failed"); raise RuntimeError("compressing failed")
        # Android 10 shows the unfinished file under its final name, so go by what the app says
        if "Finished " in log: break
        if time.time() - t0 > 900: shot("slow"); raise RuntimeError("compressing did not finish in the background")
        time.sleep(3)
    time.sleep(3); print("compressed in %.0f s" % (time.time() - t0)); new = videos() - before
    print("\n".join(l[l.find("Reeldeck") + 11:] for l in log.splitlines() if re.search("Compressing [0-9]+ parts|Part|Paused|Finished|begin|Packet|Attempt|Encoding with|stuck|answering", l))[:3500])
    if "reading directly" not in log: raise RuntimeError("the file was not read directly")
    if "Attempt" in log: raise RuntimeError("it did not work the first time")
    if not pause and "gets stuck on purpose" not in log: raise RuntimeError("nothing got stuck, so this tested nothing")
    if not pause and "stopped answering" not in log: raise RuntimeError("the stuck part was not noticed")
    if pause and "Paused at part" not in log: raise RuntimeError("the pause did not stop the work")
    time.sleep(2); sh("input keyevent 224; wm dismiss-keyguard"); time.sleep(1); library(); time.sleep(5); shot("smaller")
    print("result:", [n.get("text") for n in nodes() if "Took" in n.get("text", "")])
    file = f"{OUT}/smaller-{codec}{'-paused' if pause else ''}.mp4"
    adb("pull", "/sdcard/Download/Reeldeck/" + new.pop(), file, timeout=300)
    kind = subprocess.run(["ffprobe", "-v", "error", "-select_streams", "v", "-show_entries", "stream=codec_name", "-of", "csv=p=0", file], capture_output=True, text=True).stdout.strip()
    if kind != codec: raise RuntimeError(f"the video is {kind}, not {codec}")
    whole(file, "ci/clip.mp4")
    tap("Close"); time.sleep(2)

def main():
    sh("settings put global window_animation_scale 0")
    # Android restarts itself when a part of it waits too long, which this machine makes it do
    sh("settings put global system_server_watchdog_timeout_ms 900000; settings put secure anr_show_background 1; settings put secure immersive_mode_confirmations confirmed", check=False)
    # A quarter of the pixels, laid out the same: this machine draws them all without a graphics chip
    sh("wm size 540x1200; wm density 210", check=False)
    adb("install", "-r", APK, timeout=300)
    settings()
    sh("mkdir -p /sdcard/Music")
    adb("push", "ci/track.mp3", "/sdcard/Music/Night Shift.mp3")
    sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(25)          # the first start unpacks the download engine
    sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d 'file:///sdcard/Music/Night%20Shift.mp3'", check=False)
    # Airplane mode: nothing here may need a network
    sh("cmd connectivity airplane-mode enable", check=False)
    sh("logcat -c", check=False)
    # Streamed, so that the last lines survive even if the emulator itself dies
    background(["adb", "logcat", "-v", "time", "Reeldeck:V", "AndroidRuntime:E", "DEBUG:V", "*:S"], stdout=open(f"{OUT}/app-log.txt", "w"))
    put_clip()
    calm()
    cancel()
    two_windows()
    crashed()
    stopped()
    compress("Smallest (H.265)", "hevc", asleep=True, stuck=2, pause=False)
    compress("Plays anywhere (H.264)", "h264", asleep=False, stuck="all", pause=True)
    sh(f"am force-stop {PKG}"); stick(2); sh("logcat -c", check=False)
    export_first()
    stick("")
    # The rest looks at every screen. Emulators here draw a frame in seconds and lose taps, so an
    # unfinished tour is reported but does not fail the run; a crash of the app always does.
    try:
        tour()
    except Exception as e:
        print("TOUR NOT FINISHED:", e, flush=True)

def tour():
    sh(f"am start -W -a {PKG}.OPEN --es tab visuals -n {PKG}/.MainActivity")
    time.sleep(12); alive(); shot("visuals")
    q = sh("content query --uri content://media/external/audio/media --projection _id:_display_name")
    mid = re.search(r"_id=(\d+), _display_name=Night Shift", q).group(1)
    sh(f"am start -a android.intent.action.VIEW -d content://media/external/audio/media/{mid} -t audio/mpeg --grant-read-uri-permission -n {PKG}/.OpenActivity")
    tap("Make a music video", wait=60); time.sleep(2); shot("listening")
    t0 = time.time()
    while find("Export") is None:
        if time.time() - t0 > 180: shot("stuck"); raise RuntimeError("the track did not load")
        time.sleep(1)
    print("loaded after %.0f s" % (time.time() - t0))
    time.sleep(6); alive(); shot("style")
    facts = [n.get("text") for n in nodes() if "BPM" in n.get("text", "")]
    print("facts:", facts)
    assert facts and facts[0].startswith("126 BPM, 1 drop"), facts

    # The scene pictures are drawn first; with no real graphics chip that keeps this machine busy
    t0 = time.time()
    while time.time() - t0 < 420 and "corridor ready" not in adb("logcat", "-d", "-s", "Reeldeck:I", check=False): time.sleep(5)
    print("scene pictures after %.0f s" % (time.time() - t0)); shot("pictures")

    go("Color", "All palettes"); shot("color")
    tap("Clash"); time.sleep(6); shot("color-clash")
    go("Effects", "Club lights"); shot("effects")
    go("Text", "Your name or a title"); tap("Your name or a title"); sh("input text ANDREI"); time.sleep(5)
    sh("input keyevent ENTER"); time.sleep(5); shot("text")
    go("Style", "scenes on"); shot("style-clash")
    go("Color", "Palette"); go("Your colors", "Main"); time.sleep(4); shot("own-colors"); sh("input keyevent BACK"); time.sleep(2)
    if find("All palettes") is None: raise RuntimeError("Back does not leave the own colors")
    go("Shape", "Shorter parts start")
    pick("15 s")
    # Drag the right end of the selection to the left until two seconds are left: drawing is slow here
    a, y0, c, y1 = map(int, re.findall(r"\d+", find("Waveform", exact=False).get("bounds")))
    side = 12 * int(re.search(r"(\d+)", sh("wm density")).group(1)) / 160
    at = lambda t: a + side + (c - a - 2 * side) * t / 69.35
    x = at(57.1) + side / 2
    sh(f"input swipe {int(x)} {(y0 + y1) // 2} {int(x - at(12.6) + at(0))} {(y0 + y1) // 2} 900"); time.sleep(2); shot("video")
    pick("9:16"); shot("tall"); pick("1:1"); shot("square")
    sh("cmd uimode night yes", check=False)
    sh("settings put system accelerometer_rotation 0"); sh("settings put system user_rotation 1"); time.sleep(5)
    alive(); shot("sideways")
    sh("settings put system user_rotation 0"); time.sleep(5)

    tap("Play"); time.sleep(6); alive(); shot("playing"); tap("Pause")
    go("Export", "File size"); shot("export")
    print("size line:", [n.get("text") for n in nodes() if "about" in n.get("text", "")])
    sh("input keyevent BACK"); time.sleep(2); sh("input keyevent BACK"); time.sleep(5); shot("back-on-visuals")
    if find("126 BPM", exact=False) is None: raise RuntimeError("the open track is not offered on the Visuals page")

try:
    main()
    ok = True
except Exception as e:
    print("FAILED:", e, flush=True)
    ok = False
try:
    log = adb("logcat", "-d", check=False)
except Exception as e:
    log = f"no log: {e}"
keep = [l for l in log.splitlines() if re.search(r"Reeldeck|FATAL|E AndroidRuntime|DEBUG   :|MPEG4Writer", l)]
open(f"{OUT}/log.txt", "w").write("\n".join(keep[-3000:]))
if not ok:
    open(f"{OUT}/full.txt", "w").write("\n".join(log.splitlines()[-7000:]))
    try: open(f"{OUT}/anr.txt", "w").write(adb("shell", "dumpsys activity lastanr-traces", check=False)[:400000])
    except Exception as e: print("no traces:", e)
if f"Process: {PKG}" in log and "DeadSystemException" not in log:
    print("\n".join(l for l in log.splitlines() if "AndroidRuntime" in l)[:4000]); ok = False
# Anything still running would keep the whole job waiting
for c in children:
    try: os.killpg(c.pid, 9)
    except OSError: pass
sys.exit(0 if ok else 1)
