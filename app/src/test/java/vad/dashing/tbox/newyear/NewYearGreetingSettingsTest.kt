package vad.dashing.tbox.newyear

import android.app.Application
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import vad.dashing.tbox.PreferenceStoreBackup
import vad.dashing.tbox.SettingsManager
import vad.dashing.tbox.settingsDataStore

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class NewYearGreetingSettingsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val manager = SettingsManager(context)

    @Before
    fun clearBefore() {
        runBlocking { context.settingsDataStore.edit { it.clear() } }
    }

    @After
    fun clearAfter() = clearBefore()

    private suspend fun state() = manager.newYearGreetingStateFlow.first()

    @Test
    fun flags_persistThroughTheSeason() = runBlocking {
        assertEquals(NewYearGreetingState(), state())
        manager.markNewYearGreetingShown(2027)
        assertEquals(NewYearGreetingState(2027, 2027), state())
        manager.saveNewYearGreetingEnabled(true, 2027)
        assertEquals(NewYearGreetingState(2027, 0), state())
        manager.markNewYearGreetingShown(2027)
        assertEquals(NewYearGreetingState(2027, 0), state())
        manager.saveNewYearGreetingEnabled(false, 2027)
        assertEquals(NewYearGreetingState(2027, 2027), state())
    }

    @Test
    fun flags_roundTripThroughTheSettingsBackup() = runBlocking {
        manager.markNewYearGreetingShown(2027)
        val exported = PreferenceStoreBackup.exportEntries(context.settingsDataStore)
        manager.saveNewYearGreetingEnabled(true, 2027)
        PreferenceStoreBackup.importEntries(context.settingsDataStore, exported).getOrThrow()
        assertEquals(NewYearGreetingState(2027, 2027), state())
    }

    @Test
    fun bootMark_survivesAServiceRestartAndCanBeCleared() {
        val store = PrefsNewYearGreetingBootStore(context)
        assertFalse(store.isShownThisBoot())
        store.markShown()
        assertTrue(PrefsNewYearGreetingBootStore(context).isShownThisBoot())
        store.clear()
        assertFalse(store.isShownThisBoot())
    }
}
