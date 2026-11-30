# Shared helpers for Micamera scripts. Source it; don't run it.
# Written for bash 3.2+ (the default bash on macOS), so no associative arrays or mapfile.
# shellcheck shell=bash

set -euo pipefail

MICAMERA_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck disable=SC2034  # used by the scripts that source this file
APP_PACKAGE="com.saucierconsulting.micamera"
# shellcheck disable=SC2034
ADMIN_COMPONENT="$APP_PACKAGE/.AdminReceiver"
# shellcheck disable=SC2034
MIN_SDK=29
# shellcheck disable=SC2034
APK="$MICAMERA_ROOT/build/micamera.apk"

# shellcheck source=../config.sh
. "$MICAMERA_ROOT/config.sh"

# Pipelines that end in `grep -q` or `head` can fail under pipefail (SIGPIPE upstream), so membership
# tests use here-strings instead.
has_line() { grep -qxF -- "$2" <<<"$1"; }          # has_line LIST ITEM
has_package() { has_line "$(dsh pm list packages)" "package:$1"; }

say()  { printf '%s\n' "$*"; }
ok()   { printf '  [ok]   %s\n' "$*"; }
warn() { printf '  [warn] %s\n' "$*" >&2; }
bad()  { printf '  [FAIL] %s\n' "$*" >&2; }
die()  { printf 'error: %s\n' "$*" >&2; exit 1; }

# ---- Android SDK ----

find_sdk() {
  local d
  for d in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" "$HOME/Library/Android/sdk" "$HOME/Android/Sdk" "$HOME/Android/sdk"; do
    if [ -n "$d" ] && [ -d "$d/platform-tools" ]; then printf '%s\n' "$d"; return 0; fi
  done
  return 1
}

find_adb() {
  if [ -n "${ADB:-}" ]; then printf '%s\n' "$ADB"; return 0; fi
  local sdk
  if sdk="$(find_sdk)" && [ -x "$sdk/platform-tools/adb" ]; then printf '%s\n' "$sdk/platform-tools/adb"; return 0; fi
  command -v adb 2>/dev/null && return 0
  return 1
}

ADB="$(find_adb)" || die "adb not found. Install the Android SDK platform-tools, or set ANDROID_HOME or ADB."

# ---- Arguments shared by every script ----
# -s SERIAL picks the phone (ANDROID_SERIAL works too). --yes skips confirmations.

SERIAL="${ANDROID_SERIAL:-}"
ASSUME_YES=0
ARGS=()   # whatever the common parser didn't consume

parse_common_args() {
  ARGS=()
  while [ $# -gt 0 ]; do
    case "$1" in
      -s) [ $# -ge 2 ] || die "-s needs a serial (see: adb devices)"; SERIAL="$2"; shift 2 ;;
      -s*) SERIAL="${1#-s}"; shift ;;
      -y|--yes) ASSUME_YES=1; shift ;;
      *) ARGS+=("$1"); shift ;;
    esac
  done
}

# ---- Device selection ----
# Every adb call goes through dev()/dsh(), which always pass -s "$SERIAL".
# With more than one device attached and no serial, we refuse rather than guess.

list_devices() {   # prints "serial state" for every attached device
  "$ADB" devices | awk 'NR > 1 && NF >= 2 { print $1, $2 }'
}

