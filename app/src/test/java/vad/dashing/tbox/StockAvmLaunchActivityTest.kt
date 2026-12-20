package vad.dashing.tbox

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class StockAvmLaunchActivityTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun trampolineStartsLauncherActivityWhenPackagePublishesOne() {
        installA9Package()
        registerLauncherActivity()
        drainStartedActivities()

        val activity = Robolectric.buildActivity(StockAvmLaunchActivity::class.java).setup().get()

        assertTrue(activity.isFinishing)
        val started = drainStartedActivities()
        assertEquals(1, started.size)
        assertEquals(STOCK_AVM_A9_PACKAGE, started.single().component?.packageName)
        assertEquals("$STOCK_AVM_A9_PACKAGE.MainActivity", started.single().component?.className)
        assertTrue(drainStartedServices().isEmpty())
    }

    @Test
    fun trampolineStartsShowViewWhenPackageHasNoLauncherActivity() {
        installA9Package()
        registerShowViewService()
        drainStartedServices()

        val activity = Robolectric.buildActivity(StockAvmLaunchActivity::class.java).setup().get()

        assertTrue(activity.isFinishing)
        val started = drainStartedServices()
        assertEquals(1, started.size)
        assertEquals(STOCK_AVM_A9_SHOW_ACTION, started.single().action)
        assertEquals(STOCK_AVM_A9_PACKAGE, started.single().`package`)
    }

    @Test
    fun startFromApplicationContextOpensTrampoline() {
        assertTrue(StockAvmLaunchActivity.start(app))
        val intent = shadowOf(app).nextStartedActivity
        assertEquals(StockAvmLaunchActivity::class.java.name, intent.component?.className)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    private fun installA9Package() {
        shadowOf(app.packageManager).addPackage(
            PackageInfo().apply {
                packageName = STOCK_AVM_A9_PACKAGE
                applicationInfo = ApplicationInfo().apply {
                    packageName = STOCK_AVM_A9_PACKAGE
                    flags = 0
                }
            },
        )
    }

    private fun registerLauncherActivity() {
        val info = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = STOCK_AVM_A9_PACKAGE
                name = "$STOCK_AVM_A9_PACKAGE.MainActivity"
                exported = true
            }
        }
        val launch = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(STOCK_AVM_A9_PACKAGE)
        shadowOf(app.packageManager).addResolveInfoForIntent(launch, info)
        shadowOf(app.packageManager).addActivityIfNotPresent(
            ComponentName(STOCK_AVM_A9_PACKAGE, "$STOCK_AVM_A9_PACKAGE.MainActivity"),
        )
    }

    private fun registerShowViewService() {
        val info = ResolveInfo().apply {
            serviceInfo = ServiceInfo().apply {
                packageName = STOCK_AVM_A9_PACKAGE
                name = "$STOCK_AVM_A9_PACKAGE.MengboAvmService"
                exported = true
            }
        }
        shadowOf(app.packageManager).addResolveInfoForIntent(
            Intent(STOCK_AVM_A9_SHOW_ACTION).setPackage(STOCK_AVM_A9_PACKAGE),
            info,
        )
    }

    private fun drainStartedActivities(): List<Intent> =
        generateSequence { shadowOf(app).nextStartedActivity }.toList()

    private fun drainStartedServices(): List<Intent> =
        generateSequence { shadowOf(app).nextStartedService }.toList()
}
