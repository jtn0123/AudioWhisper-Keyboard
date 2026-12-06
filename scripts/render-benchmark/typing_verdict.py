"""Why a run.sh typing trial typed another digest (E29), found without reading the editor.

run.sh taps q w e r a s d f z x c v 25 times each, holding each tap 35 ms, then holds e for 500 ms
eight times. So the expected text is known, and this hashes variants of it until one matches the
trial's digests:

* **Stalled touches.** Taps that typed their long-press hint instead of their letter. The keyboard
  times a long press from the moment the press reaches it, as Android's own views do, and a
  release already waiting in its input channel is handled before that timer. So a 35 ms tap
  becomes a long press only when its release reaches the keyboard 300 ms or more after its press:
  the injector stamped the release 35 ms after the press and delivered it late. The other way
  round, a 500 ms hold that typed the letter was a press delivered so late that the keyboard saw
  a short hold.
  Either way the trial was stalled, and the keyboard did what the touches it was given said.
* **A wrong key**: one unit typed as another character, two units swapped, or one press dropped
  and another key typed.
* **Dropped presses**: fewer units, from presses that typed nothing, perhaps with one hint.

Numbers guide the search for many hints. The keyboard's frame log stamps every press, and the
probe's edit trace times every unit's arrival in the field. A long press types at its release, so
its unit arrives 300 ms or more after its press's stamp: only those late units are searched for
many hints. Never reads, prints or saves text; the verdict holds kinds, unit indices, counts and
milliseconds. Run with python3 -I -B.
"""
import argparse
import hashlib
import itertools
import json
import math
import re
import string
import sys
from pathlib import Path

KEYS = "qwerasdfzxcv"
PRESSES = 25
# Each key's hint on the English letters layout, as code points: what its long press types.
HINTS = dict(zip(KEYS, map(chr, (49, 50, 51, 52, 64, 35, 36, 37, 42, 34, 39, 58))))
EXPECTED = "".join(key * PRESSES for key in KEYS)
HOLDS, HELD_KEY = 8, "e"
TAP_MS, LONG_PRESS_MS = 35, 300
OTHERS = string.ascii_letters + string.digits + string.punctuation + " "
ANYWHERE = 3      # hints searched at any of the 300 units
AMONG_LATE = 6    # hints searched among the units that arrived late
BUDGET = 5_000_000
STALLED, OTHER = 3, 1


def sha(text):
    return hashlib.sha256(text.encode()).hexdigest()


def with_hints(text, units):
    chars = list(text)
    for unit in units:
        chars[unit] = HINTS[chars[unit]]
    return "".join(chars)


def find_hints(want, text, units, most, budget=BUDGET):
    """The fewest of `units`, up to `most`, whose hints turn `text` into the digest `want`."""
    units, target, encoded = sorted(units), bytes.fromhex(want), text.encode()

    def walk(state, start, done, chosen, count):
        for i in range(start, len(units) - (count - len(chosen)) + 1):
            unit = units[i]
            branch = state.copy()
            branch.update(encoded[done:unit] + HINTS[text[unit]].encode())
            if len(chosen) + 1 < count:
                found = walk(branch, i + 1, unit + 1, chosen + [unit], count)
                if found:
                    return found
                continue
            branch.update(encoded[unit + 1:])
            if branch.digest() == target:
                return chosen + [unit]
        return None

    for count in range(1, most + 1):
        if math.comb(len(units), count) > budget:
            break
        found = walk(hashlib.sha256(), 0, 0, [], count)
        if found:
            return found
    return None


def wrong_key(want):
    """(kind, units, text) for one unit typed as another character, a swap at a run's edge, or a
    press dropped from one run with another key typed anywhere; else None."""
    for at, key in enumerate(EXPECTED):
        for other in OTHERS:
            text = EXPECTED[:at] + other + EXPECTED[at + 1:]
            if other not in (key, HINTS[key]) and sha(text) == want:
                return "another character", [at], text
    for at in range(PRESSES - 1, len(EXPECTED) - 1, PRESSES):
        text = EXPECTED[:at] + EXPECTED[at + 1] + EXPECTED[at] + EXPECTED[at + 2:]
        if sha(text) == want:
            return "two units swapped", [at, at + 1], text
    for run in range(len(KEYS)):
        rest = EXPECTED[:run * PRESSES] + EXPECTED[run * PRESSES + 1:]
        for at in range(len(rest) + 1):
            for key in KEYS:
                text = rest[:at] + key + rest[at:]
                if sha(text) == want:
                    return "a press dropped and another key typed", [run * PRESSES, at], text
    return None


