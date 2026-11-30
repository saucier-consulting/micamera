#!/usr/bin/env bash
# Sets or resets Micamera's parent PIN over adb (also the fix for a forgotten PIN).
# Usage: scripts/set-pin.sh [-s SERIAL] [--status]
#   Prompts for the PIN (hidden). MICAMERA_PIN=1234 in the environment skips the prompt.
#   --status  only report whether a PIN is set
# shellcheck source=lib.sh
. "$(dirname "$0")/lib.sh"
parse_common_args "$@"
select_device 0
has_package "$APP_PACKAGE" || die "Micamera isn't installed on $SERIAL"

receiver="$APP_PACKAGE/.SetupReceiver"
if [ "${ARGS[0]:-}" = "--status" ]; then
  dsh am broadcast -f 0x20 -n "$receiver" | sed -n 's/.*data="\(.*\)".*/\1/p'
  exit 0
fi

pin="${MICAMERA_PIN:-}"
if [ -z "$pin" ]; then
  printf 'New parent PIN (4-12 digits): '; read -rs pin; echo
  printf 'Same PIN again: '; read -rs again; echo
  [ "$pin" = "$again" ] || die "PINs don't match"
fi
case "$pin" in ''|*[!0-9]*) die "PIN must be digits only" ;; esac
[ "${#pin}" -ge 4 ] && [ "${#pin}" -le 12 ] || die "PIN must be 4-12 digits"
result="$(dsh am broadcast -f 0x20 -n "$receiver" --es pin "$pin")"
case "$result" in
  *'data="pin set"'*) ok "parent PIN set on $SERIAL (stored on the phone as a salted hash)" ;;
  *) die "phone didn't confirm: $result" ;;
esac
