# Micamera

Turn an old Android phone into a locked-down camera for a kid or teenager. It boots straight into
Micamera and can't leave it: no browser, app store, settings, or notification shade. Inside the lock there's
a neon home screen, a photo and video gallery, a photo editor, and a SEND button that beams photos to
another device over Wi-Fi with [LocalSend](https://localsend.org). A parent PIN unlocks it.

**Quick start**
- You need: an Android 10+ phone, a Mac or Linux computer with the Android SDK and JDK 17, a USB cable, and an AI coding agent (Claude Code, Codex, Cursor, ...).
- First do the on-phone steps in [Before you start](#before-you-start-things-only-a-human-can-do): back up, enable USB debugging, remove accounts and the screen lock.
- Open your agent in this folder and tell it: **"Read AGENTS.md and set up the phone I've plugged in as a Micamera."**
- The agent inspects the phone, asks before changing anything, then builds, locks, reboots, and verifies. `scripts/undo.sh` reverses it all.

The repo is written for an AI agent to drive over `adb`, with you doing the few steps that need the
phone's screen. You can also follow [AGENTS.md](AGENTS.md) by hand.

| Home | My Photos | Video player | Editor | Send |
| --- | --- | --- | --- | --- |
| ![Home](docs/screenshots/home.png) | ![Photo viewer](docs/screenshots/viewer.png) | ![Video player](docs/screenshots/video.png) | ![Editor](docs/screenshots/editor.png) | ![LocalSend](docs/screenshots/send-localsend.png) |

Screenshots from the ZTE Z5157V (Android 10), running the pre-repo build with the same UI. The video frame
is blurred for privacy; the player controls are untouched.

| First-run PIN | Parent mode |
| --- | --- |
| ![First-run PIN](docs/screenshots/first-run-pin.png) | ![Parent mode](docs/screenshots/parent-mode.png) |

These two are from the Android emulator: the first-run PIN screen is new in this repo, and there's no
clean phone screenshot of parent mode. The parent mode shot predates the YOUTUBE MUSIC and PHONE SETTINGS buttons.

## What you get

- **Kiosk lock.** Micamera becomes the phone's *device owner* and uses Android's lock task mode. Only
  Micamera, the camera app, LocalSend, and YouTube Music (if a parent turns it on) can run. Recents, the
  status bar, and the keyguard are disabled, safe boot and new users are blocked, and the lock comes back after every reboot.
  The power menu stays available so the phone can be turned off.
- **Camera.** The phone's own camera app, found automatically. On most phones the volume keys work as a shutter.
- **My Photos.** A grid of every photo and video. Tap one to open it full screen, or hold one (or tap SELECT)
  to pick several and delete them. Deleting asks first, is permanent, and doesn't need the PIN. Videos play inside Micamera with play/pause,
  a scrub bar, and a 1×/½×/¼× speed button (slow-mo-style playback).
- **Editor.** Crop, rotate, 7 filters, and brightness/contrast/saturation. Edits are saved as a new copy; originals are never changed.
- **SEND.** Opens LocalSend with the selected photos and videos (hold one to select more). Optional.
- **YouTube Music.** Off by default. A parent turns it on in parent mode, which adds a MUSIC button to the
  home screen. The app has to be installed and enabled.
- **Parent exit.** Hold the MICAMERA title for 3 seconds and enter the PIN. The lock pauses and parent mode
  shows the YouTube Music switch and a PHONE SETTINGS button. RESUME KID MODE, or a reboot, locks it again. The PIN is chosen by the parent at setup or first
  launch, and stored as a salted PBKDF2 hash. Five wrong tries lock the prompt for 30 seconds.
- **Undo.** `scripts/undo.sh` removes all of it without a factory reset.

## Tested on (and not)

| | Status |
| --- | --- |
| ZTE Z5157V, Android 10, 32-bit ARM, Verizon | The phone Micamera was built on, and in use. The gallery screenshots above come from it. It runs the pre-repo version (same features, hardcoded to this phone); the generalized scripts in this repo haven't been run on it yet. |
| Android emulator, Android 15 (API 35, 16 KB pages), arm64 | Full run: `inspect`, `build-disable-list`, `lockdown` (13 apps disabled), PIN set by script, reboot, `verify` all green. Parent exit releases the lock for every app and opens Settings; Home in parent mode stays unlocked; RESUME re-locks (Settings then blocked); a reboot while in parent mode comes back locked. Volume-down shutter, new photo in MY PHOTOS. `undo` restores everything. |
| Android emulator, Android 16 (API 36), arm64 | `inspect`, disable-list dry run, LocalSend ABI pick and checksum, device owner, first-run PIN dialog (mismatch rejected), WRONG PIN message, volume-up shutter, viewer, editor, SEND opening LocalSend inside the lock, recents/shade blocked, and `undo`. |
| Not verified on the emulators | The camera thumbnail opening Micamera's viewer (the AOSP camera shows its own filmstrip instead), video playback and the speed button, the 30 s lockout after 5 wrong PINs, the Verizon boot-prompt fix. The thumbnail, video player, speed button, and boot-prompt fix worked on the ZTE before the repo version. |
| Android 11–15 on real phones | **Not tested.** It should work (the APIs exist since Android 9–10), but expect vendor quirks. |
| Samsung, Xiaomi, OnePlus, Pixel hardware | **Not tested.** Vendor camera apps differ the most: check the volume-key shutter and where the gallery thumbnail goes. |
| Android 9 and older | Not supported (minSdk is 29, Android 10). |

Set it up on another phone? Please open an issue or PR with the model, Android version, and what you had
to change. That's the most useful contribution right now.

## Before you start (things only a human can do)

1. **Back up anything you care about.** Nothing is wiped, but every account has to come off the phone, so syncing stops.
2. **Enable developer options and USB debugging.** Settings › About phone › tap *Build number* 7 times.
   Then Settings › System › Developer options › *USB debugging* on.
3. **Remove every account.** Settings › Accounts (or *Passwords & accounts*). Android won't make an app
   device owner while any account is on the phone, and `adb` can't remove them.
4. **Remove the screen lock.** Settings › Security › Screen lock › *None*, or the kiosk stops at the lock screen on every reboot.
5. **Remove extra users and guest** if the phone has them.
6. **Plug the phone into your computer** and tap *Allow* on "Allow USB debugging?" (tick *Always allow*).

No factory reset needed. None of the scripts ever do one.

## Setup with an AI agent

Install the prerequisites below, open your agent in this folder, and tell it:

> Read AGENTS.md and set up the phone I've plugged in as a Micamera.

It inspects the phone, shows what it will change, and asks before anything irreversible. It stops and
asks you whenever something has to happen on the phone's screen.

## Setup by hand

```bash
./build.sh                                  # builds build/micamera.apk
scripts/inspect.sh -s SERIAL                # read-only: is the phone ready? (serial from: adb devices)
scripts/build-disable-list.sh -s SERIAL     # read-only: which apps would be disabled
scripts/lockdown.sh -s SERIAL               # does it (asks first)
adb -s SERIAL reboot
scripts/verify.sh -s SERIAL                 # automatic checks plus a hands-on checklist
```

Every script takes `-s SERIAL` and refuses to guess when more than one device is attached. `lockdown.sh`
and `undo.sh` need `-s` even when only one phone is plugged in.

## Prerequisites

- macOS or Linux with bash (the macOS default bash 3.2 works), `curl`, and `zip`.
- **Android SDK** with `platform-tools`, one `build-tools` (35.0.0 tested; 34–36 should work) and one
  `platforms;android-NN` with NN ≥ 29. Android Studio installs these, or use `sdkmanager`.
  Set `ANDROID_HOME` if the SDK isn't in `~/Library/Android/sdk` (macOS) or `~/Android/Sdk` (Linux).
- **JDK 17** (`javac`, `keytool`). Android Studio ships one; or `brew install openjdk@17` / `apt install openjdk-17-jdk`.
- No Gradle and no Android Studio project: `build.sh` calls `aapt2`, `javac`, `d8`, `zipalign`, and `apksigner` directly.

## Configuration

All settings live in [config.sh](config.sh), each with a comment. The main ones:

| Setting | Default | What it does |
| --- | --- | --- |
| `CAMERA_PACKAGE` | empty (auto) | Camera app. Auto-detect uses the phone's default handler for the camera intent. |
| `ENABLE_LOCALSEND` | `true` | Install LocalSend (right CPU build, checksum-verified) and show SEND buttons. |
| `EXTRA_ALLOWED_PACKAGES` | empty | More apps allowed inside the lock. |
| `AUTO_CAMERA_SECONDS` | `0` (never) | Open the camera by itself after this much idle time on the home screen, and at boot. |
| `BOOT_REFRONT` | `true` | Re-front Micamera after boot in case a carrier dialog popped up on top. |
| `DISABLE_GOOGLE_DEFAULTS` | `true` | Disable well-known Google apps that are installed ([list](scripts/data/default-blocklist.txt)). |
| `DISABLE_OTHER_MEDIA_VIEWERS` | `true` | Disable other gallery/video apps so "Open with" can't escape the lock. |
| `EXTRA_DISABLE_PACKAGES` | empty | Vendor or carrier apps to disable too. |

App settings are baked in at build time, so rebuild and reinstall after changing them
(`./build.sh && adb -s SERIAL install -r -t build/micamera.apk`).

## Undo

```bash
scripts/undo.sh -s SERIAL
```

This removes Micamera as device owner, re-enables every app it disabled (from `state/SERIAL/disabled.log`),
and uninstalls Micamera. LocalSend stays unless you add `--remove-localsend`. Then add your accounts and
screen lock back in Settings. If the phone is locked and `adb` says *unauthorized*, use the parent exit
first (see Troubleshooting in [AGENTS.md](AGENTS.md#troubleshooting)).

## Repo layout

```
AGENTS.md / CLAUDE.md   Playbook for AI agents (CLAUDE.md just imports AGENTS.md)
config.sh               Every setting, documented
build.sh                Builds build/micamera.apk from app/ with plain SDK tools
app/                    The Android app (Java, no dependencies)
  AndroidManifest.xml
  src/.../HomeActivity    Home screen, kiosk policies, parent exit, first-run PIN
  src/.../Kiosk           Camera auto-detect, the lock task allowlist, the YouTube Music switch
  src/.../GalleryActivity Photo/video grid, multi-select, delete
  src/.../ViewerActivity  Full-screen photo/video viewer and SEND
  src/.../EditorActivity  Photo editor
  src/.../PinHash, ParentPin, SetupReceiver   Parent PIN (salted hash, adb setup)
  src/.../BootReceiver    Re-fronts Micamera after boot
  src/.../Ui              Colors, fonts, buttons (the theme)
scripts/                inspect, build-disable-list, get-localsend, lockdown, set-pin, verify, undo, check
scripts/data/           Default blocklist and the never-disable safety list
tests/                  Offline tests (fake adb, PinHash), privacy scan
docs/screenshots/       Screenshots (ZTE phone, plus two from the emulator)
docs/ci-workflow.yml    GitHub Actions workflow (copy to .github/workflows/ to enable)
state/                  (gitignored) per-phone disable lists and logs
```

`scripts/check.sh` runs all offline checks (shellcheck, script tests, the PIN hash test, and a scan for
personal data). [docs/ci-workflow.yml](docs/ci-workflow.yml) is a GitHub Actions workflow that runs it and
builds the APK; copy it to `.github/workflows/ci.yml` to turn CI on.

## License

[MIT](LICENSE). LocalSend is a separate project under its own license, downloaded from its official
releases at setup time and not redistributed here.
