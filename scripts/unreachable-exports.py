#!/usr/bin/env python3
"""Exports the app does not reach.

An FFI export nothing across the boundary calls still costs: it is generated
into the bindings, it has to keep compiling, and it reads as API. This lists
the ones whose camelCase name no production Kotlin calls or refers to
(`::name`). The CLI does not count: it links core as Rust and calls a plain
`pub fn`. Tests do not count either: an export only a test calls is a fixture,
and it reads as API to everyone else.

A call inside a `WalletServiceBridge` method counts only while that method is
itself called: a wrapper nothing calls still names its export.
"""

import re

from source_scan import CORE, SOURCES, app_kotlin, calls_only, camel, hand_written, report, run, strip_comments

EXPORTED_FN = re.compile(r'#\[uniffi::export[^\]]*\]\s*\npub(?:\([^)]*\))? (?:async )?fn (\w+)')
EXPORTED_IMPL = re.compile(r'#\[uniffi::export[^\]]*\]\s*\nimpl [^\{]*\{(.*?)\n\}', re.S)
METHOD = re.compile(r'\n    pub(?:\([^)]*\))? (?:async )?fn (\w+)')

BRIDGE = SOURCES / 'app/WalletServiceBridge.kt'
# A member function of the bridge, from its `fun` to the next one's.
MEMBER = re.compile(r'\n(?=    (?:\w+ )*fun (\w+))')

# `new` is a constructor UniFFI needs. `shielded_state_directory` names what
# iOS leaves out of a device backup: this app is never backed up or moved to
# another device (`allowBackup="false"` and the data extraction rules).
ALLOWED = {'new', 'shielded_state_directory'}


def exports():
    """(name, file under core/src, is a method) for every export."""
    found = []
    for path in hand_written(CORE / 'core/src', '.rs'):
        text, where = path.read_text(), str(path.relative_to(CORE / 'core/src'))
        found.extend((name, where, False) for name in EXPORTED_FN.findall(text))
        found.extend((name, where, True) for impl in EXPORTED_IMPL.findall(text) for name in METHOD.findall(impl))
    return found


def reached(name, text, is_method=False):
    """A method is called on its object, so its call has a receiver: a bare
    name could match a different function with the same spelling."""
    receiver = r'\.' if is_method else r'\b'
    return re.search(rf'{receiver}{name}\s*\(|::{name}\b', text) is not None


def kotlin_calls():
    """Production Kotlin with the bridge's uncalled wrappers left out."""
    elsewhere = calls_only('\n'.join(path.read_text() for path in app_kotlin() if path != BRIDGE))
    bridge = strip_comments(BRIDGE.read_text())
    head, *members = MEMBER.split(bridge)
    body = {name: calls_only(text) for name, text in zip(members[::2], members[1::2])}

    # A wrapper is live while something live calls it: the rest of the app, or
    # the body of another live wrapper. Remove the dead until nothing changes.
    live = set(body)
    while dead := {name for name in live
                   if not reached(name, elsewhere, is_method=True)
                   and not any(reached(name, body[other]) for other in live if other != name)}:
        live -= dead
    return '\n'.join([elsewhere, calls_only(head)] + [body[name] for name in sorted(live)])


def scan():
    kotlin = kotlin_calls()
    dead = sorted((name, where) for name, where, is_method in exports()
                  if name not in ALLOWED and not reached(camel(name), kotlin, is_method))
    return report([f'  {name:<46} {where}' for name, where in dead],
                  f'{len(dead)} unreachable export(s)')


if __name__ == '__main__':
    run(scan)
