# Micamera configuration. Every setting lives here; build.sh and the scripts in scripts/ read this file.
# Edit values in place. Shell syntax: KEY="value", no spaces around "=". Lists are space-separated.
# shellcheck shell=bash
# shellcheck disable=SC2034  # variables are read by the scripts that source this file

# ---- App behavior (baked into the APK by build.sh; rebuild and reinstall after changing) ----

# Camera app package. Empty = auto-detect on the phone (whatever handles the standard
# "open the camera" intent). Set it only if auto-detect picks the wrong app.
# Find candidates with: scripts/inspect.sh -s SERIAL
CAMERA_PACKAGE=""

# LocalSend for beaming photos/videos to another device on the same Wi-Fi.
# true  = setup installs LocalSend from its official GitHub releases, allows it inside the lock,
#         and Micamera shows SEND buttons.
# false = no LocalSend, no SEND buttons.
ENABLE_LOCALSEND="true"

# Extra packages allowed to run inside the lock, e.g. "com.example.drawingapp". Each one is a
# potential way out of the lock if it can open other apps, so add with care.
EXTRA_ALLOWED_PACKAGES=""

# Seconds of idle time on the Micamera home screen before it opens the camera by itself. Any value above 0
# also opens the camera right after boot. 0 = never: the camera only opens when someone taps CAMERA.
AUTO_CAMERA_SECONDS="0"

# After boot, push Micamera to the front a few times in case a system dialog appeared on top
# (some carrier builds show a USB "Allow access to your data?" prompt at boot). Harmless when
# not needed: it does nothing once kid mode is up.
BOOT_REFRONT="true"

# ---- Setup behavior (used by scripts/; no rebuild needed) ----

# Disable well-known Google apps that are installed (list: scripts/data/default-blocklist.txt).
DISABLE_GOOGLE_DEFAULTS="true"

# Disable other apps that can open photos or videos (stock gallery, video player, Photos, ...).
# Without this, tapping a video can show an "Open with" chooser that leads out of the lock.
DISABLE_OTHER_MEDIA_VIEWERS="true"

# Vendor or carrier apps to disable as well, e.g. "com.vendor.weather com.carrier.app".
# scripts/build-disable-list.sh prints every user-facing app on the phone to help pick these.
EXTRA_DISABLE_PACKAGES=""

# Packages that must never be disabled, on top of the built-in safety list
# (scripts/data/never-disable.txt).
NEVER_DISABLE_PACKAGES=""

# LocalSend release to install: "latest" or a tag such as "v1.19.0".
LOCALSEND_VERSION="latest"

# ---- Build ----

# Android SDK build-tools and platform versions. Empty = newest installed. Can also be set in the environment.
BUILD_TOOLS_VERSION="${BUILD_TOOLS_VERSION:-}"
PLATFORM_VERSION="${PLATFORM_VERSION:-}"

# Signing keystore. build.sh creates it on first build. Keep it: updating the installed app
# later requires the same key. It is gitignored.
KEYSTORE="micamera.keystore"
