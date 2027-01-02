package vad.dashing.tbox.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.externalapi.ExternalApiActionSafety
import vad.dashing.tbox.externalapi.ExternalApiActionSafetyRules
import vad.dashing.tbox.externalapi.ExternalApiVoiceAliasesRu
import vad.dashing.tbox.ruEn
import vad.dashing.tbox.automation.builtinActionLabel

class AutomationScreensaverActionsTest {

    @Test
    fun catalog_confirmScreenActionsWithSpokenAliases() {
        listOf(
            AutomationBuiltinActionType.SCREENSAVER_SHOW to ruEn("Заставка — показать", "Screensaver — show"),
            AutomationBuiltinActionType.SCREENSAVER_HIDE to ruEn("Заставка — скрыть", "Screensaver — hide"),
        ).forEach { (type, label) ->
            assertTrue(type.storageKey.startsWith("screensaver_"))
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
        val show = ExternalApiVoiceAliasesRu.forBuiltin(AutomationBuiltinActionType.SCREENSAVER_SHOW)
        assertTrue(show.contains("заставка"))
        assertTrue(show.contains("покажи заставку"))
        val hide = ExternalApiVoiceAliasesRu.forBuiltin(AutomationBuiltinActionType.SCREENSAVER_HIDE)
        assertTrue(hide.contains("убери заставку"))
        assertTrue(hide.contains("скрой заставку"))
    }
}
