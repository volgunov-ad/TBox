package vad.dashing.tbox.daynight

import android.content.ContentResolver
import android.provider.Settings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class HeadUnitDayNightReaderTest {

    @Before
    fun setUp() {
        HeadUnitDayNightReader.resetSharedForTests()
        clearDayNightSettings()
    }

    @After
    fun tearDown() {
        HeadUnitDayNightReader.resetSharedForTests()
        clearDayNightSettings()
    }

    private fun clearDayNightSettings() {
        val resolver = RuntimeEnvironment.getApplication().contentResolver
        Settings.Global.putString(resolver, HeadUnitDayNightMapping.A9_NIGHT_MODE_AUTO_KEY, null)
        Settings.Global.putString(resolver, HeadUnitDayNightMapping.A10_SKIN_KEY, null)
        Settings.Global.putString(resolver, HeadUnitDayNightMapping.A10_AUTO_SKIN_KEY, null)
        Settings.System.putString(resolver, HeadUnitDayNightMapping.A9_DAY_NIGHT_STATUS_KEY, null)
    }

    @Test
    fun effectiveTheme_a9AndA10_mapping() {
        assertEquals(1, HeadUnitDayNightMapping.effectiveThemeFromA9(0, 2))
        assertEquals(2, HeadUnitDayNightMapping.effectiveThemeFromA9(2, 1))
        assertEquals(1, HeadUnitDayNightMapping.effectiveThemeFromA9(1, 1))
        assertEquals(2, HeadUnitDayNightMapping.effectiveThemeFromA9(1, 2))

        assertEquals(1, HeadUnitDayNightMapping.effectiveThemeFromA10(1))
        assertEquals(2, HeadUnitDayNightMapping.effectiveThemeFromA10(2))
        assertEquals(2, HeadUnitDayNightMapping.effectiveThemeFromA10(0))
    }

    @Test
    fun normalizeTheme_andA10Skin() {
        assertEquals(1, HeadUnitDayNightMapping.normalizeTheme(1))
        assertEquals(2, HeadUnitDayNightMapping.normalizeTheme(2))
        assertEquals(1, HeadUnitDayNightMapping.normalizeTheme(0))
        assertEquals(1, HeadUnitDayNightMapping.normalizeTheme(99))

        assertEquals(1, HeadUnitDayNightMapping.normalizeA10Skin(1))
        assertEquals(2, HeadUnitDayNightMapping.normalizeA10Skin(2))
        assertEquals(2, HeadUnitDayNightMapping.normalizeA10Skin(0))
    }

    @Test
    fun detectSettingsStack_prefersAdayoWhenPresent() {
        val context = RuntimeEnvironment.getApplication()
        val resolver: ContentResolver = context.contentResolver

        Settings.Global.putInt(resolver, HeadUnitDayNightMapping.A9_NIGHT_MODE_AUTO_KEY, 0)
        Settings.System.putInt(resolver, HeadUnitDayNightMapping.A9_DAY_NIGHT_STATUS_KEY, 1)
        assertEquals(
            HeadUnitDayNightMapping.SettingsStack.A9,
            HeadUnitDayNightMapping.detectSettingsStack(resolver),
        )

        Settings.Global.putInt(resolver, HeadUnitDayNightMapping.A10_SKIN_KEY, 1)
        assertEquals(
            HeadUnitDayNightMapping.SettingsStack.Adayo,
            HeadUnitDayNightMapping.detectSettingsStack(resolver),
        )
    }

    @Test
    fun detectSettingsStack_fallbackSdk28IsA9_whenNoKeys() {
        val context = RuntimeEnvironment.getApplication()
        assertEquals(
            HeadUnitDayNightMapping.SettingsStack.A9,
            HeadUnitDayNightMapping.detectSettingsStack(context.contentResolver),
        )
    }

    @Test
    fun keyPresent_absentVsPutInt_withoutDefaultLie() {
        val context = RuntimeEnvironment.getApplication()
        val resolver = context.contentResolver
        assertFalse(
            HeadUnitDayNightMapping.globalKeyPresent(
                resolver,
                HeadUnitDayNightMapping.A10_SKIN_KEY,
            ),
        )
        // getInt(key, default) would report a value even when the key is missing.
        assertEquals(
            99,
            Settings.Global.getInt(resolver, HeadUnitDayNightMapping.A10_SKIN_KEY, 99),
        )
        Settings.Global.putInt(resolver, HeadUnitDayNightMapping.A10_SKIN_KEY, 1)
        assertTrue(
            HeadUnitDayNightMapping.globalKeyPresent(
                resolver,
                HeadUnitDayNightMapping.A10_SKIN_KEY,
            ),
        )
    }

    @Test
    fun reader_a9_manualNightAndAutoStatus() {
        HeadUnitDayNightMapping.settingsStackOverride =
            HeadUnitDayNightMapping.SettingsStack.A9
        val context = RuntimeEnvironment.getApplication()
        val resolver = context.contentResolver
        val reader = HeadUnitDayNightReader(context)

        Settings.Global.putInt(
            resolver,
            HeadUnitDayNightMapping.A9_NIGHT_MODE_AUTO_KEY,
            HeadUnitDayNightMapping.A9_NIGHT_MODE_LIGHT_MANUAL,
        )
        assertEquals(1, reader.readEffectiveTheme())

        Settings.Global.putInt(
            resolver,
            HeadUnitDayNightMapping.A9_NIGHT_MODE_AUTO_KEY,
            HeadUnitDayNightMapping.A9_NIGHT_MODE_DARK_MANUAL,
        )
        assertEquals(2, reader.readEffectiveTheme())

        Settings.Global.putInt(
            resolver,
            HeadUnitDayNightMapping.A9_NIGHT_MODE_AUTO_KEY,
            HeadUnitDayNightMapping.A9_NIGHT_MODE_AUTO,
        )
        Settings.System.putInt(resolver, HeadUnitDayNightMapping.A9_DAY_NIGHT_STATUS_KEY, 1)
        assertEquals(1, reader.readEffectiveTheme())
        Settings.System.putInt(resolver, HeadUnitDayNightMapping.A9_DAY_NIGHT_STATUS_KEY, 2)
        assertEquals(2, reader.readEffectiveTheme())
    }

    @Test
    fun reader_seedsThemeFlowSync_fromA9Dark_beforeStart() {
        HeadUnitDayNightMapping.settingsStackOverride =
            HeadUnitDayNightMapping.SettingsStack.A9
        val context = RuntimeEnvironment.getApplication()
        val resolver = context.contentResolver
        Settings.Global.putInt(
            resolver,
            HeadUnitDayNightMapping.A9_NIGHT_MODE_AUTO_KEY,
            HeadUnitDayNightMapping.A9_NIGHT_MODE_DARK_MANUAL,
        )

        val reader = HeadUnitDayNightReader(context)
        // First Compose frame reads theme.value before DisposableEffect → start().
        assertEquals(HeadUnitDayNightMapping.THEME_DARK, reader.theme.value)
        assertEquals(2, reader.readEffectiveTheme())
    }

    @Test
    fun reader_seedsThemeFlowSync_fromA10Night_beforeStart() {
        HeadUnitDayNightMapping.settingsStackOverride =
            HeadUnitDayNightMapping.SettingsStack.Adayo
        val context = RuntimeEnvironment.getApplication()
        Settings.Global.putInt(
            context.contentResolver,
            HeadUnitDayNightMapping.A10_SKIN_KEY,
            HeadUnitDayNightMapping.A10_SKIN_NIGHT,
        )

        val reader = HeadUnitDayNightReader(context)
        assertEquals(HeadUnitDayNightMapping.THEME_DARK, reader.theme.value)
    }

    @Test
    fun reader_startImmediateOnMain_keepsSeededDark_withoutLightFlash() {
        HeadUnitDayNightMapping.settingsStackOverride =
            HeadUnitDayNightMapping.SettingsStack.Adayo
        val context = RuntimeEnvironment.getApplication()
        Settings.Global.putInt(
            context.contentResolver,
            HeadUnitDayNightMapping.A10_SKIN_KEY,
            HeadUnitDayNightMapping.A10_SKIN_NIGHT,
        )

        val reader = HeadUnitDayNightReader(context)
        assertEquals(HeadUnitDayNightMapping.THEME_DARK, reader.theme.value)
        reader.start()
        // Immediate deliver runs in-place on main — must not briefly publish light.
        assertEquals(HeadUnitDayNightMapping.THEME_DARK, reader.theme.value)
        reader.stop()
    }

    @Test
    fun reader_a10_skin() {
        HeadUnitDayNightMapping.settingsStackOverride =
            HeadUnitDayNightMapping.SettingsStack.Adayo
        val context = RuntimeEnvironment.getApplication()
        val resolver = context.contentResolver
        val reader = HeadUnitDayNightReader(context)

        Settings.Global.putInt(resolver, HeadUnitDayNightMapping.A10_SKIN_KEY, 1)
        assertEquals(1, reader.readEffectiveTheme())

        Settings.Global.putInt(resolver, HeadUnitDayNightMapping.A10_SKIN_KEY, 2)
        assertEquals(2, reader.readEffectiveTheme())

        Settings.Global.putInt(resolver, HeadUnitDayNightMapping.A10_SKIN_KEY, 0)
        assertEquals(2, reader.readEffectiveTheme())
    }

    @Test
    fun observedSettingUris_coversBothStacks() {
        val uris = HeadUnitDayNightReader.observedSettingUris()
        assertEquals(4, uris.size)
        assertTrue(
            uris.any {
                it.toString().contains(HeadUnitDayNightMapping.A9_NIGHT_MODE_AUTO_KEY)
            },
        )
        assertTrue(
            uris.any {
                it.toString().contains(HeadUnitDayNightMapping.A9_DAY_NIGHT_STATUS_KEY)
            },
        )
        assertTrue(uris.any { it.toString().contains(HeadUnitDayNightMapping.A10_SKIN_KEY) })
        assertTrue(uris.any { it.toString().contains(HeadUnitDayNightMapping.A10_AUTO_SKIN_KEY) })
    }
}
