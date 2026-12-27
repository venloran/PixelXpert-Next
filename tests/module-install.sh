#!/usr/bin/env bash
# Host-only simulation of the KernelSU installer and boot scripts. No adb or su.
set -eu
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
export MODPATH="$work/module" KSU=true APATCH=false MAGISK_VER_CODE='' TMPDIR="$work" ZIPFILE=mock.zip
mkdir "$MODPATH"
cp MagiskModBase/*.sh "$MODPATH/"
printf 'apk' > "$MODPATH/PixelXpert-Next.apk"
touch "$MODPATH/blazer16"
pkg=sh.anirudhgupta109.pxn
device=blazer sdk=36 full=36.1 build=BP4A.251205.006.E1 tips=true
getprop() {
    case "$1" in
        ro.product.device) echo "$device";;
        ro.product.cpu.abi) echo arm64-v8a;;
        ro.build.version.sdk) echo "$sdk";;
        ro.build.version.sdk_full) echo "$full";;
        ro.build.id) echo "$build";;
        sys.boot_completed) echo 1;;
    esac
}
find() { if "$tips"; then echo "/product/priv-app/TipsPrebuilt_v6"; fi; }
abort() { echo "$*"; exit 1; }
ui_print() { echo "$*"; }
set_perm() { test -f "$1"; }
unzip() { touch "$TMPDIR/sqlite3"; }
pm() {
    case "$1" in
        list)
            if [ -f "$work/legacy" ]; then echo package:sh.siava.pixelxpert; fi
            return 0;;
        path) test -f "$work/installed" && echo package:/data/app/base.apk;;
        install)
            echo "$*" >> "$work/attempts"
            if [ -f "$work/fail" ]; then
                echo 'Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]' >&2
                return 1
            fi
            [ "$*" = 'install --user 0 -r -S 3' ] && [ "$(cat)" = apk ] || return 1
            touch "$work/installed"
            echo Success;;
        *) echo "unexpected pm $*" >&2; exit 10;;
    esac
}
am() { echo "$*" > "$work/started"; }
install_zip() { (set +eu; . "$MODPATH/customize.sh"); }
run_script() { (set +eu; BASH_ARGV0="$MODPATH/$1"; . "$0"); }
reject() {
    if install_zip > "$work/out"; then echo "Unexpected install: $*"; exit 1; fi
    test ! -f "$work/attempts"
}
device=mustang reject 'different Pixel'
sdk=35 reject 'Android 15'
full=36.0 reject 'before QPR2'
tips=false reject 'missing Pixel ROM'
touch "$work/legacy"
reject 'legacy app must not be removed automatically'
rm "$work/legacy"
install_zip
test -f "$work/installed"
test ! -f "$MODPATH/install_needed"
run_script action.sh
grep -Fq "$pkg/.FakeSplashActivity" "$work/started"

# Simulate a failed update even though a previous APK is still present.
touch "$work/fail"
install_zip > "$work/out"
grep -q INSTALL_FAILED_UPDATE_INCOMPATIBLE "$work/out"
test -f "$MODPATH/install_needed"
run_script service.sh || true
test -f "$MODPATH/install_needed"
grep -q INSTALL_FAILED_UPDATE_INCOMPATIBLE "$MODPATH/install.log"
rm "$work/started"
if run_script action.sh > "$work/action-out"; then exit 1; fi
grep -q INSTALL_FAILED_UPDATE_INCOMPATIBLE "$work/action-out"
test ! -f "$work/started"
rm "$work/fail"
run_script service.sh
test ! -f "$MODPATH/install_needed"
test ! -f "$MODPATH/install.log"

# A manual retry must be able to restore the app and open it in one tap.
rm "$work/installed"
touch "$MODPATH/install_needed"
run_script action.sh
test -f "$work/installed"
test ! -f "$MODPATH/install_needed"
grep -Fq "$pkg/.FakeSplashActivity" "$work/started"

rm "$work/attempts" "$MODPATH/blazer16"
reject 'standard APK on Android 16'
sdk=37 full=37.0 build=CP1A.260605.001 install_zip
test -s "$work/attempts"
rm "$work/attempts" "$MODPATH/PixelXpert-Next.apk"
sdk=37 full=37.0 build=CP1A.260605.001 reject 'missing APK'
echo 'PASS: ROM gating, APK stream, KernelSU action, install errors and boot retry'
