package vad.dashing.tbox.automation

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AutomationLastRunTraceTest {
    @Before
    fun setUp() {
        AutomationLastRunStore.resetForTests()
        AutomationLastRunStore.useInMemoryStoreForTests()
    }

    @After
    fun tearDown() {
        AutomationLastRunStore.resetForTests()
    }

    @Test
    fun codec_roundTripsTrace() {
        val trace = sampleTrace(outcome = AutomationLastRunOutcome.CONDITION_REJECTED)
        val encoded = AutomationLastRunTraceCodec.encode(trace)
        val decoded = AutomationLastRunTraceCodec.decode(encoded)
        assertNotNull(decoded)
        assertEquals(trace.automationId, decoded!!.automationId)
        assertEquals(trace.outcome, decoded.outcome)
        assertEquals(trace.message, decoded.message)
        assertEquals(trace.firedTrigger?.triggerId, decoded.firedTrigger?.triggerId)
        assertEquals(1, decoded.conditions.size)
        assertEquals(false, decoded.conditions.first().passed)
        assertEquals(2, decoded.otherTriggers.size)
        assertEquals(1, decoded.actions.size)
        assertEquals("then", decoded.actions.first().branch)
    }

    @Test
    fun store_overwritesLastAttemptOnly() {
        val first = sampleTrace(runId = "r1", message = "first")
        val second = sampleTrace(runId = "r2", message = "second", outcome = AutomationLastRunOutcome.SUCCESS)
        AutomationLastRunStore.record(first)
        AutomationLastRunStore.record(second)
        val stored = AutomationLastRunStore.get("auto-1")
        assertEquals("r2", stored?.runId)
        assertEquals("second", stored?.message)
        assertEquals(1, AutomationLastRunStore.traces.value.size)
    }

    @Test
    fun store_skipsRedundantQuietOutcomes() {
        assertFalse(
            AutomationLastRunStore.shouldPersistLastRun(
                AutomationLastRunOutcome.COOLDOWN,
                AutomationLastRunOutcome.COOLDOWN,
            ),
        )
        assertFalse(
            AutomationLastRunStore.shouldPersistLastRun(
                AutomationLastRunOutcome.SUCCESS,
                AutomationLastRunOutcome.COOLDOWN,
            ),
        )
        assertFalse(
            AutomationLastRunStore.shouldPersistLastRun(
                AutomationLastRunOutcome.ERROR,
                AutomationLastRunOutcome.SKIP,
            ),
        )
        assertTrue(
            AutomationLastRunStore.shouldPersistLastRun(
                null,
                AutomationLastRunOutcome.COOLDOWN,
            ),
        )
        assertTrue(
            AutomationLastRunStore.shouldPersistLastRun(
                AutomationLastRunOutcome.COOLDOWN,
                AutomationLastRunOutcome.SUCCESS,
            ),
        )
        // First condition reject always lands (incl. after success); repeats do not.
        assertTrue(
            AutomationLastRunStore.shouldPersistLastRun(
                null,
                AutomationLastRunOutcome.CONDITION_REJECTED,
            ),
        )
        assertTrue(
            AutomationLastRunStore.shouldPersistLastRun(
                AutomationLastRunOutcome.SUCCESS,
                AutomationLastRunOutcome.CONDITION_REJECTED,
            ),
        )
        assertFalse(
            AutomationLastRunStore.shouldPersistLastRun(
                AutomationLastRunOutcome.CONDITION_REJECTED,
                AutomationLastRunOutcome.CONDITION_REJECTED,
            ),
        )

        val success = sampleTrace(runId = "ok", outcome = AutomationLastRunOutcome.SUCCESS, message = "ok")
        AutomationLastRunStore.record(success)
        AutomationLastRunStore.record(
            sampleTrace(runId = "cd1", outcome = AutomationLastRunOutcome.COOLDOWN, message = "cooldown"),
        )
        assertEquals("ok", AutomationLastRunStore.get("auto-1")?.runId)

        AutomationLastRunStore.record(
            sampleTrace(runId = "cd2", outcome = AutomationLastRunOutcome.COOLDOWN, message = "again"),
        )
        // Still the useful success — quiet spam must not land.
        assertEquals("ok", AutomationLastRunStore.get("auto-1")?.runId)
        assertEquals(AutomationLastRunOutcome.SUCCESS, AutomationLastRunStore.get("auto-1")?.outcome)

        AutomationLastRunStore.record(
            sampleTrace(runId = "rej1", outcome = AutomationLastRunOutcome.CONDITION_REJECTED, message = "no"),
        )
        assertEquals("rej1", AutomationLastRunStore.get("auto-1")?.runId)
        assertEquals(
            AutomationLastRunOutcome.CONDITION_REJECTED,
            AutomationLastRunStore.get("auto-1")?.outcome,
        )
        AutomationLastRunStore.record(
            sampleTrace(runId = "rej2", outcome = AutomationLastRunOutcome.CONDITION_REJECTED, message = "still no"),
        )
        // First reject stays; repeated reject must not churn prefs / UI.
        assertEquals("rej1", AutomationLastRunStore.get("auto-1")?.runId)
        assertEquals("no", AutomationLastRunStore.get("auto-1")?.message)
    }

    @Test
    fun store_retainDropsRemovedIds() {
        AutomationLastRunStore.record(sampleTrace(automationId = "keep"))
        AutomationLastRunStore.record(sampleTrace(automationId = "drop", runId = "x"))
        AutomationLastRunStore.retain(setOf("keep"))
        assertEquals(setOf("keep"), AutomationLastRunStore.traces.value.keys)
        assertNull(AutomationLastRunStore.get("drop"))
    }

    @Test
    fun filterWaitSamples_keepsCapAndEndpoints() {
        val samples = (0 until 50).map { i ->
            AutomationLastRunWaitSample(
                elapsedFromWaitStartMs = i * 100L,
                summary = "s$i",
                ready = false,
            )
        }
        val filtered = filterAutomationWaitSamples(samples, max = 10)
        assertEquals(10, filtered.size)
        assertEquals(0L, filtered.first().elapsedFromWaitStartMs)
        assertTrue(filtered.last().elapsedFromWaitStartMs >= filtered[filtered.lastIndex - 1].elapsedFromWaitStartMs)
    }

    @Test
    fun filterWaitSamples_maxTwoKeepsFirstAndLastOnly() {
        val samples = (0 until 50).map { i ->
            AutomationLastRunWaitSample(
                elapsedFromWaitStartMs = i * 100L,
                summary = "s$i",
                ready = i == 49,
            )
        }
        val filtered = filterAutomationWaitSamples(samples, max = 2)
        assertEquals(2, filtered.size)
        assertEquals(0L, filtered.first().elapsedFromWaitStartMs)
        assertEquals("s0", filtered.first().summary)
        assertEquals(4_900L, filtered.last().elapsedFromWaitStartMs)
        assertEquals("s49", filtered.last().summary)
        assertTrue(filtered.last().ready)
    }

    @Test
    fun waitSampleBuffer_staysBoundedAcrossLongWait() {
        val buffer = AutomationWaitSampleBuffer()
        var firstCaptures = 0
        var lastCaptures = 0
        // Simulate ~24h / 250ms ticks without allocating unbounded samples.
        val ticks = 86_400_000L / 250L
        for (i in 0 until ticks) {
            buffer.record(
                elapsedFromWaitStartMs = i * 250L,
                ready = false,
                firstSummary = {
                    firstCaptures += 1
                    "first"
                },
            )
        }
        assertEquals(ticks.toInt(), buffer.seenCount)
        assertEquals(2, buffer.size)
        assertEquals(1, firstCaptures)
        val snapshots = buffer.snapshots {
            lastCaptures += 1
            "last"
        }
        assertEquals(1, lastCaptures)
        assertEquals(2, snapshots.size)
        assertEquals(0L, snapshots.first().elapsedFromWaitStartMs)
        assertEquals("first", snapshots.first().summary)
        assertEquals((ticks - 1) * 250L, snapshots.last().elapsedFromWaitStartMs)
        assertEquals("last", snapshots.last().summary)
        assertFalse(snapshots.last().ready)
    }

    @Test
    fun waitSampleBuffer_singleTickKeepsOneSample() {
        val buffer = AutomationWaitSampleBuffer()
        buffer.record(elapsedFromWaitStartMs = 0L, ready = true) { "ready now" }
        val snapshots = buffer.snapshots {
            error("last summary must not run for a single tick")
        }
        assertEquals(1, buffer.seenCount)
        assertEquals(1, buffer.size)
        assertEquals(1, snapshots.size)
        assertEquals("ready now", snapshots.single().summary)
        assertTrue(snapshots.single().ready)
    }

    @Test
    fun waitSampleBuffer_emptyUntilRecorded() {
        val buffer = AutomationWaitSampleBuffer()
        assertEquals(0, buffer.size)
        assertEquals(0, buffer.seenCount)
        assertTrue(buffer.snapshots { error("unused") }.isEmpty())
    }

    @Test
    fun capture_recordsFiredAndOtherTriggersAndFailedCondition() {
        val definition = AutomationDefinition(
            id = "auto-1",
            name = "Test",
            triggers = listOf(
                AutomationTrigger.NumericThreshold(
                    id = "1",
                    signal = AutomationSignalId.CAR_SPEED,
                    source = AutomationSignalSource.TBOX,
                    direction = AutomationThresholdDirection.ABOVE,
                    threshold = 60.0,
                ),
                AutomationTrigger.StateEquals(
                    id = "2",
                    signal = AutomationSignalId.GEAR_MODE,
                    source = AutomationSignalSource.TBOX,
                    expectedState = "D",
                ),
            ),
            conditions = listOf(
                AutomationCondition.Numeric(
                    signal = AutomationSignalId.ENGINE_RPM,
                    source = AutomationSignalSource.TBOX,
                    comparison = AutomationComparison.ABOVE,
                    expectedValue = 2_000.0,
                ),
            ),
            actions = emptyList(),
        )
        val fire = AutomationTriggerFire(
            triggerId = "1",
            oldValue = AutomationSignalValue.Number(50.0),
            newValue = AutomationSignalValue.Number(70.0),
        )
        val snapshot = mapOf(
            AutomationSignalKey(AutomationSignalId.CAR_SPEED, AutomationSignalSource.TBOX) to
                AutomationSignalValue.Number(70.0),
            AutomationSignalKey(AutomationSignalId.GEAR_MODE, AutomationSignalSource.TBOX) to
                AutomationSignalValue.State("P"),
            AutomationSignalKey(AutomationSignalId.ENGINE_RPM, AutomationSignalSource.TBOX) to
                AutomationSignalValue.Number(800.0),
        )
        val context = AutomationTriggerContext(
            automationId = definition.id,
            triggerId = "1",
            firedAtEpochMillis = 1_000L,
            oldValue = fire.oldValue,
            newValue = fire.newValue,
        )
        val (fired, others) = AutomationRunTraceCapture.captureTriggers(
            definition = definition,
            fire = fire,
            snapshot = snapshot,
            triggerStillMatching = { id -> id == "1" },
        )
        assertNotNull(fired)
        assertEquals("1", fired!!.triggerId)
        assertTrue(fired.fired)
        assertEquals("70", fired.newValue)
        assertEquals(1, others.size)
        assertEquals("2", others.first().triggerId)
        assertFalse(others.first().matched == true)

        val conditions = AutomationRunTraceCapture.captureConditions(definition, context, snapshot)
        assertEquals(1, conditions.size)
        assertFalse(conditions.first().passed)
        assertEquals("800", conditions.first().actual)

        val rejected = AutomationRunTraceCapture.buildRejectedAttempt(
            definition = definition,
            fire = fire,
            outcome = AutomationLastRunOutcome.CONDITION_REJECTED,
            message = "Conditions not met",
            snapshot = snapshot,
            triggerStillMatching = { id -> id == "1" },
            context = context,
            startedAtEpochMs = 1_000L,
            finishedAtEpochMs = 1_001L,
        )
        assertEquals(AutomationLastRunOutcome.CONDITION_REJECTED, rejected.outcome)
        assertEquals("1", rejected.firedTrigger?.triggerId)
        assertEquals(1, rejected.otherTriggers.size)
        assertEquals(1, rejected.conditions.size)
        assertTrue(rejected.actions.isEmpty())
    }

    @Test
    fun capture_skipAndCooldownOutcomesStayDistinct() {
        val definition = AutomationDefinition.newDraft().copy(id = "auto-1", name = "x")
        val skip = AutomationRunTraceCapture.buildRejectedAttempt(
            definition = definition,
            fire = AutomationTriggerFire("1", null, null),
            outcome = AutomationLastRunOutcome.SKIP,
            message = "skipped",
            snapshot = emptyMap(),
            context = AutomationTriggerContext("auto-1", "1", 1L),
        )
        val cooldown = skip.copy(outcome = AutomationLastRunOutcome.COOLDOWN, message = "cooldown")
        assertEquals(AutomationLastRunOutcome.SKIP, skip.outcome)
        assertEquals(AutomationLastRunOutcome.COOLDOWN, cooldown.outcome)
        assertEquals(
            AutomationLastRunOutcome.SKIP,
            AutomationLastRunTraceCodec.decode(AutomationLastRunTraceCodec.encode(skip))!!.outcome,
        )
        assertEquals(
            AutomationLastRunOutcome.COOLDOWN,
            AutomationLastRunTraceCodec.decode(AutomationLastRunTraceCodec.encode(cooldown))!!.outcome,
        )
    }

    @Test
    fun capture_stateConditionNotEqualsUsesNotEqualsMark() {
        val definition = AutomationDefinition(
            id = "auto-1",
            name = "Test",
            triggers = listOf(
                AutomationTrigger.SystemEvent(
                    id = "1",
                    event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
                ),
            ),
            conditions = listOf(
                AutomationCondition.State(
                    signal = AutomationSignalId.GEAR_MODE,
                    source = AutomationSignalSource.HEAD_UNIT,
                    expectedState = "P",
                    negate = true,
                ),
            ),
            actions = emptyList(),
        )
        val snapshot = mapOf(
            AutomationSignalKey(AutomationSignalId.GEAR_MODE, AutomationSignalSource.HEAD_UNIT) to
                AutomationSignalValue.State("D"),
        )
        val context = AutomationTriggerContext(
            automationId = definition.id,
            triggerId = "1",
            firedAtEpochMillis = 1_000L,
        )
        val conditions = AutomationRunTraceCapture.captureConditions(definition, context, snapshot)
        assertEquals(1, conditions.size)
        assertEquals("≠ P", conditions.first().configured)
        assertEquals("D", conditions.first().actual)
        assertTrue(conditions.first().passed)
    }

    private fun sampleTrace(
        automationId: String = "auto-1",
        runId: String = "run-1",
        outcome: AutomationLastRunOutcome = AutomationLastRunOutcome.ERROR,
        message: String = "msg",
    ): AutomationLastRunTrace =
        AutomationLastRunTrace(
            automationId = automationId,
            runId = runId,
            startedAtEpochMs = 10L,
            finishedAtEpochMs = 20L,
            outcome = outcome,
            message = message,
            firedTrigger = AutomationLastRunTriggerTrace(
                triggerId = "1",
                kind = "numeric_threshold",
                fired = true,
                configured = "car_speed above 60",
                actual = "70",
                oldValue = "50",
                newValue = "70",
                matched = true,
            ),
            otherTriggers = listOf(
                AutomationLastRunTriggerTrace(
                    triggerId = "2",
                    kind = "state_equals",
                    fired = false,
                    configured = "gear_mode=D",
                    actual = "P",
                    matched = false,
                ),
                AutomationLastRunTriggerTrace(
                    triggerId = "3",
                    kind = "interval",
                    fired = false,
                    configured = "every=60000ms",
                    actual = "—",
                    matched = null,
                ),
            ),
            conditions = listOf(
                AutomationLastRunConditionTrace(
                    index = 0,
                    summary = "engine_rpm above 2000",
                    configured = "2000",
                    actual = "800",
                    passed = false,
                ),
            ),
            conditionWait = AutomationLastRunConditionWaitTrace(
                waitMillis = 1_000L,
                timedOut = true,
                samples = listOf(
                    AutomationLastRunWaitSample(0L, "engine_rpm above 2000: 800", false),
                    AutomationLastRunWaitSample(500L, "engine_rpm above 2000: 900", false),
                ),
            ),
            actions = listOf(
                AutomationLastRunActionTrace(
                    index = 0,
                    kind = "if_then_else",
                    summary = "if gear",
                    ran = true,
                    success = true,
                    gateSummary = "gear_mode=D",
                    gatePassed = true,
                    branch = "then",
                    nested = listOf(
                        AutomationLastRunActionTrace(
                            index = 0,
                            kind = "delay",
                            summary = "delay 100ms",
                            ran = true,
                            success = true,
                        ),
                    ),
                ),
            ),
        )
}
