package sh.anirudhgupta109.pxn.ui.debug

import sh.anirudhgupta109.pxn.ui.debug.model.AuditStatus
import sh.anirudhgupta109.pxn.ui.debug.model.DeviceDetails
import sh.anirudhgupta109.pxn.ui.debug.model.ProcessAuditReport
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object MarkdownGenerator {

	internal fun generate(
		labels: AuditLabels,
		device: DeviceDetails,
		reports: List<ProcessAuditReport>,
		preferences: Map<String, Any?>,
	): String {
		val sb = StringBuilder()
		val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date())

		sb.appendLine("# ${labels["PixelXpert-Next Hook & System Architecture Audit"]}")
		sb.appendLine()
		sb.appendLine("${labels["Generated"]}: $timestamp")
		sb.appendLine()

		// 1. Device Information
		sb.appendLine("## ${labels["Device Information"]}")
		sb.appendLine("- **${labels["Model"]}**: ${device.model} (`${device.device}` / `${device.product}`)")
		sb.appendLine("- **${labels["Manufacturer"]}**: ${device.manufacturer}")
		sb.appendLine("- **${labels["Build Version (Display)"]}**: `${device.buildDisplay}`")
		sb.appendLine("- **${labels["Build ID"]}**: `${device.buildId}`")
		sb.appendLine("- **${labels["Android Version"]}**: Android ${device.androidVersion} (API ${device.sdkInt})")
		sb.appendLine("- **${labels["Security Patch Level"]}**: ${device.securityPatch}")
		sb.appendLine("- **${labels["Supported ABIs"]}**: `${device.supportedAbis}`")
		sb.appendLine("- **${labels["Build Fingerprint"]}**: `${device.fingerprint}`")
		sb.appendLine()

		// 2. High-Level Architecture Assessment
		sb.appendLine("## ${labels["System Architecture Diagnostics"]}")
		val allModules = reports.flatMap { it.safeModules }
		val statusbarMod = allModules.firstOrNull { it.moduleName == "Status Bar" }
		val qsMod = allModules.firstOrNull { it.moduleName == "Quick Settings" }

		if (statusbarMod != null) {
			val legacy = statusbarMod.safeItems.any {
				it.name.contains("HomeStatusBarIconBlockListBinder") && it.status == AuditStatus.PRESENT
			}
			val mode = if (legacy) "Legacy Views Pipeline" else "Compose Statusbar Pipeline"
			sb.appendLine("- **${labels["Status Bar"]}**: ${labels[mode]}")
		}
		if (qsMod != null) {
			val inlined = qsMod.safeItems.any {
				it.name.contains("QuickQuickSettingsRowRepository") && it.status == AuditStatus.INLINED
			}
			val mode = if (inlined) "Inlined QQS Repository (R8)" else "Standard QQS Repository"
			sb.appendLine("- **${labels["Quick Settings"]}**: ${labels[mode]}")
		}
		sb.appendLine()

		// 3. Module Details
		if (allModules.isEmpty()) {
			sb.appendLine("## ${labels["Hook Targets"]}")
			sb.appendLine(
				"*${labels["No process reports received yet. Ensure Xposed/LSPosed is active and hooked processes have replied."]}*",
			)
			sb.appendLine()
		} else {
			allModules.map(labels::display).forEach { module ->
				sb.appendLine("## ${labels["Module"]}: ${module.moduleName}")
				sb.appendLine("- **${labels["Target Process / Package"]}**: `${module.packageName}`")
				if (!module.pipelineSummary.isNullOrBlank()) {
					sb.appendLine("- **${labels["Architecture Summary"]}**: ${module.pipelineSummary}")
				}
				sb.appendLine()

				sb.appendLine("| ${labels["Hook Target"]} | ${labels["Status"]} | ${labels["Utilized by System"]} | ${labels["Details"]} |")
				sb.appendLine("|---|---|---|---|")
				module.safeItems.forEach { item ->
					val statusBadge = when (item.status) {
						AuditStatus.PRESENT -> "✅ ${labels["PRESENT"]}"
						AuditStatus.ABSENT -> "❌ ${labels["ABSENT"]}"
						AuditStatus.INLINED -> "⚠️ ${labels["INLINED"]}"
						AuditStatus.ACTIVE -> "🚀 ${labels["ACTIVE"]}"
						AuditStatus.INACTIVE -> "⏸️ ${labels["INACTIVE"]}"
					}
					val utilizedStr = when (item.utilized) {
						true -> labels["Yes"]
						false -> labels["No"]
						null -> "—"
					}
					sb.appendLine("| `${item.name}` | $statusBadge | $utilizedStr | ${item.detail} |")
				}
				sb.appendLine()
			}
		}

		// 4. Preferences as the hooks see them
		sb.appendLine("## ${labels["PixelXpert Preferences"]}")
		if (preferences.isEmpty()) {
			sb.appendLine("*${labels["Preference store is empty."]}*")
			sb.appendLine()
		} else {
			sb.appendLine("| ${labels["Preference"]} | ${labels["Value"]} |")
			sb.appendLine("|---|---|")
			preferences.entries
				.sortedBy { it.key }
				.forEach { (key, value) ->
					sb.appendLine("| `${cell(key)}` | ${cell(preferenceValue(value, labels))} |")
				}
			sb.appendLine()
		}

		return sb.toString()
	}

	/** Values are stored under a type, so keep the type visible: `"true"` vs `true`. */
	private fun preferenceValue(value: Any?, labels: AuditLabels): String = when (value) {
		null -> "—"
		is String -> if (value.isEmpty()) labels["(empty)"] else "`$value`"
		is Set<*> -> value.joinToString(", ")
		else -> value.toString()
	}

	/** Keeps a key or value from breaking out of its table cell. */
	private fun cell(raw: String): String = raw.replace("\n", " ").replace("|", "\\|")
}
