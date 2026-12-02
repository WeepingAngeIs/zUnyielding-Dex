"""Exercise the packaged Dex's ordinary Ctrl+J binding through real X11 events."""

import argparse
import ctypes as C
import ctypes.util
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import time


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pid", required=True, type=int)
    parser.add_argument("--ready", required=True, type=Path)
    parser.add_argument("--ack", required=True, type=Path)
    args = parser.parse_args()
    if os.environ.get("GITHUB_ACTIONS") != "true":
        raise SystemExit("Native input is restricted to the disposable hosted workflow.")
    specification = importlib.util.spec_from_file_location(
        "production_window_capture", Path(__file__).with_name("capture-production-window.py"))
    helper = importlib.util.module_from_spec(specification)
    specification.loader.exec_module(helper)
    report = {"schema": 1, "action": "native-x11-ctrl+j", "outcome": "failed",
              "events_sent": False, "focus_verified": False, "pid": args.pid,
              "keys": ["Control_L", "j"], "errors": [],
              "scope": "Actual native XTest input to the mapped game window. This acknowledgment does not prove that Dex opened; the independent Java probe must observe its screen.",
              "run": f"https://github.com/{os.environ.get('GITHUB_REPOSITORY', '')}/actions/runs/{os.environ.get('GITHUB_RUN_ID', '')}",
              "commit": os.environ.get("GITHUB_SHA"), "epoch_seconds": time.time()}
    started, display, pressed = time.monotonic(), None, []
    try:
        if args.pid <= 1 or args.ready.is_symlink() or not args.ready.is_file():
            raise RuntimeError("Missing safe probe entry-ready marker")
        marker = args.ready.read_bytes()
        if len(marker) > 1024 * 1024:
            raise RuntimeError("Entry-ready marker exceeds its bound")
        json.loads(marker)
        report["ready_marker"] = {"file": args.ready.name,
                                  "sha256": hashlib.sha256(marker).hexdigest(), "bytes": len(marker)}
        x, display, error_handler = helper.open_x11()
        selected = helper.find_game_window(x, display, args.pid)
        if not selected:
            raise RuntimeError("No mapped game window owned by the client Java PID")
        _, window, attributes, title = selected
        report.update(window_id=hex(window), owner_pid=args.pid, window_title=title,
                      width=attributes.width, height=attributes.height)
        xtst_library = ctypes.util.find_library("Xtst")
        if not xtst_library:
            raise RuntimeError("Hosted display has no native XTest library; no substitute opener used")
        xtst = C.CDLL(xtst_library)
        xtst.XTestQueryExtension.argtypes = [C.c_void_p] + [C.POINTER(C.c_int)] * 4
        xtst.XTestQueryExtension.restype = C.c_int
        event, error, major, minor = (C.c_int() for _ in range(4))
        if not xtst.XTestQueryExtension(display, C.byref(event), C.byref(error), C.byref(major), C.byref(minor)):
            raise RuntimeError("Fresh hosted X11 display does not support XTest")
        report["xtest_version"] = [major.value, minor.value]
        xtst.XTestFakeKeyEvent.argtypes = [C.c_void_p, C.c_uint, C.c_int, C.c_ulong]
        xtst.XTestFakeKeyEvent.restype = C.c_int
        x.XStringToKeysym.argtypes, x.XStringToKeysym.restype = [C.c_char_p], C.c_ulong
        x.XKeysymToKeycode.argtypes, x.XKeysymToKeycode.restype = [C.c_void_p, C.c_ulong], C.c_ubyte
        x.XSetInputFocus.argtypes, x.XSetInputFocus.restype = [C.c_void_p, C.c_ulong, C.c_int, C.c_ulong], C.c_int
        x.XGetInputFocus.argtypes = [C.c_void_p, C.POINTER(C.c_ulong), C.POINTER(C.c_int)]
        x.XGetInputFocus.restype = C.c_int
        x.XRaiseWindow.argtypes, x.XRaiseWindow.restype = [C.c_void_p, C.c_ulong], C.c_int
        x.XSync.argtypes, x.XSync.restype = [C.c_void_p, C.c_int], C.c_int
        keycodes = [x.XKeysymToKeycode(display, x.XStringToKeysym(key)) for key in (b"Control_L", b"j")]
        if any(code == 0 for code in keycodes):
            raise RuntimeError("Hosted keyboard map cannot represent Ctrl+J")
        report["native_keycodes"] = keycodes
        x.XRaiseWindow(display, window)
        x.XSetInputFocus(display, window, 2, 0)
        x.XSync(display, False)
        focused, revert = C.c_ulong(), C.c_int()
        x.XGetInputFocus(display, C.byref(focused), C.byref(revert))
        if focused.value != window:
            raise RuntimeError("Native focus did not reach the selected game window")
        report["focus_verified"] = True
        time.sleep(0.15)
        for keycode in keycodes:
            if not xtst.XTestFakeKeyEvent(display, keycode, True, 0):
                raise RuntimeError("XTest rejected a native key press")
            pressed.append(keycode)
            x.XSync(display, False)
            time.sleep(0.10)
        for keycode in reversed(keycodes):
            if not xtst.XTestFakeKeyEvent(display, keycode, False, 0):
                raise RuntimeError("XTest rejected a native key release")
            pressed.remove(keycode)
            x.XSync(display, False)
            time.sleep(0.10)
        report.update(outcome="events-sent", events_sent=True)
    except Exception as error:
        report["errors"].append(type(error).__name__ + ": " + str(error)[:300])
    finally:
        if display:
            for keycode in reversed(pressed):
                xtst.XTestFakeKeyEvent(display, keycode, False, 0)
            if pressed:
                x.XSync(display, False)
            x.XCloseDisplay(display)
        report["elapsed_seconds"] = time.monotonic() - started
        helper.atomic_json(args.ack, report)
    print("Native packaged-Dex entry input: " + report["outcome"], flush=True)
    return 0 if report["events_sent"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
