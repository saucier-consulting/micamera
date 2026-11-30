#!/usr/bin/env bash
# Puts the phone into Micamera kid mode: installs Micamera (and LocalSend), makes Micamera the device owner,
# sets the parent PIN, disables the apps in state/<serial>/disable-list.txt, and starts kid mode.
# Never wipes or factory-resets anything. Undo with scripts/undo.sh.
#
# Usage: scripts/lockdown.sh -s SERIAL [--yes] [--skip-pin] [--skip-disable]
#   -s SERIAL       required, even with one phone attached
#   --yes           don't ask for confirmation
#   --skip-pin      don't set the PIN now; the phone asks for one on first launch
#   --skip-disable  don't disable any apps
# Needs on the phone: no accounts, no screen lock, USB debugging allowed.
# shellcheck source=lib.sh
. "$(dirname "$0")/lib.sh"
parse_common_args "$@"
skip_pin=0; skip_disable=0
SETTLE_SECONDS="${SETTLE_SECONDS:-15}"
for a in ${ARGS[@]+"${ARGS[@]}"}; do
  case "$a" in
    --skip-pin) skip_pin=1 ;;
    --skip-disable) skip_disable=1 ;;
    *) die "unknown option: $a" ;;
  esac
done
select_device 1

say "Target: $(device_label)"
say ""
say "Preflight:"
fail=0
[ "$(sdk_int)" -ge "$MIN_SDK" ] && ok "Android $(prop ro.build.version.release)" || { bad "needs Android 10+"; fail=1; }
n="$(account_count)"; [ "$n" -eq 0 ] && ok "no accounts" || { bad "$n account(s) on the phone: remove them in Settings > Accounts"; fail=1; }
n="$(user_count)"; [ "$n" -le 1 ] && ok "single user" || { bad "$n users: remove extra users/guest first"; fail=1; }
case "$(screen_lock_state)" in
  none) ok "no screen lock" ;;
  set) bad "screen lock is set: Settings > Security > Screen lock > None"; fail=1 ;;
  *) warn "screen lock state unknown; make sure it's None" ;;
esac
owner="$(device_owner)"
if [ -n "$owner" ] && [ "$owner" != "$APP_PACKAGE" ]; then bad "device owner is already $owner"; fail=1; fi
cam="$(detect_camera || true)"
[ -n "$cam" ] && ok "camera app: $cam" || { bad "no camera app found; set CAMERA_PACKAGE in config.sh"; fail=1; }
[ -f "$APK" ] && ok "APK: build/micamera.apk" || { bad "build/micamera.apk missing: run ./build.sh"; fail=1; }
[ "$fail" = 0 ] || die "preflight failed; nothing was changed."

list="$MICAMERA_ROOT/state/$SERIAL/disable-list.txt"
if [ "$skip_disable" = 0 ] && [ ! -f "$list" ]; then
  say ""; "$MICAMERA_ROOT/scripts/build-disable-list.sh" -s "$SERIAL"
fi
say ""
say "This will: install Micamera$( [ "$ENABLE_LOCALSEND" = true ] && echo ' and LocalSend'), make Micamera the device owner,"
say "$( [ "$skip_disable" = 0 ] && echo "disable $(read_list "$list" | grep -c . || true) apps from $list, ")and lock the phone to the camera."
say "No data is wiped. scripts/undo.sh reverses it."
confirm "Lock down $(prop ro.product.model) ($SERIAL)?" || die "cancelled; nothing was changed."

say ""
say "1/6 Installing Micamera"
dev install -r -t "$APK" >/dev/null && ok "installed"

say "2/6 LocalSend"
if [ "$ENABLE_LOCALSEND" = true ]; then "$MICAMERA_ROOT/scripts/get-localsend.sh" -s "$SERIAL"; else say "  skipped (ENABLE_LOCALSEND=false)"; fi

say "3/6 Device owner"
if [ "$(device_owner)" = "$APP_PACKAGE" ]; then ok "already device owner"
else
  out="$(dsh dpm set-device-owner "$ADMIN_COMPONENT" 2>&1 || true)"
  case "$out" in
    *Success*|*"Active admin set"*) ok "Micamera is device owner" ;;
    *) say "$out" >&2; die "set-device-owner failed (see above). Usual causes: an account or extra user is still on the phone." ;;
  esac
fi

say "4/6 Parent PIN"
if [ "$skip_pin" = 1 ]; then say "  skipped: the phone will ask the parent to choose a PIN on first launch"
else "$MICAMERA_ROOT/scripts/set-pin.sh" -s "$SERIAL"; fi

say "5/6 Disabling apps"
if [ "$skip_disable" = 1 ]; then say "  skipped"
else
  load_runtime_protection "$cam"
  log="$(state_dir)/disabled.log"
  touch "$log"
  enabled="$(dsh pm list packages -e | sed 's/^package://')"
  for p in $(read_list "$list"); do
    if is_protected "$p"; then warn "skipping protected package $p"; continue; fi
    has_line "$enabled" "$p" || continue
    if dsh pm disable-user --user 0 "$p" | grep 'new state: disabled' >/dev/null; then
      has_line "$(cat "$log")" "$p" || printf '%s\n' "$p" >> "$log"
      ok "disabled $p"
    else
      warn "couldn't disable $p"
    fi
  done
  say "  log of everything disabled (undo.sh re-enables these): $log"
  # Android saves package enabled-states to disk on a ~10 s delay. Rebooting sooner loses the last
  # few disables (seen on an Android 15 emulator: the final 5 apps came back after an immediate reboot).
  say "  waiting ${SETTLE_SECONDS}s so Android saves the disabled-app states before any reboot"
  sleep "$SETTLE_SECONDS"
fi

say "6/6 Starting kid mode"
dsh am start -W -n "$APP_PACKAGE/.HomeActivity" >/dev/null
ok "Micamera started"
say ""
say "Done. Next: reboot and verify:"
say "  $ADB -s $SERIAL reboot"
say "  scripts/verify.sh -s $SERIAL"
