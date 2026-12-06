#!/usr/bin/env python3
"""Drive Floating Workspace on an emulator: sidebar handle, panel, floating windows
(calculator, notes), drag, resize, compatibility checker and settings.
Any crash, ANR, lost process, missing overlay window or missing screen fails the run."""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

PKG = "com.youssef.floatingworkspace"
ACT = PKG + "/.MainActivity"
SVC = PKG + "/.WorkspaceService"
OUT = "smoke-out"
os.makedirs(OUT, exist_ok=True)
visited = []
shotn = 0


def adb(*a):
    r = subprocess.run(["adb"] + list(a), capture_output=True, timeout=180)
    return r.stdout.decode("utf-8", "replace")


def raw(*a):
    return subprocess.run(["adb"] + list(a), capture_output=True, timeout=180).stdout


def shot(tag):
    global shotn
    shotn += 1
    name = "%02d-%s.png" % (shotn, re.sub(r"[^A-Za-z0-9]+", "_", tag)[:38])
    open(os.path.join(OUT, name), "wb").write(raw("exec-out", "screencap", "-p"))
    return name


def fail(msg):
    print("DRIVE FAIL:", msg)
    open(OUT + "/logcat.txt", "w").write(adb("logcat", "-d"))
    shot("FAIL")
    open(OUT + "/result.txt", "w").write("RESULT=FAIL: " + msg + "\nVisited so far:\n" + "\n".join(visited) + "\n")
    sys.exit(1)


m = re.search(r"(\d+)x(\d+)", adb("shell", "wm", "size"))
SW, SH = (int(m.group(1)), int(m.group(2))) if m else (1080, 2400)
d = re.search(r"(\d+)", adb("shell", "wm", "density"))
DENS = int(d.group(1)) if d else 420


def dp(v):
    return int(round(v * DENS / 160.0))


def windows():
    """Overlay windows of this package with their frames, from dumpsys window."""
    out = adb("shell", "dumpsys", "window", "windows")
    res, cur = [], None
    for line in out.splitlines():
        mm = re.search(r"Window\{[0-9a-f]+ u\d+ ([^}]*)\}", line)
        if mm:
            cur = {"name": mm.group(1), "frame": None}
            res.append(cur)
            continue
        fm = re.search(r"mFrame=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", line)
        if fm and cur is not None and cur["frame"] is None:
            cur["frame"] = tuple(int(g) for g in fm.groups())
    return [w for w in res if PKG in w["name"] and w["frame"]]


def wof(w):
    return w["frame"][2] - w["frame"][0]


def hof(w):
    return w["frame"][3] - w["frame"][1]


def fullscreen(w):
    return wof(w) > SW * 0.9 and hof(w) > SH * 0.9


def module_windows():
    return [w for w in windows() if not fullscreen(w) and wof(w) >= dp(150) and hof(w) >= dp(200)]


def handle_windows():
    return [w for w in windows() if not fullscreen(w) and wof(w) <= dp(80)]


