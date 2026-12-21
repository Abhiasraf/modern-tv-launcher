#!/usr/bin/env python3
"""Render the Sylva scene into a seamless HD video loop for the launcher backdrop.

Every frame is rendered once, here on the computer's GPU in headless Chrome, with the scene's clock
stepped exactly 1/FPS per frame, so the TV only ever plays a hardware-decoded video.

  python3 -m venv .venv && .venv/bin/pip install websocket-client
  .venv/bin/python tools/sylva-render/render.py            # writes app/src/main/res/raw/sylva_loop.mp4 (~10 MB)

Needs Google Chrome and ffmpeg (with libx265).
"""
import argparse, base64, json, os, shutil, subprocess, sys, tempfile, time, urllib.request

import websocket

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
SCENE = os.path.join(ROOT, "tools/sylva-render/scene/sylva_scene.html")
OUT = os.path.join(ROOT, "app/src/main/res/raw/sylva_loop.mp4")
CHROME = "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"

# Deterministic time and randomness, injected before the page's own scripts run.
CLOCK_JS = r"""
(function () {
  if (!/[?&]render=1/.test(location.search)) return;
  var t = 0, q = [], seed = 20261213;
  performance.now = function () { return t; };
  var epoch = 1765600000000; Date.now = function () { return epoch + t; };
  Math.random = function () {
    seed |= 0; seed = seed + 0x6D2B79F5 | 0;
    var r = Math.imul(seed ^ seed >>> 15, 1 | seed);
    r = r + Math.imul(r ^ r >>> 7, 61 | r) ^ r;
    return ((r ^ r >>> 14) >>> 0) / 4294967296;
  };
  window.requestAnimationFrame = function (cb) { q.push(cb); return q.length; };
  window.__advance = function (ms) {
    t += ms;
    var c = q; q = [];
    for (var i = 0; i < c.length; i++) { try { c[i](t); } catch (e) { console.error(e); } }
  };
})();
"""


class Cdp:
    def __init__(self, url):
        self.ws = websocket.create_connection(url, timeout=120, suppress_origin=True)
        self.n = 0

    def call(self, method, **params):
        self.n += 1
        self.ws.send(json.dumps({"id": self.n, "method": method, "params": params}))
        while True:
            m = json.loads(self.ws.recv())
            if m.get("id") == self.n:
                if "error" in m:
                    raise RuntimeError(f"{method}: {m['error']}")
                return m.get("result", {})

    def js(self, expr):
        r = self.call("Runtime.evaluate", expression=expr, awaitPromise=True, returnByValue=True)
        return r.get("result", {}).get("value")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--seconds", type=float, default=20.0, help="loop length")
    ap.add_argument("--fade", type=float, default=2.0, help="cross-fade that closes the loop")
    ap.add_argument("--fps", type=int, default=30)
    ap.add_argument("--warmup", type=float, default=8.0, help="scene seconds to skip (intro, scan pulse)")
    ap.add_argument("--width", type=int, default=1920)
    ap.add_argument("--height", type=int, default=1080)
    ap.add_argument("--crf", type=int, default=27)
    ap.add_argument("--frames-dir", help="keep frames here (default: temp dir)")
    ap.add_argument("--test", type=int, default=0, help="render only N frames and report timing")
    ap.add_argument("--encode-only", action="store_true", help="re-encode frames already in --frames-dir")
    a = ap.parse_args()

    total = round((a.seconds + a.fade) * a.fps)
    if a.encode_only:
        encode(a, a.frames_dir)
        return
    if a.test:
        total = a.test
    frames = a.frames_dir or tempfile.mkdtemp(prefix="sylva-frames-")
    os.makedirs(frames, exist_ok=True)
    profile = tempfile.mkdtemp(prefix="sylva-chrome-")
    port = 9333
    chrome = subprocess.Popen([
        CHROME, "--headless=new", f"--remote-debugging-port={port}", f"--user-data-dir={profile}",
        "--use-angle=metal", "--enable-gpu", "--ignore-gpu-blocklist", "--hide-scrollbars",
        "--allow-file-access-from-files", "--disable-background-timer-throttling",
        "--disable-renderer-backgrounding", f"--window-size={a.width},{a.height}", "about:blank",
    ], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    try:
        for _ in range(100):
            try:
                pages = json.load(urllib.request.urlopen(f"http://127.0.0.1:{port}/json"))
                page = next(p for p in pages if p["type"] == "page")
                break
            except Exception:
                time.sleep(0.2)
        cdp = Cdp(page["webSocketDebuggerUrl"])
        cdp.call("Page.enable")
        cdp.call("Emulation.setDeviceMetricsOverride", width=a.width, height=a.height,
                 deviceScaleFactor=1, mobile=False)
        cdp.call("Page.addScriptToEvaluateOnNewDocument", source=CLOCK_JS)
        cdp.call("Page.navigate", url="file://" + SCENE + "?render=1&loop=%g" % a.seconds)
        time.sleep(4)  # page load, shader compile, CSS fade-in (wall clock)
        gpu = cdp.js("""(function(){var g=document.createElement('canvas').getContext('webgl');
            var e=g&&g.getExtension('WEBGL_debug_renderer_info');return e?g.getParameter(e.UNMASKED_RENDERER_WEBGL):'?';})()""")
        print("GPU:", gpu)
        step = 1000.0 / a.fps
        for _ in range(round(a.warmup * a.fps)):
            cdp.js(f"window.__advance({step})")
        time.sleep(1.5)  # let wall-clock CSS transitions (intro wipe, fade) finish
        t0 = time.time()
        for i in range(total):
            cdp.js(f"window.__advance({step})")
            shot = cdp.call("Page.captureScreenshot", format="png", fromSurface=True)
            with open(os.path.join(frames, f"f{i:05d}.png"), "wb") as f:
                f.write(base64.b64decode(shot["data"]))
            if i % 30 == 0:
                print(f"frame {i}/{total}  {(time.time() - t0) / (i + 1):.2f}s/frame", flush=True)
        print(f"rendered {total} frames in {time.time() - t0:.0f}s -> {frames}")
    finally:
        chrome.terminate()
        shutil.rmtree(profile, ignore_errors=True)
    if a.test:
        return
    encode(a, frames)


def encode(a, frames):
    # Loop: play frames [fade .. end], cross-fading the last `fade` seconds into frames [0 .. fade],
    # so the final frame flows straight back into the first.
    fl = round(a.fade * a.fps)
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    subprocess.run([
        "ffmpeg", "-y", "-v", "error",
        "-framerate", str(a.fps), "-start_number", str(fl), "-i", os.path.join(frames, "f%05d.png"),
        "-framerate", str(a.fps), "-start_number", "0", "-i", os.path.join(frames, "f%05d.png"),
        "-filter_complex",
        f"[0:v]format=yuv444p,setpts=PTS-STARTPTS[a];"
        f"[1:v]trim=end_frame={fl},format=yuv444p,setpts=PTS-STARTPTS[b];"
        f"[a][b]xfade=transition=fade:duration={a.fade}:offset={a.seconds - a.fade},format=yuv420p10le[v]",
        "-map", "[v]", "-c:v", "libx265", "-preset", "slow", "-crf", str(a.crf),
        "-x265-params", "keyint=60:log-level=error", "-tag:v", "hvc1", "-an", "-movflags", "+faststart", OUT,
    ], check=True)
    print("wrote", OUT, os.path.getsize(OUT) // 1024, "KB")


if __name__ == "__main__":
    sys.exit(main())
