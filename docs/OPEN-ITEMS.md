# Open items

App work that remains. Delete an item once it is done. Core's remaining work is
in spectra-core's
[`docs/OPEN-ITEMS.md`](https://github.com/Precipite-LLC/spectra-core/blob/main/docs/OPEN-ITEMS.md),
and Rule 0 and
[Funds and keys](https://github.com/Precipite-LLC/spectra-core/blob/main/AGENTS.md#funds-and-keys)
in spectra-core's `AGENTS.md` apply to all of it.

## Tests and checks

- [ ] **Port spectra-apple's remaining test suites.** Its suites for the app
  state, send preview, payment memo, signing prompt, secret reveal, dapp
  browser, Monero scan, diagnostics, store status, Tor and receive flow have
  no Kotlin counterparts yet. `withIsolatedAppState` gives an instrumented
  test an `AppState` on a store of its own.
- [ ] **Test on a physical device.** The app has run on the arm64 emulator
  only. StrongBox, a physical device's biometrics and the camera scanner are
  untested on hardware.

## Release

- [ ] **Set up release signing and distribution.** There is no release
  signing configuration, and `make release` has not been run against a
  release core package.
