# AGENTS.md: setting up Micamera with an AI coding agent

You are helping a person turn an old Android phone into a locked-down camera (Micamera) for a kid or
teenager. You drive the phone over USB with `adb` and the scripts in this repo. The person does the steps
that need the phone's screen. This file is the playbook: follow it top to bottom. `CLAUDE.md` imports it.

Read [README.md](README.md) for what Micamera is. Settings are in [config.sh](config.sh).

## Safety rules (read first, follow always)

1. **Never factory reset, wipe data, or `pm clear` anything** unless the human explicitly asks for that
   specific action. Micamera never needs it. If you think a reset is needed, stop and explain why.
2. **Only touch the target phone.** Run `adb devices` first. Other phones or emulators may be attached and
   may belong to other work. Pass `-s SERIAL` to every `adb` command and every script, every time. The
   scripts refuse to run with more than one device attached and no serial; `lockdown.sh` and `undo.sh`
   demand `-s` even with one device. Don't work around that.
3. **Ask before anything irreversible or personal**: removing accounts, running `lockdown.sh`, disabling
   apps, uninstalling apps, or running `undo.sh`. Show the human what will change (the scripts print it)
   and get a yes. Don't pass `--yes` unless the human has already approved that exact run.
4. **Accounts and screen lock are the human's job.** Android won't let `adb` remove accounts. Ask the
   human to do it in Settings, and tell them that syncing for those accounts stops and they should back up
   first. Never try to bypass this (no `dpm` tricks, no deleting account databases).
5. **Don't disable** system UI, Settings, the dialer/telephony, keyboards, launchers, or anything in
   [scripts/data/never-disable.txt](scripts/data/never-disable.txt). The scripts enforce this; don't
   hand-run `pm disable-user` around them. Every disable must be logged in `state/SERIAL/disabled.log` so
   `undo.sh` can reverse it, which is why you should use `lockdown.sh` rather than raw commands.
6. **Shell quoting pitfall.** Don't store `adb -s SERIAL` in a string variable and run it as `$ADB shell ...`:
   zsh doesn't word-split unquoted variables, so it tries to run a program literally named
   `adb -s SERIAL` and fails (bash splits it, so the bug hides until someone uses zsh, the macOS default).
   Use a function, `a() { adb -s "$SERIAL" "$@"; }`, or an array. The scripts already do this.
7. **Don't commit personal data.** `state/` (named by device serial), `downloads/`, keystores, and phone
   screenshots are gitignored. Never paste a serial, email, or PIN into tracked files. `scripts/check.sh`
   includes a privacy scan; run it before committing.

## Playbook

Each step lists the command and what you should see. `SERIAL` is the phone's serial from `adb devices`.

### 0. Prerequisites on the computer

```bash
adb version && javac -version && ls "${ANDROID_HOME:-$HOME/Library/Android/sdk}/build-tools"
```

Expect an adb version, `javac 17.x` (other recent JDKs work), and at least one build-tools version.
If something is missing, see README › Prerequisites. If `adb` isn't on PATH, the scripts find it in the SDK.

### 1. Human prerequisites on the phone

Ask the human to do these on the phone, and wait until they confirm:

- Back up anything they care about (accounts are about to be removed).
- Developer options and USB debugging on (Settings › About phone › tap Build number 7×; then Developer options › USB debugging).
- Remove every account (Settings › Accounts).
- Screen lock set to None (Settings › Security › Screen lock).
- Remove extra users/guest, if any.
- Plug in USB and accept "Allow USB debugging?" with *Always allow from this computer*.

### 2. Find the phone

```bash
adb devices -l
```

Expect a line like `XXXXXXXX  device usb:... model:...`. Pick the serial of the phone the human means
(match the model). `unauthorized` means the human hasn't accepted the USB prompt yet. `emulator-NNNN`
entries are emulators, not the phone. If unsure which one is the target, ask.

### 3. Inspect (read-only)

```bash
scripts/inspect.sh -s SERIAL
```

Expected (abridged):

```
Device:       ZTE Z5157V (Android 10, serial SERIAL)
CPU ABI:      armeabi-v7a  (abilist: armeabi-v7a,armeabi)
Readiness:
  [ok]   no accounts on the phone
  [ok]   no screen lock (PIN/pattern/password)
  [ok]   no device owner yet
Camera:
  [ok]   camera app: com.zte.camera (auto-detected)
LocalSend:
  [ok]   APK flavor for this phone: arm32v7
Apps that can open photos/videos ...: com.zte.videoplayer, com.google.android.apps.photos
READY: yes
```

