#!/usr/bin/env bash
# Downloads the LocalSend APK that matches the phone's CPU (from LocalSend's official GitHub releases),
# checks its SHA-256 against the digest GitHub publishes, and installs it.
# Usage: scripts/get-localsend.sh [-s SERIAL] [--download-only] [--force]
#   --download-only  fetch and verify, don't install
#   --force          reinstall even if LocalSend is already installed
# shellcheck source=lib.sh
. "$(dirname "$0")/lib.sh"
parse_common_args "$@"
download_only=0; force=0
for a in ${ARGS[@]+"${ARGS[@]}"}; do
  case "$a" in
    --download-only) download_only=1 ;;
    --force) force=1 ;;
    *) die "unknown option: $a" ;;
  esac
done
select_device 0
command -v curl >/dev/null || die "curl is required"

if [ "$download_only" = 0 ] && [ "$force" = 0 ] && has_package org.localsend.localsend_app; then
  say "LocalSend is already installed on $SERIAL (use --force to reinstall)."
  exit 0
fi

abilist="$(prop ro.product.cpu.abilist)"; [ -n "$abilist" ] || abilist="$(prop ro.product.cpu.abi)"
if flavor="$(localsend_flavor_for "$abilist")"; then
  say "Phone ABIs: $abilist -> LocalSend flavor: $flavor"
else
  flavor="google-play"   # universal APK (all ABIs); much bigger
  warn "no LocalSend build for ABIs '$abilist'; using the universal APK"
fi

if [ "$LOCALSEND_VERSION" = latest ]; then api="https://api.github.com/repos/localsend/localsend/releases/latest"
else api="https://api.github.com/repos/localsend/localsend/releases/tags/$LOCALSEND_VERSION"; fi
json="$(curl -fsSL -H 'Accept: application/vnd.github+json' "$api")" || die "couldn't reach $api"

# Pull name/url/digest of the matching asset without needing jq. (awk reads to the end on purpose:
# exiting early would SIGPIPE the upstream commands and fail under pipefail.)
asset="$(printf '%s' "$json" | tr ',' '\n' | awk -v want="-android-$flavor.apk" '
  /"name":/ { n = $0; sub(/.*"name": *"/, "", n); sub(/".*/, "", n) }
  /"digest":/ { d = $0; sub(/.*"digest": *"/, "", d); sub(/".*/, "", d); if (d ~ /null/) d = "" }
  /"browser_download_url":/ { u = $0; sub(/.*"browser_download_url": *"/, "", u); sub(/".*/, "", u)
    if (!found && substr(n, length(n) - length(want) + 1) == want) { print n " " u " " d; found = 1 } }')"
[ -n "$asset" ] || die "no asset ending in -android-$flavor.apk in that release. Check https://github.com/localsend/localsend/releases"
name="${asset%% *}"; rest="${asset#* }"; url="${rest%% *}"; digest="${rest#* }"; [ "$digest" = "$url" ] && digest=""

mkdir -p "$MICAMERA_ROOT/downloads"
file="$MICAMERA_ROOT/downloads/$name"
if [ ! -s "$file" ]; then
  say "Downloading $url"
  if [ -t 2 ]; then progress=--progress-bar; else progress=-sS; fi
  curl -fL "$progress" -o "$file.part" "$url" && mv "$file.part" "$file"
fi
if [ -n "$digest" ]; then
  want="${digest#sha256:}"
  if command -v shasum >/dev/null; then have="$(shasum -a 256 "$file" | awk '{print $1}')"; else have="$(sha256sum "$file" | awk '{print $1}')"; fi
  [ "$have" = "$want" ] || { rm -f "$file"; die "SHA-256 mismatch for $name (expected $want, got $have). Deleted it."; }
  ok "SHA-256 matches GitHub's published digest"
else
  warn "GitHub published no digest for $name; skipping checksum"
fi
say "APK: $file"
[ "$download_only" = 1 ] && exit 0
dev install -r "$file"
ok "LocalSend installed on $SERIAL"
