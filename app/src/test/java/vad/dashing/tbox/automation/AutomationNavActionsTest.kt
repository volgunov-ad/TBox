package vad.dashing.tbox.automation

import android.accessibilityservice.AccessibilityService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.ANDROID_NAV_BACK_WIDGET_DATA_KEY
import vad.dashing.tbox.ANDROID_NAV_HOME_WIDGET_DATA_KEY
import vad.dashing.tbox.androidNavWidgetDataKey
import vad.dashing.tbox.externalapi.ExternalApiActionSafety
import vad.dashing.tbox.externalapi.ExternalApiActionSafetyRules
import vad.dashing.tbox.externalapi.ExternalApiVoiceAliasesRu
import vad.dashing.tbox.globalActionForAndroidNavWidget
import vad.dashing.tbox.ruEn
import vad.dashing.tbox.automation.builtinActionLabel

class AutomationNavActionsTest {

    @Test
    fun homeAndBack_useTheTileGlobalActions() {
        assertEquals(
            ANDROID_NAV_HOME_WIDGET_DATA_KEY,
            androidNavWidgetDataKey(AutomationBuiltinActionType.NAV_HOME),
        )
        assertEquals(
            ANDROID_NAV_BACK_WIDGET_DATA_KEY,
            androidNavWidgetDataKey(AutomationBuiltinActionType.NAV_BACK),
        )
        assertEquals(
            AccessibilityService.GLOBAL_ACTION_HOME,
            globalActionForAndroidNavWidget(
                androidNavWidgetDataKey(AutomationBuiltinActionType.NAV_HOME)!!,
            ),
        )
        assertEquals(
            AccessibilityService.GLOBAL_ACTION_BACK,
            globalActionForAndroidNavWidget(
                androidNavWidgetDataKey(AutomationBuiltinActionType.NAV_BACK)!!,
            ),
        )
        assertNull(androidNavWidgetDataKey(AutomationBuiltinActionType.SHOW_TOAST))
    }

    @Test
    fun catalog_confirmScreenActionsWithSpokenAliases() {
        listOf(
            AutomationBuiltinActionType.NAV_HOME to ruEn("Домой", "Home"),
            AutomationBuiltinActionType.NAV_BACK to ruEn("Назад", "Back"),
        ).forEach { (type, label) ->
            assertEquals("nav_", type.storageKey.take(4))
            assertEquals(label, builtinActionLabel(type))
            assertEquals(AutomationActionGroup.SCREEN, builtinActionGroup(type))
            assertEquals(
                ExternalApiActionSafety.CONFIRM,
                ExternalApiActionSafetyRules.builtinSafety(type),
            )
            assertFalse(
                ExternalApiActionSafetyRules.isDangerous(AutomationAction.Builtin(type)),
            )
            assertTrue(builtinActionKeywords(type).isNotEmpty())
        }
        val home = ExternalApiVoiceAliasesRu.forBuiltin(AutomationBuiltinActionType.NAV_HOME)
        assertTrue(home.contains("домой"))
        assertTrue(home.contains("на главный экран"))
        val back = ExternalApiVoiceAliasesRu.forBuiltin(AutomationBuiltinActionType.NAV_BACK)
        assertTrue(back.contains("назад"))
        assertTrue(back.contains("кнопка назад"))
    }
}