Any `[FAIL]` means stop and ask the human to fix it on the phone, then re-run. Exit code 2 = not ready.
If the camera auto-detect picked the wrong app, set `CAMERA_PACKAGE` in `config.sh` (inspect lists other
camera apps it found).

### 4. Choose the configuration

Walk the human through `config.sh` briefly. The usual questions:

- Do they want LocalSend/SEND? (`ENABLE_LOCALSEND`; it needs Wi-Fi to be useful.)
- Any other app the kid should be allowed? (`EXTRA_ALLOWED_PACKAGES`. Warn that each one is a possible way out of the lock if it can open other apps.)
- Vendor or carrier apps to disable? See step 6.

### 5. Build

```bash
./build.sh
```

Expect `SDK ... | build-tools ... | android-NN` and `built build/micamera.apk`. The first build creates
`micamera.keystore`. Tell the human to keep it: updating the installed app later needs the same key.

### 6. Build the disable list (read-only)

```bash
scripts/build-disable-list.sh -s SERIAL
```

It writes `state/SERIAL/disable-list.txt` and prints three groups: what will be disabled (installed Google
apps from the default list, other photo/video viewers, and `EXTRA_DISABLE_PACKAGES`), what was kept
because it's protected, and the other user-facing apps still enabled. Review that last group with the
human: vendor apps like weather, file managers, browsers, voice recorders, assistants, and carrier apps
usually belong in `EXTRA_DISABLE_PACKAGES` (then re-run) or can be added directly to the list file.
Leave dialer, settings, clock, and anything that looks system-critical alone.

Why disable anything when lock task mode already blocks other apps? Lock task stops other apps from
opening as their own task, but an app launched *inside* the locked task (from an "Open with" chooser or a
share sheet) can still appear. The stock video player escaping this way is a real bug we hit.

### 7. Lock down (ask first)

Show the human the step 6 list and get a yes. Then:

```bash
scripts/lockdown.sh -s SERIAL
```

It re-checks readiness, prints what it will do, asks `Lock down MODEL (SERIAL)? [y/N]`, then:

```
1/6 Installing Micamera          [ok]   installed
2/6 LocalSend                    [ok]   SHA-256 matches GitHub's published digest / LocalSend installed
3/6 Device owner                 [ok]   Micamera is device owner
4/6 Parent PIN                   New parent PIN (4-12 digits): ...   [ok]   parent PIN set
5/6 Disabling apps               [ok]   disabled com.android.chrome ...
6/6 Starting kid mode            [ok]   Micamera started
```

The PIN prompt is for the **human** to type. Don't choose a PIN for them and don't log it. If you're
running non-interactively, use `--skip-pin`: the phone then shows a "Set a parent PIN" dialog on first
launch and won't open the camera until it's set. Hand the phone to the human for that.

If step 3 fails with "already some accounts" or "several users", go back to step 1. Nothing after step 2
has happened, so nothing needs undoing.

`lockdown.sh` ends by waiting 15 s (`SETTLE_SECONDS`). Android writes app enabled/disabled states to disk on a
delay, and rebooting right away loses the last few disables. If you disable apps by hand, wait too.

### 8. Reboot and verify

```bash
adb -s SERIAL reboot
adb -s SERIAL wait-for-device && sleep 20
scripts/verify.sh -s SERIAL
```

Expect all `[ok]`: device owner, lock task mode on, camera found, Micamera or the camera in front, PIN set,
LocalSend installed, logged apps still disabled. Then it prints the hands-on checklist below. Go through
it with the human; you can drive parts with `adb -s SERIAL shell input keyevent KEYCODE_VOLUME_UP` (shutter),
`KEYCODE_BACK`, `KEYCODE_APP_SWITCH`, and `adb -s SERIAL exec-out screencap -p > shot.png` to see the screen.
Don't commit those screenshots: they can contain the kid's photos.

If adb says `unauthorized` after the reboot, see Troubleshooting.

## Verification checklist

