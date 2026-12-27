# Sourced by customize.sh, service.sh and action.sh. The package manager
# cannot always reopen /data/adb paths. Give it the bytes on stdin instead.
install_app() {
	local dir apk size result
	dir=$1
	apk="$dir/PixelXpert-Next.apk"
	if [ ! -s "$apk" ]; then
		result="Missing or empty PixelXpert-Next.apk"
	else
		size=$(wc -c < "$apk")
		if result=$(pm install --user 0 -r -S "$size" < "$apk" 2>&1) &&
			pm path --user 0 "$PKGNAME" 2>/dev/null | grep -q '^package:'; then
			rm -f "$dir/install_needed" "$dir/install.log"
			return 0
		fi
	fi
	touch "$dir/install_needed"
	printf '%s\n' "APK installation failed for user 0: $result" > "$dir/install.log"
	cat "$dir/install.log"
	return 1
}
