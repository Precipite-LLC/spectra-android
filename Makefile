SHELL := /bin/bash

# The app links core-android/, the package spectra-core's `make android`
# builds, copied here by hand. Nothing here builds core or assumes where its
# checkout is: what reads core's source, its icon library or the shared string
# tables takes SPECTRA, a spectra-core checkout, absolute or relative to this
# repository's root.
export SPECTRA

GRADLE := ./gradlew --console=plain

.PHONY: lint test test-device build release install icons strings

# ── Verification ────────────────────────────────────────────────────
# Three targets, each run by name: lint, test and test-device. AGENTS.md
# says which a change needs. test-device needs one emulator or device that
# adb sees, with a screen lock set: the secret store keeps secrets only on a
# device with one.

# Source scans: nothing core exports may go unused, a screen may not spell a
# chain's name, an amount's precision or a design value itself, and every
# sentence looked up must be in the tables. They read source and compile
# nothing.
SOURCE_SCANS := scripts/unreachable-exports.py scripts/kotlin-shell-literals.py \
	scripts/check-design-tokens.py scripts/missing-strings.py

lint:
	@test -n "$(SPECTRA)" || { echo "error: lint reads core's source and icons: make lint SPECTRA=<spectra-core checkout>" >&2; exit 2; }
	python3 -B scripts/test-source-scan.py
	@set -e; for scan in $(SOURCE_SCANS); do echo "$$scan"; python3 -B $$scan; done
	scripts/export-android-icons.sh --check
	$(GRADLE) :app:lintDebug

test:
	$(GRADLE) :app:testDebugUnitTest

test-device:
	$(GRADLE) :app:connectedDebugAndroidTest

# ── Builds ──────────────────────────────────────────────────────────
build:
	$(GRADLE) :app:assembleDebug

# A release build refuses a dev core package: copy one built with
# `make android PROFILE=release`.
release:
	$(GRADLE) :app:assembleRelease

install:
	$(GRADLE) :app:installDebug

# ── Assets ──────────────────────────────────────────────────────────
icons:
	@test -n "$(SPECTRA)" || { echo "error: the icons are core's: make icons SPECTRA=<spectra-core checkout>" >&2; exit 2; }
	scripts/export-android-icons.sh

strings:
	@test -n "$(SPECTRA)" || { echo "error: the string tables are spectra-core's: make strings SPECTRA=<spectra-core checkout>" >&2; exit 2; }
	scripts/export-android-strings.sh