- [ ] After reboot the phone comes up in Micamera (or the camera, if `AUTO_CAMERA_SECONDS` is above 0), not the normal home screen.
- [ ] Home does nothing or returns to Micamera. Recents does nothing. The status bar can't be pulled down.
- [ ] Holding power for about a second shows the power menu, and *Power off* turns the phone off and it stays off (unplug USB first).
- [ ] Back from the camera goes to the Micamera home, which stays there (unless `AUTO_CAMERA_SECONDS` is above 0).
- [ ] Volume up/down takes a photo.
- [ ] The new photo shows in MY PHOTOS. A recorded video plays there, and the speed button works.
- [ ] Tapping the camera's gallery thumbnail opens Micamera's viewer, not another app or an "Open with" menu.
- [ ] In MY PHOTOS, selecting two throwaway photos and tapping DELETE removes only those two.
- [ ] Editing a photo saves a new copy, and the original is unchanged.
- [ ] SEND opens LocalSend with the photo selected (needs Wi-Fi).
- [ ] Holding the MICAMERA title for 3 s and entering the PIN shows parent mode, and PHONE SETTINGS opens Settings. RESUME KID MODE locks it again.
- [ ] If wanted: YOUTUBE MUSIC: ON in parent mode adds a MUSIC button that opens it inside the lock, and Back returns to Micamera.
- [ ] A wrong PIN shows WRONG PIN, and 5 wrong tries lock the prompt for 30 s.
- [ ] After a second reboot, it's still locked.

## Troubleshooting

**`dpm set-device-owner` fails: "Not allowed to set the device owner because there are already some accounts".**
An account is still on the phone, sometimes a hidden one from a vendor app or a work profile. The human
removes it in Settings › Accounts. `adb` can't. Check with `adb -s SERIAL shell dumpsys account | grep Accounts:`.
Don't factory reset to get around it.

**"…already several users".** Remove the guest/extra users in Settings › System › Multiple users.

**The phone shows the lock screen after reboot.** A screen lock is set. Use the parent exit, set Screen lock to None.

**`adb devices` shows `unauthorized` after a reboot.** The phone forgot this computer's key, and the kiosk
hides the "Allow USB debugging?" prompt. Ask the human to: hold the MICAMERA title for 3 s, enter the PIN
(the lock pauses), unplug and replug USB, tick *Always allow from this computer*, and tap *Allow*. Then
re-run your command and tap RESUME KID MODE (or reboot) when done.

**Tapping a video or photo shows "Open with" and another app.** That app can escape the lock. Disable it:
add it to `EXTRA_DISABLE_PACKAGES` (or run `build-disable-list.sh` with `DISABLE_OTHER_MEDIA_VIEWERS=true`)
and re-run `lockdown.sh`. It's safe to re-run. `verify.sh` warns about remaining photo/video handlers.

**The kid needs to see photos and Google Photos is disabled.** That's what MY PHOTOS is for. Micamera has
its own viewer and video player so no outside gallery is needed.

