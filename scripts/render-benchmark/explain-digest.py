"""Explain wrong 300-press typing digests (E29) from the digests alone, without reading the editor.

Each file is classified by typing_verdict.py, which run.sh now runs on every trial with the frame
log and edit trace too: long-press hints typed by stalled taps, a wrong key, or dropped presses.
Prints, per file, the kind and the units involved, never characters. Run with python3 -I -B.
"""
import argparse
import json
from pathlib import Path
import runpy

verdicts = runpy.run_path(str(Path(__file__).with_name("typing_verdict.py")))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("digests", nargs="+", type=Path, help="rust-typing-digest.json files")
    args = parser.parse_args()
    for path in args.digests:
        print(f"{path}: {verdicts['message'](verdicts['classify'](json.loads(path.read_text())))}")


if __name__ == "__main__":
    main()
