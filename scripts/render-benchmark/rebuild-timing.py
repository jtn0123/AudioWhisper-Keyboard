"""Layout rebuild timing on the dedicated emulator, with the Rust renderer.

Switches the keyboard's mode (?123, then ABC) and its subtype (the language key) by tapping
through agent-device, and times each switch from the tap's last touch (its release) to the last frame the
renderer posted for it: the new keyboard's rebuild and its first draw. Each tap is held for
HOLD_MS, so its release draws a frame of its own that carries the release's touch time; a
quick tap's rebuild replaces that frame, and the rebuilt keyboard's frame carries no touch. Needs ANDROID_SERIAL,
AGENT_DEVICE (the exact device_open command), the probe's empty text field focused on the
letters, and two subtypes with the language key showing. Saves only numbers. Run with
python3 -I.
"""
import argparse
import json
import os
from pathlib import Path
import re
import runpy
import time

FRAME = re.compile(r"frame draw_ns=(\d+) post_ns=(\d+) touch_ns=(\d+)")
# The bottom row's first key (?123 on the letters, ABC on the symbols) and the language key.
KEYS = {"mode": (89, 2198), "subtype": (335, 2198)}
# Touches closer together than this belong to one tap.
TAP_NS = 400_000_000
# agent-device and adb calls that ride out the host's load and agent-device's own failures (E30, E35, E40).
STEADY = runpy.run_path(str(Path(__file__).with_name("device_steady.py")))
# Long enough for the press and the release to draw apart, well short of a long press.
HOLD_MS = 100


def adb(*args):
    serial = os.environ["ANDROID_SERIAL"]
    if serial == "emulator-5554":
        raise ValueError("Reserved emulator")
    return STEADY["adb"](serial, *args, text=True, timeout=150)


def press(x, y):
    result = STEADY["agent"](("press", x, y, "--hold-ms", HOLD_MS), timeout=120)
    if result.returncode:
        raise RuntimeError(result.stderr)


def frames():
    lines = adb("logcat", "-d", "-s", "aw-render:D").splitlines()
    return [tuple(map(int, m.groups())) for m in map(FRAME.search, lines) if m]


def taps(rows):
    """Per tap: the last post after its last touch, in ms, and how many frames it posted."""
    found = []
    for _, post, touch in rows:
        if not touch:
            # The rebuilt keyboard's frame carries no touch: it is the latest tap's.
            if found:
                found[-1]["post"] = max(found[-1]["post"], post)
                found[-1]["frames"] += 1
            continue
        tap = next((t for t in found if abs(touch - t["first"]) < TAP_NS), None)
        if tap is None:
            tap = {"first": touch, "touch": touch, "post": post, "frames": 0}
            found.append(tap)
        tap["touch"], tap["post"] = max(tap["touch"], touch), max(tap["post"], post)
        tap["frames"] += 1
    return [{"ms": (t["post"] - t["touch"]) / 1e6, "frames": t["frames"]} for t in found]


def percentile(values, p):
    ordered = sorted(values)
    return ordered[min(len(ordered) - 1, round(p / 100 * (len(ordered) - 1)))] if ordered else None


def phase(name, count, pause):
    adb("logcat", "-c")
    for _ in range(count):
        press(*KEYS[name])
        time.sleep(pause)
    time.sleep(2)
    found = taps(frames())
    ms = [t["ms"] for t in found]
    return {"switches": count, "taps_seen": len(found), "ms": ms, "frames": [t["frames"] for t in found],
            "p50": percentile(ms, 50), "p95": percentile(ms, 95), "max": max(ms, default=None)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    parser.add_argument("--switches", type=int, default=20, help="an even number, so both end where they began")
    parser.add_argument("--pause", type=float, default=1.5)
    args = parser.parse_args()
    assert args.switches % 2 == 0, "an even number of switches"
    args.output.mkdir(parents=True, exist_ok=False)
    adb("shell", "setprop", "log.tag.aw-render", "DEBUG")
    try:
        result = {name: phase(name, args.switches, args.pause) for name in KEYS}
    finally:
        adb("shell", "setprop", "log.tag.aw-render", "INFO")
    (args.output / "rebuild.json").write_text(json.dumps(result, indent=2) + "\n")
    for name, numbers in result.items():
        print(f"{name}: {numbers['taps_seen']}/{numbers['switches']} taps, p50 {numbers['p50']:.1f} ms, "
              f"p95 {numbers['p95']:.1f} ms, max {numbers['max']:.1f} ms", flush=True)


if __name__ == "__main__":
    main()
