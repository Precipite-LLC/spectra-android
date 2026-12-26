#!/usr/bin/env python3
"""Per-chain facts and protocol precision written into the app.

The export scan looks outward from Rust, so it cannot see the app deciding
something by naming a chain. This reads the app, not core.

  * A string literal that is exactly a chain's catalog name or id
    (`"Ethereum"`, `"bitcoin"`) is a chain chosen by spelling. Ask the
    registry for the fact that made it that chain.
  * A fixed digit count, `%.Nf` or a formatter's `maximumFractionDigits = N`,
    renders an amount at a precision core did not pick. Amounts and fees go
    through `AmountPresentation`, which takes their precision from core. A
    percentage (`%.1f%%`, `getPercentInstance`) is not an amount and is
    allowed.

Tests and generated bindings are out of scope; comments are not code.
"""

import re
import tomllib

from source_scan import CORE, app_kotlin, enclosing, report, run, strip_comments

FIXED = re.compile(r'%\.\d+f(?!%%)|\b(?:minimum|maximum)FractionDigits = \d')


def scan():
    chains = tomllib.loads((CORE / 'core/data/chains.toml').read_text())['chains']
    words = {chain['name'] for chain in chains} | {chain['id'] for chain in chains}
    named = re.compile('"(' + '|'.join(re.escape(word) for word in sorted(words)) + ')"')

    findings = []
    for path in app_kotlin():
        lines = strip_comments(path.read_text()).split('\n')
        for index, line in enumerate(lines):
            for word in named.findall(line):
                findings.append(f'  {path}:{index + 1}  chain named by spelling: "{word}"')
            if FIXED.search(line) and not any('getPercentInstance' in opener for opener in enclosing(lines, index)):
                findings.append(f'  {path}:{index + 1}  fixed precision: {line.strip()}')
    return report(findings, f'{len(findings)} chain literal(s) or fixed precision format(s) in the app')


if __name__ == '__main__':
    run(scan)
