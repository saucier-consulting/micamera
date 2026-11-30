#!/usr/bin/env bash
# Fails if tracked files contain things that look personal: email addresses, home-directory paths,
# hardcoded PINs in app code, device serials, or images with location metadata.
# Run before every commit (scripts/check.sh does).
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1
files="$(git ls-files --cached --others --exclude-standard 2>/dev/null || find . -type f -not -path './.git/*')"
hits=0
scan() {   # scan "why" regex [extra grep args]
  local why="$1" re="$2" out
  # shellcheck disable=SC2086
  out="$(printf '%s\n' "$files" | grep -v -e '^tests/privacy-scan.sh$' -e '\.png$' -e '\.jpg$' | xargs grep -nEI "$re" 2>/dev/null || true)"
  if [ -n "$out" ]; then hits=1; echo "[$why]"; echo "$out" | sed 's/^/    /'; fi
}
scan "email address" '[A-Za-z0-9._%+-]+@(gmail|yahoo|icloud|hotmail|outlook|me)\.com'
scan "home directory path" '(/Users/[A-Za-z]|/home/[a-z][a-z0-9_-]+/)'
scan "hardcoded PIN in app code" '(PIN|Pin|pin)[A-Z_]* *= *"[0-9]{4,}"'
scan "serial-like number (adb serial?)" '(^|[^0-9A-Za-z.])[0-9]{10,}([^0-9A-Za-z]|$)'
for img in $(printf '%s\n' "$files" | grep -Ei '\.(png|jpe?g)$'); do
  if command -v exiftool >/dev/null && exiftool -q -GPSLatitude "$img" | grep . >/dev/null; then hits=1; echo "[GPS metadata] $img"; fi
done
if [ "$hits" = 0 ]; then echo "no personal data patterns found"; else echo "privacy scan FAILED"; exit 1; fi
