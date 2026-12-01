package vad.dashing.tbox

import android.app.Application
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PanelLiveEditSettingsTest {

    @Before
    fun clearSettingsDataStore() {
        runBlocking {
            ApplicationProvider.getApplicationContext<Application>().settingsDataStore.edit { it.clear() }
        }
    }

    @After
    fun clearSettingsDataStoreAfter() = clearSettingsDataStore()

    @Test
    fun liveEdit_defaultsToEnabledIndependently() = runBlocking {
        val manager = SettingsManager(ApplicationProvider.getApplicationContext<Application>())
        assertTrue(manager.floatingPanelsLiveEditEnabledFlow.first())
        assertTrue(manager.mainScreenPanelsLiveEditEnabledFlow.first())
    }

    @Test
    fun liveEdit_persistsEachSurfaceSeparately() = runBlocking {
        val manager = SettingsManager(ApplicationProvider.getApplicationContext<Application>())
        manager.saveFloatingPanelsLiveEditEnabled(false)
        assertFalse(manager.floatingPanelsLiveEditEnabledFlow.first())
        assertTrue(manager.mainScreenPanelsLiveEditEnabledFlow.first())

        manager.saveMainScreenPanelsLiveEditEnabled(false)
        manager.saveFloatingPanelsLiveEditEnabled(true)
        assertTrue(manager.floatingPanelsLiveEditEnabledFlow.first())
        assertFalse(manager.mainScreenPanelsLiveEditEnabledFlow.first())
    }

    @Test
    fun liveEdit_roundTripsThroughPreferenceBackup() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val manager = SettingsManager(context)
        manager.saveFloatingPanelsLiveEditEnabled(false)
        manager.saveMainScreenPanelsLiveEditEnabled(true)

        val exported = PreferenceStoreBackup.exportEntries(context.settingsDataStore)
        val names = buildSet {
            for (i in 0 until exported.length()) {
                add(exported.getJSONObject(i).getString(PreferenceStoreBackup.K_NAME))
            }
        }
        assertTrue(names.any { it.endsWith("floating_panels_live_edit_enabled") })
        assertTrue(names.any { it.endsWith("main_screen_panels_live_edit_enabled") })

        manager.saveFloatingPanelsLiveEditEnabled(true)
        manager.saveMainScreenPanelsLiveEditEnabled(false)
        PreferenceStoreBackup.importEntries(context.settingsDataStore, exported).getOrThrow()

        assertFalse(manager.floatingPanelsLiveEditEnabledFlow.first())
        assertTrue(manager.mainScreenPanelsLiveEditEnabledFlow.first())
    }

    @Test
    fun liveEdit_backupWithoutKeysStaysEnabled() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val manager = SettingsManager(context)
        manager.saveFloatingPanelsLiveEditEnabled(false)
        manager.saveMainScreenPanelsLiveEditEnabled(false)

        PreferenceStoreBackup.importEntries(context.settingsDataStore, JSONArray()).getOrThrow()

        assertTrue(manager.floatingPanelsLiveEditEnabledFlow.first())
        assertTrue(manager.mainScreenPanelsLiveEditEnabledFlow.first())
    }
}