**A system dialog sits on top of the kiosk right after boot** (seen on Verizon: "Allow access to your
data?" when booted while plugged into USB). Keep `BOOT_REFRONT=true`: Micamera pushes itself to the front
at boot, 2.5 s, and 6 s. The dialog can be reachable for a few seconds before that.

**LocalSend won't install or crashes immediately.** Wrong CPU build. `get-localsend.sh` picks the APK from
`ro.product.cpu.abilist` (32-bit-only phones need `arm32v7`, even if the chip is 64-bit). Check
`adb -s SERIAL shell getprop ro.product.cpu.abilist` and re-run `scripts/get-localsend.sh -s SERIAL --force`.

**SEND finds no devices.** Both devices must be on the same Wi-Fi. Join Wi-Fi through the parent exit.

**Photo dates are wrong.** With no Wi-Fi or SIM the clock drifts or resets. Join Wi-Fi via the parent exit
and turn on automatic date & time.

**The volume keys don't take photos.** That's up to the camera app. Many stock cameras (ZTE, AOSP Camera2)
do it by default. Others have a setting in the camera's own settings. Open it while the lock is paused.
Micamera doesn't intercept keys while the camera is in front.

**The camera's first run asks about saving photo locations.** Consider turning location tagging off so
photos the kid sends don't carry GPS coordinates.

**Some disabled apps are enabled again after a reboot.** The phone was rebooted within ~10 s of disabling
them, before Android saved the change. Re-run `lockdown.sh` (it waits before finishing), then reboot. `verify.sh`
reports apps that came back.

**Holding the power button restarts the phone instead of turning it off.** Versions before the power menu was
allowed hid it, so there was no *Power off* to tap and a long enough hold forced a hardware restart (seen on the
ZTE; `adb -s SERIAL shell getprop sys.boot.reason` says `reboot,longkey`). Update Micamera, then hold power for
about a second and let go when the menu appears.

**MUSIC is missing, or parent mode says YouTube Music is disabled.** Older versions of the default blocklist
disabled it. With the human's OK: `adb -s SERIAL shell pm enable --user 0 com.google.android.apps.youtube.music`,
and remove it from `state/SERIAL/disable-list.txt` so a re-run of `lockdown.sh` doesn't disable it again.
Signing in needs a Google account, which the human adds from PHONE SETTINGS in parent mode, after setup is
finished. `lockdown.sh` needs an account-free phone, so remove the account before re-running it.

**Parent exit opens nothing.** Make sure you're on the Micamera home screen (Back from the camera), hold
the title for a full 3 s, then enter the PIN.

**Forgot the PIN.** With adb still authorized: `scripts/set-pin.sh -s SERIAL`. If adb is unauthorized
and the PIN is lost, the only way out is a factory reset (human's call). Write the PIN down somewhere safe.

**Undo fails with "Not allowed to remove active admin".** The installed APK wasn't built with
`android:testOnly="true"`. That flag in `app/AndroidManifest.xml` is what makes `dpm remove-active-admin`
possible without a factory reset. Keep it.

## How to undo

Ask first, then:

```bash
scripts/undo.sh -s SERIAL                    # add --remove-localsend to remove LocalSend too
```

Expect `device owner removed`, `re-enabled ...` for each logged app, and `Micamera uninstalled`. If adb is
unauthorized, do the parent exit and replug USB first. If `state/SERIAL/disabled.log` is missing (setup was
done from another computer), undo falls back to `disable-list.txt`. If that's missing too, list disabled apps
with `adb -s SERIAL shell pm list packages -d` and re-enable the ones the human wants with
`adb -s SERIAL shell pm enable --user 0 PACKAGE`.

## Customizing with your LLM

- **Theme** (colors, fonts, glow): `app/src/com/saucierconsulting/micamera/Ui.java` (`CYAN`, `MAGENTA`,
  `LIME`, `BG`, typefaces, `GlowBackground`). The home screen text ("MICAMERA", "SHOOT · VIEW · REPEAT",
  button labels) is in `HomeActivity.onCreate`. The app name is `android:label` in `app/AndroidManifest.xml`.
  The icon is `app/res/drawable/ic_launcher_fg.xml` plus `app/res/values/colors.xml`.
- **Allow another app** in the lock: `EXTRA_ALLOWED_PACKAGES` in `config.sh`, then rebuild and reinstall.
  Make sure it can't open a browser, store, or settings.
- **Change the camera app:** `CAMERA_PACKAGE` in `config.sh`.
- **Disable more apps:** `EXTRA_DISABLE_PACKAGES`, then `build-disable-list.sh` and `lockdown.sh` again.
- **Open the camera automatically** when the home screen is idle, and at boot: `AUTO_CAMERA_SECONDS` (0 = never).
- **Kiosk policies** (what's blocked, user restrictions, pre-granted permissions): `HomeActivity.applyPolicies()`.
- **Filters and adjustments:** `EditorActivity.filterMatrix()` and `buildAdjustPanel()`.
- **Video speeds:** `SPEEDS` in `ViewerActivity`.

After changing the app: `./build.sh && adb -s SERIAL install -r -t build/micamera.apk && adb -s SERIAL reboot`.
Reinstalling keeps device owner and the PIN as long as the signing key (`micamera.keystore`) is the same.

## Working on this repo

- `scripts/check.sh` runs shellcheck, offline script tests with a fake adb (device selection, `-s` on every
  call, parsers), the PIN hash unit test, and the privacy scan. Run it before every commit. `docs/ci-workflow.yml` runs it plus a build in GitHub Actions once copied to `.github/workflows/`.
- Scripts target bash 3.2 (macOS default): no associative arrays or `mapfile`, and guard empty arrays
  with `${ARR[@]+"${ARR[@]}"}`. Under `pipefail`, don't end a pipeline in `grep -q`/`head`, because upstream
  SIGPIPE turns a match into a failure. Use `has_line` (a here-string) instead.
- Test changes on an emulator, not someone's real phone: an emulator image with no Google account
  (`google_apis`, not signed in) accepts `dpm set-device-owner`. Undo with `scripts/undo.sh -s emulator-NNNN`.
- When a fix comes from a real-world surprise, add it to Troubleshooting above and, if possible, a check in
  `scripts/` or `tests/` so the next agent can't repeat it.
