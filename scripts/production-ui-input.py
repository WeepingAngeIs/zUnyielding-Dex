"""Send one bounded real UI action or fixed recovery key to the hosted Java-owned window.

The separate Java probe supplies current widget geometry and independently checks
the resulting product state. No product callback, screen setter or clipboard is
used by this helper. Requests are scoped to this exact disposable candidate.
"""
import argparse
import ctypes as C
import ctypes.util
import hashlib
import importlib.util
import json
import math
import os
from pathlib import Path
import re
import time

PRODUCT_SHA = "00da2c3e83ea5e8c1fc58afb062a2b8310a52a9748eb5f254c965096ab75b9c6"


def module(name, filename):
    specification = importlib.util.spec_from_file_location(name, Path(__file__).with_name(filename))
    result = importlib.util.module_from_spec(specification)
    specification.loader.exec_module(result)
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pid", type=int, required=True)
    parser.add_argument("--request", type=Path, required=True)
    parser.add_argument("--ack", type=Path, required=True)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    evidence = root / "build/production-evidence/runtime"
    if (os.environ.get("GITHUB_ACTIONS") != "true"
            or os.environ.get("RUNNER_ENVIRONMENT") != "github-hosted"
            or os.environ.get("GITHUB_REPOSITORY") != "WeepingAngeIs/zUnyielding-Dex"
            or os.environ.get("GITHUB_REF") != "refs/heads/work/unyielding-dex-0.1.0"
            or Path(os.environ.get("GITHUB_WORKSPACE", "")).resolve() != root
            or args.request.parent.resolve() != evidence or args.ack.parent.resolve() != evidence):
        raise SystemExit("Native UI input is restricted to the authorized hosted disposable fixture")
    helper = module("ui_window_capture", "capture-production-window.py")
    native = module("ui_native_focus", "production-native-input.py")
    report = {"schema": 1, "action": "native-x11-ui", "outcome": "failed", "events_sent": False,
              "pid": args.pid, "product_sha256": PRODUCT_SHA, "errors": [],
              "run_id": os.environ["GITHUB_RUN_ID"], "commit": os.environ["GITHUB_SHA"],
              "scope": "Actual XTest pointer/button/wheel/keyboard events to the PID-owned rendered window. Input acknowledgment alone is not proof of the target control's resulting state."}
    display = None
    pressed_keys, pressed_buttons = [], []
    started = time.monotonic()
    try:
        if args.pid <= 1 or args.request.is_symlink() or not args.request.is_file() or args.ack.is_symlink():
            raise RuntimeError("Unsafe native-input request or acknowledgment path")
        payload = args.request.read_bytes()
        if len(payload) > 16384:
            raise RuntimeError("UI input request exceeds its bound")
        request = json.loads(payload)
        if (request.get("status") != "ready" or request.get("passed") is not True
                or request.get("product_sha256") != PRODUCT_SHA
                or request.get("commit") != os.environ["GITHUB_SHA"]
                or str(request.get("run_id")) != os.environ["GITHUB_RUN_ID"]
                or request.get("pid") != args.pid
                or not isinstance(request.get("request_id"), int) or not 1 <= request["request_id"] <= 80):
            raise RuntimeError("UI request identity/readiness does not match the current candidate")
        operation = request.get("operation")
        if operation not in {"move", "click", "scroll", "text", "reload", "reopen"}:
            raise RuntimeError("Unreviewed native UI operation")
        world_keys = operation in {"reload", "reopen"}
        if world_keys:
            expected_id = 2 if operation == "reload" else 3
            expected_name = "resource-reload" if operation == "reload" else "reopen-after-reload"
            if (request.get("screen") != "none" or request.get("world_ready") is not True
                    or request.get("profile") != "cache-recovery" or request["request_id"] != expected_id
                    or request.get("name") != "cache-recovery-" + expected_name):
                raise RuntimeError("Fixed recovery keys require the observed unobscured joined world and exact sequence")
        elif request.get("screen") != "dev.anya.unyieldingdex.client.DexScreen":
            raise RuntimeError("Native pointer/search actions require the actual Dex screen")
        text = request.get("text", "")
        if not isinstance(text, str) or not re.fullmatch(r"[a-z0-9]{0,32}", text):
            raise RuntimeError("Only bounded literal test search text is allowed")
        wheel = request.get("wheel", 0)
        if not isinstance(wheel, int) or abs(wheel) > 3 or (operation == "scroll" and wheel == 0):
            raise RuntimeError("Wheel request exceeds its bound")
        if world_keys:
            fault_path = evidence / "production-cache-recovery-fault.json"
            if (request.get("profile") != "cache-recovery" or text or wheel or request.get("shift")
                    or fault_path.is_symlink() or not fault_path.is_file() or fault_path.stat().st_size > 32768):
                raise RuntimeError("Fixed recovery keys require the reviewed single-entry fault receipt")
            fault_bytes = fault_path.read_bytes()
            fault = json.loads(fault_bytes)
            if (hashlib.sha256(fault_bytes).hexdigest() != request.get("fault_receipt_sha256")
                    or fault.get("fault_kind") != "single-checksum-byte" or fault.get("simulated") is not True
                    or fault.get("product_sha256") != PRODUCT_SHA or fault.get("pid") != args.pid
                    or fault.get("run_id") != os.environ["GITHUB_RUN_ID"] or fault.get("commit") != os.environ["GITHUB_SHA"]):
                raise RuntimeError("Recovery fault receipt does not match this exact native input request")
        report.update(request_id=request["request_id"], request_sha256=hashlib.sha256(payload).hexdigest(),
                      name=request["name"], operation=operation, request=request)
        x, display, error_handler = helper.open_x11()
        selected = helper.find_game_window(x, display, args.pid)
        if not selected:
            raise RuntimeError("No mapped game window belongs to the client PID")
        _, window, attributes, title = selected
        geometry = request["window"]
        if (attributes.width != geometry["physical_width"] or attributes.height != geometry["physical_height"]
                or geometry["logical_width"] < 320 or geometry["logical_height"] < 240):
            raise RuntimeError("Window dimensions changed since the actual widget observation")
        report.update(window_id=hex(window), owner_pid=args.pid, width=attributes.width,
                      height=attributes.height, window_title=title)
        native.focus_window(x, display, window, args.pid, helper, report)
        xtst = C.CDLL(ctypes.util.find_library("Xtst") or "libXtst.so.6")
        xtst.XTestQueryExtension.argtypes = [C.c_void_p] + [C.POINTER(C.c_int)] * 4
        xtst.XTestQueryExtension.restype = C.c_int
        values = [C.c_int() for _ in range(4)]
        if not xtst.XTestQueryExtension(display, *(C.byref(v) for v in values)):
            raise RuntimeError("Actual display lacks XTest")
        report["xtest_version"] = [values[2].value, values[3].value]
        xtst.XTestFakeMotionEvent.argtypes = [C.c_void_p, C.c_int, C.c_int, C.c_int, C.c_ulong]
        xtst.XTestFakeMotionEvent.restype = C.c_int
        xtst.XTestFakeButtonEvent.argtypes = [C.c_void_p, C.c_uint, C.c_int, C.c_ulong]
        xtst.XTestFakeButtonEvent.restype = C.c_int
        xtst.XTestFakeKeyEvent.argtypes = [C.c_void_p, C.c_uint, C.c_int, C.c_ulong]
        xtst.XTestFakeKeyEvent.restype = C.c_int
        x.XStringToKeysym.argtypes, x.XStringToKeysym.restype = [C.c_char_p], C.c_ulong
        x.XKeysymToKeycode.argtypes, x.XKeysymToKeycode.restype = [C.c_void_p, C.c_ulong], C.c_ubyte
        x.XTranslateCoordinates.argtypes = [C.c_void_p, C.c_ulong, C.c_ulong, C.c_int, C.c_int,
                                           C.POINTER(C.c_int), C.POINTER(C.c_int), C.POINTER(C.c_ulong)]
        x.XTranslateCoordinates.restype = C.c_int
        x.XQueryPointer.argtypes = [C.c_void_p, C.c_ulong, C.POINTER(C.c_ulong), C.POINTER(C.c_ulong),
                                   C.POINTER(C.c_int), C.POINTER(C.c_int), C.POINTER(C.c_int),
                                   C.POINTER(C.c_int), C.POINTER(C.c_uint)]
        x.XQueryPointer.restype = C.c_int
        offset_x, offset_y, child = C.c_int(), C.c_int(), C.c_ulong()
        if not x.XTranslateCoordinates(display, window, x.XDefaultRootWindow(display), 0, 0,
                                       C.byref(offset_x), C.byref(offset_y), C.byref(child)):
            raise RuntimeError("Cannot map game-local pointer coordinates to the display")
        rectangle = request["target"]
        logical_width, logical_height = geometry["logical_width"], geometry["logical_height"]
        numbers = [rectangle[k] for k in ("x", "y", "width", "height")]
        if not all(isinstance(v, (int, float)) and math.isfinite(v) for v in numbers):
            raise RuntimeError("Non-finite target geometry")
        rx, ry, rw, rh = numbers
        if rx < 0 or ry < 0 or rw <= 0 or rh <= 0 or rx + rw > logical_width or ry + rh > logical_height:
            raise RuntimeError("Actual target is outside the game canvas")
        target_x = int((rx + rw / 2) * attributes.width / logical_width)
        target_y = int((ry + rh / 2) * attributes.height / logical_height)
        report["target_local_pixels"] = [target_x, target_y]
        report["root_offset_pixels"] = [offset_x.value, offset_y.value]

        def sync():
            x.XSync(display, False)
            time.sleep(.08)

        def move(px, py):
            if not xtst.XTestFakeMotionEvent(display, -1, offset_x.value + px, offset_y.value + py, 0):
                raise RuntimeError("XTest rejected pointer motion")
            sync()

        def button(number, down):
            if not xtst.XTestFakeButtonEvent(display, number, down, 0):
                raise RuntimeError("XTest rejected a pointer button event")
            if down: pressed_buttons.append(number)
            else: pressed_buttons.remove(number)
            sync()

        def key(name, down):
            code = x.XKeysymToKeycode(display, x.XStringToKeysym(name.encode("ascii")))
            if not code or not xtst.XTestFakeKeyEvent(display, code, down, 0):
                raise RuntimeError("XTest cannot send the requested literal key")
            if down: pressed_keys.append(code)
            else: pressed_keys.remove(code)
            sync()

        if world_keys:
            report["pointer_scope"] = "Keyboard-only action in the observed joined world; no pointer motion or hit claim"
        else:
            move(target_x, target_y)
            pointer_root, pointer_child = C.c_ulong(), C.c_ulong()
            root_x, root_y, local_x, local_y, mask = C.c_int(), C.c_int(), C.c_int(), C.c_int(), C.c_uint()
            if (not x.XQueryPointer(display, window, C.byref(pointer_root), C.byref(pointer_child),
                    C.byref(root_x), C.byref(root_y), C.byref(local_x), C.byref(local_y), C.byref(mask))
                    or local_x.value != target_x or local_y.value != target_y):
                raise RuntimeError("Actual pointer did not reach the observed native target")
            report["pointer_at_target_verified"] = True
            report["observed_target_local_pixels"] = [local_x.value, local_y.value]
        if request.get("shift") is True:
            key("Shift_L", True)
        if operation in {"click", "text"}:
            button(1, True)
            button(1, False)
        if operation == "scroll":
            for _ in range(abs(wheel)):
                button(4 if wheel > 0 else 5, True)
                button(4 if wheel > 0 else 5, False)
        if operation == "text":
            key("Control_L", True)
            key("a", True)
            key("a", False)
            key("Control_L", False)
            key("BackSpace", True)
            key("BackSpace", False)
            for character in text:
                key(character, True)
                key(character, False)
        if operation == "reload":
            native.observed_chord(key, "F3", "t", request.get("native_observation_id"), evidence, args.pid, report)
            report["fixed_keys"] = ["F3", "t"]
            report["reload_scope"] = "One actual native resource-reload shortcut after the verified simulated cache fault; no reload API call"
        if operation == "reopen":
            native.observed_chord(key, "Control_L", "j", request.get("native_observation_id"), evidence, args.pid, report)
            report["fixed_keys"] = ["Control_L", "j"]
            report["reopen_scope"] = "Actual configured Ctrl+J from the joined world after reload; no screen setter or widget callback"
        if request.get("shift") is True:
            key("Shift_L", False)
        # Keep wheel input over its actual viewport until the Java probe observes
        # handling. Moving immediately can race deferred native scroll delivery.
        # Other actions park below controls to avoid navigation hover tooltips.
        if operation == "scroll":
            report["cursor_retained_at_scroll_target"] = True
        elif not world_keys:
            move(attributes.width - 3, attributes.height - 3)
            report["cursor_parked_local_pixels"] = [attributes.width - 3, attributes.height - 3]
        report.update(outcome="events-sent", events_sent=True)
    except Exception as error:
        report["errors"].append(type(error).__name__ + ": " + str(error)[:350])
    finally:
        if display:
            for code in reversed(pressed_keys): xtst.XTestFakeKeyEvent(display, code, False, 0)
            for number in reversed(pressed_buttons): xtst.XTestFakeButtonEvent(display, number, False, 0)
            x.XSync(display, False)
            x.XCloseDisplay(display)
        report["elapsed_seconds"] = round(time.monotonic() - started, 6)
        helper.atomic_json(args.ack, report)
    print("Native UI input:", report.get("request_id"), report.get("name"), report["outcome"], flush=True)
    return 0 if report["events_sent"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
