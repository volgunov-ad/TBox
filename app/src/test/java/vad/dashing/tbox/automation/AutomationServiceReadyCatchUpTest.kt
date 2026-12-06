package vad.dashing.tbox.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationServiceReadyCatchUpTest {
    @Test
    fun synthesizesForNewRuleAfterServiceReady() {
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
                previousDefinition = null,
            ),
        )
        assertFalse(
            AutomationServiceReadyCatchUp.shouldSynthesize(
                serviceReady = true,
                reusedExistingEvaluator = true,
                definition = withService,
                previousDefinition = null,
            ),
        )
        assertFalse(
            AutomationServiceReadyCatchUp.shouldSynthesize(
                serviceReady = false,
                reusedExistingEvaluator = false,
                definition = withService,
                previousDefinition = null,
            ),
        )
    }

    @Test
    fun synthesizesWhenNewlyEnabledAfterServiceReady() {
        val disabled = definition(
            AutomationTrigger.SystemEvent(
                id = "1",
                event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
            ),
            enabled = false,
        )
        val enabled = disabled.copy(enabled = true)
        assertTrue(
            AutomationServiceReadyCatchUp.shouldSynthesize(
                serviceReady = true,
                reusedExistingEvaluator = false,
                definition = enabled,
                previousDefinition = disabled,
            ),
        )
    }

    @Test
    fun synthesizesWhenTriggerNewlyAddedToRunnableRule() {
        val without = definition(
            AutomationTrigger.SystemEvent(
                id = "1",
                event = AutomationSystemEvent.MAIN_SCREEN_OPENED,
            ),
        )
        val withService = without.copy(
            triggers = without.triggers + AutomationTrigger.SystemEvent(
                id = "2",
                event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
            ),
        )
        assertTrue(
            AutomationServiceReadyCatchUp.shouldSynthesize(
                serviceReady = true,
                reusedExistingEvaluator = false,
                definition = withService,
                previousDefinition = without,
            ),
        )
    }

    @Test
    fun doesNotSynthesizeOnRewriteOfAlreadyEnabledRule() {
        val previous = definition(
            AutomationTrigger.SystemEvent(
                id = "1",
                event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
                holdMillis = 0L,
            ),
            name = "boot unlock",
            actions = listOf(AutomationAction.Delay(durationMillis = 0L)),
        )
        val edited = previous.copy(
            name = "boot unlock (edited)",
            description = "renamed + actions changed",
            actions = listOf(
                AutomationAction.Delay(durationMillis = 3_000L),
                AutomationAction.Delay(durationMillis = 0L),
            ),
        )
        assertFalse(
            AutomationServiceReadyCatchUp.shouldSynthesize(
                serviceReady = true,
                reusedExistingEvaluator = false,
                definition = edited,
                previousDefinition = previous,
            ),
        )
    }

    @Test
    fun doesNotSynthesizeWhenOnlyHoldMillisChanged() {
        val previous = definition(
            AutomationTrigger.SystemEvent(
                id = "1",
                event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
                holdMillis = 0L,
            ),
        )
        val edited = previous.copy(
            triggers = listOf(
                AutomationTrigger.SystemEvent(
                    id = "1",
                    event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
                    holdMillis = 5_000L,
                ),
            ),
        )
        assertFalse(
            AutomationServiceReadyCatchUp.shouldSynthesize(
                serviceReady = true,
                reusedExistingEvaluator = false,
                definition = edited,
                previousDefinition = previous,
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
                previousDefinition = null,
            ),
        )
    }

    @Test
    fun wouldCatchUpAfterUpdateRequiresRunnableDefinition() {
        val disabled = definition(
            AutomationTrigger.SystemEvent(
                id = "1",
                event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
            ),
            enabled = false,
        )
        val enabled = disabled.copy(enabled = true)
        assertTrue(
            AutomationServiceReadyCatchUp.wouldCatchUpAfterUpdate(
                serviceReady = true,
                definition = enabled,
                previousDefinition = disabled,
            ),
        )
        assertFalse(
            AutomationServiceReadyCatchUp.wouldCatchUpAfterUpdate(
                serviceReady = true,
                definition = disabled,
                previousDefinition = null,
            ),
        )
        assertFalse(
            AutomationServiceReadyCatchUp.wouldCatchUpAfterUpdate(
                serviceReady = true,
                definition = enabled.copy(name = "still on"),
                previousDefinition = enabled,
            ),
        )
    }

    @Test
    fun allowsVehicleStateWhenParkedOrStoppedOrUnknown() {
        assertTrue(
            AutomationServiceReadyCatchUp.allowsVehicleStateForCatchUp(
                speedKmh = 40f,
                gearMode = "P",
            ),
        )
        assertTrue(
            AutomationServiceReadyCatchUp.allowsVehicleStateForCatchUp(
                speedKmh = 0f,
                gearMode = "D",
            ),
        )
        assertTrue(
            AutomationServiceReadyCatchUp.allowsVehicleStateForCatchUp(
                speedKmh = AutomationServiceReadyCatchUp.MOVING_SPEED_KMH,
                gearMode = "D",
            ),
        )
        assertTrue(
            AutomationServiceReadyCatchUp.allowsVehicleStateForCatchUp(
                speedKmh = null,
                gearMode = null,
            ),
        )
        assertTrue(
            AutomationServiceReadyCatchUp.allowsVehicleStateForCatchUp(
                speedKmh = Float.NaN,
                gearMode = "D",
            ),
        )
    }

    @Test
    fun deniesVehicleStateWhenMovingAndNotParked() {
        assertFalse(
            AutomationServiceReadyCatchUp.allowsVehicleStateForCatchUp(
                speedKmh = 1.1f,
                gearMode = "D",
            ),
        )
        assertFalse(
            AutomationServiceReadyCatchUp.allowsVehicleStateForCatchUp(
                speedKmh = 50f,
                gearMode = "N",
            ),
        )
        assertFalse(
            AutomationServiceReadyCatchUp.allowsVehicleStateForCatchUp(
                speedKmh = 5f,
                gearMode = null,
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

    private fun definition(
        vararg triggers: AutomationTrigger,
        enabled: Boolean = true,
        name: String = "test",
        actions: List<AutomationAction> = listOf(AutomationAction.Delay(durationMillis = 0L)),
    ): AutomationDefinition =
        AutomationDefinition(
            id = "a1",
            name = name,
            enabled = enabled,
            triggers = triggers.toList(),
            conditions = emptyList(),
            actions = actions,
        )
}
