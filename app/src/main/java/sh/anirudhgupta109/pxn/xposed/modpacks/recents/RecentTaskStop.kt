package sh.anirudhgupta109.pxn.xposed.modpacks.recents

import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import io.github.libxposed.api.XposedModuleInterface
import sh.anirudhgupta109.pxn.BuildConfig
import sh.anirudhgupta109.pxn.Constants
import sh.anirudhgupta109.pxn.xposed.XPLauncher
import sh.anirudhgupta109.pxn.xposed.XPrefs
import sh.anirudhgupta109.pxn.xposed.XposedModPack
import sh.anirudhgupta109.pxn.xposed.annotations.SystemUIModPack
import sh.anirudhgupta109.pxn.xposed.utils.reflection.Reflection.callMethod
import sh.anirudhgupta109.pxn.xposed.utils.reflection.Reflection.getIntField

/** Accept only an identified Pixel Launcher request for an unlocked user's recent task. */
@SystemUIModPack
class RecentTaskStop(context: Context) : XposedModPack(context) {
	private var ready = false
	private var worker: HandlerThread? = null
	@Volatile private var receiver: StopReceiver? = null

	@Synchronized
	override fun onPackageLoaded(PRParam: XposedModuleInterface.PackageReadyParam) {
		ready = XPLauncher.processName == Constants.SYSTEM_UI_PACKAGE
		onPreferenceUpdated()
	}

	@Synchronized
	override fun onPreferenceUpdated(vararg key: String?) {
		if (!ready || (key.isNotEmpty() && key[0] != Constants.PREF_RECENTS_ACTIONS)) return
		if (!XPrefs.Xprefs.getBoolean(Constants.PREF_RECENTS_ACTIONS, false)) {
			unregister()
			return
		}
		if (receiver != null || mContext.checkSelfPermission(STOP_PERMISSION) != PackageManager.PERMISSION_GRANTED) return

		val thread = HandlerThread("PXN-RecentTaskStop")
		try {
			thread.start()
			val listener = StopReceiver()
			mContext.registerReceiver(
				listener, IntentFilter(ACTION), "android.permission.START_TASKS_FROM_RECENTS",
				Handler(thread.looper), Context.RECEIVER_EXPORTED,
			)
			worker = thread
			receiver = listener
		} catch (t: Throwable) {
			thread.quitSafely()
			Log.w(TAG, "Unable to register task receiver", t)
		}
	}

	@Synchronized
	override fun onUnloaded() {
		ready = false
		unregister()
	}

	private fun unregister() {
		val old = receiver ?: return
		receiver = null
		runCatching { mContext.unregisterReceiver(old) }
		worker?.quitSafely()
		worker = null
	}

	private inner class StopReceiver : BroadcastReceiver() {
		override fun onReceive(context: Context, intent: Intent) {
			if (receiver !== this || !isOrderedBroadcast || intent.action != ACTION ||
				intent.`package` != Constants.SYSTEM_UI_PACKAGE || sentFromPackage != Constants.LAUNCHER_PACKAGE
			) return
			try {
				if (sentFromUid != context.packageManager.getPackageUid(Constants.LAUNCHER_PACKAGE, 0)) return
				resultCode = REFUSED
				val pkg = intent.getStringExtra("pkg") ?: return
				val user = intent.getParcelableExtra("user", UserHandle::class.java) ?: return
				if (protectedPackage(pkg) || context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked != false) return
				val users = context.getSystemService(UserManager::class.java) ?: return
				if (user !in users.userProfiles || !users.isUserUnlocked(user)) return
				val target = if (user == Process.myUserHandle()) context else
					callMethod(context, "createContextAsUser", user, 0) as? Context ?: return
				val pm = target.packageManager
				val info = pm.getApplicationInfo(pkg, 0)
				if (user != UserHandle.getUserHandleForUid(info.uid) || !info.enabled ||
					info.flags and ApplicationInfo.FLAG_PERSISTENT != 0
				) return
				val policy = target.getSystemService(DevicePolicyManager::class.java) ?: return
				if (policy.activeAdmins?.any { it.packageName == pkg } == true) return
				if (target.getSystemService(UserManager::class.java)
						?.hasUserRestriction(UserManager.DISALLOW_APPS_CONTROL) != false
				) return

				val id = callMethod(user, "getIdentifier") as Int
				val am = context.getSystemService(ActivityManager::class.java) ?: return
				if (!inRecents(am, pkg, id) || receiver !== this) return
				resultCode = FAILED
				callMethod(am, "forceStopPackageAsUser", pkg, id)
				if (pm.isPackageStopped(pkg)) resultCode = STOPPED
			} catch (t: Throwable) {
				resultCode = FAILED
				Log.w(TAG, "Task stop failed", t)
			}
		}
	}

	@Suppress("DEPRECATION")
	private fun inRecents(am: ActivityManager, pkg: String, id: Int): Boolean =
		am.getRecentTasks(128, 0).any { task ->
			getIntField(task, "userId") == id && (
				task.baseIntent?.component?.packageName == pkg ||
					task.baseActivity?.packageName == pkg || task.origActivity?.packageName == pkg
				)
		}

	internal companion object {
		const val ACTION = BuildConfig.APPLICATION_ID + ".STOP_RECENT_TASK"
		const val STOP_PERMISSION = "android.permission.FORCE_STOP_PACKAGES"
		const val NO_RECEIVER = 0
		const val FAILED = 1
		const val STOPPED = 2
		const val REFUSED = 3
		private const val TAG = "PXN-Recents"

		fun protectedPackage(pkg: String): Boolean =
			pkg.isBlank() || pkg == Constants.SYSTEM_UI_PACKAGE || pkg == Constants.LAUNCHER_PACKAGE ||
				pkg == Constants.SYSTEM_FRAMEWORK_PACKAGE || pkg == BuildConfig.APPLICATION_ID ||
				pkg == "dev.wayne.pixelrecents"
	}
}
