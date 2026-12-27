package sh.anirudhgupta109.pxn

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.topjohnwu.superuser.ipc.RootService
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import sh.anirudhgupta109.pxn.data.PrefStore
import sh.anirudhgupta109.pxn.di.pxnModule
import sh.anirudhgupta109.pxn.service.RootProvider
import sh.anirudhgupta109.pxn.ui.prefs.applyAppLocale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Application entry point for the standalone Compose rewrite.
 *
 * It also owns the connection to the Xposed framework, because that is
 * process-wide state with a single owner: the Hooks page and any future
 * feature that needs the framework all ask here rather than each binding
 * their own listener.
 */
class PxnApp : android.app.Application() {

	/**
	 * The framework's service, or null when no Xposed implementation is
	 * active. Read from the main thread by the UI, written by the binder
	 * thread, hence the volatility.
	 */
	@Volatile
	var xposedService: XposedService? = null
		private set

	private val xposedServiceWaiters = mutableListOf<(XposedService) -> Unit>()

	override fun onCreate() {
		super.onCreate()
		instance = this

		startKoin {
			androidContext(this@PxnApp)
			modules(pxnModule)
		}

		// Must happen before the content provider that serves the hooks is
		// created (Android makes providers after Application.onCreate), or
		// ExtendedRemotePreferences would see "not ready" and swallow every
		// preference change the mod packs are waiting for.
		//
		// Direct boot is the exception: this process may be started pre-unlock
		// by the directBootAware provider, in which case markReady defers the
		// write to ACTION_USER_UNLOCKED instead of throwing out of onCreate.
		PrefStore.markReady(this)
		applyAppLocale(this, PrefStore.open(this).getString("appLanguage", null))

		createNotificationChannel()
		bindXposedService()
	}

	/**
	 * The update channel, created before anything can post to it: a
	 * notification posted against an unknown channel is dropped on Android
	 * 8 and up rather than merely mis-categorised.
	 */
	private fun createNotificationChannel() {
		val manager = getSystemService(NotificationManager::class.java) ?: return
		manager.createNotificationChannel(
			NotificationChannel(
				Constants.UPDATES_CHANNEL_ID,
				getString(R.string.update_channel_name),
				NotificationManager.IMPORTANCE_DEFAULT,
			),
		)
	}

	/**
	 * Registers for framework bind/death callbacks: `XposedServiceHelper`
	 * delivers on the binder thread and the framework may die and come back,
	 * so the holder has to be updated wherever that happens rather than at
	 * the moment a screen happens to ask.
	 */
	private fun bindXposedService() {
		XposedServiceHelper.registerListener(
			object : XposedServiceHelper.OnServiceListener {
				override fun onServiceBind(service: XposedService) {
					xposedService = service

					val waiters = synchronized(xposedServiceWaiters) {
						xposedServiceWaiters.toList().also { xposedServiceWaiters.clear() }
					}
					waiters.forEach { waiter -> mainThreadHandler.post { waiter(service) } }
				}

				override fun onServiceDied(service: XposedService) {
					xposedService = null
				}
			},
		)
	}

	// -----------------------------------------------------------------------
	// libsu root service
	//
	// It lives on the Application because the splash screen waits on it
	// before letting the user in, and the connection has to outlive any single
	// activity.
	//
	// libsu's RootService extends android.content.ContextWrapper rather than
	// android.app.Service: it is spawned as a root process and bound through
	// libsu's own IPC, so nothing about it is declared in the manifest.
	// -----------------------------------------------------------------------

	private val mainThreadHandler = Handler(Looper.getMainLooper())
	private var rootServiceIPC: IRootProviderService? = null

	/** Called on the main thread. A disconnect or timeout is not a successful bind. */
	suspend fun connectRootService(): Boolean {
		if (rootServiceIPC?.asBinder()?.isBinderAlive == true) return true
		repeat(2) {
			val result = CompletableDeferred<Boolean>()
			val connection = object : ServiceConnection {
				override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
					rootServiceIPC = IRootProviderService.Stub.asInterface(service)
					result.complete(rootServiceIPC != null)
				}

				override fun onServiceDisconnected(name: ComponentName?) {
					rootServiceIPC = null
					result.complete(false)
				}
			}
			var connected = false
			try {
				runCatching { RootService.bind(Intent(this, RootProvider::class.java), connection) }
					.onFailure { result.complete(false) }
				connected = withTimeoutOrNull(5_000) { result.await() } == true &&
					rootServiceIPC?.asBinder()?.isBinderAlive == true
				if (connected) return true
			} finally {
				if (!connected) runCatching { RootService.unbind(connection) }
			}
		}
		return false
	}

	/**
	 * Hands [callback] the framework service, on the main thread, once it is
	 * bound.
	 *
	 * The wait matters: binding is asynchronous, and a screen that asked the
	 * instant it appeared would see nothing and conclude the module was
	 * inactive. A framework that never binds simply never calls back.
	 */
	fun getXposedService(callback: (XposedService) -> Unit) {
		val service = xposedService
		if (service != null) {
			mainThreadHandler.post { callback(service) }
			return
		}

		synchronized(xposedServiceWaiters) { xposedServiceWaiters.add(callback) }
	}

	companion object {
		@Volatile
		private var instance: PxnApp? = null

		@JvmStatic
		fun get(): PxnApp = requireNotNull(instance) { "PxnApp not initialized" }
	}
}
