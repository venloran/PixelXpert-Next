#!/system/bin/sh
MODDIR=${0%/*}
PKGNAME=sh.anirudhgupta109.pxn
. "$MODDIR/install-app.sh"

if [ -f "$MODDIR/install_needed" ]; then
	echo "Retrying PixelXpert-Next APK installation..."
	install_app "$MODDIR" || exit 1
fi
if ! pm path --user 0 "$PKGNAME" 2>/dev/null | grep -q '^package:'; then
	echo "PixelXpert-Next is missing. Reinstall the matching module ZIP."
	exit 1
fi
echo "Grant root in KernelSU and enable PixelXpert-Next in LSPosed (API 102)."
am start --user 0 -n "$PKGNAME/.FakeSplashActivity"
