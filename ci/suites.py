"""Says which emulator tests a push gets: all of them, or those the commit message names."""
import json, os, re

ALL = [("ui", 34), ("studio", 34), ("photo", 34), ("sticker", 34), ("together", 34), ("together", 36), ("visuals", 29), ("visuals", 35), ("wild", 34), ("wild", 36), ("wide", 34), ("part", 34), ("share", 34), ("share", 36), ("calm", 34)]
m = re.search(r"\[test: ?([^\]]*)\]", os.environ.get("MESSAGE", ""))
want = None if m is None else [x.strip() for x in m.group(1).split(",") if x.strip()]
picked = [(n, a) for n, a in ALL if want is None or n in want or f"{n}-{a}" in want]
print("suites=" + json.dumps([dict(name=n, api=a, gpu="swiftshader_indirect" if n in ("ui", "studio", "photo", "sticker") else "swangle_indirect", still=n not in ("visuals", "wild", "together", "share", "calm"), profile="pixel_tablet" if n in ("wide", "part") else "pixel_6") for n, a in picked]))
