PKGNAME="sh.anirudhgupta109.pxn"
LEGACY_PKGNAME="sh.siava.pixelxpert"
MAGISKDBPATH="/data/adb/magisk.db"


prepareSQL(){
	unzip $ZIPFILE sqlite3 -d $TMPDIR/ > /dev/null
	chmod +x $TMPDIR/sqlite3

	SQLITEPATH="$TMPDIR/sqlite3"
}

# runSQL "database path" "command" - then you can use $SQLRESULT to read the outcome
runSQL(){
	SQLRESULT=$($SQLITEPATH $DBPATH "$CMD")
}

#grant silent root access to given UID
grantRootUID(){
	if [ -z "$1" ]; then
		ui_print "- Error: No UID provided for root grant"
		return 1
	fi
	DBPATH=$MAGISKDBPATH
	
	#new record - older magisk compatibility
	CMD="insert into policies (uid, package_name, policy, until, logging, notification) values ($1, '$2', 2, 0, 1, 0);" && runSQL
	#new record
	CMD="insert into policies (uid, policy, until, logging, notification) values ($1, 2, 0, 1, 0);" && runSQL
	#previously present record
	CMD="update policies set policy = 2, until = 0, logging = 1, notification = 0 where uid = $1;" && runSQL
}


#grant root access to given package name
grantRootPkg(){
	ui_print "- 	Granting root access to $1..."
	UID=$(pm list packages -U $1 --user 0 | grep ":$1 " | awk -F 'uid:' '{ print $2 }' | cut -d ',' -f 1)

	grantRootUID $UID $1
}

#grant root access to required apps
grantRootApps(){
	grantRootPkg $PKGNAME
}

assertPixelRom() {
	for parent in /product/priv-app /system_ext/priv-app /system/priv-app; do
		if find "$parent" -maxdepth 1 -name 'TipsPrebuilt*' -print -quit 2>/dev/null | grep -q .; then
			return 0
		fi
	done
	abort "Pixel stock ROM required (TipsPrebuilt missing)."
}

assertPlatform() {
	device=$(getprop ro.product.device)
	sdk=$(getprop ro.build.version.sdk)
	full=$(getprop ro.build.version.sdk_full)
	build=$(getprop ro.build.id)
	ui_print "- $device / Android API $sdk ($full) / $build"
	if [ -f "$MODPATH/blazer16" ]; then
		if [ "$device" != blazer ] || [ "$sdk" != 36 ] || [ "$full" != 36.1 ] ||
			[ "$(getprop ro.product.cpu.abi)" != arm64-v8a ]; then
			abort "This build requires Pixel 10 Pro (blazer), arm64, Android 16 API 36.1."
		fi
	elif [ "$sdk" -lt 37 ] || ! echo "$build" | grep -q '[CD][DP][1-5]'; then
		abort "Standard ZIP requires a supported Android 17+ Pixel build. For blazer API 36.1 use the blazer16 ZIP."
	fi
}

assertPixelRom
assertPlatform
[ -s "$MODPATH/PixelXpert-Next.apk" ] || abort "Missing or empty PixelXpert-Next.apk"
. "$MODPATH/install-app.sh" || abort "Missing APK installer"
set_perm "$MODPATH/service.sh" 0 0 0755
set_perm "$MODPATH/action.sh" 0 0 0755
set_perm "$MODPATH/sqlite3" 0 0 0755

if pm list packages --user 0 | grep -Fxq "package:$LEGACY_PKGNAME"; then
	abort "Legacy PixelXpert is installed. Back up settings and remove it manually first."
fi

ui_print '- Installing PixelXpert-Next app...'
if install_app "$MODPATH"; then
	ui_print "- App installed. Open PixelXpert-Next from the launcher or Module Action."
else
	ui_print "- $(cat "$MODPATH/install.log")"
	ui_print "- Will retry after reboot. Module Action will also retry and report errors."
fi

# A system build of this package is wiped by Android on the next boot, once the
# system folder it lived in stops being mounted. The APK has to go back on at
# that point, so the boot service keeps the retry flag for it.
if pm list packages -s | grep -Fxq "package:$PKGNAME"; then
	touch "$MODPATH/install_needed"
fi

if [ -f "$MODPATH/blazer16" ]; then
	ui_print "- 请在 KernelSU 的「超级用户」中为 PixelXpert-Next 授权。"
	ui_print "- 在 LSPosed 启用模块并确认作用域，重启后通过桌面图标或模块「操作」打开。"
elif [ -n "$MAGISK_VER_CODE" ] && [ "$KSU" != "true" ] && [ "$APATCH" != "true" ] && [ ! -f "$MODPATH/install_needed" ]; then
	prepareSQL
	grantRootApps
else
	ui_print "- Grant root to PixelXpert-Next manually in your root manager."
fi

ui_print "- Enable PixelXpert-Next in LSPosed (API 102) and select the required scopes."
ui_print "- Reboot to activate. Configure features in the app."