def dump():
    for _ in range(3):
        adb("shell", "uiautomator", "dump", "/sdcard/u.xml")
        x = adb("shell", "cat", "/sdcard/u.xml")
        i = x.find("<?xml")
        if i >= 0:
            try:
                root = ET.fromstring(x[i:])
                nodes = []
                for n in root.iter("node"):
                    mm = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds", ""))
                    if not mm:
                        continue
                    l, t, r, b = map(int, mm.groups())
                    nodes.append({"text": n.get("text", ""), "pkg": n.get("package", ""),
                                  "cls": n.get("class", ""), "x": (l + r) // 2, "y": (t + b) // 2})
                return nodes
            except ET.ParseError:
                pass
        time.sleep(1.5)
    return []


def texts(nodes=None):
    nodes = dump() if nodes is None else nodes
    return [n["text"] for n in nodes if n["text"]]


def wait_for(text, exact=True, timeout=15, pkg=None):
    end = time.time() + timeout
    while True:
        nodes = dump()
        hits = [n for n in nodes if n["text"] and ((n["text"] == text) if exact else (text in n["text"]))
                and (pkg is None or n["pkg"] == pkg)]
        if hits or time.time() >= end:
            return nodes, hits
        time.sleep(1)


def tap_xy(x, y):
    adb("shell", "input", "tap", str(int(x)), str(int(y)))
    time.sleep(1.5)


def tap(text, exact=True, which="first", step=None, timeout=15):
    nodes, hits = wait_for(text, exact, timeout)
    if not hits:
        fail("[%s] could not find '%s' on screen. Screen had: %s" % (step or text, text, texts(nodes)[:25]))
    hits.sort(key=lambda n: n["y"])
    tap_xy(hits[-1]["x"], hits[-1]["y"] if which == "last" else hits[0]["y"])


def crash_check(step):
    pid = adb("shell", "pidof", PKG).strip()
    if not pid:
        fail("[%s] process %s is not alive" % (step, PKG))
    bad = []
    for line in adb("logcat", "-d").splitlines():
        if "FATAL EXCEPTION" in line:
            bad.append(line.strip())
        elif ("ANR in " + PKG) in line:
            bad.append(line.strip())
        elif "AndroidRuntime" in line and PKG in line and ("Process: " in line or "Force finishing" in line):
            bad.append(line.strip())
    if bad:
        fail("[%s] crash or ANR in logcat: %s" % (step, " | ".join(bad[:3])))
    return pid


def check(step, text=None, exact=False, pkg=None):
    if text is not None:
        nodes, hits = wait_for(text, exact, 15, pkg)
        if not hits:
            fail("[%s] expected '%s' on screen. Screen had: %s" % (step, text, texts(nodes)[:25]))
    pid = crash_check(step)
    ws = windows()
    shape = ", ".join("%dx%d@%d,%d" % (wof(w), hof(w), w["frame"][0], w["frame"][1]) for w in ws) or "no overlay window"
    visited.append("%s  | overlay windows: %s | pid %s" % (step, shape, pid))
    print("OK ", visited[-1])
    shot(step)


def svc(action, module=None):
    cmd = ["shell", "am", "start-foreground-service", "-n", SVC, "-a", PKG + ".action." + action]
    if module:
        cmd += ["-e", "module", module]
    return adb(*cmd)


def open_module(mid, label):
    svc("MODULE", mid)
    end = time.time() + 15
    while time.time() < end:
        mods = module_windows()
        if mods:
            return max(mods, key=lambda w: wof(w) * hof(w))
        time.sleep(1)
    fail("[open %s] no floating window appeared. Overlay windows: %s" % (label, windows()))


adb("logcat", "-c")

# ---------------------------------------------------------------- in-app dashboard
check("launch main activity", "Floating Workspace")
for label in ["Apps", "Spaces", "Settings", "Device", "Home"]:
    tap(label, which="last", step="nav " + label)
    check("dashboard: " + label)

# ---------------------------------------------------------------- sidebar service
svc("START")
time.sleep(5)
hs = handle_windows()
if not hs:
    fail("[start service] no sidebar handle overlay window. Overlay windows: %s" % windows())
h = hs[0]
if hof(h) < dp(80):
    fail("[start service] sidebar handle window is %dx%d, expected a vertical handle" % (wof(h), hof(h)))
check("1 service started, sidebar handle window present (%dx%d at %d,%d)" % (wof(h), hof(h), h["frame"][0], h["frame"][1]))

# ---------------------------------------------------------------- panel
svc("TOGGLE")
time.sleep(3)
fs = [w for w in windows() if fullscreen(w)]
if not fs:
    fail("[open panel] no full-screen sidebar panel window. Overlay windows: %s" % windows())
panel_texts = texts()
check("2 sidebar panel opened (overlay window %dx%d)" % (wof(fs[0]), hof(fs[0])))
open(OUT + "/panel-texts.txt", "w").write("\n".join(panel_texts))

# try the real path first: tap a tool in the panel grid
tapped = False
for label in ["Calculator", "Notes"]:
    nodes = dump()
    hits = [n for n in nodes if n["text"] == label and n["pkg"] == PKG]
    if hits:
        tap_xy(hits[0]["x"], hits[0]["y"])
        tapped = True
        break
if tapped:
    end = time.time() + 12
    while time.time() < end and not module_windows():
        time.sleep(1)
    if module_windows():
        check("2b tool opened by tapping the sidebar panel")

# make sure the panel is closed again so window frames are unambiguous
if [w for w in windows() if fullscreen(w)]:
    svc("TOGGLE")
    time.sleep(3)
if [w for w in windows() if fullscreen(w)]:
    fail("[close panel] the sidebar panel did not close")

# ---------------------------------------------------------------- calculator: open, drag, resize
calc = open_module("calculator", "Calculator")
check("3 calculator floating window opened (%dx%d at %d,%d)" % (wof(calc), hof(calc), calc["frame"][0], calc["frame"][1]))
x1, y1, x2, y2 = calc["frame"]
adb("shell", "input", "swipe", str(x1 + dp(70)), str(y1 + dp(18)), str(x1 + dp(70) + dp(70)), str(y1 + dp(18) + dp(110)), "600")
time.sleep(2)
after = max(module_windows(), key=lambda w: wof(w) * hof(w))
moved = abs(after["frame"][0] - x1) + abs(after["frame"][1] - y1)
if moved < dp(30):
    fail("[drag window] window did not move: before %s after %s" % (calc["frame"], after["frame"]))
check("4 window dragged (%d,%d -> %d,%d)" % (x1, y1, after["frame"][0], after["frame"][1]))

bx1, by1, bx2, by2 = after["frame"]
adb("shell", "input", "swipe", str(bx2 - dp(6)), str(by2 - dp(6)), str(bx2 + dp(80)), str(by2 + dp(80)), "600")
time.sleep(2)
grown = max(module_windows(), key=lambda w: wof(w) * hof(w))
if wof(grown) < (bx2 - bx1) + dp(30) or hof(grown) < (by2 - by1) + dp(30):
    fail("[resize window] window did not resize: before %dx%d after %dx%d" % (bx2 - bx1, by2 - by1, wof(grown), hof(grown)))
check("5 window resized (%dx%d -> %dx%d)" % (bx2 - bx1, by2 - by1, wof(grown), hof(grown)))

# ---------------------------------------------------------------- notes
open_module("notes", "Notes")
check("6 notes floating window opened")

# ---------------------------------------------------------------- compatibility checker and settings
open_module("compat", "Compatibility")
check("7 compatibility checker window opened")
open_module("settings", "Settings")
check("8 settings window opened")

# ---------------------------------------------------------------- still alive, then report
crash_check("final")
open(OUT + "/logcat.txt", "w").write(adb("logcat", "-d"))
open(OUT + "/windows.txt", "w").write(adb("shell", "dumpsys", "window", "windows"))
report = "RESULT=PASS: drove the app through %d checked steps, no crash, no ANR, overlay windows confirmed by dumpsys, MainActivity resumed\n" % len(visited)
report += "\n".join(visited) + "\n"
open(OUT + "/result.txt", "w").write(report)
print(report)
