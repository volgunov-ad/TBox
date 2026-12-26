package vad.dashing.tbox.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationEvaluatorTest {
    @Test
    fun needsPeriodicTick_falseUntilHoldStarts_trueForClockAndIntervalTriggers() {
        val hold = evaluator(
            rpmTrigger(
                reset = 900.0,
                holdMillis = 2_000L,
                startup = AutomationStartupBehavior.FIRE_IF_MATCHING,
            ),
        )
        assertFalse(hold.needsPeriodicTick())
        assertNull(hold.onSignalSample(rpmSample(1_100.0, 0L)))
        assertTrue(hold.needsPeriodicTick())

        val timeOnly = evaluator(timeTrigger())
        assertTrue(timeOnly.needsPeriodicTick())

        val intervalOnly = evaluator(intervalTrigger())
        assertFalse(intervalOnly.needsPeriodicTick())
        assertNull(intervalOnly.onTick(60_000L))
        intervalOnly.initializeIntervals(
            anchorElapsedMillis = 60_000L,
            nowElapsedMillis = 60_000L,
            skipElapsedBoundaries = false,
        )
        assertTrue(intervalOnly.needsPeriodicTick())
    }

    @Test
    fun intervalTrigger_firstFireIsOneFullPeriodAfterServiceReady() {
        val evaluator = evaluator(intervalTrigger(intervalMillis = 30_000L))
        evaluator.initializeIntervals(
            anchorElapsedMillis = 1_000L,
            nowElapsedMillis = 1_000L,
            skipElapsedBoundaries = false,
        )

        assertNull(evaluator.onTick(30_999L))
        assertEquals("interval", evaluator.onTick(31_000L)?.triggerId)
        assertNull(evaluator.onTick(31_250L))
        assertEquals("interval", evaluator.onTick(61_000L)?.triggerId)
    }

    @Test
    fun intervalTrigger_coalescesMissedPeriodsAndKeepsServicePhase() {
        val evaluator = evaluator(intervalTrigger(intervalMillis = 30_000L))
        evaluator.initializeIntervals(
            anchorElapsedMillis = 0L,
            nowElapsedMillis = 0L,
            skipElapsedBoundaries = false,
        )

        assertEquals("interval", evaluator.onTick(95_000L)?.triggerId)
        assertNull(evaluator.onTick(95_250L))
        assertNull(evaluator.onTick(119_999L))
        assertEquals("interval", evaluator.onTick(120_000L)?.triggerId)
    }

    @Test
    fun intervalTrigger_enablingMidSessionSkipsPastBoundaries() {
        val evaluator = evaluator(intervalTrigger(intervalMillis = 30_000L))
        evaluator.initializeIntervals(
            anchorElapsedMillis = 0L,
            nowElapsedMillis = 65_000L,
            skipElapsedBoundaries = true,
        )

        assertNull(evaluator.onTick(89_999L))
        assertEquals("interval", evaluator.onTick(90_000L)?.triggerId)
    }

    @Test
    fun intervalTrigger_staysMatchingWhileWaitingOnConditions() {
        val trigger = intervalTrigger(intervalMillis = 30_000L)
        val definition = definition(trigger).copy(
            conditions = listOf(
                AutomationCondition.Numeric(
                    AutomationSignalId.ENGINE_RPM,
                    AutomationSignalSource.TBOX,
                    AutomationComparison.BELOW,
                    1_000.0,
                ),
            ),
        )
        val evaluator = AutomationEvaluator(definition, allowStartupFire = false)
        evaluator.initializeIntervals(
            anchorElapsedMillis = 0L,
            nowElapsedMillis = 0L,
            skipElapsedBoundaries = false,
        )
        val fire = evaluator.onTick(30_000L)
        val context = AutomationTriggerContext(
            automationId = definition.id,
            triggerId = requireNotNull(fire).triggerId,
            firedAtEpochMillis = 0L,
        )

        assertTrue(evaluator.triggerStillMatching("interval"))
        assertFalse(evaluator.isReadyToRun(context))
        evaluator.onSignalSample(rpmSample(900.0, 30_250L))
        assertTrue(evaluator.isReadyToRun(context))
    }

    @Test
    fun initializeOnly_doesNotFireUntilValueRearmsAndCrossesAgain() {
        val trigger = rpmTrigger(
            reset = 900.0,
            holdMillis = 2_000L,
            startup = AutomationStartupBehavior.INITIALIZE_ONLY,
        )
        val evaluator = evaluator(trigger, allowStartupFire = true)

        assertNull(evaluator.onSignalSample(rpmSample(1_100.0, 0L)))
        assertNull(evaluator.onTick(5_000L))
        assertNull(evaluator.onSignalSample(rpmSample(899.0, 6_000L)))
        assertNull(evaluator.onSignalSample(rpmSample(1_100.0, 7_000L)))
        assertNull(evaluator.onTick(8_999L))

        val fire = evaluator.onTick(9_000L)
        assertEquals("rpm", fire?.triggerId)
    }

    @Test
    fun fireIfMatching_respectsConfigurableHoldDuration() {
        val trigger = rpmTrigger(
            reset = 900.0,
            holdMillis = 2_500L,
            startup = AutomationStartupBehavior.FIRE_IF_MATCHING,
        )
        val evaluator = evaluator(trigger, allowStartupFire = true)

        assertNull(evaluator.onSignalSample(rpmSample(1_100.0, 10_000L)))
        assertNull(evaluator.onTick(12_499L))
        assertEquals("rpm", evaluator.onTick(12_500L)?.triggerId)
        assertNull(evaluator.onTick(20_000L))
    }

    @Test
    fun editingOrEnabling_alwaysInitializesEvenWhenStartupOptionRequestsFire() {
        val trigger = rpmTrigger(
            reset = 900.0,
            holdMillis = 0L,
            startup = AutomationStartupBehavior.FIRE_IF_MATCHING,
        )
        val evaluator = evaluator(trigger, allowStartupFire = false)

        assertNull(evaluator.onSignalSample(rpmSample(1_100.0, 0L)))
        assertNull(evaluator.onTick(1_000L))
    }

    @Test
    fun multipleSystemTriggers_returnFirstTriggerInDefinitionOrder() {
        val first = AutomationTrigger.SystemEvent(
            id = "first",
            event = AutomationSystemEvent.MENU_OPENED,
        )
        val second = AutomationTrigger.SystemEvent(
            id = "second",
            event = AutomationSystemEvent.MENU_OPENED,
        )
        val evaluator = evaluator(first, second)

        assertEquals(
            "first",
            evaluator.onSystemEvent(AutomationSystemEvent.MENU_OPENED)?.triggerId,
        )
    }

    @Test
    fun serviceStartedTriggerClaimsStartupBeforeMatchingNumericTrigger() {
        val service = AutomationTrigger.SystemEvent(
            id = "service",
            event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
        )
        val rpm = rpmTrigger(
            reset = 900.0,
            holdMillis = 0L,
            startup = AutomationStartupBehavior.FIRE_IF_MATCHING,
        )
        val evaluator = evaluator(service, rpm, allowStartupFire = true)

        assertEquals(
            "service",
            evaluator.onSystemEvent(AutomationSystemEvent.BACKGROUND_SERVICE_STARTED)?.triggerId,
        )
        assertNull(evaluator.onSignalSample(rpmSample(1_100.0, 0L)))
    }

    @Test
    fun espGpio_snapshotAfterGapDoesNotFire_laterEdgeDoes() {
        val trigger = AutomationTrigger.StateEquals(
            id = "in0",
            signal = AutomationSignalId.ESP_GPIO_IN_0,
            source = AutomationSignalSource.APP,
            expectedState = "on",
        )
        val evaluator = evaluator(trigger, allowStartupFire = false)
        val key = AutomationSignalKey(
            AutomationSignalId.ESP_GPIO_IN_0,
            AutomationSignalSource.APP,
        )
        fun sample(value: AutomationSignalValue, at: Long) = AutomationSignalSample(
            key = key,
            value = value,
            observedAtElapsedMillis = at,
        )

        assertNull(evaluator.onSignalSample(sample(AutomationSignalValue.Unavailable, 0L)))
        assertNull(evaluator.onSignalSample(sample(AutomationSignalValue.State("on"), 1_000L)))
        assertNull(evaluator.onSignalSample(sample(AutomationSignalValue.Unavailable, 2_000L)))
        assertNull(evaluator.onSignalSample(sample(AutomationSignalValue.State("on"), 3_000L)))
        assertNull(evaluator.onSignalSample(sample(AutomationSignalValue.State("off"), 4_000L)))
        assertEquals(
            "in0",
            evaluator.onSignalSample(sample(AutomationSignalValue.State("on"), 5_000L))?.triggerId,
        )
    }

    @Test
    fun windowOpen_firesOnceAcrossOpenPositions_rearmsOnClose() {
        val trigger = AutomationTrigger.StateEquals(
            id = "win",
            signal = AutomationSignalId.WINDOW_FRONT_LEFT,
            source = AutomationSignalSource.HEAD_UNIT,
            expectedState = "open",
        )
        val evaluator = evaluator(trigger, allowStartupFire = false)
        val key = AutomationSignalKey(
            AutomationSignalId.WINDOW_FRONT_LEFT,
            AutomationSignalSource.HEAD_UNIT,
        )
        fun sample(state: String, at: Long) = AutomationSignalSample(
            key = key,
            value = AutomationSignalValue.State(state),
            observedAtElapsedMillis = at,
        )
        assertNull(evaluator.onSignalSample(sample("0%", 0L)))
        assertEquals("win", evaluator.onSignalSample(sample("open", 1_000L))?.triggerId)
        assertNull(evaluator.onSignalSample(sample("20%", 2_000L)))
        assertNull(evaluator.onSignalSample(sample("open", 3_000L)))
        assertNull(evaluator.onSignalSample(sample("100%", 4_000L)))
        assertNull(evaluator.onSignalSample(sample("0%", 5_000L)))
        assertEquals("win", evaluator.onSignalSample(sample("80%", 6_000L))?.triggerId)
    }

    @Test
    fun wifiSsidNotEquals_firesWhenLeavingNetwork_rearmsOnReturn() {
        val trigger = AutomationTrigger.StateEquals(
            id = "ssid",
            signal = AutomationSignalId.WIFI_SSID,
            source = AutomationSignalSource.APP,
            expectedState = "chapaeva71-1",
            negate = true,
            holdMillis = 0L,
        )
        val evaluator = evaluator(trigger, allowStartupFire = false)
        val key = AutomationSignalKey(AutomationSignalId.WIFI_SSID, AutomationSignalSource.APP)
        fun sample(ssid: String, at: Long) = AutomationSignalSample(
            key = key,
            value = AutomationSignalValue.State(ssid),
            observedAtElapsedMillis = at,
        )
        assertNull(evaluator.onSignalSample(sample("chapaeva71-1", 0L)))
        assertEquals("ssid", evaluator.onSignalSample(sample("phone-hotspot", 1_000L))?.triggerId)
        assertNull(evaluator.onSignalSample(sample("other", 2_000L)))
        assertNull(evaluator.onSignalSample(sample("chapaeva71-1", 3_000L)))
        assertEquals("ssid", evaluator.onSignalSample(sample("none", 4_000L))?.triggerId)
    }

    @Test
    fun windowOpen_conditionMatchesEveryOpenPosition() {
        val key = AutomationSignalKey(
            AutomationSignalId.WINDOW_REAR_RIGHT,
            AutomationSignalSource.HEAD_UNIT,
        )
        val condition = AutomationCondition.State(
            signal = AutomationSignalId.WINDOW_REAR_RIGHT,
            source = AutomationSignalSource.HEAD_UNIT,
            expectedState = "open",
        )
        fun matches(state: String) = AutomationEvaluator.evaluateCondition(
            condition = condition,
            context = AutomationTriggerContext("a", "1", 0L),
            snapshot = mapOf(key to AutomationSignalValue.State(state)),
        )
        listOf("open", "20%", "80%", "100%").forEach { assertTrue(it, matches(it)) }
        assertFalse(matches("0%"))
    }

    @Test
    fun stateCondition_negateTrueAndFalse() {
        val key = AutomationSignalKey(
            AutomationSignalId.GEAR_MODE,
            AutomationSignalSource.HEAD_UNIT,
        )
        val equals = AutomationCondition.State(
            signal = AutomationSignalId.GEAR_MODE,
            source = AutomationSignalSource.HEAD_UNIT,
            expectedState = "P",
            negate = false,
        )
        val notEquals = equals.copy(negate = true)
        val context = AutomationTriggerContext("a", "1", 0L)
        fun matches(condition: AutomationCondition.State, state: String) =
            AutomationEvaluator.evaluateCondition(
                condition = condition,
                context = context,
                snapshot = mapOf(key to AutomationSignalValue.State(state)),
            )
        assertTrue(matches(equals, "P"))
        assertFalse(matches(equals, "D"))
        assertFalse(matches(notEquals, "P"))
        assertTrue(matches(notEquals, "D"))
        assertFalse(
            AutomationEvaluator.evaluateCondition(
                condition = notEquals,
                context = context,
                snapshot = mapOf(key to AutomationSignalValue.Unavailable),
            ),
        )
        assertFalse(
            AutomationEvaluator.evaluateCondition(
                condition = notEquals,
                context = context,
                snapshot = emptyMap(),
            ),
        )
        assertTrue(
            AutomationEvaluator.evaluateCondition(
                condition = AutomationCondition.Not(equals),
                context = context,
                snapshot = emptyMap(),
            ),
        )
    }

    @Test
    fun bluetoothDeviceCondition_negateTrueAndFalse() {
        val key = AutomationSignalKey(
            AutomationSignalId.BLUETOOTH_DEVICE,
            AutomationSignalSource.APP,
        )
        val phone = "AA:BB:CC:DD:EE:01"
        val equals = AutomationCondition.State(
            signal = AutomationSignalId.BLUETOOTH_DEVICE,
            source = AutomationSignalSource.APP,
            expectedState = phone,
            negate = false,
        )
        val notEquals = equals.copy(negate = true)
        val context = AutomationTriggerContext("a", "1", 0L)
        fun matches(condition: AutomationCondition.State, actual: String) =
            AutomationEvaluator.evaluateCondition(
                condition = condition,
                context = context,
                snapshot = mapOf(key to AutomationSignalValue.State(actual)),
            )
        val connected = "$phone,AA:BB:CC:DD:EE:02"
        assertTrue(matches(equals, connected))
        assertFalse(matches(equals, "none"))
        assertFalse(matches(notEquals, connected))
        assertTrue(matches(notEquals, "none"))
        assertTrue(matches(notEquals, "AA:BB:CC:DD:EE:02"))
    }

    @Test
    fun stateEquals_unavailableAfterBaselineRearmsAndFiresOnReturn() {
        val trigger = AutomationTrigger.StateEquals(
            id = "fg",
            signal = AutomationSignalId.FOREGROUND_APP,
            source = AutomationSignalSource.APP,
            expectedState = "com.mengbo.avm",
        )
        val evaluator = evaluator(trigger, allowStartupFire = false)
        val key = AutomationSignalKey(
            AutomationSignalId.FOREGROUND_APP,
            AutomationSignalSource.APP,
        )
        fun sample(value: AutomationSignalValue, at: Long) = AutomationSignalSample(
            key = key,
            value = value,
            observedAtElapsedMillis = at,
        )
        assertNull(
            evaluator.onSignalSample(
                sample(AutomationSignalValue.State("com.mengbo.avm"), 0L),
            ),
        )
        assertNull(
            evaluator.onSignalSample(sample(AutomationSignalValue.Unavailable, 1_000L)),
        )
        assertEquals(
            "fg",
            evaluator.onSignalSample(
                sample(AutomationSignalValue.State("com.mengbo.avm"), 2_000L),
            )?.triggerId,
        )
    }

    @Test
    fun unavailableSample_rebaselinesWithoutFiringMatchingValue() {
        val trigger = rpmTrigger(reset = 900.0, holdMillis = 0L)
        val evaluator = evaluator(trigger, allowStartupFire = true)

        assertNull(evaluator.onSignalSample(rpmSample(1_100.0, 0L)))
        assertNull(
            evaluator.onSignalSample(
                rpmSampleValue(AutomationSignalValue.Unavailable, 1_000L),
            ),
        )
        assertNull(evaluator.onSignalSample(rpmSample(1_100.0, 2_000L)))
        assertNull(evaluator.onSignalSample(rpmSample(800.0, 3_000L)))
        assertEquals("rpm", evaluator.onSignalSample(rpmSample(1_100.0, 4_000L))?.triggerId)
    }

    @Test
    fun unavailableDuringHold_restartsHoldInsteadOfDisarming() {
        val trigger = rpmTrigger(reset = 900.0, holdMillis = 2_000L)
        val evaluator = evaluator(trigger, allowStartupFire = false)

        assertNull(evaluator.onSignalSample(rpmSample(800.0, 0L)))
        assertNull(evaluator.onSignalSample(rpmSample(1_100.0, 100L)))
        assertNull(
            evaluator.onSignalSample(
                rpmSampleValue(AutomationSignalValue.Unavailable, 200L),
            ),
        )
        assertNull(evaluator.onSignalSample(rpmSample(1_100.0, 300L)))
        assertNull(evaluator.onTick(2_299L))
        assertEquals("rpm", evaluator.onTick(2_300L)?.triggerId)
    }

    @Test
    fun sampleAfterHoldElapsed_firesWithoutWaitingForTick() {
        val trigger = rpmTrigger(reset = 900.0, holdMillis = 2_000L)
        val evaluator = evaluator(trigger, allowStartupFire = false)

        assertNull(evaluator.onSignalSample(rpmSample(800.0, 0L)))
        assertNull(evaluator.onSignalSample(rpmSample(1_100.0, 100L)))
        assertEquals("rpm", evaluator.onSignalSample(rpmSample(1_200.0, 2_100L))?.triggerId)
    }

    @Test
    fun jumpBelowReset_rearmsWithoutVisitingExactResetValue() {
        val trigger = rpmTrigger(reset = 1_000.0, holdMillis = 0L)
        val evaluator = evaluator(trigger, allowStartupFire = false)

        assertNull(evaluator.onSignalSample(rpmSample(800.0, 0L)))
        assertEquals("rpm", evaluator.onSignalSample(rpmSample(1_500.0, 100L))?.triggerId)
        assertNull(evaluator.onSignalSample(rpmSample(900.0, 200L)))
        assertEquals("rpm", evaluator.onSignalSample(rpmSample(1_500.0, 300L))?.triggerId)
    }

    @Test
    fun withoutRearm_firesOnEachNewValueWhileMatching() {
        val trigger = AutomationTrigger.NumericThreshold(
            id = "temp",
            signal = AutomationSignalId.ENGINE_TEMPERATURE,
            source = AutomationSignalSource.TBOX,
            direction = AutomationThresholdDirection.BELOW,
            threshold = 10.0,
            rearmEnabled = false,
            holdMillis = 0L,
            startupBehavior = AutomationStartupBehavior.INITIALIZE_ONLY,
        )
        val evaluator = evaluator(trigger, allowStartupFire = false)
        val key = AutomationSignalKey(
            AutomationSignalId.ENGINE_TEMPERATURE,
            AutomationSignalSource.TBOX,
        )
        fun sample(value: Double, elapsed: Long) = evaluator.onSignalSample(
            AutomationSignalSample(key, AutomationSignalValue.Number(value), elapsed),
        )

        assertNull(sample(9.0, 0L))
        assertNull(sample(9.0, 100L))
        assertEquals("temp", sample(8.0, 200L)?.triggerId)
        assertNull(sample(8.0, 300L))
        assertEquals("temp", sample(7.0, 400L)?.triggerId)
    }

    @Test
    fun withoutRearm_unavailableThenSameValueDoesNotRefire() {
        val trigger = AutomationTrigger.NumericThreshold(
            id = "temp",
            signal = AutomationSignalId.ENGINE_TEMPERATURE,
            source = AutomationSignalSource.TBOX,
            direction = AutomationThresholdDirection.BELOW,
            threshold = 10.0,
            rearmEnabled = false,
            holdMillis = 0L,
        )
        val evaluator = evaluator(trigger, allowStartupFire = false)
        val key = AutomationSignalKey(
            AutomationSignalId.ENGINE_TEMPERATURE,
            AutomationSignalSource.TBOX,
        )
        fun sample(value: AutomationSignalValue, elapsed: Long) = evaluator.onSignalSample(
            AutomationSignalSample(key, value, elapsed),
        )

        assertNull(sample(AutomationSignalValue.Number(9.0), 0L))
        assertEquals("temp", sample(AutomationSignalValue.Number(8.0), 100L)?.triggerId)
        assertNull(sample(AutomationSignalValue.Unavailable, 200L))
        assertNull(sample(AutomationSignalValue.Number(8.0), 300L))
        assertEquals("temp", sample(AutomationSignalValue.Number(7.0), 400L)?.triggerId)
    }

    @Test
    fun withoutRearm_holdRestartsOnNewValue() {
        val trigger = AutomationTrigger.NumericThreshold(
            id = "temp",
            signal = AutomationSignalId.ENGINE_TEMPERATURE,
            source = AutomationSignalSource.TBOX,
            direction = AutomationThresholdDirection.BELOW,
            threshold = 10.0,
            rearmEnabled = false,
            holdMillis = 1_000L,
        )
        val evaluator = evaluator(trigger, allowStartupFire = false)
        val key = AutomationSignalKey(
            AutomationSignalId.ENGINE_TEMPERATURE,
            AutomationSignalSource.TBOX,
        )
        fun sample(value: Double, elapsed: Long) = evaluator.onSignalSample(
            AutomationSignalSample(key, AutomationSignalValue.Number(value), elapsed),
        )

        assertNull(sample(12.0, 0L))
        assertNull(sample(9.0, 100L))
        assertNull(evaluator.onTick(1_099L))
        assertNull(sample(8.0, 200L))
        assertNull(evaluator.onTick(1_199L))
        assertEquals("temp", evaluator.onTick(1_200L)?.triggerId)
    }

    @Test
    fun firstReadyTriggerWinsWhenHoldsExpireTogether() {
        val slower = rpmTrigger(id = "slower", reset = 900.0, holdMillis = 2_000L)
        val faster = rpmTrigger(id = "faster", reset = 900.0, holdMillis = 1_000L)
        val evaluator = evaluator(slower, faster)

        assertNull(evaluator.onSignalSample(rpmSample(800.0, 0L)))
        assertNull(evaluator.onSignalSample(rpmSample(1_100.0, 100L)))
        assertEquals("faster", evaluator.onTick(1_100L)?.triggerId)
    }

    @Test
    fun simultaneousReadyTriggers_useDefinitionOrder() {
        val first = rpmTrigger(id = "first", reset = 900.0, holdMillis = 1_000L)
        val second = rpmTrigger(id = "second", reset = 900.0, holdMillis = 1_000L)
        val evaluator = evaluator(first, second)

        assertNull(evaluator.onSignalSample(rpmSample(800.0, 0L)))
        assertNull(evaluator.onSignalSample(rpmSample(1_100.0, 100L)))
        assertEquals("first", evaluator.onTick(1_100L)?.triggerId)
    }

    @Test
    fun belowThreshold_respectsResetOnTheHighSide() {
        val trigger = AutomationTrigger.NumericThreshold(
            id = "speed",
            signal = AutomationSignalId.CAR_SPEED,
            source = AutomationSignalSource.TBOX,
            direction = AutomationThresholdDirection.BELOW,
            threshold = 5.0,
            resetThreshold = 10.0,
            holdMillis = 0L,
            startupBehavior = AutomationStartupBehavior.INITIALIZE_ONLY,
        )
        val evaluator = evaluator(trigger)
        val key = AutomationSignalKey(AutomationSignalId.CAR_SPEED, AutomationSignalSource.TBOX)

        assertNull(
            evaluator.onSignalSample(
                AutomationSignalSample(key, AutomationSignalValue.Number(3.0), 0L),
            ),
        )
        assertNull(
            evaluator.onSignalSample(
                AutomationSignalSample(key, AutomationSignalValue.Number(12.0), 1_000L),
            ),
        )
        assertEquals(
            "speed",
            evaluator.onSignalSample(
                AutomationSignalSample(key, AutomationSignalValue.Number(4.0), 2_000L),
            )?.triggerId,
        )
    }

    @Test
    fun unavailableNumeric_makesConditionsFailUntilValueReturns() {
        val trigger = rpmTrigger(reset = 900.0, holdMillis = 0L)
        val definition = definition(trigger).copy(
            conditions = listOf(
                AutomationCondition.Numeric(
                    AutomationSignalId.CAR_SPEED,
                    AutomationSignalSource.TBOX,
                    AutomationComparison.BELOW,
                    5.0,
                ),
            ),
        )
        val evaluator = AutomationEvaluator(definition, allowStartupFire = false)
        val speedKey = AutomationSignalKey(
            AutomationSignalId.CAR_SPEED,
            AutomationSignalSource.TBOX,
        )
        evaluator.onSignalSample(
            AutomationSignalSample(speedKey, AutomationSignalValue.Number(0.0), 0L),
        )
        val context = AutomationTriggerContext(
            automationId = definition.id,
            triggerId = "rpm",
            firedAtEpochMillis = 0L,
        )
        assertTrue(evaluator.conditionsPass(context))
        evaluator.onSignalSample(
            AutomationSignalSample(speedKey, AutomationSignalValue.Unavailable, 1L),
        )
        assertFalse(evaluator.conditionsPass(context))
    }

    @Test
    fun conditions_supportNumericStateBooleanGroupsAndTriggerId() {
        val trigger = rpmTrigger(reset = 900.0, holdMillis = 0L)
        val definition = definition(trigger).copy(
            conditions = listOf(
                AutomationCondition.All(
                    listOf(
                        AutomationCondition.Numeric(
                            AutomationSignalId.CAR_SPEED,
                            AutomationSignalSource.TBOX,
                            AutomationComparison.BELOW,
                            5.0,
                        ),
                        AutomationCondition.TriggeredBy(setOf("rpm")),
                        AutomationCondition.Not(
                            AutomationCondition.State(
                                AutomationSignalId.GEAR_MODE,
                                AutomationSignalSource.TBOX,
                                "R",
                            ),
                        ),
                    ),
                ),
            ),
        )
        val evaluator = AutomationEvaluator(definition, allowStartupFire = false)
        evaluator.onSignalSample(
            AutomationSignalSample(
                AutomationSignalKey(AutomationSignalId.CAR_SPEED, AutomationSignalSource.TBOX),
                AutomationSignalValue.Number(0.0),
                0L,
            ),
        )
        evaluator.onSignalSample(
            AutomationSignalSample(
                AutomationSignalKey(AutomationSignalId.GEAR_MODE, AutomationSignalSource.TBOX),
                AutomationSignalValue.State("P"),
                0L,
            ),
        )
        val context = AutomationTriggerContext(
            automationId = definition.id,
            triggerId = "rpm",
            firedAtEpochMillis = 0L,
        )

        assertTrue(evaluator.conditionsPass(context))
        assertFalse(evaluator.conditionsPass(context.copy(triggerId = "other")))
    }

    @Test
    fun isReadyToRun_requiresTriggerMatchAndAllConditions() {
        val trigger = AutomationTrigger.NumericThreshold(
            id = "temp",
            signal = AutomationSignalId.ENGINE_TEMPERATURE,
            source = AutomationSignalSource.TBOX,
            direction = AutomationThresholdDirection.BELOW,
            threshold = 10.0,
            resetThreshold = 10.0,
        )
        val definition = definition(trigger).copy(
            conditions = listOf(
                AutomationCondition.Numeric(
                    AutomationSignalId.ENGINE_RPM,
                    AutomationSignalSource.TBOX,
                    AutomationComparison.BELOW,
                    1_000.0,
                ),
            ),
        )
        val evaluator = AutomationEvaluator(definition, allowStartupFire = false)
        val context = AutomationTriggerContext(
            automationId = definition.id,
            triggerId = "temp",
            firedAtEpochMillis = 0L,
        )
        fun sample(signal: AutomationSignalId, value: Double, elapsed: Long) {
            evaluator.onSignalSample(
                AutomationSignalSample(
                    AutomationSignalKey(signal, AutomationSignalSource.TBOX),
                    AutomationSignalValue.Number(value),
                    elapsed,
                ),
            )
        }

        sample(AutomationSignalId.ENGINE_TEMPERATURE, 5.0, 0L)
        sample(AutomationSignalId.ENGINE_RPM, 1_500.0, 0L)
        assertTrue(evaluator.triggerStillMatching("temp"))
        assertFalse(evaluator.isReadyToRun(context))

        sample(AutomationSignalId.ENGINE_RPM, 900.0, 1L)
        assertTrue(evaluator.isReadyToRun(context))

        sample(AutomationSignalId.ENGINE_TEMPERATURE, 12.0, 2L)
        assertFalse(evaluator.triggerStillMatching("temp"))
        assertFalse(evaluator.isReadyToRun(context))
    }

    @Test
    fun systemEventTrigger_staysMatchingWhileWaitingOnConditions() {
        val trigger = AutomationTrigger.SystemEvent(
            id = "menu",
            event = AutomationSystemEvent.MENU_OPENED,
        )
        val definition = definition(trigger).copy(
            conditions = listOf(
                AutomationCondition.Numeric(
                    AutomationSignalId.ENGINE_RPM,
                    AutomationSignalSource.TBOX,
                    AutomationComparison.BELOW,
                    1_000.0,
                ),
            ),
        )
        val evaluator = AutomationEvaluator(definition, allowStartupFire = false)
        val context = AutomationTriggerContext(
            automationId = definition.id,
            triggerId = "menu",
            firedAtEpochMillis = 0L,
        )
        assertTrue(evaluator.triggerStillMatching("menu"))
        assertFalse(evaluator.isReadyToRun(context))
        evaluator.onSignalSample(
            AutomationSignalSample(
                AutomationSignalKey(AutomationSignalId.ENGINE_RPM, AutomationSignalSource.TBOX),
                AutomationSignalValue.Number(900.0),
                0L,
            ),
        )
        assertTrue(evaluator.isReadyToRun(context))
    }

    @Test
    fun timeTrigger_firesOnceWhenMinuteIsEntered() {
        val clock = MutableAutomationClock(wall(7, 29))
        val evaluator = AutomationEvaluator(
            definition(timeTrigger()),
            allowStartupFire = false,
            clock = clock,
        )
        assertNull(evaluator.onTick(0L))
        clock.time = wall(7, 30)
        assertEquals("morning", evaluator.onTick(250L)?.triggerId)
        assertNull(evaluator.onTick(500L))
        clock.time = wall(7, 31)
        assertNull(evaluator.onTick(750L))
        clock.time = wall(7, 30, dayOfMonth = 1, month = 9, weekday = AutomationWeekday.TUESDAY)
        assertEquals("morning", evaluator.onTick(1_000L)?.triggerId)
    }

    @Test
    fun timeTrigger_catchUpAfterRestartWhenAlreadyPast() {
        val clock = MutableAutomationClock(wall(10, 0))
        val evaluator = AutomationEvaluator(
            definition(
                timeTrigger().copy(startupBehavior = AutomationStartupBehavior.FIRE_IF_MATCHING),
            ),
            allowStartupFire = true,
            clock = clock,
        )
        assertEquals("morning", evaluator.onTick(0L)?.triggerId)
        assertNull(evaluator.onTick(250L))
    }

    @Test
    fun timeTrigger_initializeOnlyDoesNotCatchUpAfterRestart() {
        val clock = MutableAutomationClock(wall(10, 0))
        val evaluator = AutomationEvaluator(
            definition(timeTrigger()),
            allowStartupFire = true,
            clock = clock,
        )
        assertNull(evaluator.onTick(0L))
    }

    @Test
    fun solarTrigger_catchUpWhenPositionArrivesAfterSunsetOffset() {
        val date = AutomationCalendarDate(2024, 12, 21)
        val lat = 55.7558
        val lon = 37.6173
        val msk = 180
        val sunset = AutomationSunTimes.eventMinutesOfDay(
            AutomationSolarEvent.SUNSET, date, lat, lon, msk,
        )!!
        val after = sunset + 120
        assertTrue(after < 24 * 60)
        val clock = MutableAutomationClock(
            AutomationWallTime(
                year = date.year,
                month = date.month,
                dayOfMonth = date.day,
                hour = (after + 60) / 60,
                minute = (after + 60) % 60,
                weekday = AutomationWeekday.SATURDAY,
                utcOffsetMinutes = msk,
            ),
        )
        val evaluator = AutomationEvaluator(
            definition(
                AutomationTrigger.Solar(
                    id = "dusk",
                    event = AutomationSolarEvent.SUNSET,
                    offsetMinutes = 120,
                    offsetDirection = AutomationSolarOffsetDirection.AFTER,
                    startupBehavior = AutomationStartupBehavior.FIRE_IF_MATCHING,
                ),
            ),
            allowStartupFire = true,
            clock = clock,
        )
        assertNull(evaluator.onTick(0L))
        assertEquals(
            "dusk",
            evaluator.onSignalSample(
                AutomationSignalSample(
                    key = AUTOMATION_GEO_DISPLAY_KEY,
                    value = AutomationSignalValue.Position(lat, lon),
                    observedAtElapsedMillis = 100L,
                ),
            )?.triggerId,
        )
    }

    @Test
    fun timeTrigger_skipsCurrentMinuteOnStart() {
        val clock = MutableAutomationClock(wall(7, 30))
        val evaluator = AutomationEvaluator(
            definition(timeTrigger()),
            allowStartupFire = false,
            clock = clock,
        )
        assertNull(evaluator.onTick(0L))
        clock.time = wall(7, 31)
        assertNull(evaluator.onTick(250L))
    }

    @Test
    fun timeTrigger_respectsWeekdays() {
        val clock = MutableAutomationClock(wall(7, 29, weekday = AutomationWeekday.SUNDAY))
        val evaluator = AutomationEvaluator(
            definition(
                timeTrigger(weekdays = setOf(AutomationWeekday.MONDAY, AutomationWeekday.FRIDAY)),
            ),
            allowStartupFire = false,
            clock = clock,
        )
        clock.time = wall(7, 30, weekday = AutomationWeekday.SUNDAY)
        assertNull(evaluator.onTick(0L))
        clock.time = wall(7, 30, weekday = AutomationWeekday.MONDAY, dayOfMonth = 1, month = 9)
        assertEquals("morning", evaluator.onTick(250L)?.triggerId)
    }

    @Test
    fun timeTrigger_staysMatchingWhileWaitingOnConditions() {
        val clock = MutableAutomationClock(wall(7, 29))
        val definition = definition(timeTrigger()).copy(
            conditions = listOf(
                AutomationCondition.Numeric(
                    AutomationSignalId.ENGINE_RPM,
                    AutomationSignalSource.TBOX,
                    AutomationComparison.BELOW,
                    1_000.0,
                ),
            ),
        )
        val evaluator = AutomationEvaluator(definition, allowStartupFire = false, clock = clock)
        val context = AutomationTriggerContext(
            automationId = definition.id,
            triggerId = "morning",
            firedAtEpochMillis = 0L,
        )
        assertTrue(evaluator.triggerStillMatching("morning"))
        assertFalse(evaluator.isReadyToRun(context))
        evaluator.onSignalSample(rpmSample(900.0, 0L))
        assertTrue(evaluator.isReadyToRun(context))
    }

    @Test
    fun hardKeyTrigger_firesOnExactCodeAndStatus() {
        val evaluator = evaluator(
            AutomationTrigger.HardKey(
                id = "press",
                keyCode = 115,
                keyStatus = AutomationHardKeyStatus.PRESSED,
            ),
            AutomationTrigger.HardKey(
                id = "release",
                keyCode = 316,
                keyStatus = AutomationHardKeyStatus.RELEASED,
            ),
        )
        assertEquals("press", evaluator.onHardKey(115, AutomationHardKeyStatus.PRESSED)?.triggerId)
        assertEquals("release", evaluator.onHardKey(316, AutomationHardKeyStatus.RELEASED)?.triggerId)
        assertNull(evaluator.onHardKey(115, AutomationHardKeyStatus.SINGLE))
    }

    @Test
    fun onHardKey_matchesSynthesizedGestures() {
        val evaluator = evaluator(
            AutomationTrigger.HardKey(
                id = "single",
                keyCode = 115,
                keyStatus = AutomationHardKeyStatus.SINGLE,
            ),
            AutomationTrigger.HardKey(
                id = "double",
                keyCode = 115,
                keyStatus = AutomationHardKeyStatus.DOUBLE,
            ),
            AutomationTrigger.HardKey(
                id = "long",
                keyCode = 115,
                keyStatus = AutomationHardKeyStatus.LONG,
            ),
        )
        assertEquals("single", evaluator.onHardKey(115, AutomationHardKeyStatus.SINGLE)?.triggerId)
        assertEquals("double", evaluator.onHardKey(115, AutomationHardKeyStatus.DOUBLE)?.triggerId)
        assertEquals("long", evaluator.onHardKey(115, AutomationHardKeyStatus.LONG)?.triggerId)
        assertNull(evaluator.onHardKey(115, AutomationHardKeyStatus.PRESSED))
    }

    @Test
    fun onWidgetPress_matchesPressKindExclusively() {
        val evaluator = evaluator(
            AutomationTrigger.WidgetPressed(
                id = "single",
                triggerId = "btn1",
                pressKind = AutomationWidgetPressKind.SINGLE,
            ),
            AutomationTrigger.WidgetPressed(
                id = "double",
                triggerId = "btn1",
                pressKind = AutomationWidgetPressKind.DOUBLE,
            ),
        )
        assertEquals(
            "single",
            evaluator.onWidgetPress("btn1", AutomationWidgetPressKind.SINGLE)?.triggerId,
        )
        assertEquals(
            "double",
            evaluator.onWidgetPress("btn1", AutomationWidgetPressKind.DOUBLE)?.triggerId,
        )
        assertNull(evaluator.onWidgetPress("other", AutomationWidgetPressKind.SINGLE))
    }

    @Test
    fun hardKeyTrigger_ignoresOtherCodeOrStatus() {
        val evaluator = evaluator(
            AutomationTrigger.HardKey(
                id = "press",
                keyCode = 115,
                keyStatus = AutomationHardKeyStatus.PRESSED,
            ),
        )
        assertNull(evaluator.onHardKey(115, AutomationHardKeyStatus.RELEASED))
        assertNull(evaluator.onHardKey(114, AutomationHardKeyStatus.PRESSED))
        assertTrue(evaluator.triggerStillMatching("press"))
    }

    @Test
    fun espBleBtnTrigger_firesOnExactMacBtnAndAct() {
        val evaluator = evaluator(
            AutomationTrigger.EspBleBtn(
                id = "b1",
                mac = "aa:bb:cc:dd:ee:01",
                btn = 1,
                act = AutomationEspBleBtnAction.PRESS,
            ),
            AutomationTrigger.EspBleBtn(
                id = "b2d",
                mac = "aa:bb:cc:dd:ee:02",
                btn = 2,
                act = AutomationEspBleBtnAction.DOUBLE,
            ),
        )
        assertEquals(
            "b1",
            evaluator.onEspBleBtn("AA:BB:CC:DD:EE:01", 1, AutomationEspBleBtnAction.PRESS)?.triggerId,
        )
        assertEquals(
            "b2d",
            evaluator.onEspBleBtn("aa:bb:cc:dd:ee:02", 2, AutomationEspBleBtnAction.DOUBLE)?.triggerId,
        )
        assertNull(evaluator.onEspBleBtn("aa:bb:cc:dd:ee:01", 1, AutomationEspBleBtnAction.DOUBLE))
        assertNull(evaluator.onEspBleBtn("aa:bb:cc:dd:ee:99", 1, AutomationEspBleBtnAction.PRESS))
        assertNull(evaluator.onEspBleBtn("aa:bb:cc:dd:ee:01", 3, AutomationEspBleBtnAction.PRESS))
        assertTrue(evaluator.triggerStillMatching("b1"))
    }

    @Test
    fun espGpioBtnTrigger_firesOnExactChannelAndStatus() {
        val evaluator = evaluator(
            AutomationTrigger.EspGpioBtn(
                id = "g0s",
                channel = 0,
                status = AutomationHardKeyStatus.SINGLE,
            ),
            AutomationTrigger.EspGpioBtn(
                id = "g1d",
                channel = 1,
                status = AutomationHardKeyStatus.DOUBLE,
            ),
        )
        assertEquals(
            "g0s",
            evaluator.onEspGpioBtn(0, AutomationHardKeyStatus.SINGLE)?.triggerId,
        )
        assertEquals(
            "g1d",
            evaluator.onEspGpioBtn(1, AutomationHardKeyStatus.DOUBLE)?.triggerId,
        )
        assertNull(evaluator.onEspGpioBtn(0, AutomationHardKeyStatus.DOUBLE))
        assertNull(evaluator.onEspGpioBtn(2, AutomationHardKeyStatus.SINGLE))
        assertTrue(evaluator.triggerStillMatching("g0s"))
    }

    @Test
    fun timeCondition_usesInjectedWallClock() {
        val night = AutomationCondition.Time(
            after = AutomationTimeOfDay(22, 0),
            before = AutomationTimeOfDay(6, 0),
        )
        val context = AutomationTriggerContext(
            automationId = "automation",
            triggerId = "any",
            firedAtEpochMillis = 0L,
        )
        assertTrue(
            AutomationEvaluator.evaluateCondition(
                night,
                context,
                emptyMap(),
                wall(23, 15),
            ),
        )
        assertFalse(
            AutomationEvaluator.evaluateCondition(
                night,
                context,
                emptyMap(),
                wall(12, 0),
            ),
        )
    }

    @Test
    fun roadHighwayClass_stateEqualsFiresOnClassChange_notOnUnavailableOrSameClassAfterGap() {
        val trigger = AutomationTrigger.StateEquals(
            id = "road_class",
            signal = AutomationSignalId.ROAD_HIGHWAY_CLASS,
            source = AutomationSignalSource.APP,
            expectedState = "residential",
        )
        val evaluator = evaluator(trigger, allowStartupFire = false)
        val key = AutomationSignalKey(
            AutomationSignalId.ROAD_HIGHWAY_CLASS,
            AutomationSignalSource.APP,
        )
        fun sample(value: AutomationSignalValue, at: Long) = AutomationSignalSample(
            key = key,
            value = value,
            observedAtElapsedMillis = at,
        )

        assertNull(evaluator.onSignalSample(sample(AutomationSignalValue.Unavailable, 0L)))
        assertNull(
            evaluator.onSignalSample(sample(AutomationSignalValue.State("primary"), 1_000L)),
        )
        assertEquals(
            "road_class",
            evaluator.onSignalSample(
                sample(AutomationSignalValue.State("residential"), 2_000L),
            )?.triggerId,
        )
        assertNull(
            evaluator.onSignalSample(sample(AutomationSignalValue.Unavailable, 3_000L)),
        )
        // Brief match loss on intersection/stalk must not re-fire on the same highway class.
        assertNull(
            evaluator.onSignalSample(
                sample(AutomationSignalValue.State("residential"), 4_000L),
            ),
        )
        assertNull(
            evaluator.onSignalSample(sample(AutomationSignalValue.State("primary"), 5_000L)),
        )
        assertNull(
            evaluator.onSignalSample(sample(AutomationSignalValue.Unavailable, 5_500L)),
        )
        // Transition from primary across a brief intersection gap onto residential fires once.
        assertEquals(
            "road_class",
            evaluator.onSignalSample(
                sample(AutomationSignalValue.State("residential"), 6_000L),
            )?.triggerId,
        )
    }

    @Test
    fun roadHighwayClass_conditionFalseWhenUnavailable() {
        val key = AutomationSignalKey(
            AutomationSignalId.ROAD_HIGHWAY_CLASS,
            AutomationSignalSource.APP,
        )
        val condition = AutomationCondition.State(
            signal = AutomationSignalId.ROAD_HIGHWAY_CLASS,
            source = AutomationSignalSource.APP,
            expectedState = "motorway",
        )
        assertFalse(
            AutomationEvaluator.evaluateCondition(
                condition = condition,
                context = AutomationTriggerContext("a", "1", 0L),
                snapshot = mapOf(key to AutomationSignalValue.Unavailable),
            ),
        )
        assertTrue(
            AutomationEvaluator.evaluateCondition(
                condition = condition,
                context = AutomationTriggerContext("a", "1", 0L),
                snapshot = mapOf(key to AutomationSignalValue.State("motorway")),
            ),
        )
    }

    @Test
    fun roadTunnel_stateEqualsFiresOnEnterAndExit_notOnUnavailableOrStartup() {
        val enter = AutomationTrigger.StateEquals(
            id = "tunnel_enter",
            signal = AutomationSignalId.ROAD_TUNNEL,
            source = AutomationSignalSource.APP,
            expectedState = "on",
            startupBehavior = AutomationStartupBehavior.FIRE_IF_MATCHING,
        )
        val exit = AutomationTrigger.StateEquals(
            id = "tunnel_exit",
            signal = AutomationSignalId.ROAD_TUNNEL,
            source = AutomationSignalSource.APP,
            expectedState = "off",
            startupBehavior = AutomationStartupBehavior.FIRE_IF_MATCHING,
        )
        val enterEval = evaluator(enter, allowStartupFire = true)
        val exitEval = evaluator(exit, allowStartupFire = true)
        val key = AutomationSignalKey(
            AutomationSignalId.ROAD_TUNNEL,
            AutomationSignalSource.APP,
        )
        fun sample(value: AutomationSignalValue, at: Long) = AutomationSignalSample(
            key = key,
            value = value,
            observedAtElapsedMillis = at,
        )

        // Cold start outside tunnel (Unavailable -> off) must not fire exit trigger even if FIRE_IF_MATCHING is set.
        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 0L)))
        assertNull(exitEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 0L)))
        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.State("off"), 1_000L)))
        assertNull(exitEval.onSignalSample(sample(AutomationSignalValue.State("off"), 1_000L)))

        // off -> Unavailable -> off while driving outside tunnel must not fire exit trigger.
        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 1_500L)))
        assertNull(exitEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 1_500L)))
        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.State("off"), 2_000L)))
        assertNull(exitEval.onSignalSample(sample(AutomationSignalValue.State("off"), 2_000L)))

        // off -> Unavailable -> on at tunnel portal fires enter once and arms exit.
        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 2_500L)))
        assertNull(exitEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 2_500L)))
        assertEquals(
            "tunnel_enter",
            enterEval.onSignalSample(
                sample(AutomationSignalValue.State("on"), 3_000L),
            )?.triggerId,
        )
        assertNull(
            exitEval.onSignalSample(sample(AutomationSignalValue.State("on"), 3_000L)),
        )

        // on -> Unavailable -> on while driving inside tunnel must not refire enter trigger.
        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 3_500L)))
        assertNull(exitEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 3_500L)))
        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.State("on"), 4_000L)))
        assertNull(exitEval.onSignalSample(sample(AutomationSignalValue.State("on"), 4_000L)))

        // on -> Unavailable -> off at tunnel exit portal fires exit once and rearms enter.
        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 4_500L)))
        assertNull(exitEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 4_500L)))
        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.State("off"), 5_000L)))
        val exitAfterGap = exitEval.onSignalSample(sample(AutomationSignalValue.State("off"), 5_000L))
        assertEquals("tunnel_exit", exitAfterGap?.triggerId)
        assertEquals(AutomationSignalValue.State("on"), exitAfterGap?.oldValue)

        // Direct off -> on -> off transitions also fire once each.
        assertEquals(
            "tunnel_enter",
            enterEval.onSignalSample(
                sample(AutomationSignalValue.State("on"), 6_000L),
            )?.triggerId,
        )
        assertNull(exitEval.onSignalSample(sample(AutomationSignalValue.State("on"), 6_000L)))
        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.State("off"), 7_000L)))
        assertEquals(
            "tunnel_exit",
            exitEval.onSignalSample(
                sample(AutomationSignalValue.State("off"), 7_000L),
            )?.triggerId,
        )
    }

    @Test
    fun roadSettlement_stateEqualsFiresOnEnterAndExit_notOnUnavailableOrStartup() {
        val enter = AutomationTrigger.StateEquals(
            id = "settlement_enter",
            signal = AutomationSignalId.ROAD_SETTLEMENT,
            source = AutomationSignalSource.APP,
            expectedState = "on",
            startupBehavior = AutomationStartupBehavior.FIRE_IF_MATCHING,
        )
        val exit = AutomationTrigger.StateEquals(
            id = "settlement_exit",
            signal = AutomationSignalId.ROAD_SETTLEMENT,
            source = AutomationSignalSource.APP,
            expectedState = "off",
            startupBehavior = AutomationStartupBehavior.FIRE_IF_MATCHING,
        )
        val enterEval = evaluator(enter, allowStartupFire = true)
        val exitEval = evaluator(exit, allowStartupFire = true)
        val key = AutomationSignalKey(
            AutomationSignalId.ROAD_SETTLEMENT,
            AutomationSignalSource.APP,
        )
        fun sample(value: AutomationSignalValue, at: Long) = AutomationSignalSample(
            key = key,
            value = value,
            observedAtElapsedMillis = at,
        )

        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 0L)))
        assertNull(exitEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 0L)))
        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.State("off"), 1_000L)))
        assertNull(exitEval.onSignalSample(sample(AutomationSignalValue.State("off"), 1_000L)))

        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 1_500L)))
        assertNull(exitEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 1_500L)))
        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.State("off"), 2_000L)))
        assertNull(exitEval.onSignalSample(sample(AutomationSignalValue.State("off"), 2_000L)))

        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 2_500L)))
        assertNull(exitEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 2_500L)))
        assertEquals(
            "settlement_enter",
            enterEval.onSignalSample(
                sample(AutomationSignalValue.State("on"), 3_000L),
            )?.triggerId,
        )
        assertNull(
            exitEval.onSignalSample(sample(AutomationSignalValue.State("on"), 3_000L)),
        )

        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 3_500L)))
        assertNull(exitEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 3_500L)))
        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.State("on"), 4_000L)))
        assertNull(exitEval.onSignalSample(sample(AutomationSignalValue.State("on"), 4_000L)))

        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 4_500L)))
        assertNull(exitEval.onSignalSample(sample(AutomationSignalValue.Unavailable, 4_500L)))
        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.State("off"), 5_000L)))
        val exitAfterGap = exitEval.onSignalSample(sample(AutomationSignalValue.State("off"), 5_000L))
        assertEquals("settlement_exit", exitAfterGap?.triggerId)
        assertEquals(AutomationSignalValue.State("on"), exitAfterGap?.oldValue)

        assertEquals(
            "settlement_enter",
            enterEval.onSignalSample(
                sample(AutomationSignalValue.State("on"), 6_000L),
            )?.triggerId,
        )
        assertNull(exitEval.onSignalSample(sample(AutomationSignalValue.State("on"), 6_000L)))
        assertNull(enterEval.onSignalSample(sample(AutomationSignalValue.State("off"), 7_000L)))
        assertEquals(
            "settlement_exit",
            exitEval.onSignalSample(
                sample(AutomationSignalValue.State("off"), 7_000L),
            )?.triggerId,
        )
    }

    @Test
    fun roadTunnel_conditionFalseWhenUnavailable() {
        val key = AutomationSignalKey(
            AutomationSignalId.ROAD_TUNNEL,
            AutomationSignalSource.APP,
        )
        val condition = AutomationCondition.State(
            signal = AutomationSignalId.ROAD_TUNNEL,
            source = AutomationSignalSource.APP,
            expectedState = "on",
        )
        assertFalse(
            AutomationEvaluator.evaluateCondition(
                condition = condition,
                context = AutomationTriggerContext("a", "1", 0L),
                snapshot = mapOf(key to AutomationSignalValue.Unavailable),
            ),
        )
        assertTrue(
            AutomationEvaluator.evaluateCondition(
                condition = condition,
                context = AutomationTriggerContext("a", "1", 0L),
                snapshot = mapOf(key to AutomationSignalValue.State("on")),
            ),
        )
        assertFalse(
            AutomationEvaluator.evaluateCondition(
                condition = condition,
                context = AutomationTriggerContext("a", "1", 0L),
                snapshot = mapOf(key to AutomationSignalValue.State("off")),
            ),
        )
    }

    @Test
    fun roadSpeedLimit_numericThresholdFiresOnCrossing_notOnUnavailableReturn() {
        val trigger = AutomationTrigger.NumericThreshold(
            id = "osm_limit",
            signal = AutomationSignalId.ROAD_SPEED_LIMIT_KMH,
            source = AutomationSignalSource.APP,
            direction = AutomationThresholdDirection.ABOVE,
            threshold = 70.0,
            resetThreshold = 70.0,
            holdMillis = 0L,
            startupBehavior = AutomationStartupBehavior.INITIALIZE_ONLY,
        )
        val evaluator = evaluator(trigger, allowStartupFire = false)
        val key = AutomationSignalKey(
            AutomationSignalId.ROAD_SPEED_LIMIT_KMH,
            AutomationSignalSource.APP,
        )
        fun sample(value: AutomationSignalValue, at: Long) = AutomationSignalSample(
            key = key,
            value = value,
            observedAtElapsedMillis = at,
        )

        assertNull(
            evaluator.onSignalSample(sample(AutomationSignalValue.Number(60.0), 0L)),
        )
        assertEquals(
            "osm_limit",
            evaluator.onSignalSample(sample(AutomationSignalValue.Number(90.0), 1_000L))
                ?.triggerId,
        )
        assertNull(evaluator.onSignalSample(sample(AutomationSignalValue.Unavailable, 2_000L)))
        // After clear, first known matching value is baseline only.
        assertNull(
            evaluator.onSignalSample(sample(AutomationSignalValue.Number(90.0), 3_000L)),
        )
        assertNull(
            evaluator.onSignalSample(sample(AutomationSignalValue.Number(60.0), 4_000L)),
        )
        assertEquals(
            "osm_limit",
            evaluator.onSignalSample(sample(AutomationSignalValue.Number(80.0), 5_000L))
                ?.triggerId,
        )
    }

    @Test
    fun roadSpeedLimit_conditionFalseWhenUnavailable() {
        val key = AutomationSignalKey(
            AutomationSignalId.ROAD_SPEED_LIMIT_KMH,
            AutomationSignalSource.APP,
        )
        val condition = AutomationCondition.Numeric(
            signal = AutomationSignalId.ROAD_SPEED_LIMIT_KMH,
            source = AutomationSignalSource.APP,
            comparison = AutomationComparison.BELOW,
            expectedValue = 60.0,
        )
        assertFalse(
            AutomationEvaluator.evaluateCondition(
                condition = condition,
                context = AutomationTriggerContext("a", "1", 0L),
                snapshot = emptyMap(),
            ),
        )
        assertFalse(
            AutomationEvaluator.evaluateCondition(
                condition = condition,
                context = AutomationTriggerContext("a", "1", 0L),
                snapshot = mapOf(key to AutomationSignalValue.Unavailable),
            ),
        )
        assertTrue(
            AutomationEvaluator.evaluateCondition(
                condition = condition,
                context = AutomationTriggerContext("a", "1", 0L),
                snapshot = mapOf(key to AutomationSignalValue.Number(50.0)),
            ),
        )
    }

    private fun evaluator(
        vararg triggers: AutomationTrigger,
        allowStartupFire: Boolean = true,
    ): AutomationEvaluator =
        AutomationEvaluator(definition(*triggers), allowStartupFire)

    private fun definition(vararg triggers: AutomationTrigger): AutomationDefinition =
        AutomationDefinition(
            id = "automation",
            name = "Test",
            enabled = true,
            triggers = triggers.toList(),
            actions = listOf(AutomationAction.Delay(0L)),
        )

    private fun rpmTrigger(
        reset: Double,
        holdMillis: Long,
        startup: AutomationStartupBehavior = AutomationStartupBehavior.INITIALIZE_ONLY,
        id: String = "rpm",
    ): AutomationTrigger.NumericThreshold =
        AutomationTrigger.NumericThreshold(
            id = id,
            signal = AutomationSignalId.ENGINE_RPM,
            source = AutomationSignalSource.TBOX,
            direction = AutomationThresholdDirection.ABOVE,
            threshold = 1_000.0,
            resetThreshold = reset,
            holdMillis = holdMillis,
            startupBehavior = startup,
        )

    private fun rpmSample(value: Double, elapsedMillis: Long): AutomationSignalSample =
        rpmSampleValue(AutomationSignalValue.Number(value), elapsedMillis)

    private fun rpmSampleValue(
        value: AutomationSignalValue,
        elapsedMillis: Long,
    ): AutomationSignalSample =
        AutomationSignalSample(
            key = AutomationSignalKey(
                AutomationSignalId.ENGINE_RPM,
                AutomationSignalSource.TBOX,
            ),
            value = value,
            observedAtElapsedMillis = elapsedMillis,
        )

    private fun timeTrigger(
        weekdays: Set<AutomationWeekday> = emptySet(),
    ) = AutomationTrigger.Time(
        id = "morning",
        at = AutomationTimeOfDay(7, 30),
        weekdays = weekdays,
    )

    private fun intervalTrigger(
        intervalMillis: Long = AUTOMATION_DEFAULT_INTERVAL_MS,
    ) = AutomationTrigger.Interval(
        id = "interval",
        intervalMillis = intervalMillis,
    )

    private fun wall(
        hour: Int,
        minute: Int,
        weekday: AutomationWeekday = AutomationWeekday.MONDAY,
        year: Int = 2026,
        month: Int = 8,
        dayOfMonth: Int = 31,
    ) = AutomationWallTime(year, month, dayOfMonth, hour, minute, weekday)

    @Test
    fun systemEvent_holdMillis_firesAfterPresenceHeld() {
        AutomationUiSnapshot.setServiceRunning(true)
        try {
            val trigger = AutomationTrigger.SystemEvent(
                id = "svc",
                event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
                holdMillis = 2_000L,
            )
            val evaluator = evaluator(trigger, allowStartupFire = false)

            assertNull(evaluator.onSystemEvent(AutomationSystemEvent.BACKGROUND_SERVICE_STARTED, 0L))
            assertNull(evaluator.onTick(1_000L))
            assertEquals(
                "svc",
                evaluator.onTick(2_000L)?.triggerId,
            )
        } finally {
            AutomationUiSnapshot.resetForTests()
        }
    }

    @Test
    fun systemEvent_holdMillis_resetsWhenPresenceLost() {
        AutomationUiSnapshot.setServiceRunning(true)
        try {
            val trigger = AutomationTrigger.SystemEvent(
                id = "svc",
                event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED,
                holdMillis = 2_000L,
            )
            val evaluator = evaluator(trigger, allowStartupFire = false)

            assertNull(evaluator.onSystemEvent(AutomationSystemEvent.BACKGROUND_SERVICE_STARTED, 0L))
            assertNull(evaluator.onTick(1_000L))
            AutomationUiSnapshot.setServiceRunning(false)
            assertNull(evaluator.onTick(1_500L))
            AutomationUiSnapshot.setServiceRunning(true)
            assertNull(evaluator.onSystemEvent(AutomationSystemEvent.BACKGROUND_SERVICE_STARTED, 2_000L))
            assertNull(evaluator.onTick(3_500L))
            assertEquals(
                "svc",
                evaluator.onTick(4_000L)?.triggerId,
            )
        } finally {
            AutomationUiSnapshot.resetForTests()
        }
    }

    @Test
    fun adbTcpCondition_matchesListenFact() {
        var now = 10_000L
        vad.dashing.tbox.adb.AdbTcpListenFact.setNowElapsedMsForTests { now }
        vad.dashing.tbox.adb.AdbTcpListenFact.setProbeForTests { _, _, _ -> true }
        try {
            val on = AutomationCondition.AdbTcp(listening = true)
            val off = AutomationCondition.AdbTcp(listening = false)
            val context = AutomationTriggerContext("a", "1", 0L)
            assertTrue(
                AutomationEvaluator.evaluateCondition(on, context, emptyMap()),
            )
            assertFalse(
                AutomationEvaluator.evaluateCondition(off, context, emptyMap()),
            )
            now = 11_000L
            vad.dashing.tbox.adb.AdbTcpListenFact.setProbeForTests { _, _, _ -> false }
            assertFalse(
                AutomationEvaluator.evaluateCondition(on, context, emptyMap()),
            )
            assertTrue(
                AutomationEvaluator.evaluateCondition(off, context, emptyMap()),
            )
        } finally {
            vad.dashing.tbox.adb.AdbTcpListenFact.resetForTests()
        }
    }

    private class MutableAutomationClock(
        var time: AutomationWallTime,
    ) : AutomationClock {
        override fun wallTime(): AutomationWallTime = time
    }
}
