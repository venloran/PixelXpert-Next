package sh.anirudhgupta109.pxn.ui.debug

import android.content.res.Resources
import sh.anirudhgupta109.pxn.R
import sh.anirudhgupta109.pxn.ui.debug.model.ModuleAuditResult

/** Translate display copies only. Architecture checks need the original service identifiers. */
internal class AuditLabels(private val resources: Resources) {
	private val labels = resources.getStringArray(R.array.audit_labels).associate {
		it.substringBefore('|') to it.substringAfter('|')
	}

	operator fun get(key: String): String = labels[key] ?: key

	private fun describe(value: String): String {
		labels[value]?.let { return it }
		if (!value.endsWith(')') || " (" !in value) return value
		val prefix = value.substringBeforeLast(" (")
		val qualifier = value.substringAfterLast(" (").dropLast(1)
		return "${this[prefix]} (${this[qualifier]})"
	}

	fun display(module: ModuleAuditResult): ModuleAuditResult {
		if (labels.isEmpty()) return module
		val summary = module.pipelineSummary?.let { raw ->
			when {
				raw.startsWith("SYSTEM UTILIZING: COMPOSE STATUSBAR") ||
					raw.startsWith("SYSTEM UTILIZING: LEGACY VIEW STATUSBAR") -> {
					val legacy = raw.startsWith("SYSTEM UTILIZING: LEGACY")
					val icon = if (legacy) R.string.audit_icon_legacy else R.string.audit_icon_compose
					val clock = raw.substringAfter("Clock Subsystem: ", "").removeSuffix(".")
					resources.getString(icon) + " " + describe(clock)
				}
				raw.startsWith("SYSTEM UTILIZING: INLINED QQS") -> resources.getString(R.string.audit_qs_inlined)
				raw.startsWith("SYSTEM UTILIZING: STANDARD QQS") -> resources.getString(R.string.audit_qs_intact)
				else -> this[raw]
			}
		}
		return module.copy(
			moduleName = this[module.moduleName],
			pipelineSummary = summary,
			items = module.safeItems.map { it.copy(name = describe(it.name), detail = describe(it.detail)) },
		)
	}
}
