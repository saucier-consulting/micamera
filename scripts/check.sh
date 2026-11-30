#!/usr/bin/env bash
# Runs every offline check: shellcheck, script tests (fake adb), PinHash unit test, privacy scan.
# No phone or emulator needed. docs/ci-workflow.yml runs this in GitHub Actions.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1
status=0
step() { printf '\n== %s\n' "$1"; }

step "shellcheck"
if command -v shellcheck >/dev/null; then
  shellcheck build.sh config.sh scripts/*.sh tests/*.sh tests/fake-adb && echo "clean" || status=1
else echo "shellcheck not installed; skipped (brew install shellcheck / apt install shellcheck)"; fi

step "script tests"
bash tests/test-scripts.sh || status=1

step "PinHash unit test"
if command -v javac >/dev/null; then
  d="$(mktemp -d)"
  javac -nowarn -d "$d" app/src/com/saucierconsulting/micamera/PinHash.java tests/PinHashTest.java &&
    java -cp "$d" com.saucierconsulting.micamera.PinHashTest || status=1
  rm -rf "$d"
else echo "javac not installed; skipped"; fi

step "privacy scan (no personal data in tracked files)"
bash tests/privacy-scan.sh || status=1

echo
[ "$status" = 0 ] && echo "ALL CHECKS PASSED" || echo "CHECKS FAILED"
exit "$status"
