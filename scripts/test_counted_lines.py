"""Unit tests for scripts/counted_lines.py, the counted-line rule of the 500-line file limit: in
Kotlin and Java, as scripts/jvm-ledger.py counts them, and in Rust, as scripts/rust-line-limit.py
does.

Run with: python3 -I -B -m unittest discover -s scripts -p test_counted_lines.py
"""
from pathlib import Path
import sys
import unittest

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent))
import counted_lines as cl


class KotlinTest(unittest.TestCase):
    def count(self, source):
        return cl.count_code_lines(source)

    def test_blank_and_whitespace_lines_do_not_count(self):
        self.assertEqual(self.count(""), 0)
        self.assertEqual(self.count("   \n\t\n  \t "), 0)

    def test_line_comment_does_not_count(self):
        self.assertEqual(self.count("// hi\n    // there"), 0)

    def test_code_before_a_line_comment_counts(self):
        self.assertEqual(self.count("val x = 1 // note"), 1)

    def test_one_line_block_comment_does_not_count(self):
        self.assertEqual(self.count("/* a */"), 0)

    def test_code_after_a_block_comment_counts(self):
        self.assertEqual(self.count("/* a */ x"), 1)

    def test_block_comment_spanning_lines_counts_only_its_code(self):
        self.assertEqual(self.count("x /* a\nb */\nc"), 2)

    def test_kdoc_does_not_count(self):
        self.assertEqual(self.count("/**\n * doc\n */\nfun f()"), 1)

    def test_nested_block_comment_stays_open_until_the_outer_one_closes(self):
        self.assertEqual(self.count("/* a /* b */ still\n c */ d"), 1)
        self.assertEqual(self.count("/* a /* b */\nc\n*/\nd"), 1)

    def test_slash_star_slash_does_not_close_a_block_comment(self):
        self.assertEqual(self.count("/*/ x */ y"), 1)

    def test_unterminated_block_comment_runs_to_end_of_file(self):
        self.assertEqual(self.count("/* x\ny\nz"), 0)

    def test_comment_markers_in_a_string_are_code(self):
        self.assertEqual(self.count('val u = "http://x"'), 1)
        self.assertEqual(self.count('val s = "/*"\nval t = 1'), 2)

    def test_escaped_quote_keeps_the_string_open(self):
        self.assertEqual(self.count('val s = "a\\"//b"\n// c'), 1)

    def test_escaped_backslash_closes_the_string(self):
        self.assertEqual(self.count('val s = "\\\\"\nval t = 1'), 2)

    def test_empty_string_is_code(self):
        self.assertEqual(self.count('val e = ""'), 1)

    def test_raw_string_contents_are_code_even_when_comment_like(self):
        self.assertEqual(self.count('val r = """\n  // not\n  /* nor */\n"""'), 4)

    def test_blank_line_inside_a_raw_string_does_not_count(self):
        self.assertEqual(self.count('val r = """\n\n"""'), 2)

    def test_raw_string_quotes_inside_and_an_extra_closing_quote(self):
        self.assertEqual(self.count('val r = """say "hi" now"""'), 1)
        self.assertEqual(self.count('val r = """x""""\nval y = 2'), 2)

    def test_raw_string_with_a_triple_quote_run_closes_at_the_last_three(self):
        self.assertEqual(self.count('val r = """a""""""\n// c'), 1)

    def test_comment_marker_inside_a_template_string_is_code(self):
        self.assertEqual(self.count('val s = "${ "//" } b"\n// c'), 1)

    def test_closing_brace_inside_a_nested_string_does_not_end_the_template(self):
        self.assertEqual(self.count('val s = "${ "}" }"\nval t = 2'), 2)

    def test_braces_inside_a_template_are_balanced(self):
        self.assertEqual(self.count('val s = "${ if (x) { 1 } else { 2 } }"\nval n = 1'), 2)

    def test_block_comment_inside_a_template_expression(self):
        self.assertEqual(self.count('val s = "${ /* } */ 1 }"'), 1)

    def test_quote_inside_a_block_comment_does_not_start_a_string(self):
        self.assertEqual(self.count('/* " */ x\nval s = "y"'), 2)

    def test_char_literals_hold_quote_slash_and_star(self):
        self.assertEqual(self.count("val c = '\"'\nval d = 1"), 2)
        self.assertEqual(self.count("val s = '/' // c"), 1)
        self.assertEqual(self.count("val s = '*'"), 1)

    def test_char_escapes(self):
        self.assertEqual(self.count("val c = '\\n'\nval d = '\\u0041'"), 2)
        self.assertEqual(self.count("val c = '\\''\nval d = 1"), 2)

    def test_brace_only_line_counts(self):
        self.assertEqual(self.count("}"), 1)

    def test_byte_order_mark_and_crlf_are_whitespace(self):
        self.assertEqual(self.count("\ufeff\n\ufeffx"), 1)
        self.assertEqual(self.count("a\r\n\r\n// b\r\n"), 1)

    def test_code_flags_gives_one_flag_per_line(self):
        self.assertEqual(cl.code_flags("a\n\n// b\n/* c\n*/\nd"), [True, False, False, False, False, True])

    def test_block_comment_inside_a_string_is_not_a_block_comment(self):
        self.assertEqual(self.count('val s = "/* not"\n*/ x'), 2)