# select_device [require_explicit]
#   require_explicit=1: refuse to auto-pick even when only one device is attached (for lockdown/undo).
select_device() {
  local require_explicit="${1:-0}" devices count state
  devices="$(list_devices)"
  count="$(printf '%s\n' "$devices" | grep -c . || true)"
  if [ -z "$SERIAL" ]; then
    if [ "$count" -eq 0 ]; then
      die "no device attached. Plug in the phone and enable USB debugging, then check: $ADB devices"
    fi
    if [ "$count" -gt 1 ]; then
      say "More than one device is attached:" >&2
      printf '%s\n' "$devices" | sed 's/^/    /' >&2
      die "refusing to guess. Pass -s SERIAL for the phone you mean."
    fi
    if [ "$require_explicit" = 1 ]; then
      say "Attached: $devices" >&2
      die "this script changes the phone, so it needs an explicit serial: pass -s ${devices%% *}"
    fi
    SERIAL="${devices%% *}"
  fi
  state="$(printf '%s\n' "$devices" | awk -v s="$SERIAL" '$1 == s { print $2 }')"
  case "$state" in
    device) ;;
    unauthorized)
      die "$SERIAL is 'unauthorized': the phone hasn't accepted this computer's USB debugging key.
  If Micamera is locking the phone, the lock hides the prompt. Use the parent exit first
  (hold the MICAMERA title 3 s, enter the PIN), then unplug and replug USB, tick
  'Always allow from this computer', and tap Allow." ;;
    "") die "device '$SERIAL' is not attached. Attached: $(printf '%s' "$devices" | tr '\n' ' ')" ;;
    *) die "device $SERIAL is in state '$state', expected 'device'." ;;
  esac
}

dev() { "$ADB" -s "$SERIAL" "$@"; }
dsh() { "$ADB" -s "$SERIAL" shell "$@" | tr -d '\r'; }

state_dir() { local d="$MICAMERA_ROOT/state/$SERIAL"; mkdir -p "$d"; printf '%s\n' "$d"; }

confirm() {   # confirm "question" -> returns 0 on yes
  [ "$ASSUME_YES" = 1 ] && return 0
  local reply
  printf '%s [y/N] ' "$1"
  read -r reply || return 1
  case "$reply" in y|Y|yes|YES) return 0 ;; *) return 1 ;; esac
}

# ---- Facts about the phone ----

prop() { dsh getprop "$1"; }
sdk_int() { prop ro.build.version.sdk; }
device_label() { printf '%s %s (Android %s, serial %s)' "$(prop ro.product.manufacturer)" "$(prop ro.product.model)" "$(prop ro.build.version.release)" "$SERIAL"; }

account_count() {   # number of accounts on the phone (all users)
  dsh dumpsys account | awk '/^ *Accounts: [0-9]+/ { n += $2 } END { print n + 0 }'
}

user_count() { dsh pm list users | grep -c 'UserInfo{' || true; }

# Prints "none", "set", or "unknown".
screen_lock_state() {
  local out
  out="$(dsh locksettings verify 2>&1 || true)"
  case "$out" in
    *"verified successfully"*) echo none ;;
    *"didn't match"*|*"didnt match"*|*"not match"*|*"requires"*) echo set ;;
    *) echo unknown ;;
  esac
}

