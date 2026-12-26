#!/usr/bin/env python3
"""Regression checks for what the source scans share."""

import contextlib
import io
from pathlib import Path
import unittest

from source_scan import ROOT, SOURCES, app_kotlin, calls_only, camel, enclosing, report, strip_comments


class AppKotlinTests(unittest.TestCase):
    def test_lists_the_app_without_its_tests_or_generated_bindings(self):
        with contextlib.chdir(ROOT):
            paths = app_kotlin()
        self.assertIn(SOURCES / 'app/WalletServiceBridge.kt', paths)
        self.assertFalse([path for path in paths if not path.is_relative_to(SOURCES)])
        self.assertEqual(paths, sorted(paths))


class CodeTextTests(unittest.TestCase):
    def test_camel_follows_uniffi(self):
        self.assertEqual(camel('core_wallet_state'), 'coreWalletState')
        self.assertEqual(camel('new'), 'new')

    def test_comments_are_not_code(self):
        text = 'a()\n  // b()\n/** c()\n * d()\n */ e()\nval x = 1 // f()\n'
        stripped = strip_comments(text)
        for gone in ('b()', 'c()', 'd()', 'f()'):
            self.assertNotIn(gone, stripped)
        for kept in ('a()', 'e()', 'val x = 1'):
            self.assertIn(kept, stripped)
        self.assertEqual(stripped.count('\n'), text.count('\n'), 'a line keeps its number')

    def test_a_literal_that_looks_like_a_comment_is_code(self):
        for text in ('open("https://node") // gone', 'share("image/*"); next("*/") // gone',
                     'split(\'"\'); go("//") // gone', '"""a "quoted" // line\n/* two"""; go() // gone'):
            with self.subTest(text=text):
                self.assertEqual(strip_comments(text), text.removesuffix('// gone'))

    def test_declarations_and_imports_are_not_calls(self):
        kotlin = calls_only('import uniffi.spectra_core.load\nsuspend fun refresh() { reload() }\n'
                            'fun <T> List<T>.pick() = first()\nfun AppState.open() { load() }\n')
        for gone in ('uniffi', 'refresh', 'pick', 'open'):
            self.assertNotIn(gone, kotlin)
        for kept in ('reload()', 'first()', 'load()'):
            self.assertIn(kept, kotlin)


class EnclosingTests(unittest.TestCase):
    def openers(self, text, line):
        lines = text.split('\n')
        return [opener.strip() for opener in enclosing(lines, lines.index(line))]

    def test_names_every_block_around_a_line_and_none_beside_it(self):
        text = 'fun page() {\n    Before {\n    }\n    Card {\n        Row {\n            Text()\n        }\n    }\n}'
        self.assertEqual(self.openers(text, '            Text()'), ['Row {', 'Card {', 'fun page() {'])

    def test_a_call_over_several_lines_opens_its_block(self):
        text = 'Menu(\n    expanded = true,\n) {\n    Divider()\n}'
        self.assertEqual(self.openers(text, '    Divider()'), [') {', 'Menu('])


class ReportTests(unittest.TestCase):
    def report(self, findings):
        output = io.StringIO()
        with contextlib.redirect_stdout(output):
            status = report(findings, f'{len(findings)} finding(s)')
        return status, output.getvalue()

    def test_findings_fail_the_scan(self):
        self.assertEqual(self.report(['  a', '  b']), (1, '  a\n  b\n\n  2 finding(s)\n'))

    def test_nothing_found_passes(self):
        self.assertEqual(self.report([]), (0, '\n  0 finding(s)\n'))


if __name__ == '__main__':
    unittest.main()
