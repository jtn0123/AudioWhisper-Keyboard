"""Fixture reference check (E90): every class, method and field a fixture's own tests use must be in
the app that R8 shrank for that fixture build, found the way the runtime finds it, through
superclasses and interfaces. docs/fixture-references.md says where it runs.

A fixture's test APK runs in the app's process and calls the shrunk app directly, so a member that
R8 inlined and removed fails only on the device (settings run 1's NoSuchMethodError). R8's
TraceReferences resolves references the runtime's way, but reads its target only as class files,
and the app is dex. So the app's dex becomes class-file stubs first: each class with its superclass,
interfaces, fields and methods, and no code.

A fixture's tests are the project classes in the test APK (com.jtn0123.audiowhisper and
dev.patrickgold) reachable from the fixture's entry classes: its instrumentation, or the classes its
script names with `-e class`. Library code in the test APK, androidx.test and the like, is not
followed: a miss there is the library's, not the fixture's. Nor is another fixture's package unless
that fixture is in the build too: the renderer's instrumentation has modes that replay the suggest
fixture's tests, and they run only on the build that sets both.

Run: python3 -I -B scripts/fixture_references.py --fixture settings --app APP.apk --test TEST.apk
         --lib android.jar --r8 R8.jar --dexdump DEXDUMP [--java JAVA] [--list-other]
"""
import argparse
from dataclasses import dataclass, field
import json
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import zipfile

PKG = "com.jtn0123.audiowhisper."
# Each fixture's entry classes: the instrumentation app/build.gradle.kts picks for it, or the
# classes its script runs with `-e class` under the default runner.
FIXTURES = {
    "settings": (PKG + "settingsui.SettingsInstrumentation",),
    "tts": (PKG + "reader.TtsInstrumentation",),
    "dictation": (PKG + "dictation.DictationInstrumentation",),
    "renderer": (PKG + "render.FixtureInstrumentation",),
    "suggest": (PKG + "suggest.A1Instrumentation",),
    "stores": (PKG + "stores.StoresBackupDeviceTest", PKG + "stores.StoresMigrationDeviceTest"),
    "icons": (PKG + "icons.IconGoldenDump",),
    "palette": (PKG + "render.PaletteArtDiff",),
}
PROJECT_REF = re.compile(r"L((?:com/jtn0123/audiowhisper|dev/patrickgold)/[^;]*);")
MISSING = re.compile(r"^(?:Error: )?Missing (class|field|method) (.*) \(referenced from: (.*)\)$")
TRACE = "com.android.tools.r8.tracereferences.TraceReferences"
# Class-file access flags each member keeps; dex adds CONSTRUCTOR and DECLARED_SYNCHRONIZED above.
CLASS_FLAGS, FIELD_FLAGS, METHOD_FLAGS = 0x7631, 0x50DF, 0x1DFF
SUPER, INTERFACE, NATIVE, ABSTRACT = 0x20, 0x200, 0x100, 0x400


@dataclass
class DexClass:
    """One class as dexdump lists it. `refs` are the project classes its lines name."""
    name: str
    access: int = 0
    superclass: str = ""
    interfaces: list = field(default_factory=list)
    fields: list = field(default_factory=list)
    methods: list = field(default_factory=list)
    refs: set = field(default_factory=set)


@dataclass(frozen=True, order=True)
class Miss:
    """A reference TraceReferences could not resolve, and the test class it is in."""
    kind: str
    item: str
    context: str


def _dotted(descriptor):
    return descriptor[1:-1].replace("/", ".")


def _quoted(text):
    return text.split("'", 1)[1].rsplit("'", 1)[0]


def _flags(text):
    return int(text.split(":", 1)[1].split()[0], 16)