# Prints the device owner's package, or nothing.
device_owner() {
  dsh dumpsys device_policy | awk '
    /Device Owner/ { inside = 1; next }
    inside && /admin=ComponentInfo\{/ { sub(/.*admin=ComponentInfo\{/, ""); sub(/\/.*/, ""); print; exit }
    inside && /^[^ ]/ { exit }'
}

# Lines of `cmd package query-activities --brief ...` look like "pkg/.Activity"; print the package names.
activity_packages() { awk -F/ '/^ *[A-Za-z0-9_.]+\/[A-Za-z0-9_.$]+ *$/ { gsub(/ /, "", $1); print $1 }' | sort -u; }

query_packages() { dsh cmd package query-activities --brief "$@" 2>/dev/null | activity_packages; }

is_system_package() { has_line "$(dsh pm list packages -s)" "package:$1"; }

# Same logic as the app (Kiosk.cameraPackage): config override, else the default handler of the camera
# intents, else the first system app that handles them.
detect_camera() {
  if [ -n "$CAMERA_PACKAGE" ]; then printf '%s\n' "$CAMERA_PACKAGE"; return 0; fi
  local action def pkg candidates first=""
  for action in android.media.action.STILL_IMAGE_CAMERA android.media.action.IMAGE_CAPTURE; do
    def="$(dsh cmd package resolve-activity --brief -a "$action" 2>/dev/null | activity_packages | awk 'NR == 1')"
    if [ -n "$def" ] && [ "$def" != android ] && [ "$def" != "$APP_PACKAGE" ]; then printf '%s\n' "$def"; return 0; fi
    candidates="$(query_packages -a "$action" | grep -vx -e android -e "$APP_PACKAGE" || true)"
    for pkg in $candidates; do
      [ -z "$first" ] && first="$pkg"
      if is_system_package "$pkg"; then printf '%s\n' "$pkg"; return 0; fi
    done
    if [ -n "$first" ]; then printf '%s\n' "$first"; return 0; fi
  done
  return 1
}

# Every package that can open a photo or a video (excluding Micamera itself).
media_viewer_packages() {
  {
    query_packages -a android.intent.action.VIEW -d content://media/external/images/media/1 -t image/jpeg
    query_packages -a android.intent.action.VIEW -d content://media/external/video/media/1 -t video/mp4
    query_packages -a com.android.camera.action.REVIEW -d content://media/external/images/media/1 -t image/jpeg
  } | sort -u | grep -vx -e "$APP_PACKAGE" -e android || true
}

launcher_packages() { query_packages -a android.intent.action.MAIN -c android.intent.category.HOME; }
keyboard_packages() { dsh ime list -s -a 2>/dev/null | awk -F/ 'NF { print $1 }' | sort -u; }
user_facing_packages() { query_packages -a android.intent.action.MAIN -c android.intent.category.LAUNCHER; }

# Maps the phone's ABI list to the LocalSend APK flavor. Prints e.g. "arm32v7".
localsend_flavor() {
  local abilist abi
  abilist="$(prop ro.product.cpu.abilist)"
  [ -n "$abilist" ] || abilist="$(prop ro.product.cpu.abi)"
  localsend_flavor_for "$abilist"
}

localsend_flavor_for() {   # pure: "arm64-v8a,armeabi-v7a" -> arm64v8
  local abi
  for abi in $(printf '%s' "$1" | tr ',' ' '); do
    case "$abi" in
      arm64-v8a) echo arm64v8; return 0 ;;
      armeabi-v7a) echo arm32v7; return 0 ;;
      x86_64) echo x64; return 0 ;;
    esac
  done
  return 1
}

# ---- Disable-list safety ----

# is_protected PKG CAMERA_PKG -> 0 if PKG must never be disabled.
PROTECTED_RUNTIME=""
load_runtime_protection() {   # call once after select_device; caches launchers/keyboards
  local cam="${1:-}"
  local ls_pkg=""
  [ "$ENABLE_LOCALSEND" = true ] && ls_pkg=org.localsend.localsend_app
  # Space-separated config lists are split on purpose.
  # shellcheck disable=SC2086
  PROTECTED_RUNTIME="$(printf '%s\n' "$APP_PACKAGE" "$cam" "$ls_pkg" $NEVER_DISABLE_PACKAGES $EXTRA_ALLOWED_PACKAGES \
    "$(launcher_packages)" "$(keyboard_packages)" | grep . | sort -u)"
}

is_protected() {
  local pkg="$1" line
  has_line "$PROTECTED_RUNTIME" "$pkg" && return 0
  while IFS= read -r line; do
    case "$line" in ''|'#'*) continue ;; esac
    case "$line" in
      *'*') case "$pkg" in "${line%\*}"*) return 0 ;; esac ;;
      *) [ "$pkg" = "$line" ] && return 0 ;;
    esac
  done < "$MICAMERA_ROOT/scripts/data/never-disable.txt"
  return 1
}

read_list() { grep -v '^[[:space:]]*#' "$1" | awk '{ print $1 }' | grep . || true; }
