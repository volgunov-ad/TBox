package vad.dashing.tbox.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationServiceReadyCatchUpTest {
    @Test
    fun synthesizesOnlyForNewEvaluatorAfterServiceReady() {
        val withService = definition(
            AutomationTrigger.SystemEvent(
                id = "1",
                event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
            ),
        )
        assertTrue(
            AutomationServiceReadyCatchUp.shouldSynthesize(
                serviceReady = true,
                reusedExistingEvaluator = false,
                definition = withService,
            ),
        )
        assertFalse(
            AutomationServiceReadyCatchUp.shouldSynthesize(
                serviceReady = true,
                reusedExistingEvaluator = true,
                definition = withService,
            ),
        )
        assertFalse(
            AutomationServiceReadyCatchUp.shouldSynthesize(
                serviceReady = false,
                reusedExistingEvaluator = false,
                definition = withService,
            ),
        )
    }

    @Test
    fun ignoresRulesWithoutServiceStartedTrigger() {
        val onlyMain = definition(
            AutomationTrigger.SystemEvent(
                id = "1",
                event = AutomationSystemEvent.MAIN_SCREEN_OPENED,
            ),
        )
        assertFalse(
            AutomationServiceReadyCatchUp.shouldSynthesize(
                serviceReady = true,
                reusedExistingEvaluator = false,
                definition = onlyMain,
            ),
        )
    }

    @Test
    fun catchUpEdgeFiresWithAllowStartupFireFalse() {
        AutomationUiSnapshot.setServiceRunning(true)
        try {
            val trigger = AutomationTrigger.SystemEvent(
                id = "svc",
                event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
                holdMillis = 0L,
            )
            val evaluator = AutomationEvaluator(
                definition = definition(trigger),
                allowStartupFire = false,
            )
            assertEquals(
                "svc",
                evaluator.onSystemEvent(AutomationSystemEvent.BACKGROUND_SERVICE_STARTED, 10L)
                    ?.triggerId,
            )
        } finally {
            AutomationUiSnapshot.resetForTests()
        }
    }

    @Test
    fun catchUpHoldStartsThenCompletesOnTick() {
        AutomationUiSnapshot.setServiceRunning(true)
        try {
            val trigger = AutomationTrigger.SystemEvent(
                id = "svc",
                event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
                holdMillis = 1_000L,
            )
            val evaluator = AutomationEvaluator(
                definition = definition(trigger),
                allowStartupFire = false,
            )
            assertNull(
                evaluator.onSystemEvent(AutomationSystemEvent.BACKGROUND_SERVICE_STARTED, 0L),
            )
            assertTrue(
                evaluator.hasPendingSystemEventHold(
                    AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
                ),
            )
            assertNull(evaluator.onTick(500L))
            assertEquals("svc", evaluator.onTick(1_000L)?.triggerId)
            assertFalse(
                evaluator.hasPendingSystemEventHold(
                    AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
                ),
            )
        } finally {
            AutomationUiSnapshot.resetForTests()
        }
    }

    private fun definition(vararg triggers: AutomationTrigger): AutomationDefinition =
        AutomationDefinition(
            id = "a1",
            name = "test",
            enabled = true,
            triggers = triggers.toList(),
            conditions = emptyList(),
            actions = listOf(AutomationAction.Delay(durationMillis = 0L)),
        )
}
