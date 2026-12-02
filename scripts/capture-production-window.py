"""Capture the actual game-owned X11 window on a fresh hosted CI display.

No root-window/desktop capture, redraw, crop, overlay or generated image is used.
This helper runs before Minecraft mod code exists. Provider identity is separate
runtime evidence; an image or its filename does not establish provider identity.
"""

import argparse
import ctypes as C
import ctypes.util
import hashlib
import json
import os
from pathlib import Path
import re
import struct
import time
import zlib


class XWindowAttributes(C.Structure):
    _fields_ = [("x", C.c_int), ("y", C.c_int), ("width", C.c_int),
                ("height", C.c_int), ("border_width", C.c_int),
                ("depth", C.c_int), ("visual", C.c_void_p),
                ("root", C.c_ulong), ("window_class", C.c_int),
                ("bit_gravity", C.c_int), ("win_gravity", C.c_int),
                ("backing_store", C.c_int), ("backing_planes", C.c_ulong),
                ("backing_pixel", C.c_ulong), ("save_under", C.c_int),
                ("colormap", C.c_ulong), ("map_installed", C.c_int),
                ("map_state", C.c_int), ("all_event_masks", C.c_long),
                ("your_event_mask", C.c_long),
                ("do_not_propagate_mask", C.c_long),
                ("override_redirect", C.c_int), ("screen", C.c_void_p)]


class XImage(C.Structure):
    # The trailing function table is not read. XDestroyImage frees this image.
    _fields_ = [("width", C.c_int), ("height", C.c_int),
                ("xoffset", C.c_int), ("format", C.c_int),
                ("data", C.c_void_p), ("byte_order", C.c_int),
                ("bitmap_unit", C.c_int), ("bitmap_bit_order", C.c_int),
                ("bitmap_pad", C.c_int), ("depth", C.c_int),
                ("bytes_per_line", C.c_int), ("bits_per_pixel", C.c_int),
                ("red_mask", C.c_ulong), ("green_mask", C.c_ulong),
                ("blue_mask", C.c_ulong), ("obdata", C.c_void_p)]


def atomic_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_suffix(path.suffix + ".tmp")
    temporary.write_text(json.dumps(value, indent=2) + "\n", encoding="utf-8")
    temporary.replace(path)


