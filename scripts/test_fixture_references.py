"""Unit tests for scripts/fixture_references.py: reading dexdump's listing, the class-file stubs made
from it, which test classes a fixture runs, and reading TraceReferences' misses.

Run with: python3 -I -B -m unittest discover -s scripts -p test_fixture_references.py
"""
import contextlib
import io
from pathlib import Path
import sys
import tempfile
import unittest
from unittest import mock
import zipfile

sys.dont_write_bytecode = True
SCRIPTS = Path(__file__).resolve().parent
sys.path.insert(0, str(SCRIPTS))  # -I leaves the script's folder off the path
import fixture_references as fr

LISTING = """Opened 'classes.dex', DEX version '039'
Class #0            -
  Class descriptor  : 'Lcom/jtn0123/audiowhisper/settingsui/Step;'
  Access flags      : 0x0011 (PUBLIC FINAL)
  Superclass        : 'Ldev/patrickgold/florisboard/Base;'
  Interfaces        -
    #0              : 'Ljava/lang/Runnable;'
  Static fields     -
    #0              : (in Lcom/jtn0123/audiowhisper/settingsui/Step;)
      name          : 'COUNT'
      type          : 'I'
      access        : 0x0019 (PUBLIC STATIC FINAL)
  Instance fields   -
  Direct methods    -
    #0              : (in Lcom/jtn0123/audiowhisper/settingsui/Step;)
      name          : '<init>'
      type          : '()V'
      access        : 0x10001 (PUBLIC CONSTRUCTOR)
      code          -
      locals        :
        0x0000 - 0x0004 reg=0 this Lcom/jtn0123/audiowhisper/settingsui/Step;
  Virtual methods   -
    #0              : (in Lcom/jtn0123/audiowhisper/settingsui/Step;)
      name          : 'run'
      type          : '()V'
      access        : 0x0001 (PUBLIC)
      code          -
00a0: 7110 0000 0000 |0000: invoke-static {v0}, Lcom/jtn0123/audiowhisper/settingsui/Help;.go:(I)V // method@0000
00a6: 6e10 0100 0000 |0003: invoke-virtual {v0}, Landroidx/test/Thing;.x:()V // method@0001
  source_file_idx   : 3 (Step.kt)

Class #1            -
  Class descriptor  : 'Lcom/jtn0123/audiowhisper/settingsui/Help;'
  Access flags      : 0x0601 (PUBLIC INTERFACE ABSTRACT)
  Superclass        : 'Ljava/lang/Object;'
  Interfaces        -
  Static fields     -
  Instance fields   -
  Direct methods    -
    #0              : (in Lcom/jtn0123/audiowhisper/settingsui/Help;)
      name          : '<clinit>'
      type          : '()V'
      access        : 0x10008 (STATIC CONSTRUCTOR)
  Virtual methods   -
    #0              : (in Lcom/jtn0123/audiowhisper/settingsui/Help;)
      name          : 'ask'
      type          : '(J)Ljava/lang/String;'
      access        : 0x0401 (PUBLIC ABSTRACT)
"""


def read_class(data):
    """The names and flags a class file declares, read back with no help from the code under test."""
    assert data[:4] == b"\xca\xfe\xba\xbe"
    count, pos, pool = int.from_bytes(data[8:10], "big"), 10, {}
    for index in range(1, count):
        tag = data[pos]
        if tag == 1:
            size = int.from_bytes(data[pos + 1:pos + 3], "big")
            pool[index] = data[pos + 3:pos + 3 + size].decode("utf-8")
            pos += 3 + size
        else:
            pool[index] = ("class", int.from_bytes(data[pos + 1:pos + 3], "big"))
            pos += 3
    def u2(at):
        return int.from_bytes(data[at:at + 2], "big")

    def name(index):
        return pool[pool[index][1]] if index else ""

    out = {"access": u2(pos), "this": name(u2(pos + 2)), "super": name(u2(pos + 4))}
    faces, pos = u2(pos + 6), pos + 8
    out["interfaces"] = [name(u2(pos + 2 * i)) for i in range(faces)]
    pos += 2 * faces
    for kind in ("fields", "methods"):
        out[kind], pos = [], pos + 2
        for _ in range(u2(pos - 2)):
            out[kind].append((pool[u2(pos + 2)], pool[u2(pos + 4)], u2(pos)))
            pos += 8
    out["rest"] = data[pos:]
    return out


