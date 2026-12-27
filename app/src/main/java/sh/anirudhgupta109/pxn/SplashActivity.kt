package sh.anirudhgupta109.pxn

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import sh.anirudhgupta109.pxn.BuildConfig
import sh.anirudhgupta109.pxn.theme.PxnTheme
import sh.anirudhgupta109.pxn.util.ModuleInstaller
import sh.anirudhgupta109.pxn.util.PixelGate
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class CheckState { RUNNING, DONE, FAILED }

/** Check the APK target and root before opening settings. */
class SplashActivity : ComponentActivity() {
	private var rootState by mutableStateOf(CheckState.RUNNING)
	private var serviceState by mutableStateOf(CheckState.RUNNING)
	private var pixelState by mutableStateOf(CheckState.RUNNING)
	private var failure by mutableStateOf<CharSequence?>(null)

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()

		lifecycleScope.launch {
			if (!PixelGate.matchesBuild()) {
				pixelState = CheckState.FAILED
				failure = getString(R.string.blazer_build_required)
				return@launch
			}
			if (!withContext(Dispatchers.IO) { ModuleInstaller.hasRoot() }) {
				rootState = CheckState.FAILED
				failure = getString(R.string.root_access_denied)
				return@launch
			}
			rootState = CheckState.DONE

			val reason = withContext(Dispatchers.IO) { PixelGate.evaluate() }
			if (reason != null) {
				pixelState = CheckState.FAILED
				failure = if (BuildConfig.DEBUG) getString(R.string.pixel_not_supported_debug, reason)
					else getString(R.string.pixel_not_supported)
				return@launch
			}
			pixelState = CheckState.DONE

			if (!PxnApp.get().connectRootService()) {
				serviceState = CheckState.FAILED
				failure = getString(R.string.root_service_failed)
				return@launch
			}
			serviceState = CheckState.DONE
			val next = Intent(this@SplashActivity, MainActivity::class.java)
			intent.extras?.let(next::putExtras)
			startActivity(next)
			finish()
		}

		setContent {
			PxnTheme {
				SplashContent(
					rootState = rootState,
					serviceState = serviceState,
					pixelState = pixelState,
					failure = failure,
					onExit = { System.exit(0) },
				)
			}
		}
	}
}

/**
 * Rasterises the launcher icon for display.
 *
 * `R.mipmap.ic_launcher` resolves to an `<adaptive-icon>` XML on API 31+, and
 * `painterResource` refuses those with "Only VectorDrawables and rasterized
 * asset types are supported". There is no raster fallback in this project, so
 * the drawable is drawn into a bitmap once and reused.
 */
@Composable
private fun rememberLauncherIcon(): ImageBitmap {
	val context = LocalContext.current
	return remember(context) {
		val drawable = ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
			?: error("launcher icon missing")

		// Adaptive icons report the size of their layers; fall back rather
		// than let a negative intrinsic size reach Bitmap.createBitmap.
		drawable.toBitmap(
			drawable.intrinsicWidth.takeIf { it > 0 } ?: 256,
			drawable.intrinsicHeight.takeIf { it > 0 } ?: 256,
		).asImageBitmap()
	}
}

@Composable
private fun SplashContent(
	rootState: CheckState,
	serviceState: CheckState,
	pixelState: CheckState,
	failure: CharSequence?,
	onExit: () -> Unit,
) {
	Column(
		modifier = Modifier
			.fillMaxSize()
			.padding(16.dp),
		verticalArrangement = Arrangement.Center,
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Image(
			bitmap = rememberLauncherIcon(),
			contentDescription = null,
			modifier = Modifier.size(120.dp),
		)

		Text(
			text = stringResource(R.string.app_name),
			fontSize = 34.sp,
			color = MaterialTheme.colorScheme.onSurface,
			modifier = Modifier.padding(bottom = 32.dp),
		)

		// IntrinsicSize.Max hugs the widest row, so the block is centred as
		// a whole, the rows share one width, and their icons stay aligned.
		Column(modifier = Modifier.width(IntrinsicSize.Max)) {
			CheckRow(
				label = stringResource(R.string.checking_root_permissions),
				state = rootState,
			)
			CheckRow(
				label = stringResource(R.string.connecting_root_service),
				state = serviceState,
			)
			CheckRow(
				label = stringResource(R.string.checking_pixel_device),
				state = pixelState,
			)
		}
	}

	if (failure != null) {
		// Non-cancelable: an empty onDismissRequest is what makes the back
		// gesture and outside taps do nothing. The only way out is the Exit
		// button.
		AlertDialog(
			onDismissRequest = {},
			confirmButton = {
				TextButton(onClick = onExit) {
					Text(stringResource(R.string.exit))
				}
			},
			text = { Text(failure.toString()) },
		)
	}
}

@Composable
private fun CheckRow(label: String, state: CheckState, modifier: Modifier = Modifier) {
	Row(
		modifier = modifier
			.fillMaxWidth()
			.padding(vertical = 8.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		when (state) {
			CheckState.RUNNING -> CircularProgressIndicator(
				modifier = Modifier.size(32.dp),
				color = colorResource(R.color.launcher_accent),
			)

			// ic_success fills with launcher_accent itself, so no tint.
			CheckState.DONE -> Icon(
				painter = painterResource(R.drawable.ic_success),
				contentDescription = null,
				modifier = Modifier.size(32.dp),
				tint = Color.Unspecified,
			)

			// ic_fail is a white glyph the XML tinted red; painterResource
			// does not carry that tint over, so apply it here.
			CheckState.FAILED -> Icon(
				painter = painterResource(R.drawable.ic_fail),
				contentDescription = null,
				modifier = Modifier.size(32.dp),
				tint = Color(0xFFF44336),
			)
		}

		Text(
			text = label,
			color = MaterialTheme.colorScheme.onSurface,
			modifier = Modifier.padding(start = 8.dp),
		)
	}
}
