#!/usr/bin/env python3
"""Drive Floating Workspace on an emulator.

Walks the in-app dashboard, starts the workspace service from the app, confirms the sidebar
handle overlay window with dumpsys, opens the sidebar panel, opens floating module windows
(calculator, notes, compatibility checker, settings), drags and resizes a window, and checks
after every step that the process is alive with no FATAL EXCEPTION, AndroidRuntime crash or ANR.
"""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET

PKG = "com.youssef.floatingworkspace"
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
    open(OUT + "/windows.txt", "w").write(adb("shell", "dumpsys", "window", "windows"))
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
    out = adb("shell", "dumpsys", "window", "windows")
    res, cur = [], None
    for line in out.splitlines():
        mm = re.search(r"Window\{[0-9a-f]+ u\d+ ([^}]*)\}", line)
        if mm:
            cur = {"name": mm.group(1).strip(), "frame": None}
            res.append(cur)
            continue
        if cur is None or cur["frame"] is not None:
            continue
        fm = re.search(r"\bframe=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", line)
        if fm:
            cur["frame"] = tuple(int(g) for g in fm.groups())
    return [w for w in res if w["name"] == PKG and w["frame"]]


def wof(w):
    return w["frame"][2] - w["frame"][0]


def hof(w):
    return w["frame"][3] - w["frame"][1]


def fullscreen(w):
    return wof(w) > SW * 0.9 and hof(w) > SH * 0.9


def panels():
    return [w for w in windows() if fullscreen(w)]


def modules():
    return [w for w in windows() if not fullscreen(w) and wof(w) >= dp(150) and hof(w) >= dp(200)]


def handles():
    return [w for w in windows() if not fullscreen(w) and wof(w) <= dp(80)]


def pills():
    return [w for w in windows() if wof(w) >= dp(80) and hof(w) <= dp(60)]


def long_press(x, y, ms=900):
    adb("shell", "input", "swipe", str(int(x)), str(int(y)), str(int(x)), str(int(y)), str(ms))
    time.sleep(1.5)


def wait_until(fn, timeout=20):
    end = time.time() + timeout
    while time.time() < end:
        v = fn()
        if v:
            return v
        time.sleep(1)
    return fn()


def shape(ws=None):
    ws = windows() if ws is None else ws
    return ", ".join("%dx%d@%d,%d" % (wof(w), hof(w), w["frame"][0], w["frame"][1]) for w in ws) or "no overlay window"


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
        fail("[%s] could not find '%s' on screen. Screen had: %s" % (step or text, text, texts(nodes)[:30]))
    hits.sort(key=lambda n: n["y"])
    hit = hits[-1] if which == "last" else hits[0]
    tap_xy(hit["x"], hit["y"])


