#!/usr/bin/env python3
"""Composables that restate a design value the theme owns.

docs/ANDROID-UI.md defines the spacing scale, the corner-radius scale, the
colours, the cards and the divider; app/src/main/kotlin/components/
SpectraLayout.kt and SpectraTheme.kt spell them in Kotlin. A screen that writes
the number instead of the token drifts silently, and no review catches it by
eye.

The scale itself is not policed here. Changing a step is a design decision:
edit docs/ANDROID-UI.md and SpectraLayout.kt together.
"""

import re

from source_scan import SOURCES, app_kotlin, enclosing, report, run, strip_comments

TOKENS = {SOURCES / 'components/SpectraLayout.kt', SOURCES / 'components/SpectraTheme.kt'}
# Artwork with a fixed palette of its own ends the colour's line, or a line
# that opens a block or call around it, with this.
ARTWORK = 'design-tokens: artwork'

# A literal dp. `0.dp` is the absence of spacing, not a step, and stays literal.
DP = re.compile(r'(?<![\w.])(?!0\.dp)\d[\d.]*\.dp')


def dp_in_call(*names):
    """A rule that reports each call of `names` with a literal dp among its
    arguments, which may run onto later lines."""
    opening = re.compile(r'\b(?:' + '|'.join(names) + r')\(')

    def hits(code):
        text = '\n'.join(code)
        for match in opening.finditer(text):
            end, depth = match.end(), 1
            while depth and end < len(text):
                depth += (text[end] == '(') - (text[end] == ')')
                end += 1
            if DP.search(text[match.end():end]):
                yield text.count('\n', 0, match.start())
    return hits


def line_matching(pattern, unless=None, inside=None):
    """A rule that reports each line `pattern` finds, without `unless` among
    the lines that enclose it, or only with `inside` among them."""
    pattern = re.compile(pattern)

    def hits(code):
        for index, line in enumerate(code):
            if pattern.search(line) and not line.startswith('import '):
                around = list(enclosing(code, index))
                if not (unless and any(re.search(unless, opener) for opener in around)) \
                        and not (inside and not any(re.search(inside, opener) for opener in around)):
                    yield index
    return hits


# A call, not the declaration, of a composable that draws a card, which its
# name says.
CARD = r'^(?!.*\bfun ).*\b[A-Z]\w*(?:Card|RowGroup|RowSection|FormSection)\s*[({]'

# (title, remedy, rule) in the order they report.
RULES = [
    # A component's own radius is a named value beside it, not a number at the
    # call.
    ('Numeric corner radius outside SpectraLayout:',
     'use SpectraLayout.Radius (card/inner/control/sheet), or CircleShape',
     [dp_in_call('RoundedCornerShape'), line_matching(r'\bcornerRadius = \d')]),
    # A component's own geometry — a size, an offset, a touch target — is not
    # spacing and is not matched, nor is a spacer's `size`, which stands in for
    # an icon.
    ('Numeric spacing outside SpectraLayout:',
     'use SpectraLayout.Space (xxs/xs/s/m/l/xl) or a named SpectraLayout value',
     [dp_in_call('padding', 'PaddingValues', 'spacedBy', r'Spacer\(Modifier\.(?:height|width)')]),
    # A literal colour. The accent is the scheme's `primary`, so that it can
    # change in one place, and a colour that means something is semantic; both
    # have a light and a dark value, which a literal has not.
    ('Literal colour outside SpectraTheme:',
     'use MaterialTheme.colorScheme, SpectraColors.semantic or a CatalogColor',
     [line_matching(r'(?<!graphics\.)\bColor(?:\(0x|\.(?:Black|DarkGray|Gray|LightGray|White|Red|Green|Blue|Yellow'
                    r'|Cyan|Magenta)\b)')]),
    # Material's own cards, or one of ours inside another. A page is one step
    # of cards, and nothing inside a card is a card.
    ('Card that is not a SpectraCard, or is inside one:',
     'use SpectraCard for a card, Modifier.spectraInsetFill() for a surface inside one',
     [line_matching(r'(?<!\w)(?:Card|ElevatedCard|OutlinedCard)\('), line_matching(CARD, inside=CARD)]),
    # A menu's divider is Material's; every other weighs the same.
    ('Divider that is not a SpectraDivider:',
     'use SpectraDivider',
     [line_matching(r'\b(?:Horizontal|Vertical)Divider\(', unless=r'\bDropdownMenu\(')]),
]


def is_artwork(lines, index):
    return any(ARTWORK in line for line in [lines[index], *enclosing(lines, index)])


def scan():
    views = [(path, path.read_text()) for path in app_kotlin() if path not in TOKENS]
    findings, count = [], 0
    for title, remedy, rules in RULES:
        hits = []
        for path, text in views:
            lines, code = text.split('\n'), strip_comments(text).split('\n')
            hits += [f'  {path}:{index + 1}:{lines[index]}'
                     for index in sorted({index for rule in rules for index in rule(code)})
                     if not is_artwork(lines, index)]
        if hits:
            findings += ['', title, *hits, f'  -> {remedy}']
            count += len(hits)
    return report(findings, f'{count} design token violation(s)')


if __name__ == '__main__':
    run(scan, reads_core=False)
