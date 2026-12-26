"""What the source scans share: which files they read, what in a file is code
or a call, and how a scan reports.

Each scan is a script beside this one, run from any directory by
`python3 -B scripts/<scan>.py`. It prints its findings and a count, and exits
non-zero when it found anything, so it can gate.
"""

import os
import pathlib
import re
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent

# The app's Kotlin. Its tests have source sets of their own, and the generated
# bindings are in core-android/.
SOURCES = pathlib.Path('app/src/main/kotlin')

# The core repository: the checkout SPECTRA names, absolute or, like every path
# here, relative to the repository root, where `run` puts the scans. Nothing
# assumes where it is, so a scan without it refuses to run.
CORE = pathlib.Path(os.environ['SPECTRA']) if os.environ.get('SPECTRA') else None


def run(scan, reads_core=True):
    """Run `scan` from the repository root and exit with its status. A scan
    that reads core refuses to run without a checkout to read."""
    os.chdir(ROOT)
    if reads_core and (CORE is None or not (CORE / 'core/Cargo.toml').is_file()):
        print(f'error: this scan reads core: set SPECTRA to a spectra-core checkout'
              f'{"" if CORE is None else f" ({CORE} is not one)"}', file=sys.stderr)
        sys.exit(2)
    sys.exit(scan())


def report(findings, summary):
    """Print each finding, then the summary; the scan's exit status."""
    for line in findings:
        print(line)
    print(f'\n  {summary}')
    return 1 if findings else 0


def hand_written(root, suffix):
    """Tracked or new files under `root`, excluding ignored generated output.

    Git lists from inside `root`, so a directory in the core checkout lists
    that repository's files.
    """
    root = pathlib.Path(root)
    listed = subprocess.run(
        ['git', '-C', str(root), 'ls-files', '-z', '--cached', '--others', '--exclude-standard'],
        check=True, capture_output=True, text=True).stdout.split('\0')
    return [root / p for p in sorted(listed) if p.endswith(suffix) and (root / p).exists()]


def app_kotlin():
    """The app's Kotlin outside its tests."""
    return hand_written(SOURCES, '.kt')


def camel(name):
    """The Kotlin spelling UniFFI gives a Rust `snake_case` name."""
    head, *rest = name.split('_')
    return head + ''.join(part[:1].upper() + part[1:] for part in rest)


# A string or character literal, which may hold `//` or `/*`, or a comment.
LITERAL_OR_COMMENT = re.compile(
    r'"""(?s:.*?)"""|"(?:[^"\\\n]|\\.)*"|\'(?:[^\'\\\n]|\\.)+\'|//[^\n]*|/\*(?s:.*?)\*/')


def strip_comments(text):
    """Kotlin without its comments, every line still on its own number."""
    return LITERAL_OR_COMMENT.sub(
        lambda m: '\n' * m.group().count('\n') if m.group().startswith('/') else m.group(), text)


def calls_only(text):
    """Kotlin with what only looks like a call removed.

    Comments, imports and the name a declaration introduces are not evidence
    of a call: a Kotlin helper may share the name of an unused Rust export.
    """
    text = re.sub(r'(?m)^import .*$', '', strip_comments(text))
    return re.sub(r'\bfun (<[^>]*> )?([\w<>?, ]+\.)?\w+', 'fun __declaration__', text)


def enclosing(lines, index):
    """The lines that open the blocks and calls holding line `index`,
    innermost first, read from the indentation."""
    def depth(line):
        return len(line) - len(line.lstrip())

    held, closes = depth(lines[index]), False
    for line in reversed(lines[:index]):
        # A line that closes one call as it opens a block, `) {`, belongs to
        # the line at its own depth that opened the call.
        if line.strip() and (depth(line) < held or closes and depth(line) == held):
            held, closes = depth(line), line.lstrip()[0] in ')}'
            yield line