def dropped(want, units):
    """(presses missing from each run, hinted units, text) for a short trial; else None. Which
    press of a run typed nothing cannot matter: its letters are all the same."""
    missing = len(EXPECTED) - units
    if not 0 < missing <= 10:
        return None
    for hints in (0, 1) if missing <= 6 else (0,):
        for runs in itertools.combinations_with_replacement(range(len(KEYS)), missing):
            counts = [runs.count(run) for run in range(len(KEYS))]
            text = "".join(key * (PRESSES - n) for key, n in zip(KEYS, counts))
            if not hints and sha(text) == want:
                return counts, [], text
            found = hints and find_hints(want, text, range(len(text)), 1)
            if found:
                return counts, found, with_hints(text, found)
    return None


def press_stamps(log):
    """Each press's earliest possible stamp and its stamped hold, in ms, from the frame log's touch
    stamps. A press draws its own stamp, its release's (35 ms later) or both, so stamps within a
    tap's hold are one press; a press seen only once may have been its release, and its hold is
    None."""
    stamps = sorted({int(n) / 1e6 for n in re.findall(r"\bframe\b[^\n]*?\btouch_ns=(\d+)", log) if int(n)})
    presses = []
    for stamp in stamps:
        if presses and stamp - presses[-1][0] <= TAP_MS + 10:
            presses[-1].append(stamp)
        else:
            presses.append([stamp])
    return [(p[0], round(p[-1] - p[0])) if p[-1] - p[0] >= TAP_MS - 5 else (p[0] - TAP_MS, None) for p in presses]


def arrivals(edits):
    """When each unit reached the field, in ms, from the probe's [uptime_ms, removed, added] rows."""
    times, length = [], 0
    for at, removed, added in edits:
        length += added - removed
        times += [at] * max(0, length - len(times))
    return times


def lags(stamps, times):
    """Each unit's arrival after its press's stamp, when every press and unit is accounted for."""
    if not stamps or len(stamps) != len(times):
        return None
    return [round(t - s) for s, t in zip(stamps, times)]


def popup(want, units, typed):
    """How the eight holds after the typed text went: (holds that typed the letter, matched)."""
    if units != len(typed) + HOLDS:
        return None, False
    for count in range(HOLDS + 1):
        for letters in itertools.combinations(range(HOLDS), count):
            tail = "".join(HELD_KEY if i in letters else HINTS[HELD_KEY] for i in range(HOLDS))
            if sha(typed + tail) == want:
                return list(letters), True
    return None, False


def classify(typing, popup_final=None, log="", edits=None, long_press_ms=LONG_PRESS_MS):
    """The verdict for a trial's digests ({"utf16_units", "sha256"}), frame log and edit trace."""
    want, units = typing["sha256"], typing["utf16_units"]
    stamps = press_stamps(log)
    late = lags([down for down, _ in stamps], arrivals(edits)) if edits is not None else None
    late_units = [u for u, lag in enumerate(late or []) if lag >= long_press_ms]
    verdict = {"units": units, "press_stamps": len(stamps), "late_units": len(late_units) if late else None}
    typed = None
    if units == len(EXPECTED) and want == sha(EXPECTED):
        verdict["kind"], typed = "expected", EXPECTED
    elif units == len(EXPECTED):
        found = (find_hints(want, EXPECTED, late_units, AMONG_LATE) if late_units else None) \
            or find_hints(want, EXPECTED, range(units), ANYWHERE - 1)
        wrong = None if found else wrong_key(want)
        found = found or (None if wrong else find_hints(want, EXPECTED, range(units), ANYWHERE))
        if found:
            verdict |= {"kind": "stalled", "hint_units": found}
            typed = with_hints(EXPECTED, found)
            if late:
                verdict["hint_lags_ms"] = [late[u] for u in found]
            if len(stamps) == units:
                verdict["hint_stamped_holds_ms"] = [stamps[u][1] for u in found]
        elif wrong:
            verdict |= {"kind": "wrong key", "wrong": wrong[0], "wrong_units": wrong[1]}
            typed = wrong[2]
    elif units < len(EXPECTED):
        short = dropped(want, units)
        if short:
            verdict |= {"kind": "dropped", "missing_by_run": short[0], "hint_units": short[1]}
            typed = short[2]
    verdict.setdefault("kind", "more units" if units > len(EXPECTED) else "unexplained")
    if popup_final is not None and typed is not None:
        letters, matched = popup(popup_final["sha256"], popup_final["utf16_units"], typed)
        verdict["popup"] = "unexplained" if not matched else "short holds" if letters else "expected"
        verdict["short_holds"] = letters
    return verdict


