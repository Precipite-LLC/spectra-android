# Scripts

The tools behind the Makefile. Core's own tools are in spectra-core's
[`scripts/`](https://github.com/Precipite-LLC/spectra-core/blob/main/scripts/README.md),
among them `build-android-package.sh`, which builds the package the app links.

| File | Purpose |
|---|---|
| `export-android-icons.sh` | Syncs core's icons from the spectra-core checkout `SPECTRA` names: the crypto and chain libraries into `app/src/main/assets/crypto/` and `app/src/main/assets/chain/`, copying a new or changed SVG and removing one whose source is gone, and the launcher icon's layers through `launcher-icon.py`. Refuses a checkout without SVGs in `icons/crypto/`, `icons/chain/` or `icons/appicon/`. `make icons SPECTRA=<spectra-core>` runs it. With `--check` it writes nothing and fails, naming each file, when the crypto or chain icons or the launcher icon's layers are not what it would write; `make lint` runs that. |
| `launcher-icon.py` | Writes the launcher icon's layers from spectra-core's `icons/appicon/`: the background colour and the foreground from `SpectraLogo-Light.svg`, the monochrome layer from `SpectraLogo-Tinted.svg`, with the 1024-unit source on the 72 dp the launcher shows. Refuses a source that is not a 1024-unit square of the full tile and filled paths, and writes a file only when it changes. `export-android-icons.sh` runs it. `--check` writes nothing and fails naming each layer that differs. |
| `export-android-strings.sh` | Syncs the string tables both apps share from spectra-core's `strings/`, in the checkout `SPECTRA` names, into `app/src/main/assets/strings/`: copies a new or changed `RuntimeStrings` table, removes one whose source is gone, leaves the app's own `AndroidStrings` tables alone, and refuses a checkout with no tables. `make strings SPECTRA=<spectra-core>` runs it. |
| `unreachable-exports.py` | Finds the functions core exports that no production Kotlin calls or refers to. Reads core in the checkout `SPECTRA` names. It matches names rather than resolving receiver types, so an unrelated method with the same name can hide an unused export. |
| `kotlin-shell-literals.py` | Finds chain names and amount precision spelled in Kotlin, where they should come from core: a string that is exactly a chain's name or id in the `SPECTRA` checkout's catalog, and a fixed number of decimals on anything but a percentage. |
| `check-design-tokens.py` | Finds corner radii, spacing, colours, cards and dividers that bypass the tokens in [ANDROID-UI.md](../docs/ANDROID-UI.md). Artwork with its own palette ends its line, or the line that opens the block or call around it, with `// design-tokens: artwork`. |
| `missing-strings.py` | Finds the sentences the app looks up that a language lacks: every literal key passed to `AppLocalization.string`, `format` or `formatCount` must be in each of the three languages in `app/src/main/assets/strings/`, the shared `RuntimeStrings` table and the app's own `AndroidStrings` table read as one. Keys built at run time cannot be read. It also finds an `AndroidStrings` key the shared table has too, and one a language lacks. Prints each finding and exits non-zero when it found any. `make lint` runs it. |
| `source_scan.py` | What the three source scans above share: the app's Kotlin files, code without its comments, call text without imports and declarations, the lines that enclose a line, and the report and exit status. |
| `test-source-scan.py` | Tests those shared helpers. |

Each scan is run as `python3 -B scripts/<scan>.py` from any directory, compiles
nothing, prints its findings and a count, and exits non-zero when it found
anything. The two that read core refuse to run without `SPECTRA`. `make lint`
runs `test-source-scan.py` and every scan.
