val taskGroup = "pixelxpert"

tasks.register("buildCanary") {
	group = taskGroup
	description = "Builds a Canary APK with count-based versioning"

	finalizedBy("incrementCanaryVersion")
		.finalizedBy("assembleRelease")
		.finalizedBy("createZip")
}

tasks.register("buildStable") {
	group = taskGroup
	description = "Builds a Stable APK with Git Tag versioning"

	finalizedBy("incrementStableVersion")
		.finalizedBy("assembleRelease")
		.finalizedBy("createZip")
}

tasks.register<IncrementVersionTask>("incrementCanaryVersion") {
	group = taskGroup
	description = "Increments the canary version and saves it to the related files"

	versionFile.set(rootProject.file("version.properties"))

	stable.set(false)

	filesToUpdate.from(
		rootProject.file("MagiskModBase/module.prop"),
		rootProject.file("latestCanary.json"),
		rootProject.file("MagiskModuleUpdate_Xposed.json"),
		rootProject.file("MagiskModuleUpdate_Full.json"),
	)
	targetVersionName.set(getVersionName())
}

tasks.register<IncrementVersionTask>("incrementStableVersion") {
	group = taskGroup
	description = "Increments the stable version and saves it to the related files"

	versionFile.set(rootProject.file("version.properties"))
	stable.set(true)
	filesToUpdate.from(
		rootProject.file("MagiskModBase/module.prop"),
		rootProject.file("latestStable.json"),
		rootProject.file("MagiskModuleUpdate.json"),
		rootProject.file("MagiskModuleUpdate_Full.json"),
		rootProject.file("MagiskModuleUpdate_Xposed.json"),
	)
	targetVersionName.set(getVersionName())
}

// Leave the AGP output in place so incremental builds and Android Studio
// can still find the APK named in output-metadata.json.
val releaseApk = layout.buildDirectory.file("outputs/apk/release/app-release.apk")
val blazer16 = providers.gradleProperty("blazer16").orNull == "true"

val exportBlazerApk = tasks.register<Copy>("exportBlazerApk") {
	dependsOn("assembleRelease")
	onlyIf { blazer16 }
	from(releaseApk)
	rename { "PixelXpert-Next-blazer16.apk" }
	into(rootProject.file("output"))
}

tasks.register<Zip>("createZip") {
	group = taskGroup
	description = "Creates the final Magisk module file"

	mustRunAfter("incrementCanaryVersion")
	mustRunAfter("incrementStableVersion")
	dependsOn("assembleRelease")

	val base = rootProject.file("MagiskModBase")
	from(base) {
		if (blazer16) exclude("module.prop")
	}
	// CI normally copies module.prop from the px_files branch. A source
	// archive lacks it, and the special build must never use CI's update URL.
	if (blazer16 || !base.resolve("module.prop").exists()) {
		val version = getVersionName() + if (blazer16) "-blazer16" else ""
		val code = getVersionCode()
		inputs.property("moduleVersion", version)
		inputs.property("moduleCode", code)
		from("packaging/module.prop") {
			expand(
				"version" to version,
				"code" to code,
				"device" to if (blazer16) "Pixel 10 Pro / Android 16 API 36.1" else "Pixel / Android 17+",
			)
		}
	}
	if (blazer16) {
		from("packaging/blazer16")
		dependsOn(exportBlazerApk)
	}
	val apk = releaseApk.get().asFile
	from(apk) { rename { "PixelXpert-Next.apk" } }
	doFirst { check(apk.isFile) { "Missing release APK: $apk" } }

	destinationDirectory.set(file("../output"))
	archiveFileName.set(if (blazer16) "PixelXpert-Next-blazer16.zip" else "PixelXpert-Next.zip")
}
