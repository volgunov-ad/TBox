package vad.dashing.tbox.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import vad.dashing.tbox.R
import vad.dashing.tbox.dcl.DclLauncherEnvironmentUiPolicy
import vad.dashing.tbox.dcl.DclLauncherLiveness
import vad.dashing.tbox.ui.theme.tboxCaption

/**
 * «Работа в среде лаунчера DCL» switch. If the DCL launcher package is missing,
 * the switch is locked and a notice is shown. The stored preference is left as-is.
 *
 * Install state is re-read on resume and on DCL [Intent.ACTION_PACKAGE_ADDED] /
 * [Intent.ACTION_PACKAGE_REMOVED] / [Intent.ACTION_PACKAGE_REPLACED], so the
 * switch unlocks after DCL is installed without recreating the screen.
 */
@Composable
fun DclLauncherEnvironmentSettingSwitch(
    isChecked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var packageInstalled by remember(context) {
        mutableStateOf(DclLauncherLiveness.isPackageInstalled(context))
    }
    fun refreshPackageInstalled() {
        packageInstalled = DclLauncherLiveness.isPackageInstalled(context)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        refreshPackageInstalled()
    }
    DisposableEffect(context) {
        val appContext = context.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (
                    DclLauncherLiveness.shouldRefreshInstallState(
                        action = intent?.action,
                        packageName = intent?.data?.schemeSpecificPart,
                    )
                ) {
                    packageInstalled = DclLauncherLiveness.isPackageInstalled(appContext)
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        val registered = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // System package broadcasts require an exported receiver on API 33+.
                appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                appContext.registerReceiver(receiver, filter)
            }
        }.isSuccess
        onDispose {
            if (registered) {
                runCatching { appContext.unregisterReceiver(receiver) }
            }
        }
    }
    SettingSwitch(
        isChecked = isChecked,
        onCheckedChange = onCheckedChange,
        text = stringResource(R.string.settings_dcl_launcher_environment_title),
        description = stringResource(R.string.settings_dcl_launcher_environment_desc),
        enabled = DclLauncherEnvironmentUiPolicy.switchEnabled(packageInstalled),
    )
    if (DclLauncherEnvironmentUiPolicy.showNotInstalledNotice(packageInstalled)) {
        Text(
            text = stringResource(R.string.settings_dcl_launcher_not_installed),
            style = MaterialTheme.typography.tboxCaption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
    }
}