class ListingTest(unittest.TestCase):
    """What parse_dexdump reads from a listing, code lines included."""

    def setUp(self):
        self.step, self.help = fr.parse_dexdump(LISTING.splitlines())

    def test_reads_each_class_with_its_supertypes(self):
        self.assertEqual(self.step.name, "com.jtn0123.audiowhisper.settingsui.Step")
        self.assertEqual(self.step.access, 0x11)
        self.assertEqual(self.step.superclass, "dev.patrickgold.florisboard.Base")
        self.assertEqual(self.step.interfaces, ["java.lang.Runnable"])
        self.assertEqual(self.help.interfaces, [])

    def test_reads_fields_and_methods_with_their_dex_flags(self):
        self.assertEqual(self.step.fields, [("COUNT", "I", 0x19)])
        self.assertEqual(self.step.methods, [("<init>", "()V", 0x10001), ("run", "()V", 0x1)])
        self.assertEqual(self.help.methods, [("<clinit>", "()V", 0x10008), ("ask", "(J)Ljava/lang/String;", 0x401)])

    def test_refs_are_the_project_classes_its_lines_name(self):
        self.assertEqual(self.step.refs, {"com.jtn0123.audiowhisper.settingsui.Step",
                                          "com.jtn0123.audiowhisper.settingsui.Help",
                                          "dev.patrickgold.florisboard.Base"})


class StubTest(unittest.TestCase):
    """The class files the app's classes become."""

    def setUp(self):
        self.step, self.help = (read_class(fr.stub(c)) for c in fr.parse_dexdump(LISTING.splitlines()))

    def test_declares_the_class_and_its_supertypes(self):
        self.assertEqual(self.step["this"], "com/jtn0123/audiowhisper/settingsui/Step")
        self.assertEqual(self.step["super"], "dev/patrickgold/florisboard/Base")
        self.assertEqual(self.step["interfaces"], ["java/lang/Runnable"])
        self.assertEqual(self.step["access"], 0x11 | fr.SUPER)
        self.assertEqual(self.help["access"], 0x601, "an interface takes no ACC_SUPER")
        self.assertEqual(self.step["rest"], b"\x00\x00", "no class attributes follow")

    def test_methods_with_code_become_native_and_dex_only_flags_go(self):
        self.assertEqual(self.step["fields"], [("COUNT", "I", 0x19)])
        self.assertEqual(self.step["methods"], [("<init>", "()V", 0x101), ("run", "()V", 0x101)])

    def test_abstract_methods_stay_abstract_and_static_initialisers_go(self):
        self.assertEqual(self.help["methods"], [("ask", "(J)Ljava/lang/String;", 0x401)])

    def test_write_stubs_files_each_class_by_its_path(self):
        with tempfile.TemporaryDirectory() as folder:
            jar = Path(folder) / "stubs.jar"
            fr.write_stubs(fr.parse_dexdump(LISTING.splitlines()), jar)
            with zipfile.ZipFile(jar) as archive:
                self.assertEqual(sorted(archive.namelist()), ["com/jtn0123/audiowhisper/settingsui/Help.class",
                                                              "com/jtn0123/audiowhisper/settingsui/Step.class"])

    def test_modified_utf8(self):
        self.assertEqual(fr.mutf8("ab$1"), b"ab$1")
        self.assertEqual(fr.mutf8("\x00"), b"\xc0\x80")
        self.assertEqual(fr.mutf8("é"), "é".encode())
        self.assertEqual(fr.mutf8("\U0001F600"), b"\xed\xa0\xbd\xed\xb8\x80", "each surrogate takes three bytes")


class FollowedTest(unittest.TestCase):
    """Which test classes a fixture runs."""

    def classes(self, **refs):
        return {name: fr.DexClass(name, refs=set(targets)) for name, targets in refs.items()}

    def test_follows_references_from_the_entries_only(self):
        classes = self.classes(Runner={"A"}, A={"B", "Runner", "Gone"}, B=set(), Other={"A"})
        self.assertEqual(fr.followed(classes, ["Runner"]), {"Runner", "A", "B"})

    def test_never_enters_a_fenced_package(self):
        classes = self.classes(**{"r.Runner": {"r.A", "s.Replay"}, "r.A": set(), "s.Replay": {"r.B"}, "r.B": set()})
        self.assertEqual(fr.followed(classes, ["r.Runner"], {"s."}), {"r.Runner", "r.A"})

    def test_packages_are_those_of_the_entries(self):
        self.assertEqual(fr.packages(["renderer", "palette"]), {fr.PKG + "render."})
        self.assertEqual(fr.packages(["stores"]), {fr.PKG + "stores."})

    def test_an_entry_missing_from_the_test_apk_is_an_error(self):
        with self.assertRaises(SystemExit):
            fr.followed(self.classes(A=set()), ["Runner"])


