"""Run after :app:createZip -Pblazer16=true. No device or root required."""
from hashlib import sha256
from pathlib import Path
from xml.etree import ElementTree
from zipfile import ZipFile


root = Path(__file__).resolve().parents[1]
bundle = root / "output/PixelXpert-Next-blazer16.zip"
apk = bundle.with_suffix(".apk")
with ZipFile(bundle) as module:
    assert module.testzip() is None, "Corrupt module ZIP"
    assert module.read("PixelXpert-Next.apk") == apk.read_bytes()
    assert module.read("blazer16") == (root / "app/packaging/blazer16").read_bytes()
    props = module.read("module.prop").decode().splitlines()
    assert "id=PixelXpert-Next" in props
    assert not any(line.startswith("updateJson=") for line in props)
    for script in ("customize.sh", "service.sh", "install-app.sh", "action.sh"):
        data = module.read(script)
        assert b"\r" not in data and data == (root / "MagiskModBase" / script).read_bytes(), script

release = root / "app/build/outputs/apk/release/app-release.apk"
assert release.read_bytes() == apk.read_bytes(), "Stale exported APK"
manifests = root / "app/build/intermediates/merged_manifests/release"
manifest = ElementTree.parse(next(manifests.rglob("AndroidManifest.xml"))).getroot()
android = "{http://schemas.android.com/apk/res/android}"
assert manifest.get("package") == "sh.anirudhgupta109.pxn"
assert manifest.find("uses-sdk").get(android + "minSdkVersion") == "36"
assert manifest.get(android + "versionName").endswith("-blazer16")
assert "version=" + manifest.get(android + "versionName") in props
assert "versionCode=" + manifest.get(android + "versionCode") in props
assert any(
    alias.get(android + "enabled") == "true"
    and alias.get(android + "exported") == "true"
    and alias.get(android + "targetActivity").endswith(".FakeSplashActivity")
    and any(c.get(android + "name") == "android.intent.category.LAUNCHER"
            for c in alias.findall("intent-filter/category"))
    for alias in manifest.findall("application/activity-alias")
), "Missing launcher entry"

with ZipFile(apk) as package:
    api = package.read("META-INF/xposed/module.prop").splitlines()
    assert b"minApiVersion=102" in api
    assert b"com.android.systemui" in package.read("META-INF/xposed/scope.list").splitlines()
    entry = package.read("META-INF/xposed/java_init.list").strip()
    assert entry == b"sh.anirudhgupta109.pxn.xposed.XPLauncher"
    dex = b"".join(package.read(name) for name in package.namelist() if name.endswith(".dex"))
    assert b"L" + entry.replace(b".", b"/") + b";" in dex, "Missing Xposed class"
    registry = next((root / "app/build/generated/ksp/release").rglob("ModPacks.kt")).read_text("utf8")
    scopes = package.read("META-INF/xposed/scope.list").decode().splitlines()
    for pack, target in (("RecentTaskMenu", "com.google.android.apps.nexuslauncher"),
                         ("RecentTaskStop", "com.android.systemui")):
        assert target in scopes
        assert f'recents.{pack}::class.java, "{target}"' in registry
        assert f"/modpacks/recents/{pack};".encode() in dex
    assert b"sh.anirudhgupta109.pxn.STOP_RECENT_TASK" in dex
    assert b"dev.wayne.pixelrecents.STOP_CARD" not in dex

print("PASS: release APK, launcher, Xposed entry, KernelSU scripts and metadata")
print("SHA-256", sha256(bundle.read_bytes()).hexdigest())