class RustTest(unittest.TestCase):
    def count(self, source):
        return cl.count_code_lines(source, cl.RUST)

    def test_comments_and_doc_comments_do_not_count(self):
        self.assertEqual(self.count("// a\n/// b\n//! c\n/** d */\n/*! e */\nfn f() {}"), 1)

    def test_code_before_a_comment_counts(self):
        self.assertEqual(self.count("let x = 1; // note\nlet y = 2; /* note */"), 2)

    def test_nested_block_comment_stays_open_until_the_outer_one_closes(self):
        self.assertEqual(self.count("/* a /* b */\nc\n*/\nd"), 1)

    def test_comment_markers_in_a_string_are_code(self):
        self.assertEqual(self.count('let u = "http://x";'), 1)
        self.assertEqual(self.count('let s = "/*";\nlet t = 1;'), 2)

    def test_a_string_spans_lines_and_its_comment_like_line_is_code(self):
        self.assertEqual(self.count('let s = "\n// inside\n/* inside\n";\nlet t = 1;'), 5)

    def test_blank_line_inside_a_string_does_not_count(self):
        self.assertEqual(self.count('let s = "a\n\nb";'), 2)

    def test_escaped_quote_and_backslash_in_a_string(self):
        self.assertEqual(self.count('let s = "a\\"//b";\n// c'), 1)
        self.assertEqual(self.count('let s = "\\\\";\n// c\nlet t = 1;'), 2)

    def test_line_continuation_keeps_the_string_open(self):
        self.assertEqual(self.count('let s = "a \\\n  // b";\n// c'), 2)

    def test_a_template_is_only_text(self):
        self.assertEqual(self.count('let s = "${";\nlet t = "}";\n// c'), 2)

    def test_raw_string_takes_a_backslash_as_text(self):
        self.assertEqual(self.count('let p = r"\\";\n// c'), 1)

    def test_raw_string_closes_only_with_its_own_hashes(self):
        self.assertEqual(self.count('let s = r#"a "quoted" // b"#;\n// c'), 1)
        self.assertEqual(self.count('let s = r##"a "# /* still"##;\n// c\nlet t = 1;'), 2)

    def test_raw_string_spans_lines(self):
        self.assertEqual(self.count('let s = r#"\n/* not\n\n// nor\n"#;\nlet t = 1;'), 5)

    def test_byte_and_c_raw_strings(self):
        self.assertEqual(self.count('let b = br"//";\nlet c = cr#"/*"#;\n// d'), 2)

    def test_raw_identifier_is_not_a_string(self):
        self.assertEqual(self.count('let r#type = "/*";\nlet x = 1;\n// c'), 2)
        self.assertEqual(self.count('let r = 1; // c\nlet x = 2;'), 2)

    def test_char_literals_hold_quote_slash_and_star(self):
        self.assertEqual(self.count("let c = '\"';\nlet d = 1;"), 2)
        self.assertEqual(self.count("let s = '/'; // c\nlet t = '*';"), 2)
        self.assertEqual(self.count("let b = b'\"';\nlet d = 1;"), 2)

    def test_char_escapes(self):
        self.assertEqual(self.count("let q = '\\'';\nlet s = \"//\";"), 2)
        self.assertEqual(self.count("let b = '\\\\';\nlet s = \"/*\";\nlet t = 1;"), 3)
        self.assertEqual(self.count("let e = '\\u{1F600}';\nlet s = \"/*\";\nlet t = 1;"), 3)

    def test_lifetimes_and_labels_open_nothing(self):
        source = "fn f<'a, 'b>(s: &'a str) -> &'a str { s }\nlet q = \"'\";\n// c\nlet x = 1;"
        self.assertEqual(self.count(source), 3)
        self.assertEqual(self.count("'outer: loop { break 'outer; }\nlet s = \"/*\";\nlet t = 1;"), 3)
        self.assertEqual(self.count("impl<'a> X<'a> {}\nlet c = 'x';\n// d"), 2)

    def test_code_flags_gives_one_flag_per_line(self):
        self.assertEqual(cl.code_flags('a\n"\n\n"\n// b\nd', cl.RUST), [True, True, False, True, False, True])

    def test_unknown_language_is_an_error(self):
        with self.assertRaises(ValueError):
            cl.code_flags("x", "go")


if __name__ == "__main__":
    unittest.main()
