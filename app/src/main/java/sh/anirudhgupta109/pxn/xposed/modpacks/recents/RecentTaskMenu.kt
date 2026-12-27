package sh.anirudhgupta109.pxn.xposed.modpacks.recents

import android.annotation.SuppressLint
import android.app.BroadcastOptions
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.UserHandle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import io.github.libxposed.api.XposedModuleInterface
import sh.anirudhgupta109.pxn.Constants
import sh.anirudhgupta109.pxn.R
import sh.anirudhgupta109.pxn.xposed.XPLauncher
import sh.anirudhgupta109.pxn.xposed.XPrefs
import sh.anirudhgupta109.pxn.xposed.XposedModPack
import sh.anirudhgupta109.pxn.xposed.annotations.LauncherModPack
import sh.anirudhgupta109.pxn.xposed.utils.reflection.ReflectedClass
import sh.anirudhgupta109.pxn.xposed.utils.reflection.Reflection.callMethod
import sh.anirudhgupta109.pxn.xposed.utils.reflection.Reflection.findMethodExact
import sh.anirudhgupta109.pxn.xposed.utils.reflection.Reflection.getIntField
import sh.anirudhgupta109.pxn.xposed.utils.reflection.Reflection.getObjectField
import sh.anirudhgupta109.pxn.xposed.utils.reflection.Reflection.invokeOriginalMethod
import java.lang.reflect.Method

/** PixelRecents' two native task menus, using the API 102 original-method invoker. */
@LauncherModPack
class RecentTaskMenu(context: Context) : XposedModPack(context) {
	@Volatile private var enabled = false

	override fun onPreferenceUpdated(vararg key: String?) {
		enabled = XPrefs.Xprefs.getBoolean(Constants.PREF_RECENTS_ACTIONS, false)
	}

	override fun onUnloaded() {
		enabled = false
	}

	override fun onPackageLoaded(PRParam: XposedModuleInterface.PackageReadyParam) {
		if (XPLauncher.processName != Constants.LAUNCHER_PACKAGE) return
		val shortcut = ReflectedClass.ofIfPossible(SHORTCUT).clazz ?: return
		for (name in listOf("TaskMenuView", "TaskMenuViewWithArrow")) {
			val menu = ReflectedClass.ofIfPossible("com.android.quickstep.views.$name")
			if (menu.clazz == null) continue
			runCatching {
				val add = findMethodExact(menu.clazz, "addMenuOption", shortcut)
				menu.after(add).run { param ->
					if (!enabled) return@run
					val option = param.args.firstOrNull() ?: return@run
					if (option.javaClass.name != "$SHORTCUT\$AppInfo") return@run
					val view = param.thisObject as? ViewGroup ?: return@run
					runCatching { appendActions(view, add, option) }
						.onFailure { Log.w(TAG, "Cannot extend $name", it) }
				}
			}.onFailure { Log.w(TAG, "Unsupported $name", it) }
		}
	}

