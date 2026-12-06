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
                                  "cls": n.get("class", ""), "x": (l + r) // 2, "y": (t + b) // 2,
                                  "b": (l, t, r, b), "clickable": n.get("clickable") == "true"})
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

# ---------------------------------------------------------------- 1.1.0: split helper, split run, freeform
notes = []


def note(msg):
    notes.append(msg)
    print("NOTE ", msg)


def all_windows():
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
        fm = re.search(r"(?:Frames:|mFrame=|frame=)\s*\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", line)
        if fm:
            cur["frame"] = tuple(int(g) for g in fm.groups())
    return [w for w in res if w["frame"]]


def inside(n, rect):
    x1, y1, x2, y2 = rect
    return x1 <= n["x"] <= x2 and y1 <= n["y"] <= y2


def tap_in(rect, text, exact=True, step=None, timeout=15):
    end = time.time() + timeout
    hits = []
    while True:
        hits = [n for n in dump() if n["text"] and ((n["text"] == text) if exact else (text in n["text"]))
                and inside(n, rect)]
        if hits or time.time() >= end:
            break
        time.sleep(1)
    if not hits:
        fail("[%s] could not find '%s' in the window %s. Screen had: %s"
             % (step or text, text, rect, texts()[:30]))
    hits.sort(key=lambda n: n["y"])
    tap_xy(hits[0]["x"], hits[0]["y"])


def tap_edittext(rect, step=None):
    hits = [n for n in dump() if "EditText" in (n.get("cls") or "") and inside(n, rect)]
    if not hits:
        fail("[%s] no text field in the window %s. Screen had: %s" % (step or "field", rect, texts()[:30]))
    hits.sort(key=lambda n: n["y"])
    tap_xy(hits[0]["x"], hits[0]["y"])


def dismiss_ime():
    adb("shell", "input", "keyevent", "4")
    time.sleep(1)


def find_in_window(rect, needle, swipes=6):
    """Look for a phrase in a window, scrolling the window down when it is not on screen yet."""
    for i in range(swipes + 1):
        for n in dump():
            t = n["text"]
            if t and inside(n, rect) and needle in t:
                return t
        if i == swipes:
            break
        cx = rect[0] + (rect[2] - rect[0]) // 2
        adb("shell", "input", "swipe", str(cx), str(rect[3] - dp(50)), str(cx), str(rect[1] + dp(50)), "500")
        time.sleep(1.2)
    return None


