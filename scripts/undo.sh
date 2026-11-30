#!/usr/bin/env bash
# Removes Micamera kid mode: drops device owner, re-enables every app lockdown.sh disabled, uninstalls Micamera.
# No data is wiped. LocalSend stays installed unless --remove-localsend.
# Usage: scripts/undo.sh -s SERIAL [--yes] [--keep-app] [--remove-localsend]
# shellcheck source=lib.sh
. "$(dirname "$0")/lib.sh"
parse_common_args "$@"
keep_app=0; remove_ls=0
for a in ${ARGS[@]+"${ARGS[@]}"}; do
  case "$a" in
    --keep-app) keep_app=1 ;;
    --remove-localsend) remove_ls=1 ;;
    *) die "unknown option: $a" ;;
  esac
done
select_device 1

log="$MICAMERA_ROOT/state/$SERIAL/disabled.log"
list="$MICAMERA_ROOT/state/$SERIAL/disable-list.txt"
if [ -s "$log" ]; then src="$log"
elif [ -s "$list" ]; then src="$list"; warn "no disabled.log for $SERIAL; re-enabling everything in disable-list.txt instead"
else src=""; warn "no record of disabled apps for $SERIAL in state/. Check: $ADB -s $SERIAL shell pm list packages -d"; fi

say "Target: $(device_label)"
confirm "Remove Micamera kid mode from $SERIAL?" || die "cancelled"

if [ "$(device_owner)" = "$APP_PACKAGE" ]; then
  dsh dpm remove-active-admin "$ADMIN_COMPONENT" && ok "device owner removed"
else
  say "  Micamera is not device owner (nothing to remove)"
fi
if [ -n "$src" ]; then
  for p in $(read_list "$src"); do
    dsh pm enable --user 0 "$p" >/dev/null 2>&1 && ok "re-enabled $p" || warn "couldn't re-enable $p"
  done
  [ "$src" = "$log" ] && mv "$log" "$log.undone-$(date +%Y%m%d-%H%M%S)"
fi
if [ "$keep_app" = 0 ] && has_package "$APP_PACKAGE"; then dev uninstall "$APP_PACKAGE" >/dev/null && ok "Micamera uninstalled"; fi
if [ "$remove_ls" = 1 ] && has_package org.localsend.localsend_app; then dev uninstall org.localsend.localsend_app >/dev/null && ok "LocalSend uninstalled"; fi
dsh am start -a android.intent.action.MAIN -c android.intent.category.HOME >/dev/null || true
say ""
say "Kid mode removed. You can add accounts and a screen lock again in Settings."
