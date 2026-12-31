# Changelog

## Unreleased

- MY PHOTOS opens a grid of all photos and videos, with multi-select and permanent delete (asks first, no PIN).
  Uses `WRITE_EXTERNAL_STORAGE` and legacy storage so it can delete the camera app's files.
- YouTube Music: a parent-mode switch (off by default) that allows it in the lock and adds a MUSIC button. It is no
  longer in the default disable list.
- Fix: holding the power button could only force a restart, because the lock hid the power menu. The power menu is
  now allowed, so the phone can be turned off.
- The camera no longer opens by itself. `AUTO_CAMERA_SECONDS` now defaults to `0` (never); set it above 0 for the
  old behavior.
- Parent mode stays on the Micamera home after the PIN, with a PHONE SETTINGS button, instead of jumping to Settings.
- Fix: the parent exit released the lock in an order that made Android close the Micamera home (the jump to Settings
  hid it). It now releases its own task before emptying the allowlist.
- Checked on an Android 15 emulator inside the lock: grid, deleting two of three test photos, the parent exit with the
  camera open behind it, and the YouTube Music switch both ways. On the ZTE (Android 10), the pre-repo build with the
  same features was checked by hand, including turning the phone off from the power menu.
- README: quick start at the top, tighter wording, and a gallery of real screenshots from the ZTE Z5157V
  (home, viewer, video player with the frame blurred, editor, LocalSend). First-run PIN and parent mode stay
  emulator shots. Screenshots are 360 px wide or less, 256-color PNGs (about 340 KB total).

## 0.1.1 (2026-11-30)

- Fix: pressing Home in parent mode re-locked the phone before RESUME was tapped (a new HomeActivity re-applied
  the lock task allowlist and `lockTaskMode="if_whitelisted"` locked it). Policies are now only applied when not paused.
- Fix: `lockdown.sh` waits 15 s (`SETTLE_SECONDS`) after disabling apps. Rebooting right away lost the last few
  disables, because Android saves package states on a delay. `verify.sh` caught it on an Android 15 emulator.
- Verified the parent-exit fix end to end on an Android 15 emulator. README's tested table is updated.
- Tests: offline checks that these two fixes stay in place.

## 0.1.0 (2026-11-30)

First public-ready version, generalized from a setup built for one phone (ZTE Z5157V, Android 10).

- Kiosk: Micamera is device owner and runs lock task mode, allowing only itself, the camera app, LocalSend,
  and any configured extras. Status bar, keyguard, recents, and power menu are blocked, plus safe boot,
  new users, and unknown-source installs.
- Camera auto-detected from the standard camera intents, with a `CAMERA_PACKAGE` override.
- Parent PIN chosen at setup (`scripts/set-pin.sh`) or on first launch, stored as a salted PBKDF2-SHA256
  hash, with a 30 s lockout after 5 wrong tries. No PIN in the source.
- Parent exit now ends lock task mode for every task (clears the allowlist) rather than only the home task,
  so Settings opens even when the camera or LocalSend task was in the lock.
- Built-in photo/video viewer with 1×/½×/¼× playback, photo editor (crop, rotate, filters, adjustments,
  saved as a copy), and SEND via LocalSend (optional, hidden when disabled).
- Setup scripts with `-s SERIAL` on every adb call. They refuse to guess between several devices, and
  lockdown/undo always need an explicit serial: `inspect`, `build-disable-list` (read-only), `get-localsend`
  (picks the APK by ABI and verifies GitHub's SHA-256), `lockdown`, `set-pin`, `verify`, and `undo`.
- Disable list built per phone: installed Google apps from a default list, other photo/video viewers, and
  configured vendor apps, never touching the protected list. Every disable is logged for undo.
- All settings in `config.sh`.
- `AGENTS.md` playbook for AI coding agents, offline checks (`scripts/check.sh`), and a CI workflow in `docs/ci-workflow.yml`.