def code(verdict):
    """0 for the expected text, 3 for stalled touches alone, 1 for anything else."""
    popup_ok = verdict.get("popup", "expected") in ("expected", "short holds")
    stalled = verdict["kind"] == "stalled" or verdict.get("popup") == "short holds"
    if verdict["kind"] in ("expected", "stalled") and popup_ok:
        return 0 if not stalled else STALLED
    return OTHER


def message(verdict):
    kind = verdict["kind"]
    units = ", ".join(map(str, verdict.get("hint_units", [])))
    if kind == "expected":
        text = "The typed text matched."
    elif kind == "stalled":
        text = (f"Stalled touches, not a wrong key (E29): {len(verdict['hint_units'])} of the 35 ms "
                f"taps reached the keyboard as long presses and typed their hints, at units {units}.")
        holds = [hold for hold in verdict.get("hint_stamped_holds_ms", []) if hold is not None]
        if holds:
            text += f" {len(holds)} of them drew both stamps, {max(holds)} ms apart at most."
        if "hint_lags_ms" in verdict:
            text += f" Each reached the field {min(verdict['hint_lags_ms'])} ms or more after its press's stamp."
    elif kind == "wrong key":
        text = f"A wrong key, not a stalled touch: {verdict['wrong']}, at units {verdict['wrong_units']}."
    elif kind == "dropped":
        text = (f"{sum(verdict['missing_by_run'])} presses typed nothing, by run "
                f"{verdict['missing_by_run']}" + (f", and units {units} typed their hints." if units else "."))
        text += f" The frame log stamped {verdict['press_stamps']} presses."
    else:
        text = (f"Not explained by up to {ANYWHERE} long-press hints, {AMONG_LATE} among late units, "
                f"one wrong key or dropped presses ({verdict['units']} units).")
    if verdict.get("late_units") is not None:
        text += f" {verdict['late_units']} units reached the field {LONG_PRESS_MS} ms or more after their press."
    if verdict.get("popup") == "short holds":
        text += (f" Stalled touches (E29): {len(verdict['short_holds'])} of the {HOLDS} holds reached the "
                 "keyboard as taps and typed the letter.")
    elif verdict.get("popup") == "unexplained":
        text += " The popup holds typed another digest."
    return text


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path, help="run.sh's output folder")
    parser.add_argument("renderer", choices=("compose", "rust", "hybrid"))
    parser.add_argument("--long-press-ms", type=int, default=LONG_PRESS_MS)
    args = parser.parse_args()
    prefix = args.output / args.renderer

    def read(suffix, parse):
        path = Path(str(prefix) + suffix)
        return parse(path.read_text(errors="replace")) if path.exists() else None

    verdict = classify(read("-typing-digest.json", json.loads), read("-popup-final-digest.json", json.loads),
                       read("-typing-timing.log", str) or "", read("-typing-edits.json", lambda t: json.loads(t)["edits"]),
                       args.long_press_ms)
    Path(str(prefix) + "-typing-verdict.json").write_text(json.dumps(verdict, indent=1) + "\n")
    print(message(verdict), file=sys.stderr if code(verdict) else sys.stdout)
    return code(verdict)


if __name__ == "__main__":
    sys.exit(main())
