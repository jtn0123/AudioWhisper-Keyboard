"""The 500-line file limit for Rust: every tracked .rs file under lib/rust holds at most 500
counted lines, as scripts/counted_lines.py counts them. That is the rule scripts/jvm-ledger.py
applies to Kotlin, so `//` or `/*` inside a string or character literal is not a comment.

A generated file is exempt: one whose first line starts with `//! Generated`. Nothing else is.
There is no budget and no list of exceptions, so a file over the limit is split by what it holds.

It prints paths and counts only. `:lib:rust:check` runs it.

Run as: python3 -I scripts/rust-line-limit.py
"""
from pathlib import Path
import subprocess
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
from counted_lines import RUST, count_code_lines

ROOT = Path(__file__).resolve().parent.parent
LIMIT = 500
SCOPE = "lib/rust"
GENERATED = "//! Generated"


def rust_paths(root=ROOT):
    """The tracked .rs files under lib/rust of the repository at root, sorted."""
    out = subprocess.run(["git", "-C", str(root), "ls-files", "-z", "--", f"{SCOPE}/*.rs"],
                         check=True, capture_output=True).stdout.decode("utf-8")
    return sorted(path for path in out.split("\0") if path)


def is_generated(text):
    """Whether a Rust source says on its first line that it is generated."""
    return text.startswith(GENERATED)


def count_files(paths, root=ROOT):
    """Counted lines per hand-written path, and the number of generated paths left out."""
    counts, generated = {}, 0
    for path in paths:
        text = (Path(root) / path).read_text(encoding="utf-8")
        if is_generated(text):
            generated += 1
        else:
            counts[path] = count_code_lines(text, RUST)
    return counts, generated


def main(root=ROOT):
    counts, generated = count_files(rust_paths(root), root)
    over = sorted((path, n) for path, n in counts.items() if n > LIMIT)
    largest = max(counts.values(), default=0)
    print(f"{SCOPE}: {len(counts)} hand-written Rust files, the largest {largest} counted lines "
          f"(limit {LIMIT}); {generated} generated and exempt")
    for path, n in over:
        print(f"over the limit: {path} has {n} counted lines, {n - LIMIT} over", file=sys.stderr)
    if over:
        print(f"{len(over)} Rust file(s) over {LIMIT} counted lines. Split each by what it holds; "
              "there is no exception list.", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
