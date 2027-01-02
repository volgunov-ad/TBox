package vad.dashing.tbox.ui

import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import vad.dashing.tbox.R
import vad.dashing.tbox.dcl.DclLauncherApiContract
import vad.dashing.tbox.ui.theme.TboxAppTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class DclLauncherEnvironmentSettingSwitchTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun missingPackage_locksSwitchAndShowsNotice() {
        setSwitch()
        composeRule.onNode(isToggleable()).assertIsNotEnabled()
        composeRule.onNodeWithText(notInstalled()).assertExists()
    }

    @Test
    fun packageAdded_unlocksSwitchWithoutRecreatingScreen() {
        setSwitch()
        composeRule.onNodeWithText(notInstalled()).assertExists()

        installDclPackage()
        sendPackageBroadcast(Intent.ACTION_PACKAGE_ADDED)
        composeRule.waitForIdle()

        composeRule.onNode(isToggleable()).assertIsEnabled()
        composeRule.onNodeWithText(notInstalled()).assertDoesNotExist()
    }

    @Test
    fun resume_rereadsInstallStateWithoutPackageBroadcast() {
        setSwitch()
        composeRule.onNodeWithText(notInstalled()).assertExists()

        installDclPackage()
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()

        composeRule.onNode(isToggleable()).assertIsEnabled()
        composeRule.onNodeWithText(notInstalled()).assertDoesNotExist()
    }

    private fun setSwitch() {
        composeRule.setContent {
            TboxAppTheme(theme = 1) {
                DclLauncherEnvironmentSettingSwitch(
                    isChecked = false,
                    onCheckedChange = {},
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun installDclPackage() {
        val pm = ApplicationProvider.getApplicationContext<Application>().packageManager
        shadowOf(pm).addPackage(
            PackageInfo().apply {
                packageName = DclLauncherApiContract.LAUNCHER_PACKAGE
                applicationInfo = ApplicationInfo().apply {
                    packageName = DclLauncherApiContract.LAUNCHER_PACKAGE
                    flags = 0
                }
            },
        )
    }

    private fun sendPackageBroadcast(action: String) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.sendBroadcast(
            Intent(action).apply {
                data = Uri.parse("package:${DclLauncherApiContract.LAUNCHER_PACKAGE}")
            },
        )
    }

    private fun notInstalled(): String =
        composeRule.activity.getString(R.string.settings_dcl_launcher_not_installed)
}
