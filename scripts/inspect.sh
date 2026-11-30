#!/usr/bin/env bash
# Read-only report on the phone: is it ready for Micamera, and what will setup do?
# Usage: scripts/inspect.sh [-s SERIAL]
# Changes nothing on the phone.
# shellcheck source=lib.sh
. "$(dirname "$0")/lib.sh"
parse_common_args "$@"
select_device 0

sdk="$(sdk_int)"
abilist="$(prop ro.product.cpu.abilist)"
ready=1
say "Device:       $(device_label)"
say "SDK level:    $sdk (Micamera needs $MIN_SDK+)"
say "CPU ABI:      $(prop ro.product.cpu.abi)  (abilist: ${abilist:-n/a})"
say ""
say "Readiness:"
if [ "$sdk" -ge "$MIN_SDK" ]; then ok "Android version is supported"; else bad "Android too old (needs 10 / SDK $MIN_SDK)"; ready=0; fi

accounts="$(account_count)"
if [ "$accounts" -eq 0 ]; then ok "no accounts on the phone"
else bad "$accounts account(s) on the phone. Remove them in Settings > Accounts (adb can't). Device owner setup fails otherwise."; ready=0; fi

users="$(user_count)"
if [ "$users" -le 1 ]; then ok "single user"
else bad "$users users on the phone. Remove extra users/guest in Settings > System > Multiple users."; ready=0; fi

case "$(screen_lock_state)" in
  none) ok "no screen lock (PIN/pattern/password)" ;;
  set) bad "a screen lock is set. Set Settings > Security > Screen lock to None, or the kiosk hits it every boot."; ready=0 ;;
  *) warn "couldn't read screen lock state. Check Settings > Security > Screen lock is None." ;;
esac

owner="$(device_owner)"
if [ -z "$owner" ]; then ok "no device owner yet"
elif [ "$owner" = "$APP_PACKAGE" ]; then ok "Micamera is already the device owner (re-running setup is fine)"
else bad "another app is device owner: $owner. Remove it first."; ready=0; fi

say ""
say "Camera:"
if cam="$(detect_camera)"; then
  ok "camera app: $cam$( [ -n "$CAMERA_PACKAGE" ] && echo ' (from config.sh)' || echo ' (auto-detected)')"
else
  bad "no camera app found. Set CAMERA_PACKAGE in config.sh."; ready=0; cam=""
fi
others="$(query_packages -a android.media.action.STILL_IMAGE_CAMERA | grep -vx -e "$cam" -e android || true)"
[ -n "$others" ] && say "  other camera apps: $(printf '%s ' "$others" | tr '\n' ' ')"

say ""
say "LocalSend:"
if [ "$ENABLE_LOCALSEND" != true ]; then say "  disabled in config.sh"
else
  if has_package org.localsend.localsend_app; then ok "already installed"; fi
  if flavor="$(localsend_flavor)"; then ok "APK flavor for this phone: $flavor"
  else warn "no matching LocalSend build for ABI list '$abilist'; get-localsend.sh will fall back to the universal APK"; fi
fi

say ""
say "Apps that can open photos/videos (an 'Open with' chooser could escape to these):"
viewers="$(media_viewer_packages | grep -vx -e "$cam" || true)"
if [ -n "$viewers" ]; then printf '%s\n' "$viewers" | sed 's/^/    /'; else say "    none besides Micamera"; fi

say ""
say "Hints:"
if dsh pm list packages | grep -iE 'package:(com\.verizon|com\.vzw)' >/dev/null; then
  say "  Verizon software found: expect a USB 'Allow access to your data?' prompt at boot. Keep BOOT_REFRONT=true."
fi
[ "$(dsh settings get global auto_time)" = 1 ] || say "  Automatic time is off; the clock may drift. Turn on Settings > System > Date & time > Automatic."
say "  Without Wi-Fi or a SIM the clock can be wrong, which mis-dates photos. Join Wi-Fi via the parent exit."

say ""
if [ "$ready" = 1 ]; then say "READY: yes. Next: ./build.sh, then scripts/build-disable-list.sh -s $SERIAL"
else say "READY: no. Fix the [FAIL] items above on the phone, then run this again."; exit 2; fi