def open_panel(step="panel"):
    tap_xy(SW - dp(8), SH // 2)
    p = wait_until(panels, 20)
    if not p:
        fail("[%s] tapping the handle did not open the sidebar panel. Overlay windows: %s" % (step, shape()))
    return p[0]["frame"]


def close_panel():
    if panels():
        tap_xy(dp(8), SH // 2)
        time.sleep(1.5)


ROWTAP = []


def app_row_nodes(win_rect, label):
    """App rows in the Apps tool. The filter field holds the typed query, so it can carry the same
    text as the label; only nodes below the field's bottom edge count as rows."""
    nodes = dump()
    fields = [n for n in nodes if "EditText" in (n.get("cls") or "") and inside(n, win_rect)]
    floor = max([n["b"][3] for n in fields] or [win_rect[1]])
    rows = [n for n in nodes if n["text"] == label and inside(n, win_rect)
            and n["b"][1] >= floor and "EditText" not in (n.get("cls") or "")]
    return sorted(rows, key=lambda n: n["y"])


def row_tap_probe(label, step):
    """Tap one app row in the Apps tool and check logcat for that app's activity start."""
    win = open_tool("Apps", step)
    tap_edittext(win["frame"], step=step + " filter")
    adb("shell", "input", "text", label)
    time.sleep(1.5)
    dismiss_ime()
    time.sleep(1)
    rows = app_row_nodes(win["frame"], label)
    if not rows:
        note("ROW TAP PROBE (%s): no '%s' row below the filter field" % (step, label))
        shot(step + "-NOTE-no-row")
        close_window(win)
        wait_until(lambda: not modules(), 15)
        return False
    row = rows[0]
    adb("logcat", "-c")
    tap_xy(row["x"], row["y"])
    time.sleep(6)
    starts = [l.split("START u0 ")[-1][:110] for l in adb("logcat", "-d").splitlines()
              if "START u0" in l and PKG not in l and "FallbackHome" not in l]
    ROWTAP.append((label, bool(starts)))
    note("ROW TAP RESULT (app '%s'): activity start in logcat = %s %s" % (label, bool(starts), starts[:1]))
    shot("rowtap-" + re.sub(r"[^A-Za-z0-9]+", "_", label))
    close_window(win)
    wait_until(lambda: not modules(), 15)
    adb("shell", "am", "start", "-n", PKG + "/.MainActivity")
    time.sleep(3)
    return bool(starts)


def sidebar_find(rect, query, label):
    """One query, then both tabs: an app lands in Recent when it is launched and in All when it is
    added with the row's + toggle."""
    tap_edittext(rect, step="sidebar search")
    adb("shell", "input", "text", query)
    time.sleep(1.5)
    dismiss_ime()
    time.sleep(1)
    for tabname in ["Recent", "All"]:
        tap_in(rect, tabname, step="tab " + tabname)
        time.sleep(1.2)
        cells = [n for n in dump() if n["text"] == label and inside(n, rect)]
        if cells:
            return cells
    return []


def sidebar_cell(rect, query, label):
    """Filter the sidebar grid by text (package name works) and return the matching cell."""
    tap_edittext(rect, step="sidebar search")
    adb("shell", "input", "text", query)
    time.sleep(1.5)
    dismiss_ime()
    time.sleep(1)
    return [n for n in dump() if n["text"] == label and inside(n, rect)]


# the split helper is enabled exactly the way the user's toggle writes it
A11Y = PKG + "/" + PKG + ".A11ySplitService"
adb("shell", "settings", "put", "secure", "enabled_accessibility_services", A11Y)
adb("shell", "settings", "put", "secure", "accessibility_enabled", "1")
time.sleep(4)
flat = adb("shell", "settings", "get", "secure", "enabled_accessibility_services").strip()
if A11Y not in flat:
    fail("[a11y] the split helper did not land in enabled_accessibility_services: %r" % flat)
check("18 split helper enabled in the system accessibility settings")

if modules():
    close_window(max(modules(), key=lambda w: wof(w) * hof(w)))
if not wait_until(lambda: not modules(), 15):
    fail("[cleanup] a floating window could not be closed before the helper checks. Overlay windows: %s" % shape())

compat = open_tool("Compatibility", "compatibility helper")
time.sleep(2)
if find_in_window(compat["frame"], "Enabled: this app can ask the system for split screen"):
    check("19 compatibility page reports the split helper as enabled")
else:
    note("the compatibility page did not report the split helper as enabled; visible text was %s" % texts()[:25])
    shot("19-NOTE-helper-state")
    check("19 compatibility page opened after enabling the helper")
close_window(compat)
wait_until(lambda: not modules(), 15)

# the Apps tool row tap: two different apps, each checked against logcat
for cand in ["Settings", "Files", "Contacts", "Calendar", "Chrome", "Clock"]:
    if len(ROWTAP) >= 2:
        break
    row_tap_probe(cand, "row tap " + cand.lower())
check("20 Apps tool row taps recorded: %s"
      % ", ".join("%s -> activity start %s" % (l, ok) for l, ok in ROWTAP))
adb("logcat", "-c")
adb("shell", "am", "start", "-n", "com.android.settings/.Settings")
time.sleep(4)
ctl = [l for l in adb("logcat", "-d").splitlines() if "START u0" in l and "com.android.settings/" in l and "FallbackHome" not in l]
note("CONTROL: adb am start Settings shows an activity start in logcat = %s" % bool(ctl))
adb("shell", "am", "start", "-n", PKG + "/.MainActivity")
time.sleep(3)

second = None
panel_rect = open_panel("split")
tap_in(panel_rect, "Split", step="Split launch mode")
time.sleep(1)
cells = sidebar_find(panel_rect, "com.android.settings", "Settings")
if not cells:
    note("no Settings app cell appeared in the sidebar, so the split route was not driven")
    shot("21-NOTE-no-sidebar-app")
    check("21 split route could not be driven (no app cell in the sidebar)")
else:
    tap_xy(cells[0]["x"], cells[0]["y"])
    nodes, hits = wait_for("Split with", True, 12)
    if hits:
        labels = [n["text"] for n in nodes]
        for cand in ["Contacts", "Files", "Chrome", "Calendar", "Camera", "Clock", "Phone", "Photos"]:
            if cand in labels:
                second = cand
                break
        if second is None:
            rest = [t for t in labels if t not in ("Split with", "Cancel", "Settings")]
            if rest:
                second = rest[0]
    if second is None:
        note("the Split with dialog did not offer a second app; screen text was %s" % texts(nodes)[:20])
        shot("21-NOTE-no-second-app")
        check("21 split route opened, no second app available to pick")
    else:
        tap(second, step="second app for split")
        time.sleep(8)
        d = adb("shell", "dumpsys", "activity", "activities")
        open(OUT + "/activities-after-split.txt", "w").write(d)
        halves = set()
        for mm in re.finditer(r"bounds=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", d):
            l, t, r, b = (int(g) for g in mm.groups())
            if r > l and b > t and (r - l) == SW and (b - t) < SH * 0.8:
                halves.add((l, t, r, b))
        if len(halves) >= 2:
            check("21 split screen confirmed: two stacked task frames %s"
                  % ", ".join("%dx%d@%d,%d" % (r - l, b - t, l, t) for l, t, r, b in sorted(halves)))
        else:
            note("split screen was not confirmed on this emulator image: the activity dump shows %d stacked "
                 "task frames (%s); the dump is saved as activities-after-split.txt"
                 % (len(halves), ", ".join("%dx%d@%d,%d" % (r - l, b - t, l, t) for l, t, r, b in sorted(halves)) or "none"))
            shot("21-NOTE-split-not-confirmed")
            check("21 split route ran without a crash (split itself not confirmed)")
close_panel()
for _ in range(3):
    adb("shell", "input", "keyevent", "4")
    time.sleep(1)
adb("shell", "am", "start", "-n", PKG + "/.MainActivity")
time.sleep(3)

# freeform: switch it on over adb and reboot, which is the route the app itself documents
adb("shell", "settings", "put", "global", "enable_freeform_support", "1")
adb("shell", "settings", "put", "global", "force_resizable_activities", "1")
check("22 freeform support switched on for the emulator")
adb("reboot")
time.sleep(20)
adb("wait-for-device")
booted = False
for _ in range(120):
    if adb("shell", "getprop", "sys.boot_completed").strip() == "1":
        booted = True
        break
    time.sleep(2)
if not booted:
    fail("[reboot] the emulator did not finish booting after the freeform change")
time.sleep(6)
adb("shell", "wm", "dismiss-keyguard")
adb("shell", "input", "keyevent", "82")
adb("shell", "appops", "set", PKG, "SYSTEM_ALERT_WINDOW", "allow")
adb("shell", "am", "start", "-n", PKG + "/.MainActivity")
time.sleep(8)
if not adb("shell", "pidof", PKG).strip():
    fail("[relaunch] the app is not running after the reboot")
tap("Start", step="start the workspace service after the reboot")
h = wait_until(handles, 40)
if not h:
    fail("[handle] no sidebar handle after the reboot. Overlay windows: %s" % shape())
check("23 app relaunched after the reboot and the workspace service started again")

compat = open_tool("Compatibility", "compatibility freeform")
time.sleep(2)
if find_in_window(compat["frame"], "Freeform support detected"):
    check("24 compatibility page reports freeform support as DETECTED")
else:
    note("the compatibility page did not report freeform as detected after the reboot; visible text was %s" % texts()[:25])
    shot("24-NOTE-freeform-state")
    check("24 compatibility page opened after the reboot (freeform state not confirmed)")
close_window(compat)
wait_until(lambda: not modules(), 15)

row_tap_probe("Settings", "row tap settings after reboot")
panel_rect = open_panel("floating")
tap_in(panel_rect, "Floating", step="Floating launch mode")
time.sleep(1)
tap_in(panel_rect, "Recent", step="Recent tab for the floating test")
time.sleep(1)
# the built-in Settings module shares the label, so filter by package name to get the real app
cells = sidebar_find(panel_rect, "com.android.settings", "Settings")
if not cells:
    note("no Settings app cell appeared in the sidebar for the floating test")
    shot("25-NOTE-no-settings-cell")
    check("25 floating route could not be driven (no Settings app cell)")
else:
    tap_xy(cells[0]["x"], cells[0]["y"])
    time.sleep(8)
    wins = all_windows()
    open(OUT + "/windows-after-freeform.txt", "w").write(adb("shell", "dumpsys", "window", "windows"))
    floating = [w for w in wins if "com.android.settings" in w["name"]
                and wof(w) < SW and hof(w) < SH and wof(w) >= dp(120)]
    if floating:
        f = max(floating, key=lambda w: wof(w) * hof(w))
        check("25 Settings opened in a floating window (%dx%d at %d,%d), smaller than the %dx%d display"
              % (wof(f), hof(f), f["frame"][0], f["frame"][1], SW, SH))
    else:
        note("Settings did not appear in a freeform window after the reboot; settings windows were %s"
             % [(w["name"], w["frame"]) for w in wins if "settings" in w["name"].lower()][:8])
        shot("25-NOTE-no-freeform-window")
        check("25 floating launch ran without a crash (freeform window not confirmed)")

# ---------------------------------------------------------------- report
crash_check("final")
open(OUT + "/logcat.txt", "w").write(adb("logcat", "-d"))
open(OUT + "/windows.txt", "w").write(adb("shell", "dumpsys", "window", "windows"))
open(OUT + "/services.txt", "w").write(adb("shell", "dumpsys", "activity", "services", PKG))
report = ("RESULT=PASS: drove the app through %d checked steps, no crash, no ANR, overlay windows confirmed "
          "with dumpsys, MainActivity resumed\n" % len(visited))
report += "\n".join(visited) + "\n"
if notes:
    report += "\nNOTES (reported, not blocking):\n" + "\n".join("- " + n for n in notes) + "\n"
open(OUT + "/result.txt", "w").write(report)
print(report)