def parse_dexdump(lines):
    """The classes in a `dexdump` or `dexdump -d` listing."""
    classes, current, members, pending = [], None, None, None
    for line in lines:
        text = line.strip()
        if text.startswith("Class descriptor"):
            current, members, pending = DexClass(_dotted(_quoted(text))), None, None
            classes.append(current)
            continue
        if current is None:
            continue
        current.refs.update(ref.replace("/", ".") for ref in PROJECT_REF.findall(line))
        if text.startswith("Access flags"):
            current.access = _flags(text)
        elif text.startswith("Superclass") and "'" in text:
            current.superclass = _dotted(_quoted(text))
        elif text.startswith("Interfaces"):
            members = current.interfaces
        elif text.startswith(("Static fields", "Instance fields")):
            members = current.fields
        elif text.startswith(("Direct methods", "Virtual methods")):
            members = current.methods
        elif text.startswith("#") and members is current.interfaces and "'" in text:
            current.interfaces.append(_dotted(_quoted(text)))
        elif text.startswith("name") and members is not None and "'" in text:
            pending = [_quoted(text)]
        elif text.startswith("type") and pending is not None and "'" in text:
            pending.append(_quoted(text))
        elif text.startswith("access") and pending is not None and len(pending) == 2:
            members.append((pending[0], pending[1], _flags(text)))
            pending = None
    return classes


def mutf8(text):
    """`text` in the class file's modified UTF-8: NUL takes two bytes, and each half of a surrogate
    pair takes three."""
    out, units = bytearray(), text.encode("utf-16-be", "surrogatepass")
    for i in range(0, len(units), 2):
        unit = int.from_bytes(units[i:i + 2], "big")
        if 0 < unit < 0x80:
            out.append(unit)
        elif unit < 0x800:
            out += bytes((0xC0 | unit >> 6, 0x80 | unit & 0x3F))
        else:
            out += bytes((0xE0 | unit >> 12, 0x80 | unit >> 6 & 0x3F, 0x80 | unit & 0x3F))
    return bytes(out)


def _u2(value):
    return value.to_bytes(2, "big")


class _Pool:
    """A class file's constant pool, of UTF-8 and class entries only."""

    def __init__(self):
        self.entries, self.index = [], {}

    def _add(self, key, data):
        if key not in self.index:
            self.entries.append(data)
            self.index[key] = len(self.entries)
        return self.index[key]

    def utf8(self, text):
        raw = mutf8(text)
        return self._add(("utf8", text), b"\x01" + _u2(len(raw)) + raw)

    def cls(self, dotted):
        name = self.utf8(dotted.replace(".", "/"))
        return self._add(("class", dotted), b"\x07" + _u2(name))


def stub(cls):
    """A class file declaring what `cls` declares, with no code: a method that has code in the dex is
    native here. Static initialisers are left out; nothing calls one."""
    pool = _Pool()
    this, sup = pool.cls(cls.name), pool.cls(cls.superclass) if cls.superclass else 0
    faces = [pool.cls(name) for name in cls.interfaces]
    methods = [(n, d, f & METHOD_FLAGS) for n, d, f in cls.methods if n != "<clinit>"]
    methods = [(n, d, f if f & (ABSTRACT | NATIVE) else f | NATIVE) for n, d, f in methods]
    fields = [(n, d, f & FIELD_FLAGS) for n, d, f in cls.fields]
    tables = b""
    for members in (fields, methods):
        tables += _u2(len(members)) + b"".join(
            _u2(flags) + _u2(pool.utf8(name)) + _u2(pool.utf8(desc)) + _u2(0) for name, desc, flags in members)
    access = cls.access & CLASS_FLAGS
    access |= 0 if access & INTERFACE else SUPER
    head = b"\xca\xfe\xba\xbe" + _u2(0) + _u2(55) + _u2(len(pool.entries) + 1) + b"".join(pool.entries)
    return head + _u2(access) + _u2(this) + _u2(sup) + _u2(len(faces)) + b"".join(map(_u2, faces)) + tables + _u2(0)


def write_stubs(classes, jar):
    with zipfile.ZipFile(jar, "w", zipfile.ZIP_STORED) as out:
        for cls in classes:
            out.writestr(cls.name.replace(".", "/") + ".class", stub(cls))


def packages(fixtures):
    """The packages of the fixtures' entry classes."""
    return {entry.rsplit(".", 1)[0] + "." for name in fixtures for entry in FIXTURES[name]}