def png_bytes(width, height, rgb):
    def chunk(kind, payload):
        return (struct.pack("!I", len(payload)) + kind + payload
                + struct.pack("!I", zlib.crc32(kind + payload) & 0xffffffff))
    stride = width * 3
    rows = b"".join(b"\x00" + rgb[offset:offset + stride]
                    for offset in range(0, len(rgb), stride))
    return (b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", struct.pack("!2I5B", width, height, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(rows, 6)) + chunk(b"IEND", b""))


def open_x11():
    library = ctypes.util.find_library("X11")
    if not library:
        raise RuntimeError("The hosted display has no libX11")
    x = C.CDLL(library)
    signatures = {
        "XOpenDisplay": (C.c_void_p, [C.c_char_p]),
        "XCloseDisplay": (C.c_int, [C.c_void_p]),
        "XDefaultRootWindow": (C.c_ulong, [C.c_void_p]),
        "XInternAtom": (C.c_ulong, [C.c_void_p, C.c_char_p, C.c_int]),
        "XQueryTree": (C.c_int, [C.c_void_p, C.c_ulong, C.POINTER(C.c_ulong),
                                  C.POINTER(C.c_ulong), C.POINTER(C.POINTER(C.c_ulong)),
                                  C.POINTER(C.c_uint)]),
        "XGetWindowAttributes": (C.c_int, [C.c_void_p, C.c_ulong, C.POINTER(XWindowAttributes)]),
        "XGetWindowProperty": (C.c_int, [C.c_void_p, C.c_ulong, C.c_ulong,
                C.c_long, C.c_long, C.c_int, C.c_ulong, C.POINTER(C.c_ulong),
                C.POINTER(C.c_int), C.POINTER(C.c_ulong), C.POINTER(C.c_ulong),
                C.POINTER(C.c_void_p)]),
        "XFetchName": (C.c_int, [C.c_void_p, C.c_ulong, C.POINTER(C.c_void_p)]),
        "XGetImage": (C.POINTER(XImage), [C.c_void_p, C.c_ulong, C.c_int,
                C.c_int, C.c_uint, C.c_uint, C.c_ulong, C.c_int]),
        "XDestroyImage": (C.c_int, [C.POINTER(XImage)]),
        "XFree": (C.c_int, [C.c_void_p]),
    }
    for name, (result, arguments) in signatures.items():
        function = getattr(x, name)
        function.restype, function.argtypes = result, arguments
    # A window may disappear between queries. Treat that race as a missed frame.
    callback_type = C.CFUNCTYPE(C.c_int, C.c_void_p, C.c_void_p)
    error_handler = callback_type(lambda display, event: 0)
    x.XSetErrorHandler.argtypes = [callback_type]
    x.XSetErrorHandler.restype = C.c_void_p
    x.XSetErrorHandler(error_handler)
    display = x.XOpenDisplay(None)
    if not display:
        raise RuntimeError("Cannot open the fresh hosted X11 display")
    return x, display, error_handler


def children(x, display, window):
    root, parent, values, length = C.c_ulong(), C.c_ulong(), C.POINTER(C.c_ulong)(), C.c_uint()
    if not x.XQueryTree(display, window, C.byref(root), C.byref(parent),
                        C.byref(values), C.byref(length)):
        return []
    try:
        return [values[index] for index in range(min(length.value, 256))]
    finally:
        if values:
            x.XFree(values)


def owner_pid(x, display, window, atom):
    kind, fmt, count, after, data = C.c_ulong(), C.c_int(), C.c_ulong(), C.c_ulong(), C.c_void_p()
    status = x.XGetWindowProperty(display, window, atom, 0, 1, False, 0,
                C.byref(kind), C.byref(fmt), C.byref(count), C.byref(after), C.byref(data))
    try:
        if status == 0 and data and fmt.value == 32 and count.value == 1:
            # Xlib represents a protocol CARDINAL32 in a native unsigned long.
            return C.cast(data, C.POINTER(C.c_ulong))[0]
        return None
    finally:
        if data:
            x.XFree(data)


def window_title(x, display, window):
    value = C.c_void_p()
    if not x.XFetchName(display, window, C.byref(value)) or not value:
        return ""
    try:
        text = C.string_at(value).decode("utf-8", "replace")
        return re.sub(r"[\x00-\x1f\x7f]", "", text)[:200]
    finally:
        x.XFree(value)


def find_game_window(x, display, pid):
    root = x.XDefaultRootWindow(display)
    atom = x.XInternAtom(display, b"_NET_WM_PID", False)
    candidates, pending, inspected = [], [(window, 0) for window in children(x, display, root)], 0
    while pending and inspected < 256:
        window, depth = pending.pop()
        inspected += 1
        attributes = XWindowAttributes()
        if not x.XGetWindowAttributes(display, window, C.byref(attributes)):
            continue
        if (owner_pid(x, display, window, atom) == pid and attributes.map_state == 2
                and attributes.width >= 100 and attributes.height >= 100):
            candidates.append((attributes.width * attributes.height, window, attributes,
                               window_title(x, display, window)))
        elif depth < 2:
            pending.extend((child, depth + 1) for child in children(x, display, window))
    return max(candidates, default=None, key=lambda item: item[0])


def capture(x, display, window, width, height):
    if width > 2560 or height > 1440:
        raise RuntimeError("Game window exceeds the original-capture pixel budget")
    pointer = x.XGetImage(display, window, 0, 0, width, height, C.c_ulong(-1), 2)
    if not pointer:
        return None
    try:
        image = pointer.contents
        if (image.bits_per_pixel not in (24, 32) or image.byte_order not in (0, 1)
                or image.xoffset != 0 or image.bytes_per_line < width * image.bits_per_pixel // 8
                or image.bytes_per_line * height > 24 * 1024 * 1024):
            raise RuntimeError("Unsupported X11 pixel layout; no substitute image produced")
        size = image.bits_per_pixel // 8
        masks = (image.red_mask, image.green_mask, image.blue_mask)
        if any(mask == 0 for mask in masks):
            raise RuntimeError("Missing X11 color masks")
        shifts = tuple((mask & -mask).bit_length() - 1 for mask in masks)
        if any((mask >> shift) != 255 for mask, shift in zip(masks, shifts)):
            raise RuntimeError("Unsupported X11 color masks; no substitute image produced")
        indexes = tuple(shift // 8 if image.byte_order == 0 else size - 1 - shift // 8 for shift in shifts)
        if any(shift % 8 or index < 0 or index >= size for shift, index in zip(shifts, indexes)):
            raise RuntimeError("Unsupported X11 color channels")
        pixels = C.string_at(image.data, image.bytes_per_line * height)
        rgb = bytearray(width * height * 3)
        for row in range(height):
            start = row * image.bytes_per_line
            source = pixels[start:start + width * size]
            target = row * width * 3
            for component, offset in enumerate(indexes):
                rgb[target + component:target + width * 3:3] = source[offset::size]
        return png_bytes(width, height, rgb), hashlib.sha256(rgb).hexdigest(), {
            "bits_per_pixel": image.bits_per_pixel, "depth": image.depth,
            "byte_order": image.byte_order, "red_mask": image.red_mask,
            "green_mask": image.green_mask, "blue_mask": image.blue_mask}
    finally:
        x.XDestroyImage(pointer)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pid", type=int, required=True)
    parser.add_argument("--output-dir", type=Path, required=True)
    parser.add_argument("--index", type=Path, required=True)
    parser.add_argument("--stop-file", type=Path, required=True)
    parser.add_argument("--max-seconds", type=int, default=600)
    parser.add_argument("--interval", type=float, default=5)
    parser.add_argument("--max-captures", type=int, default=24)
    parser.add_argument("--max-bytes", type=int, default=24 * 1024 * 1024)
    args = parser.parse_args()
    if os.environ.get("GITHUB_ACTIONS") != "true":
        raise SystemExit("Actual visual capture is restricted to the disposable hosted workflow.")
    if args.pid <= 1 or not 0.25 <= args.interval <= 60 or not 1 <= args.max_captures <= 48:
        raise SystemExit("Invalid bounded capture parameters")
    started = time.monotonic()
    report = {"schema": 1, "capture_method": "X11 XGetImage of the actual mapped window owned by the client Java PID; original lossless RGB PNG",
              "desktop_captured": False, "image_manipulation": "No crop, redraw, annotation, synthesis, resizing or overlay",
              "provider_identity": "Not inferred from pixels or configured name; consult the probe runtime provider and launcher logs",
              "pid": args.pid, "captures": [], "errors": [], "outcome": "running",
              "run": f"https://github.com/{os.environ.get('GITHUB_REPOSITORY', '')}/actions/runs/{os.environ.get('GITHUB_RUN_ID', '')}",
              "commit": os.environ.get("GITHUB_SHA"), "started_epoch_seconds": time.time()}
    args.output_dir.mkdir(parents=True, exist_ok=True)
    atomic_json(args.index, report)
    display, used, previous_pixels, next_capture = None, 0, None, started
    try:
        x, display, error_handler = open_x11()
        while time.monotonic() - started < args.max_seconds:
            if args.stop_file.exists():
                report["stop_reason"] = "Launcher stop marker observed"
                break
            try:
                os.kill(args.pid, 0)
            except ProcessLookupError:
                report["stop_reason"] = "Client Java process ended"
                break
            selected = find_game_window(x, display, args.pid)
            if selected and time.monotonic() >= next_capture:
                _, window, geometry, title = selected
                frame = capture(x, display, window, geometry.width, geometry.height)
                next_capture = time.monotonic() + args.interval
                if frame:
                    payload, pixels_digest, layout = frame
                    if pixels_digest != previous_pixels:
                        if used + len(payload) > args.max_bytes:
                            report["stop_reason"] = "Original PNG byte budget reached"
                            break
                        filename = f"early-{len(report['captures']) + 1:03d}.png"
                        destination = args.output_dir / filename
                        temporary = destination.with_suffix(".png.tmp")
                        temporary.write_bytes(payload)
                        temporary.replace(destination)
                        used += len(payload)
                        report["captures"].append({"file": filename, "bytes": len(payload),
                            "sha256": hashlib.sha256(payload).hexdigest(), "pixel_sha256": pixels_digest,
                            "epoch_seconds": time.time(), "elapsed_seconds": time.monotonic() - started,
                            "window_id": hex(window), "window_owner_pid": args.pid, "window_title": title,
                            "width": geometry.width, "height": geometry.height,
                            "x": geometry.x, "y": geometry.y, "pixel_layout": layout,
                            "scenario": "Actual game-owned early/native window before probe handoff; inspect frame and timestamp alongside the actual provider report",
                            "stage_is_not_inferred_from_filename": True})
                        previous_pixels = pixels_digest
                        atomic_json(args.index, report)
                        if len(report["captures"]) >= args.max_captures:
                            report["stop_reason"] = "Original frame-count budget reached"
                            break
            time.sleep(0.25)
        else:
            report["stop_reason"] = "Bounded early-capture time expired"
        report["outcome"] = "captured" if report["captures"] else "no screenshot"
    except Exception as error:
        report["outcome"] = "incomplete"
        report["errors"].append(type(error).__name__ + ": " + str(error)[:300])
    finally:
        if display:
            x.XCloseDisplay(display)
        report["elapsed_seconds"] = time.monotonic() - started
        report["captured_bytes"] = used
        atomic_json(args.index, report)
    print(f"Early native window capture: {report['outcome']}; {len(report['captures'])} original PNGs", flush=True)
    return 0 if report["captures"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
