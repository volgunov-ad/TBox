package vad.dashing.tbox

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AdayoStockAppWindowTest {

    @Test
    fun missingLauncherCannotLaunch() {
        val context = RuntimeEnvironment.getApplication()
        assertFalse(AdayoStockAppWindow.isAvailable(context))
        assertFalse(AdayoStockAppWindow.canHandleLaunchApp(context))
        assertFalse(
            AdayoStockAppWindow.launchInAppWindow(
                context = context,
                packageName = context.packageName,
                activityClass = MainActivity::class.java.name,
            ),
        )
    }

    @Test
    fun installedLauncherWithoutLaunchAppHandlerIsFailure() {
        val context = RuntimeEnvironment.getApplication()
        installLauncherPackage()
        assertTrue(AdayoStockAppWindow.isAvailable(context))
        assertFalse(AdayoStockAppWindow.canHandleLaunchApp(context))
        assertFalse(
            AdayoStockAppWindow.launchInAppWindow(
                context = context,
                packageName = context.packageName,
            ),
        )
    }

    @Test
    fun launchAppHandlerAcceptsStart() {
        val context = RuntimeEnvironment.getApplication()
        installLauncherPackage()
        registerLaunchAppActivity()
        assertTrue(AdayoStockAppWindow.canHandleLaunchApp(context))
        assertTrue(
            AdayoStockAppWindow.launchInAppWindow(
                context = context,
                packageName = context.packageName,
                activityClass = MainActivity::class.java.name,
            ),
        )
        val started = Shadows.shadowOf(context).nextStartedActivity
        assertTrue(started.action == AdayoStockAppWindow.ACTION_LAUNCH_APP)
        assertTrue(started.`package` == AdayoStockAppWindow.LAUNCHER_PACKAGE)
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    private fun installLauncherPackage() {
        val pm = RuntimeEnvironment.getApplication().packageManager
        Shadows.shadowOf(pm).addPackage(
            PackageInfo().apply {
                packageName = AdayoStockAppWindow.LAUNCHER_PACKAGE
                applicationInfo = ApplicationInfo().apply {
                    packageName = AdayoStockAppWindow.LAUNCHER_PACKAGE
                    flags = ApplicationInfo.FLAG_SYSTEM
                }
            },
        )
    }

    private fun registerLaunchAppActivity() {
        val pm = RuntimeEnvironment.getApplication().packageManager
        val shadow = Shadows.shadowOf(pm)
        val component = ComponentName(
            AdayoStockAppWindow.LAUNCHER_PACKAGE,
            "${AdayoStockAppWindow.LAUNCHER_PACKAGE}.LauncherActivity",
        )
        shadow.addOrUpdateActivity(
            ActivityInfo().apply {
                packageName = component.packageName
                name = component.className
                exported = true
                applicationInfo = ApplicationInfo().apply {
                    packageName = component.packageName
                    flags = ApplicationInfo.FLAG_SYSTEM
                }
            },
        )
        shadow.addIntentFilterForActivity(
            component,
            IntentFilter(AdayoStockAppWindow.ACTION_LAUNCH_APP).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
            },
        )
    }
}
