#!/usr/bin/env python3
"""Reject the build if the app's manifest declares components the app does not document.

The app is expected to ship exactly these components. Anything added, removed or renamed is a
deliberate change that must be recorded here in the same commit, so a component (an exported
service, a provider) can never slip into a release unnoticed.
"""
import os
import sys
import xml.etree.ElementTree as ET

ANDROID = "{http://schemas.android.com/apk/res/android}"
DEFAULT_PKG = "com.youssef.floatingworkspace"

WANT = {
    "activity:.MainActivity",
    "activity:.PipActivity",
    "activity:.ShotActivity",
    "provider:.FileProviderLite",
    "service:.WorkspaceService",
    "service:.A11ySplitService",
    "service:.NotifListener",
}


def short(name, pkg):
    return "." + name[len(pkg):] if name.startswith(pkg) else name


def main(path):
    root = ET.parse(path).getroot()
    pkg = root.get("package") or DEFAULT_PKG
    got = set()
    for tag in ("activity", "service", "provider", "receiver"):
        for node in root.iter(tag):
            name = node.get(ANDROID + "name")
            if name:
                got.add(tag + ":" + short(name, pkg))
    print("got :", " ".join(sorted(got)))
    print("want:", " ".join(sorted(WANT)))
    if got != WANT:
        print("component set changed - build rejected")
        return 1

    # the accessibility helper must stay a split-screen-only service: bound by the system, no
    # window content, config from res/xml/accessibility_split.xml
    for node in root.iter("service"):
        if short(node.get(ANDROID + "name") or "", pkg) != ".A11ySplitService":
            continue
        if node.get(ANDROID + "permission") != "android.permission.BIND_ACCESSIBILITY_SERVICE":
            print("A11ySplitService is not bound to BIND_ACCESSIBILITY_SERVICE - build rejected")
            return 1
        if node.get(ANDROID + "exported") != "true":
            print("A11ySplitService is not exported, so the system cannot bind it - build rejected")
            return 1
        meta = [m for m in node.iter("meta-data")
                if m.get(ANDROID + "name") == "android.accessibilityservice"]
        if not meta:
            print("A11ySplitService has no accessibilityservice meta-data - build rejected")
            return 1
    # the helper's own config: it must not be able to read window content
    cfg = os.path.join(os.path.dirname(os.path.abspath(path)), "res", "xml", "accessibility_split.xml")
    if os.path.exists(cfg):
        service = ET.parse(cfg).getroot()
        can = service.get(ANDROID + "canRetrieveWindowContent")
        print("canRetrieveWindowContent:", can)
        if str(can).lower() != "false":
            print("the accessibility helper can read window content - build rejected")
            return 1
    else:
        print("accessibility_split.xml not found at", cfg)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
