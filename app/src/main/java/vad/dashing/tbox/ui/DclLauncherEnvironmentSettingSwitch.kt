package vad.dashing.tbox.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import vad.dashing.tbox.R
import vad.dashing.tbox.dcl.DclLauncherEnvironmentUiPolicy
import vad.dashing.tbox.dcl.DclLauncherLiveness
import vad.dashing.tbox.ui.theme.tboxCaption

/**
 * «Работа в среде лаунчера DCL» switch. If the DCL launcher package is missing,
 * the switch is locked and a notice is shown. The stored preference is left as-is.
 */
@Composable
fun DclLauncherEnvironmentSettingSwitch(
    isChecked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val packageInstalled = DclLauncherLiveness.isPackageInstalled(LocalContext.current)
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
