#!/usr/bin/env bash
#
# Sable — bring up the emulator with the app installed and demo data loaded, for manual testing.
#
# Deliberately narrow: boot (or reuse) the AVD, install the debug + androidTest APKs, seed the
# encrypted DB, launch the app. It runs NO test suite and builds nothing it doesn't need — the
# androidTest APK is built only because the seeder must live there (the DB is SQLCipher-encrypted
# under a Keystore-wrapped key, so instrumentation, running inside the app's own process, is the
# only honest way to write to it).
#
# Usage:  run.sh [YYYY-MM-DD]
#   no arg  → demo data runs Jan 2025 → end of LAST month (the default; relative to today)
#   arg     → pins the window end instead, for reproducible screenshots
#
set -euo pipefail

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
SDK="$REPO/tools/android-sdk"
ADB="$SDK/platform-tools/adb.exe"
EMULATOR="$SDK/emulator/emulator.exe"
GRADLE="$REPO/tools/gradle-9.6.1-all/gradle-9.6.1/bin/gradle.bat"

AVD="${SABLE_AVD:-sable_test}"
# The DEBUG build carries applicationIdSuffix ".debug" so it can coexist with a release build on the
# same device (that separation is what makes release smoke-testing cheap). The instrumentation APK
# derives its id from the same suffixed base, hence "<id>.test".
PKG="com.hxxp.sable.debug"
RUNNER="$PKG.test/androidx.test.runner.AndroidJUnitRunner"
WINDOW_END="${1:-}"

export ANDROID_SDK_ROOT="$SDK"
: "${JAVA_HOME:=C:\\Program Files\\Eclipse Adoptium\\jdk-25.0.3.9-hotspot}"
export JAVA_HOME

step() { printf '\n=== %s ===\n' "$1"; }

# The repo lives under a file-sync tool that renames colliding files to "<name> (# <reason> <date> <id> #)".
# Observed reasons include "Name clash", "Temporary renamed" and "Edit conflict" - the last of these
# duplicates .dex entries and fails mergeProjectDex with "Type ... is defined multiple times". Match the
# generic "(#...#)" shape rather than one reason, so a new marker kind cannot break the build again.
find "$REPO/app/build" -name "*(#*#)*" -exec rm -rf {} + 2>/dev/null || true

step "Emulator"
if "$ADB" devices | grep -qw "device"; then
    echo "Reusing the device already attached."
else
    echo "Booting AVD '$AVD'…"
    # Detached, with its own log, so this script can exit without taking the emulator down.
    "$EMULATOR" -avd "$AVD" -no-audio -no-boot-anim -gpu auto \
        >"${TMPDIR:-/tmp}/sable-emulator.log" 2>&1 &
    "$ADB" wait-for-device
fi
# wait-for-device only waits for adbd; the framework comes up well after it.
echo -n "Waiting for boot to complete"
until [ "$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; do
    echo -n "."
    sleep 2
done
echo " ready."

step "Install"
"$GRADLE" -p "$REPO" :app:installDebug :app:installDebugAndroidTest --console=plain -q

step "Seed demo data"
# Instrumentation attaches to the app's process; force-stop first so the launch below reads a
# freshly-seeded DB rather than whatever the previous session had cached in memory.
"$ADB" shell am force-stop "$PKG" || true

SEED_ARGS=(-e class com.hxxp.sable.devtools.DemoDataSeeder -e seedDemo true)
[ -n "$WINDOW_END" ] && SEED_ARGS+=(-e windowEnd "$WINDOW_END")

# Clear logcat first: the seeder's summary goes to stdout, which `am instrument` does NOT stream
# back, so it is read from the log afterwards — and it must be THIS run's line, not a stale one.
"$ADB" logcat -c 2>/dev/null || true

SEED_OUT="$("$ADB" shell am instrument -w "${SEED_ARGS[@]}" "$RUNNER" 2>&1)"
echo "$SEED_OUT"

# `am instrument` exits 0 even when the run fails, so assert on its report instead.
if echo "$SEED_OUT" | grep -qE "FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed"; then
    echo "ERROR: seeding failed — the app was NOT launched. See the output above." >&2
    exit 1
fi

# A JUnit assumption failure (the `-e seedDemo true` guard) ALSO reports "OK (1 test)", so passing
# is not evidence the data landed. The summary line is — it is printed only after the row-count
# assertions hold.
SUMMARY="$("$ADB" logcat -d -s System.out:I 2>/dev/null | grep -F "SEEDED demo data" | tail -1 || true)"
if [ -z "$SUMMARY" ]; then
    echo "ERROR: the seeder ran but reported nothing — it was skipped or wrote no data. Not launching." >&2
    exit 1
fi
echo "${SUMMARY#*System.out: }"

step "Launch"
"$ADB" shell am start -n "$PKG/com.hxxp.sable.ui.MainActivity"
echo
echo "Sable is running on the emulator with demo data loaded."
