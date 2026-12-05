"""Counted lines, the measure of the 500-line file limit. scripts/jvm-ledger.py counts Kotlin and
Java with it, and scripts/rust-line-limit.py counts Rust.

Counted lines are the non-blank lines that still hold code once `//` comments and `/* */` block
comments (nested, and KDoc or rustdoc) are removed. Text inside string and character literals is
code, so `//` or `/*` inside a literal is not a comment.

The languages differ only in their literals:

* Kotlin and Java: "..." ends with its line, and triple-quoted raw strings may span lines. A
  `${...}` template holds code inside either. 'x' and '\\n' are characters.
* Rust: "..." may span lines. r"...", r#"..."# (any number of #, also after b or c) are raw
  strings, in which a backslash is only text. 'x' and '\\n' are characters, while the 'a of <'a>
  is a lifetime and opens nothing.
"""

KOTLIN, RUST = "kotlin", "rust"
CODE, STR, RAW, BLOCK, LINE = "code", "str", "raw", "block", "line"


def _is_code(ch):
    return not (ch.isspace() or ch == "\ufeff")


def _char_literal_end(line, i):
    """Index just past the Kotlin character literal whose opening quote is at line[i], or None."""
    j = i + 3 if line[i + 1:i + 2] == "\\" else i + 2
    while j < len(line) and j <= i + 12 and line[j] != "'":
        j += 1
    return j + 1 if j < len(line) and line[j] == "'" else None


def _rust_char_end(line, i):
    """Index just past the Rust character literal whose opening quote is at line[i], or None for a
    lifetime or label: a character holds one code point, or an escape such as '\\'' or '\\u{1F600}'."""
    if line[i + 1:i + 2] == "\\":
        end = line.find("'", i + 3, i + 13)
        return end + 1 if end >= 0 else None
    return i + 3 if line[i + 2:i + 3] == "'" and i + 1 < len(line) else None


def _rust_raw_start(line, i):
    """For a Rust raw string opening at line[i] (r, br or cr, then #s and a quote): the number of
    #s and the index just past the quote. None if no raw string opens there."""
    if i > 0 and (line[i - 1].isalnum() or line[i - 1] == "_"):
        return None
    j = i + 1 if line[i:i + 1] in ("b", "c") else i
    if line[j:j + 1] != "r":
        return None
    k = j + 1
    while line[k:k + 1] == "#":
        k += 1
    return (k - j - 1, k + 1) if line[k:k + 1] == '"' else None


def _in_block(line, i, stack):
    """One step inside a block comment; the index after it."""
    if line.startswith("/*", i):
        stack[-1][1] += 1
        return i + 2
    if line.startswith("*/", i):
        stack[-1][1] -= 1
        if stack[-1][1] == 0:
            stack.pop()
        return i + 2
    return i + 1


def _in_rust_raw(line, i, stack):
    """One step inside a Rust raw string, whose frame holds its number of #s: (index, has code)."""
    hashes = stack[-1][1]
    if line[i] == '"' and line.startswith("#" * hashes, i + 1):
        stack.pop()
        return i + 1 + hashes, True
    return i + 1, _is_code(line[i])


def _line_has_code(line, stack, lang=KOTLIN):
    """Whether this line holds code. Updates `stack`, whose top is [kind, n]: n is the brace
    count of a ${...} template in code, the comment depth in a block comment, or a Rust raw
    string's number of #s."""
    has = False
    i = 0
    while i < len(line):
        kind, depth = stack[-1]
        if kind == LINE:
            break
        if kind == BLOCK:
            i = _in_block(line, i, stack)
            continue
        if kind == RAW and lang == RUST:
            i, code = _in_rust_raw(line, i, stack)
            has = has or code
            continue
        ch = line[i]
        if lang == KOTLIN and kind in (STR, RAW) and line.startswith("${", i):
            stack.append([CODE, 0])
            has = True
            i += 2
        elif kind == STR and ch == "\\":
            has = True
            i += 2
        elif kind == STR and ch == '"':
            stack.pop()
            has = True
            i += 1
        elif kind == RAW and ch == '"':
            run = len(line[i:]) - len(line[i:].lstrip('"'))
            if run >= 3:
                stack.pop()
            has = True
            i += run
        elif kind in (STR, RAW):
            has = has or _is_code(ch)
            i += 1
        elif line.startswith("//", i):
            stack.append([LINE, None])
            break
        elif line.startswith("/*", i):
            stack.append([BLOCK, 1])
            i += 2
        elif lang == RUST and (raw := _rust_raw_start(line, i)) is not None:
            stack.append([RAW, raw[0]])
            has = True
            i = raw[1]
        elif ch == '"':
            has = True
            if lang == KOTLIN and line.startswith('"""', i):
                stack.append([RAW, None])
                i += 3
            else:
                stack.append([STR, None])
                i += 1
        elif ch == "'" and (end := (_rust_char_end if lang == RUST else _char_literal_end)(line, i)) is not None:
            has = True
            i = end
        else:
            if depth is not None and ch == "{":
                stack[-1][1] += 1
            elif depth is not None and ch == "}":
                if depth == 0:
                    stack.pop()
                else:
                    stack[-1][1] -= 1
            has = has or _is_code(ch)
            i += 1
    return has


def code_flags(text, lang=KOTLIN):
    """One bool per line of `text`: whether that line holds code once comments are removed."""
    if lang not in (KOTLIN, RUST):
        raise ValueError(f"unknown language {lang!r}")
    stack = [[CODE, None]]
    flags = []
    for line in text.split("\n"):
        flags.append(_line_has_code(line, stack, lang))
        if stack[-1][0] == LINE:
            stack.pop()
        if lang == KOTLIN and stack[-1][0] == STR:
            stack.pop()
    return flags


def count_code_lines(text, lang=KOTLIN):
    """The counted lines of a source text in `lang`: KOTLIN (Kotlin and Java) or RUST."""
    return sum(code_flags(text, lang))