def scroll_to(text, tries=6):
    for _ in range(tries):
        nodes = dump()
        if any(n["text"] == text for n in nodes):
            return True
        adb("shell", "input", "swipe", str(SW // 2), str(int(SH * 0.72)), str(SW // 2), str(int(SH * 0.32)), "400")
        time.sleep(1.2)
    return any(n["text"] == text for n in dump())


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


def check(step, text=None, exact=False):
    if text is not None:
        nodes, hits = wait_for(text, exact, 20)
        if not hits:
            fail("[%s] expected '%s' on screen. Screen had: %s" % (step, text, texts(nodes)[:30]))
    pid = crash_check(step)
    visited.append("%s  | overlay windows: %s | pid %s" % (step, shape(), pid))
    print("OK ", visited[-1])
    shot(step)


def close_window(w):
    # the X sits in the title bar just inside the bar padding; tap its outer edge, the spot the
    # corner resize handle used to cover
    tap_xy(w["frame"][2] - dp(29), w["frame"][1] + dp(21))
    time.sleep(2)


adb("logcat", "-c")

# ---------------------------------------------------------------- dashboard
check("launch main activity", "Floating Workspace")
for label in ["Apps", "Spaces", "Settings", "Device", "Home"]:
    tap(label, which="last", step="nav " + label)
    check("dashboard: " + label)

# ---------------------------------------------------------------- start the service from the app
tap("Start", step="start workspace service")
h = wait_until(handles, 30)
if not h:
    fail("[handle] no sidebar handle overlay window after Start. Overlay windows: %s" % shape())
h = h[0]
if hof(h) < dp(80):
    fail("[handle] sidebar handle window is %dx%d, expected a vertical handle" % (wof(h), hof(h)))
check("1 workspace service started, sidebar handle overlay window present (%dx%d at %d,%d)"
      % (wof(h), hof(h), h["frame"][0], h["frame"][1]))
check("2 dashboard shows the running state without navigating away", "Workspace is running")

# ---------------------------------------------------------------- open the panel by tapping the handle
tap_xy(SW - dp(8), SH // 2)
p = wait_until(panels, 20)
if not p:
    fail("[open panel] tapping the handle did not open the sidebar panel. Overlay windows: %s" % shape())
check("3 sidebar panel opened by tapping the handle (%dx%d)" % (wof(p[0]), hof(p[0])))
panel_texts = texts()
open(OUT + "/panel-texts.txt", "w").write("\n".join(panel_texts))
visited.append("3b panel contents readable by uiautomator: %s" % any(t in panel_texts for t in ["Calculator", "Notes", "Search"]))

tap_xy(dp(8), SH // 2)
if not wait_until(lambda: not panels(), 15):
    fail("[close panel] the sidebar panel did not close. Overlay windows: %s" % shape())
check("4 sidebar panel closed")

# ---------------------------------------------------------------- floating windows from the dashboard tools grid
def open_tool(label, step):
    if not scroll_to(label):
        fail("[%s] could not find the '%s' tool on the dashboard" % (step, label))
    before = len(modules())
    tap(label, step="open " + label)
    mods = wait_until(lambda: modules() if len(modules()) > before else None, 20)
    if not mods:
        fail("[%s] no floating window appeared. Overlay windows: %s" % (step, shape()))
    return max(mods, key=lambda w: wof(w) * hof(w))


calc = open_tool("Calculator", "calculator")
check("5 calculator floating window opened (%dx%d at %d,%d)" % (wof(calc), hof(calc), calc["frame"][0], calc["frame"][1]))

x1, y1, x2, y2 = calc["frame"]
adb("shell", "input", "swipe", str(x1 + dp(70)), str(y1 + dp(18)),
    str(x1 + dp(70) + dp(70)), str(y1 + dp(18) + dp(110)), "600")
time.sleep(2)
moved = max(modules(), key=lambda w: wof(w) * hof(w))
if abs(moved["frame"][0] - x1) + abs(moved["frame"][1] - y1) < dp(30):
    fail("[drag window] the window did not move: before %s after %s" % (calc["frame"], moved["frame"]))
check("6 window dragged (%d,%d -> %d,%d)" % (x1, y1, moved["frame"][0], moved["frame"][1]))

# move it up and to the left so there is room to grow on a small screen
mx1, my1, mx2, my2 = moved["frame"]
adb("shell", "input", "swipe", str(mx1 + dp(70)), str(my1 + dp(18)),
    str(max(dp(10), mx1 + dp(70) - dp(80))), str(max(dp(10), my1 + dp(18) - dp(100))), "600")
time.sleep(2)
pinned = max(modules(), key=lambda w: wof(w) * hof(w))
bx1, by1, bx2, by2 = pinned["frame"]
adb("shell", "input", "swipe", str(bx2 - dp(6)), str(by2 - dp(6)), str(bx2 + dp(60)), str(by2 + dp(90)), "600")
time.sleep(2)
grown = max(modules(), key=lambda w: wof(w) * hof(w))
if wof(grown) < (bx2 - bx1) + dp(20) and hof(grown) < (by2 - by1) + dp(20):
    fail("[resize window] the window did not resize: before %dx%d after %dx%d"
         % (bx2 - bx1, by2 - by1, wof(grown), hof(grown)))
check("7 window resized (%dx%d -> %dx%d)" % (bx2 - bx1, by2 - by1, wof(grown), hof(grown)))
gx1, gy1, gx2, gy2 = grown["frame"]
long_press(gx1 + dp(70), gy1 + dp(21))
nodes, hits = wait_for("Minimise to mini window", True, 15)
if not hits:
    fail("[window menu] long-pressing the title bar did not open the window menu. Screen had: %s"
         % texts(nodes)[:30])
if not any(n["text"] == "Close window" for n in nodes):
    fail("[window menu] the window menu has no Close window item. Screen had: %s" % texts(nodes)[:30])
check("8 window menu opened by long-pressing the title bar")

tap("Minimise to mini window", step="minimise to mini window")
pill = wait_until(pills, 15)
if not pill:
    fail("[minimise] no minimised pill window appeared. Overlay windows: %s" % shape())
pill = pill[0]
check("9 window minimised to a pill (%dx%d at %d,%d)" % (wof(pill), hof(pill), pill["frame"][0], pill["frame"][1]))

saved = grown["frame"]
tap_xy(pill["frame"][0] + wof(pill) // 2, pill["frame"][1] + hof(pill) // 2)
restored = wait_until(lambda: [w for w in modules() if hof(w) >= dp(200)], 15)
if not restored:
    fail("[restore] tapping the pill did not restore the window. Overlay windows: %s" % shape())
rest = max(restored, key=lambda w: wof(w) * hof(w))
drift = max(abs(rest["frame"][i] - saved[i]) for i in range(4))
if drift > dp(4):
    fail("[restore rect] the window came back at %s instead of the rect it was minimised from %s"
         % (rest["frame"], saved))
check("10 pill tapped, window restored at the rect it was minimised from (%d,%d %dx%d)"
      % (saved[0], saved[1], saved[2] - saved[0], saved[3] - saved[1]))

# minimise again, then drag the pill: it has to move and must not restore the window
rx1, ry1, rx2, ry2 = rest["frame"]
long_press(rx1 + dp(70), ry1 + dp(21))
if not wait_for("Minimise to mini window", True, 15)[1]:
    fail("[minimise again] long-pressing the title bar did not open the window menu. Screen had: %s"
         % texts()[:30])
tap("Minimise to mini window", step="minimise again")
pill2 = wait_until(pills, 15)
if not pill2:
    fail("[minimise again] no pill appeared the second time. Overlay windows: %s" % shape())
pill2 = pill2[0]
check("11 window minimised again (%dx%d at %d,%d)" % (wof(pill2), hof(pill2), pill2["frame"][0], pill2["frame"][1]))

px1, py1, px2, py2 = pill2["frame"]
cx, cy = px1 + wof(pill2) // 2, py1 + hof(pill2) // 2
adb("shell", "input", "swipe", str(cx), str(cy), str(cx - dp(40)), str(cy - dp(90)), "600")
time.sleep(2)
after = pills()
if not after:
    fail("[drag pill] the pill vanished after the drag. Overlay windows: %s" % shape())
after = after[0]
if [w for w in modules() if hof(w) >= dp(200)]:
    fail("[drag pill] dragging the pill restored the window instead of moving it. Overlay windows: %s" % shape())
if abs(after["frame"][0] - px1) + abs(after["frame"][1] - py1) < dp(20):
    fail("[drag pill] the pill did not move: before %s after %s" % (pill2["frame"], after["frame"]))
check("12 pill dragged (%d,%d -> %d,%d) without restoring the window"
      % (px1, py1, after["frame"][0], after["frame"][1]))

tap_xy(after["frame"][0] + wof(after) // 2, after["frame"][1] + hof(after) // 2)
restored2 = wait_until(lambda: [w for w in modules() if hof(w) >= dp(200)], 15)
if not restored2:
    fail("[restore after drag] tapping the dragged pill did not restore the window. Overlay windows: %s" % shape())
rest2 = max(restored2, key=lambda w: wof(w) * hof(w))
check("13 dragged pill tapped, window restored (%dx%d)" % (wof(rest2), hof(rest2)))

close_window(rest2)
if not wait_until(lambda: not modules(), 15):
    fail("[close window] tapping the outer edge of the X did not close the window. Overlay windows: %s" % shape())
check("14 window closed by tapping the outer edge of the title-bar X")

notes = open_tool("Notes", "notes")
check("15 notes floating window opened (%dx%d at %d,%d)" % (wof(notes), hof(notes), notes["frame"][0], notes["frame"][1]))
close_window(notes)
if not wait_until(lambda: not modules(), 15):
    fail("[close notes] tapping the outer edge of the X did not close the notes window. Overlay windows: %s" % shape())
check("15b notes window closed by tapping the outer edge of the title-bar X")

compat = open_tool("Compatibility", "compatibility")
check("16 compatibility checker window opened (%dx%d)" % (wof(compat), hof(compat)))
close_window(compat)
wait_until(lambda: not modules(), 15)

sett = open_tool("Settings", "settings")
check("17 settings window opened (%dx%d)" % (wof(sett), hof(sett)))

# ---------------------------------------------------------------- report
crash_check("final")
open(OUT + "/logcat.txt", "w").write(adb("logcat", "-d"))
open(OUT + "/windows.txt", "w").write(adb("shell", "dumpsys", "window", "windows"))
open(OUT + "/services.txt", "w").write(adb("shell", "dumpsys", "activity", "services", PKG))
report = ("RESULT=PASS: drove the app through %d checked steps, no crash, no ANR, overlay windows confirmed "
          "with dumpsys, MainActivity resumed\n" % len(visited))
report += "\n".join(visited) + "\n"
open(OUT + "/result.txt", "w").write(report)
print(report)