	@SuppressLint("DiscouragedApi")
	private fun appendActions(menu: ViewGroup, add: Method, option: Any) {
		// R8 merges shortcut implementations. Only anchor on the actual App info label.
		val res = menu.resources
		val label = getIntField(option, "mLabelResId")
		if (label == 0 || res.getResourceEntryName(label) != "app_info_drop_target_label") return
		val item = getObjectField(option, "mItemInfo") ?: return
		val component = callMethod(item, "getTargetComponent") as? ComponentName ?: return
		val user = getObjectField(item, "user") as? UserHandle ?: return
		if (RecentTaskStop.protectedPackage(component.packageName)) return
		val rows = menu.findViewById<ViewGroup>(res.getIdentifier("menu_option_layout", "id", Constants.LAUNCHER_PACKAGE))
			?: return
		val strings = XPLauncher.moduleResources ?: return
		val stop = strings.getString(R.string.recents_stop)
		val restart = strings.getString(R.string.recents_restart)
		val textId = res.getIdentifier("text", "id", Constants.LAUNCHER_PACKAGE)
		val iconId = res.getIdentifier("icon", "id", Constants.LAUNCHER_PACKAGE)
		if (textId == 0 || iconId == 0) return
		val initial = rows.childCount
		for (i in 0 until initial) {
			// Also recognize rows already inserted by the standalone PixelRecents module.
			val title = rows.getChildAt(i).findViewById<TextView>(textId)?.text?.toString()
			if (title == stop || title == restart || title == "强制停止" || title == "重新启动") return
		}

		var clicked = false
		try {
			for (reopen in listOf(false, true)) {
				val index = rows.childCount
				invokeOriginalMethod(add, menu, arrayOf(option))
				check(rows.childCount == index + 1)
				val row = rows.getChildAt(index)
				val text = row.requireViewById<TextView>(textId)
				val title = if (reopen) restart else stop
				text.text = title
				row.requireViewById<View>(iconId).background = ActionIcon(reopen, text.currentTextColor)
				row.contentDescription = title
				row.setOnClickListener {
					if (clicked || !enabled) return@setOnClickListener
					clicked = true
					runCatching {
						callMethod(option, "dismissTaskMenuView")
						requestStop(component, user, reopen)
					}.onFailure {
						Log.w(TAG, "Task action failed", it)
						message(R.string.recents_failed)
					}
				}
			}
		} catch (t: Throwable) {
			// Never leave a clone of App info with its original click action.
			while (rows.childCount > initial) rows.removeViewAt(initial)
			throw t
		}
	}

	private fun requestStop(component: ComponentName, user: UserHandle, reopen: Boolean) {
		val launcher = requireNotNull(mContext.getSystemService(LauncherApps::class.java))
		val main = if (reopen) resolveMain(launcher, component, user) else null
		if (reopen && main == null) {
			message(R.string.recents_no_main)
			return
		}

		val request = Intent(RecentTaskStop.ACTION).setPackage(Constants.SYSTEM_UI_PACKAGE)
			.addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY or Intent.FLAG_RECEIVER_FOREGROUND)
			.putExtra("pkg", component.packageName)
			.putExtra("user", user)
		val options = BroadcastOptions.makeBasic().setShareIdentityEnabled(true)
		val result = object : BroadcastReceiver() {
			override fun onReceive(context: Context, intent: Intent) {
				when (resultCode) {
					RecentTaskStop.STOPPED -> {
						if (main == null) {
							message(R.string.recents_stopped)
						} else {
							runCatching { launcher.startMainActivity(main, user, null, null) }
								.onFailure { message(R.string.recents_reopen_failed) }
						}
					}
					RecentTaskStop.NO_RECEIVER -> message(R.string.recents_scope_missing)
					RecentTaskStop.REFUSED -> message(R.string.recents_refused)
					else -> message(R.string.recents_failed)
				}
			}
		}
		mContext.sendOrderedBroadcast(
			request, RecentTaskStop.STOP_PERMISSION, options.toBundle(), result,
			null, RecentTaskStop.NO_RECEIVER, null, null,
		)
	}

	private fun resolveMain(launcher: LauncherApps, component: ComponentName, user: UserHandle): ComponentName? {
		var first: ComponentName? = null
		for (entry in launcher.getActivityList(component.packageName, user)) {
			val candidate = entry.componentName
			if (candidate.packageName != component.packageName || candidate.className.endsWith("AppDetailsActivity") ||
				!entry.activityInfo.exported || !entry.activityInfo.enabled
			) continue
			if (candidate == component) return candidate
			if (first == null) first = candidate
		}
		return first
	}

	private fun message(id: Int) {
		val label = XPLauncher.moduleResources?.getString(id) ?: return
		Toast.makeText(mContext, label, Toast.LENGTH_SHORT).show()
	}

	private companion object {
		const val TAG = "PXN-Recents"
		const val SHORTCUT = "com.android.launcher3.popup.SystemShortcut"
	}
}