def followed(classes, entries, fenced=()):
    """The project classes in `classes` reachable from `entries`, entries included, never entering a
    package in `fenced`."""
    absent = [name for name in entries if name not in classes]
    if absent:
        raise SystemExit(f"fixture entry classes not in the test APK: {absent}")
    seen, todo = set(), list(entries)
    while todo:
        name = todo.pop()
        if name not in seen:
            seen.add(name)
            todo.extend(ref for ref in classes[name].refs
                        if ref in classes and ref not in seen and not ref.startswith(tuple(fenced)))
    return seen


def context_class(context, known):
    """The class of a TraceReferences context, a method, field or class, read against the classes
    `known` to be there: a Kotlin name may hold spaces, so the text alone cannot say."""
    head = context.split("(", 1)[0]
    for text in (head, head.split(" ", 1)[-1]):
        while text:
            if text in known:
                return text
            text = text[:max(text.rfind("."), 0)]
    return ""


def parse_trace(lines, known):
    """The misses in TraceReferences `--check` output, each with the class of its context."""
    misses = set()
    for line in lines:
        match = MISSING.match(line.strip())
        if match:
            kind, item, context = match.groups()
            misses.add(Miss(kind, item, context_class(context, known)))
    return misses


def _text(raw):
    """A line of dexdump's output. Names are modified UTF-8, which Python reads with surrogatepass;
    a string constant in `-d` code may hold any bytes, so its line is read as well as it can be."""
    try:
        return raw.decode("utf-8", "surrogatepass")
    except UnicodeDecodeError:
        return raw.decode("utf-8", "surrogateescape")


def _dexdump(dexdump, apk, folder, flags):
    """dexdump's listing of every dex file in `apk`, as lines."""
    with zipfile.ZipFile(apk) as archive:
        names = sorted(n for n in archive.namelist() if re.fullmatch(r"classes\d*\.dex", n))
        for name in names:
            path = archive.extract(name, folder)
            out = subprocess.run([dexdump, *flags, path], capture_output=True, check=True)
            yield from map(_text, out.stdout.splitlines())
            Path(path).unlink()


def trace(args, folder):
    """TraceReferences' misses for the test APK against stubs of the app, and the test APK's classes."""
    tests = {c.name: c for c in parse_dexdump(_dexdump(args.dexdump, args.test, folder / "test", ["-d"]))}
    app = [c for c in parse_dexdump(_dexdump(args.dexdump, args.app, folder / "app", [])) if c.name not in tests]
    stubs = folder / "app-stubs.jar"
    write_stubs(app, stubs)
    command = [args.java, "-cp", args.r8, TRACE, "--check", "--lib", args.lib, "--source", args.test, "--target", stubs]
    out = subprocess.run([str(part) for part in command], capture_output=True, text=True)
    misses = parse_trace((out.stdout + out.stderr).splitlines(), set(tests))
    if out.returncode and not misses:
        raise SystemExit("TraceReferences failed without naming a miss:\n" + "\n".join(out.stderr.splitlines()[:5]))
    return misses, tests, len(app)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--fixture", action="append", required=True, choices=sorted(FIXTURES))
    for name in ("app", "test", "lib", "r8", "dexdump"):
        parser.add_argument("--" + name, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--list-other", action="store_true",
                        help="also list misses in project test classes the fixture does not run")
    args = parser.parse_args(argv)
    with tempfile.TemporaryDirectory() as folder:
        misses, tests, stubbed = trace(args, Path(folder))
    project = {name for name in tests if name.startswith((PKG, "dev.patrickgold."))}
    fenced = packages(set(FIXTURES) - set(args.fixture)) - packages(args.fixture)
    own = followed(tests, [entry for name in args.fixture for entry in FIXTURES[name]], fenced)
    mine = sorted(m for m in misses if m.context in own)
    other = sorted(m for m in misses if m.context in project - own)
    print(json.dumps({"fixtures": args.fixture, "app_classes": stubbed, "test_classes": len(tests),
                      "fixture_test_classes": len(own), "missing": len(mine),
                      "missing_in_other_project_tests": len(other),
                      "missing_in_libraries": len(misses) - len(mine) - len(other)}))
    for miss in mine + (other if args.list_other else []):
        print(f"{'missing' if miss in mine else 'other'} {miss.kind} {miss.item} <- {miss.context}")
    return 1 if mine else 0


if __name__ == "__main__":
    sys.exit(main())