class TraceTest(unittest.TestCase):
    """Reading TraceReferences' `--check` output."""

    KNOWN = {"a.B", "a.B$check it$1", "a.C"}

    def test_context_class_of_a_method_field_or_class(self):
        self.assertEqual(fr.context_class("void a.B.run(int, a.C)", self.KNOWN), "a.B")
        self.assertEqual(fr.context_class("int a.C.count", self.KNOWN), "a.C")
        self.assertEqual(fr.context_class("a.C", self.KNOWN), "a.C")

    def test_context_class_with_spaces_in_kotlin_names(self):
        self.assertEqual(fr.context_class("void a.B.check it works()", self.KNOWN), "a.B")
        self.assertEqual(fr.context_class("java.lang.Object a.B$check it$1.invoke()", self.KNOWN), "a.B$check it$1")
        self.assertEqual(fr.context_class("a.B$check it$1", self.KNOWN), "a.B$check it$1")

    def test_context_class_of_an_unknown_class_is_empty(self):
        self.assertEqual(fr.context_class("void x.Y.run()", self.KNOWN), "")

    def test_parse_trace_reads_each_miss_and_skips_the_rest(self):
        lines = ["Error: Missing method void d.E.name() (referenced from: void a.B.run(a.C))",
                 "Missing field int d.E.count (referenced from: a.C)",
                 "Missing class d.F (referenced from: int a.C.count)",
                 "Compilation failed", "\tat com.android.tools.r8.Thing(R8:1)"]
        self.assertEqual(fr.parse_trace(lines, self.KNOWN), {fr.Miss("method", "void d.E.name()", "a.B"),
                                                             fr.Miss("field", "int d.E.count", "a.C"),
                                                             fr.Miss("class", "d.F", "a.C")})


class MainTest(unittest.TestCase):
    """The report and exit status, with TraceReferences' result given."""

    ARGS = ["--fixture", "settings", "--app", "a", "--test", "t", "--lib", "l", "--r8", "r", "--dexdump", "d"]
    RUNNER = fr.FIXTURES["settings"][0]
    OTHER = fr.PKG + "icons.IconGoldenDump"

    def run_main(self, misses, *extra):
        tests = {self.RUNNER: fr.DexClass(self.RUNNER, refs={self.OTHER}), self.OTHER: fr.DexClass(self.OTHER),
                 "androidx.test.Lib": fr.DexClass("androidx.test.Lib")}
        out = io.StringIO()
        with mock.patch.object(fr, "trace", return_value=(misses, tests, 7)), contextlib.redirect_stdout(out):
            status = fr.main(self.ARGS + list(extra))
        return status, out.getvalue().splitlines()

    def test_a_miss_in_the_fixtures_tests_fails(self):
        status, lines = self.run_main({fr.Miss("method", "void d.E.name()", self.RUNNER),
                                       fr.Miss("class", "d.F", self.OTHER),
                                       fr.Miss("class", "d.G", "androidx.test.Lib")})
        self.assertEqual(status, 1)
        self.assertIn('"missing": 1, "missing_in_other_project_tests": 1, "missing_in_libraries": 1', lines[0])
        self.assertEqual(lines[1:], [f"missing method void d.E.name() <- {self.RUNNER}"])

    def test_another_fixtures_tests_count_only_when_it_is_in_the_build(self):
        status, lines = self.run_main({fr.Miss("class", "d.F", self.OTHER)}, "--fixture", "icons")
        self.assertEqual(status, 1)
        self.assertEqual(lines[1:], [f"missing class d.F <- {self.OTHER}"])

    def test_misses_elsewhere_pass_and_list_other_names_them(self):
        status, lines = self.run_main({fr.Miss("class", "d.F", self.OTHER)}, "--list-other")
        self.assertEqual(status, 0)
        self.assertEqual(lines[1:], [f"other class d.F <- {self.OTHER}"])


if __name__ == "__main__":
    unittest.main()
