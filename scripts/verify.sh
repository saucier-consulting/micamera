#!/usr/bin/env bash
# Checks that kid mode is working, then prints the hands-on checklist. Read-only.
# Usage: scripts/verify.sh [-s SERIAL]
# shellcheck source=lib.sh
. "$(dirname "$0")/lib.sh"
parse_common_args "$@"
select_device 0
say "Device: $(device_label)"
fail=0
check() {   # check "description" command [args...]
  local what="$1"; shift
  if "$@"; then ok "$what"; else bad "$what"; fail=1; fi
}
acts="$(dsh dumpsys activity activities)"
cam="$(detect_camera || true)"
top="$(grep -E "mResumedActivity|topResumedActivity|ResumedActivity:" <<<"$acts" | awk 'NR == 1')"
pinstate="$(dsh am broadcast -f 0x20 -n "$APP_PACKAGE/.SetupReceiver" | sed -n 's/.*data="\(.*\)".*/\1/p')"

is_owner() { [ "$(device_owner)" = "$APP_PACKAGE" ]; }
in_lock_task() { grep -E "mLockTaskModeState=(LOCKED|1)" <<<"$acts" >/dev/null; }
kiosk_in_front() { grep -E "$APP_PACKAGE|${cam:-no.camera.found}" <<<"$top" >/dev/null; }

check "Micamera is device owner" is_owner
check "lock task mode is on" in_lock_task
check "camera app found (${cam:-none})" test -n "$cam"
check "Micamera or the camera is in front" kiosk_in_front
check "parent PIN is set" test "$pinstate" = "pin_set=true"
if [ "$ENABLE_LOCALSEND" = true ]; then check "LocalSend installed" has_package org.localsend.localsend_app; fi
log="$MICAMERA_ROOT/state/$SERIAL/disabled.log"
if [ -s "$log" ]; then
  disabled="$(dsh pm list packages -d | sed 's/^package://')"
  missing=""
  for p in $(read_list "$log"); do has_line "$disabled" "$p" || missing="$missing $p"; done
  check "all $(read_list "$log" | grep -c .) logged apps still disabled${missing:+ (enabled again:$missing)}" test -z "$missing"
fi
for p in $(media_viewer_packages); do
  [ "$p" = "$cam" ] && continue
  warn "$p can still open photos/videos (possible 'Open with' escape). Consider disabling it."
done

cat <<'LIST'

Hands-on checklist (do these on the phone; an agent can drive some with `adb shell input keyevent`):
  [ ] After reboot the phone comes up in Micamera (or the camera, if AUTO_CAMERA_SECONDS > 0), not the normal home screen
  [ ] Home does nothing or returns to Micamera; Recents does nothing; status bar can't be pulled down
  [ ] Back from the camera returns to the Micamera home screen
  [ ] Holding power about a second shows the power menu; Power off turns the phone off (unplug USB first)
  [ ] Volume up/down takes a photo in the camera app (if not, see README > Troubleshooting)
  [ ] A new photo appears in MY PHOTOS; a recorded video plays there, with the speed button
  [ ] Tapping the camera's thumbnail opens Micamera's viewer, not another app or an "Open with" menu
  [ ] MY PHOTOS: select two throwaway photos, DELETE removes only those two
  [ ] Edit a photo: the edited copy is saved and the original is unchanged
  [ ] SEND opens LocalSend with the photo selected (needs Wi-Fi)
  [ ] Hold the MICAMERA title 3 s, enter the PIN: parent mode shows PHONE SETTINGS; RESUME KID MODE locks it again
  [ ] Reboot once more: still locked
LIST
if [ "$fail" = 0 ]; then say "Automatic checks passed."; else say "Some automatic checks failed (see [FAIL] above)."; exit 1; fi
