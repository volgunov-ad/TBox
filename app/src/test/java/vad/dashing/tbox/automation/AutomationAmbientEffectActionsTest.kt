package vad.dashing.tbox.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vad.dashing.tbox.AMBIENT_EFFECT_DENSITY_DEFAULT
import vad.dashing.tbox.AMBIENT_EFFECT_FPS_DEFAULT
import vad.dashing.tbox.AMBIENT_EFFECT_SIZE_DEFAULT
import vad.dashing.tbox.AMBIENT_EFFECT_SPEED_DEFAULT
import vad.dashing.tbox.AmbientEffectKind
import vad.dashing.tbox.AmbientEffectStartPayload
import vad.dashing.tbox.ambientEffectAutomationDefaultsString
import vad.dashing.tbox.externalapi.ExternalApiActionSafety
import vad.dashing.tbox.externalapi.ExternalApiActionSafetyRules
import vad.dashing.tbox.externalapi.ExternalApiVoiceAliasesRu
import vad.dashing.tbox.parseAmbientEffectAutomationString
import vad.dashing.tbox.parseAmbientEffectStartPayload
import vad.dashing.tbox.ruEn
import vad.dashing.tbox.automation.builtinActionLabel
import vad.dashing.tbox.ui.defaultBuiltinAction

class AutomationAmbientEffectActionsTest {

    @Test
    fun catalog_confirmScreenActionsWithSpokenAliases() {
        listOf(
            AutomationBuiltinActionType.AMBIENT_EFFECT_START to
                ruEn("Анимация экрана — включить", "Screen animation — start"),
            AutomationBuiltinActionType.AMBIENT_EFFECT_STOP to
                ruEn("Анимация экрана — выключить", "Screen animation — stop"),
        ).forEach { (type, label) ->
            assertTrue(type.storageKey.startsWith("ambient_effect_"))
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
        val start = ExternalApiVoiceAliasesRu.forBuiltin(AutomationBuiltinActionType.AMBIENT_EFFECT_START)
        assertTrue(start.contains("анимация"))
        assertTrue(start.contains("включи анимацию"))
        val stop = ExternalApiVoiceAliasesRu.forBuiltin(AutomationBuiltinActionType.AMBIENT_EFFECT_STOP)
        assertTrue(stop.contains("убери анимацию"))
        assertTrue(stop.contains("выключи анимацию"))
    }

    @Test
    fun startAction_defaultsToEmptyTileSettingsLikeScreensaverShow() {
        val created = defaultBuiltinAction(
            AutomationBuiltinActionType.AMBIENT_EFFECT_START,
            apps = emptyList(),
            savedWifiSsid = "",
            peerAutomations = emptyList(),
        )
        assertEquals("", created.stringValue)
        assertNull(parseAmbientEffectAutomationString(created.stringValue))
        assertEquals(
            ruEn(
                "Анимация экрана — включить (как у плитки)",
                "Screen animation — start (tile settings)",
            ),
            AutomationDisplayFormat.actionSummary(created),
        )

        val screensaverShow = defaultBuiltinAction(
            AutomationBuiltinActionType.SCREENSAVER_SHOW,
            apps = emptyList(),
            savedWifiSsid = "",
            peerAutomations = emptyList(),
        )
        assertEquals("", screensaverShow.stringValue)
    }

    @Test
    fun startAction_persistsBehaviorFields() {
        val factory = ambientEffectAutomationDefaultsString()
        val parsed = parseAmbientEffectAutomationString(factory)
        assertEquals(AmbientEffectKind.SNOW, parsed?.effect)
        assertEquals(AMBIENT_EFFECT_DENSITY_DEFAULT, parsed?.densityPercent)
        assertEquals(AMBIENT_EFFECT_FPS_DEFAULT, parsed?.fps)
        assertEquals(AMBIENT_EFFECT_SPEED_DEFAULT, parsed?.speedPercent)
        assertEquals(AMBIENT_EFFECT_SIZE_DEFAULT, parsed?.sizePercent)

        val custom = "kind=hearts;opacity=0.40;density=90;fps=10;speed=70;size=130"
        val snap = parseAmbientEffectAutomationString(custom)
        assertEquals(AmbientEffectKind.HEARTS, snap?.effect)
        assertEquals(0.4f, snap?.opacity ?: 0f, 0.001f)
        assertEquals(90, snap?.densityPercent)
        assertEquals(10, snap?.fps)
        assertEquals(70, snap?.speedPercent)
        assertEquals(130, snap?.sizePercent)
        assertEquals(
            ruEn(
                "Анимация экрана — включить (hearts, 60%, 90%, 10 fps, скор. 70%, разм. 130%)",
                "Screen animation — start (hearts, 60%, 90%, 10 fps, spd 70%, size 130%)",
            ),
            AutomationDisplayFormat.actionSummary(
                AutomationAction.Builtin(
                    type = AutomationBuiltinActionType.AMBIENT_EFFECT_START,
                    stringValue = custom,
                ),
            ),
        )

        val definition = AutomationDefinition(
            id = "ambient",
            name = "Ambient",
            enabled = true,
            triggers = listOf(
                AutomationTrigger.SystemEvent(
                    id = "service",
                    event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
                ),
            ),
            actions = listOf(
                AutomationAction.Builtin(
                    type = AutomationBuiltinActionType.AMBIENT_EFFECT_START,
                    stringValue = custom,
                ),
                AutomationAction.Builtin(type = AutomationBuiltinActionType.AMBIENT_EFFECT_STOP),
            ),
        )
        assertTrue(AutomationValidator.validate(definition).isEmpty())
        val blankStart = definition.copy(
            actions = listOf(
                AutomationAction.Builtin(type = AutomationBuiltinActionType.AMBIENT_EFFECT_START),
            ),
        )
        assertTrue(AutomationValidator.validate(blankStart).isEmpty())
        val bad = definition.copy(
            actions = listOf(
                AutomationAction.Builtin(
                    type = AutomationBuiltinActionType.AMBIENT_EFFECT_START,
                    stringValue = "kind=snow;opacity=0.75;density=80;fps=60",
                ),
            ),
        )
        assertTrue(AutomationValidator.validate(bad).any { it.path.contains("stringValue") })
        val badMsg = AutomationValidator.validate(bad).first { it.path.contains("stringValue") }.message
        assertTrue(badMsg.contains("speed"))
        assertTrue(badMsg.contains("size"))

        assertEquals(AmbientEffectStartPayload.FromTile, parseAmbientEffectStartPayload(""))
        assertEquals(
            AmbientEffectStartPayload.Invalid,
            parseAmbientEffectStartPayload("kind=snow;opacity=abc;density=80;fps=15"),
        )
        assertTrue(
            parseAmbientEffectStartPayload(custom) is AmbientEffectStartPayload.Explicit,
        )
    }
}
