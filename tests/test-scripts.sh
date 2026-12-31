#!/usr/bin/env bash
# Offline tests for scripts/lib.sh and the device-selection safety rules. Uses tests/fake-adb; no phone needed.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1
export ADB="$PWD/tests/fake-adb"
export FAKE_LOG; FAKE_LOG="$(mktemp)"
pass=0; failn=0
t() {   # t "name" expected_exit command...
  local name="$1" want="$2"; shift 2
  local out code
  out="$("$@" 2>&1)"; code=$?
  if [ "$code" = "$want" ]; then pass=$((pass + 1)); else failn=$((failn + 1)); echo "FAIL: $name (exit $code, want $want)"; echo "$out" | sed 's/^/    /'; fi
  LAST_OUT="$out"
}
expect_out() { if grep -q -- "$1" <<<"$LAST_OUT"; then pass=$((pass + 1)); else failn=$((failn + 1)); echo "FAIL: output lacks '$1'"; echo "$LAST_OUT" | sed 's/^/    /'; fi; }

sel() { bash -c '. scripts/lib.sh; parse_common_args "$@"; select_device "${REQ:-0}"; echo "selected=$SERIAL"' _ "$@"; }

FAKE_DEVICES="" t "no device" 1 sel; expect_out "no device attached"
FAKE_DEVICES="AAA device" t "single device auto-picked" 0 sel; expect_out "selected=AAA"
FAKE_DEVICES="AAA device\nBBB device" t "two devices, no serial: refuse" 1 sel; expect_out "refusing to guess"
FAKE_DEVICES="AAA device\nBBB device" t "two devices, -s BBB" 0 sel -s BBB; expect_out "selected=BBB"
FAKE_DEVICES="AAA device\nBBB device" t "two devices, -sBBB" 0 sel -sBBB; expect_out "selected=BBB"
FAKE_DEVICES="AAA device\nBBB device" ANDROID_SERIAL=AAA t "ANDROID_SERIAL" 0 sel; expect_out "selected=AAA"
FAKE_DEVICES="AAA device" t "unknown serial" 1 sel -s ZZZ; expect_out "not attached"
FAKE_DEVICES="AAA unauthorized" t "unauthorized explains fix" 1 sel; expect_out "Always allow"
FAKE_DEVICES="AAA device" REQ=1 t "changing scripts need explicit -s" 1 sel; expect_out "explicit serial"
FAKE_DEVICES="AAA device" REQ=1 t "explicit -s accepted" 0 sel -s AAA
FAKE_DEVICES="AAA device\nBBB device" t "lockdown refuses without -s" 1 scripts/lockdown.sh --yes; expect_out "refusing to guess"
FAKE_DEVICES="AAA device" t "lockdown needs -s even with one phone" 1 scripts/lockdown.sh --yes; expect_out "explicit serial"
FAKE_DEVICES="AAA device" t "undo needs -s even with one phone" 1 scripts/undo.sh --yes; expect_out "explicit serial"

# Every adb call made through the scripts carried -s (fake-adb exits 97 otherwise, and we check the log).
if grep -v '^devices$' "$FAKE_LOG" | grep -v '^-s ' >/dev/null; then failn=$((failn + 1)); echo "FAIL: adb called without -s:"; grep -v '^devices$' "$FAKE_LOG" | grep -v '^-s '; else pass=$((pass + 1)); fi

lib() { FAKE_DEVICES="AAA device" bash -c '. scripts/lib.sh; SERIAL=AAA; '"$1"; }
t "flavor arm32" 0 lib 'localsend_flavor_for armeabi-v7a,armeabi'; expect_out "^arm32v7$"
t "flavor arm64 preferred" 0 lib 'localsend_flavor_for arm64-v8a,armeabi-v7a,armeabi'; expect_out "^arm64v8$"
t "flavor x86_64" 0 lib 'localsend_flavor_for x86_64,arm64-v8a'; expect_out "^x64$"
t "flavor unknown" 1 lib 'localsend_flavor_for mips'
t "flavor from phone" 0 lib 'localsend_flavor'; expect_out "^arm32v7$"
t "protected exact" 0 lib 'is_protected com.android.systemui'
t "protected prefix" 0 lib 'is_protected com.android.providers.media'
t "protected self" 0 lib 'PROTECTED_RUNTIME="com.example.cam"; is_protected com.example.cam'
t "not protected" 1 lib 'is_protected com.google.android.youtube'
t "parse query-activities" 0 lib 'printf "priority=0 preferredOrder=0\n  com.a.b/.Main\ncom.c.d/com.c.d.X\nnot a line\n" | activity_packages | tr "\n" " "'; expect_out "com.a.b com.c.d"
t "parse accounts" 0 lib 'dsh() { printf "User UserInfo{0:Owner:c13}:\n  Accounts: 2\n"; }; account_count'; expect_out "^2$"
t "parse device owner" 0 lib 'dsh() { printf "Device Owner: \n  admin=ComponentInfo{com.x.y/com.x.y.Admin}\n  name=\n"; }; device_owner'; expect_out "^com.x.y$"
t "no device owner" 0 lib 'dsh() { printf "Current Device Policy Manager state:\n"; }; device_owner'

# Regression guards for bugs found on the emulator (see CHANGELOG 0.1.1).
lint() { if grep -qE -- "$2" "$3"; then pass=$((pass + 1)); else failn=$((failn + 1)); echo "FAIL: $1 ($3 lacks /$2/)"; fi; }
# shellcheck disable=SC2016  # literal $ in the pattern
lint "lockdown waits for Android to save disabled states" 'sleep "\$SETTLE_SECONDS"' scripts/lockdown.sh
lint "HomeActivity doesn't re-apply the allowlist while paused" 'if \(!paused\) applyPolicies\(\);' app/src/com/saucierconsulting/micamera/HomeActivity.java
lint "parent exit clears the allowlist for every task" 'setLockTaskPackages\(admin, new String\[0\]\)' app/src/com/saucierconsulting/micamera/HomeActivity.java
lint "power menu stays available in the lock" 'LOCK_TASK_FEATURE_GLOBAL_ACTIONS' app/src/com/saucierconsulting/micamera/HomeActivity.java
lint "gallery can delete the camera app's files" 'requestLegacyExternalStorage="true"' app/AndroidManifest.xml
if grep -qx 'com.google.android.apps.youtube.music' scripts/data/default-blocklist.txt; then
  failn=$((failn + 1)); echo "FAIL: YouTube Music is in the default blocklist, so the parent switch can't work"
else pass=$((pass + 1)); fi

rm -f "$FAKE_LOG"
echo "script tests: $pass passed, $failn failed"
[ "$failn" = 0 ]
