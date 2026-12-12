package vad.dashing.tbox.automation

import vad.dashing.tbox.ruEn

import android.content.Context
import android.os.SystemClock
import java.util.UUID
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vad.dashing.tbox.AppDataManager
import vad.dashing.tbox.SettingsManager
import vad.dashing.tbox.TboxRepository
import vad.dashing.tbox.obd.ElmMetricCatalog
import vad.dashing.tbox.obd.ObdInterestAggregator

class AutomationEngine(
    context: Context,
    private val settingsManager: SettingsManager,
    appDataManager: AppDataManager,
    parentCoroutineContext: CoroutineContext,
    private val systemEventBaselineSequence: Long,
    serviceActions: AutomationServiceActions,
) {
    private sealed interface EngineEvent {
        data class Signal(val sample: AutomationSignalSample) : EngineEvent
        data class System(val event: AutomationSystemEvent) : EngineEvent
        data class WidgetPress(
            val triggerId: String,
            val pressKind: AutomationWidgetPressKind,
        ) : EngineEvent
        data class HardKey(
            val keyCode: Int,
            val keyStatus: AutomationHardKeyStatus,
        ) : EngineEvent
        data class EspBleBtn(
            val mac: String,
            val btn: Int,
            val act: AutomationEspBleBtnAction,
        ) : EngineEvent
        data class EspGpioBtn(
            val channel: Int,
            val status: AutomationHardKeyStatus,
        ) : EngineEvent
        data class Definitions(val snapshot: AutomationStoreSnapshot) : EngineEvent
        data class RunFinished(val automationId: String, val runId: String) : EngineEvent
        data class RunNow(val automationId: String) : EngineEvent
        data class ServiceReady(
            val elapsedMillis: Long,
            val kind: AutomationServiceReadyKind,
        ) : EngineEvent
        data object Tick : EngineEvent
    }

    private data class ExecutionState(
        val active: MutableMap<String, Job> = linkedMapOf(),
        val queued: ArrayDeque<AutomationTriggerContext> = ArrayDeque(),
    )

    private val appContext = context.applicationContext
    private val engineJob = SupervisorJob(parentCoroutineContext[Job])
    private val scope = CoroutineScope(parentCoroutineContext + engineJob)
    private val store = AutomationStore(appContext)
    private val actionExecutor = AutomationActionExecutor(
        appContext,
        settingsManager,
        appDataManager,
        serviceActions,
    )
    private val events = Channel<EngineEvent>(EVENT_BUFFER_CAPACITY)
    private val signalProvider = AutomationSignalProvider(scope) { sample ->
        events.send(EngineEvent.Signal(sample))
    }
    private val hardKeyGestures = AutomationHardKeyGestureRecognizer(
        scope = scope,
        publish = { keyCode, status ->
            AutomationTriggerHardKeyEventBus.publish(AutomationHardKeyEvent(keyCode, status))
        },
    )
    private val espGpioGestures = AutomationHardKeyGestureRecognizer(
        scope = scope,
        publish = { channel, status ->
            AutomationTriggerEspGpioBtnEventBus.publish(channel, status)
        },
    )
    private val widgetPressGestures = AutomationWidgetPressGestureRecognizer(
        scope = scope,
        doubleTapMillis = automationWidgetDoubleTapTimeoutMillis(),
        publish = { triggerId, pressKind ->
            events.trySend(EngineEvent.WidgetPress(triggerId, pressKind))
        },
    )
    private val evaluators = linkedMapOf<String, AutomationEvaluator>()
    private val definitions = linkedMapOf<String, AutomationDefinition>()
    private val executionStates = mutableMapOf<String, ExecutionState>()
    private val dispatchGuard = AutomationDispatchGuard()
    private val loopGuard = AutomationGlobalLoopGuard()
    @Volatile
    private var latestSamples: Map<AutomationSignalKey, AutomationSignalValue> = emptyMap()
    @Volatile
    private var periodicTickNeeded = false
    private var started = false
    private var serviceReadyNotificationQueued = false
    private var serviceReady = false
    private var serviceReadyElapsedMillis: Long? = null

    suspend fun start() {
        if (started) return
        started = true
        val initial = store.snapshots.first()
        installInitialDefinitions(initial)
        scope.launch { eventLoop() }
        scope.launch {
            store.snapshots.collect { events.send(EngineEvent.Definitions(it)) }
        }
        scope.launch {
            while (true) {
                delay(TICK_MS)
                if (periodicTickNeeded) {
                    events.send(EngineEvent.Tick)
                }
            }
        }
        scope.launch {
            AutomationSystemEventBus.eventsAfter(systemEventBaselineSequence).collect {
                events.send(EngineEvent.System(it.event))
            }
        }
        scope.launch {
            AutomationTriggerWidgetPressEventBus.events.collect { tap ->
                widgetPressGestures.onTap(tap.triggerId)
            }
        }
        scope.launch {
            AutomationTriggerHardKeyEventBus.events.collect { event ->
                events.send(EngineEvent.HardKey(event.keyCode, event.keyStatus))
                when (event.keyStatus) {
                    AutomationHardKeyStatus.PRESSED,
                    AutomationHardKeyStatus.RELEASED,
                    -> hardKeyGestures.onRaw(event.keyCode, event.keyStatus)
                    AutomationHardKeyStatus.SINGLE,
                    AutomationHardKeyStatus.DOUBLE,
                    AutomationHardKeyStatus.LONG,
                    -> Unit
                }
            }
        }
        scope.launch {
            AutomationTriggerEspBleBtnEventBus.events.collect { event ->
                val act = AutomationEspBleBtnAction.fromStorageKey(event.act) ?: return@collect
                events.send(EngineEvent.EspBleBtn(event.mac, event.btn, act))
            }
        }
        scope.launch {
            AutomationTriggerEspGpioBtnEventBus.events.collect { event ->
                events.send(EngineEvent.EspGpioBtn(event.channel, event.status))
                when (event.status) {
                    AutomationHardKeyStatus.PRESSED,
                    AutomationHardKeyStatus.RELEASED,
                    -> espGpioGestures.onRaw(event.channel, event.status)
                    AutomationHardKeyStatus.SINGLE,
                    AutomationHardKeyStatus.DOUBLE,
                    AutomationHardKeyStatus.LONG,
                    -> Unit
                }
            }
        }
        if (initial.loadError != null) {
            TboxRepository.addLog("ERROR", LOG_TAG, "Configuration: ${initial.loadError}")
        }
        scope.launch {
            store.disableInvalidEnabled().onSuccess { disabledCount ->
                if (disabledCount > 0) {
                    TboxRepository.addLog(
                        "WARN",
                        LOG_TAG,
                        "Disabled $disabledCount invalid automation(s); others stay active",
                    )
                }
            }
        }
    }

    suspend fun notifyBackgroundServiceStarted() {
        queueServiceReady(AutomationServiceReadyKind.Full)
    }

    /**
     * Mid-session ensure-engine: sticky Ready for catch-up / intervals without a live
     * [AutomationSystemEvent.BACKGROUND_SERVICE_STARTED] edge (boot rules must not re-storm).
     */
    suspend fun notifyEngineRestoredAfterEnsure() {
        queueServiceReady(AutomationServiceReadyKind.StickyRestore)
    }

    private suspend fun queueServiceReady(kind: AutomationServiceReadyKind) {
        if (!started) {
            TboxRepository.addLog("WARN", LOG_TAG, "ServiceReady ignored: engine not started")
            return
        }
        if (serviceReadyNotificationQueued) {
            TboxRepository.addLog("INFO", LOG_TAG, "ServiceReady already queued")
            return
        }
        serviceReadyNotificationQueued = true
        when (kind) {
            AutomationServiceReadyKind.Full ->
                TboxRepository.addLog("INFO", LOG_TAG, "ServiceReady queued")
            AutomationServiceReadyKind.StickyRestore ->
                TboxRepository.addLog(
                    "INFO",
                    LOG_TAG,
                    "ServiceRestored queued (sticky Ready, no BACKGROUND_SERVICE_STARTED edge)",
                )
        }
        events.send(EngineEvent.ServiceReady(SystemClock.elapsedRealtime(), kind))
    }

    /** Execute saved actions now: skip trigger matching and top-level conditions. */
    fun requestRunNow(automationId: String) {
        if (!started) {
            TboxRepository.addLog("WARN", LOG_TAG, "Run now ignored: engine not started")
            val message = ruEn("Фоновая служба ещё не готова", "The background service is not ready yet")
            val now = System.currentTimeMillis()
            AutomationRuntimeState.markRejected(automationId, message, now)
            recordRunNowRejected(automationId, message, now)
            return
        }
        val sent = events.trySend(EngineEvent.RunNow(automationId))
        if (!sent.isSuccess) {
            TboxRepository.addLog("WARN", LOG_TAG, "Run now dropped: event queue full")
            val message = ruEn("Очередь запусков переполнена", "The run queue is full")
            val now = System.currentTimeMillis()
            AutomationRuntimeState.markRejected(automationId, message, now)
            recordRunNowRejected(automationId, message, now)
        }
    }

    suspend fun stop() {
        withContext(NonCancellable) {
            if (!started && !engineJob.isActive) return@withContext
            requestStop()
            engineJob.join()
            signalProvider.stop()
            hardKeyGestures.clear()
            espGpioGestures.clear()
            widgetPressGestures.clear()
            AutomationHardKeyTracking.setInterestRequired(false)
            AutomationRoadMatchTracking.setInterestRequired(false)
            publishObdAutomationInterest(emptySet())
            AutomationUiSnapshot.setServiceRunning(false)
            dispatchGuard.retain(emptySet())
            loopGuard.clear()
            executionStates.values.forEach { state ->
                state.queued.clear()
            }
            executionStates.clear()
            events.close()
        }
    }

    fun requestStop() {
        started = false
        engineJob.cancel()
    }

    /** Sync CAN / foreground-app release when [stop] cannot run (service [android.app.Service.onDestroy]). */
    fun releaseInterests() {
        signalProvider.stop()
        AutomationHardKeyTracking.setInterestRequired(false)
        AutomationRoadMatchTracking.setInterestRequired(false)
        publishObdAutomationInterest(emptySet())
    }

    private fun refreshPeriodicTickNeeded() {
        periodicTickNeeded = evaluators.values.any { it.needsPeriodicTick() }
    }

    private fun refreshHardKeyInterest() {
        val required = definitions.values.any { definition ->
            AutomationValidator.isRunnable(definition) &&
                definition.triggers.any { it is AutomationTrigger.HardKey }
        }
        AutomationHardKeyTracking.setInterestRequired(required)
    }

    private fun refreshRoadMatchInterest() {
        val required = definitions.values.any { definition ->
            AutomationValidator.isRunnable(definition) &&
                definition.signalInterests().any { AutomationRoadMatchSignals.isRoadMatchSignal(it.signal) }
        }
        AutomationRoadMatchTracking.setInterestRequired(required)
    }

    private fun refreshObdInterest() {
        runCatching { ElmMetricCatalog.ensureLoaded(appContext) }
        publishObdAutomationInterest(collectSignalInterests(definitions.values))
    }

    private fun installInitialDefinitions(snapshot: AutomationStoreSnapshot) {
        definitions.clear()
        evaluators.clear()
        snapshot.document.automations.forEach { definition ->
            definitions[definition.id] = definition
            if (AutomationValidator.isRunnable(definition)) {
                evaluators[definition.id] = AutomationEvaluator(
                    definition = definition,
                    allowStartupFire = true,
                )
            }
        }
        AutomationRuntimeState.retainAutomationIds(definitions.keys)
        AutomationLastRunStore.retain(definitions.keys, appContext)
        dispatchGuard.retain(definitions.keys)
        refreshPeriodicTickNeeded()
        refreshHardKeyInterest()
        refreshRoadMatchInterest()
        refreshObdInterest()
    }

    private suspend fun eventLoop() {
        for (event in events) {
            try {
                when (event) {
                    is EngineEvent.Signal -> handleSignal(event.sample)
                    is EngineEvent.System -> handleSystemEvent(event.event)
                    is EngineEvent.WidgetPress -> handleWidgetPress(event.triggerId, event.pressKind)
                    is EngineEvent.HardKey -> handleHardKey(event.keyCode, event.keyStatus)
                    is EngineEvent.EspBleBtn -> handleEspBleBtn(event.mac, event.btn, event.act)
                    is EngineEvent.EspGpioBtn -> handleEspGpioBtn(event.channel, event.status)
                    is EngineEvent.Definitions -> handleDefinitionUpdate(event.snapshot)
                    is EngineEvent.RunFinished -> handleRunFinished(event.automationId, event.runId)
                    is EngineEvent.RunNow -> handleRunNow(event.automationId)
                    is EngineEvent.ServiceReady ->
                        handleServiceReady(event.elapsedMillis, event.kind)
                    EngineEvent.Tick -> handleTick()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                TboxRepository.addLog(
                    "ERROR",
                    LOG_TAG,
                    "Event loop: ${error.message ?: error.javaClass.simpleName}",
                )
            }
            refreshPeriodicTickNeeded()
        }
    }

    private suspend fun handleSignal(sample: AutomationSignalSample) {
        latestSamples = if (sample.value == AutomationSignalValue.Unavailable) {
            latestSamples - sample.key
        } else {
            latestSamples + (sample.key to sample.value)
        }
        definitions.values.forEach { definition ->
            val evaluator = evaluators[definition.id] ?: return@forEach
            val fire = evaluator.onSignalSample(sample) ?: return@forEach
            dispatch(definition, evaluator, fire)
        }
    }

    private suspend fun handleSystemEvent(event: AutomationSystemEvent) {
        val now = SystemClock.elapsedRealtime()
        definitions.values.forEach { definition ->
            val evaluator = evaluators[definition.id] ?: return@forEach
            val fire = evaluator.onSystemEvent(event, now)
            if (fire != null) {
                TboxRepository.addLog(
                    "INFO",
                    LOG_TAG,
                    "${definition.name}: system event ${event.storageKey} fired " +
                        "trigger=${fire.triggerId}",
                )
                dispatch(definition, evaluator, fire)
                return@forEach
            }
            if (evaluator.hasPendingSystemEventHold(event)) {
                TboxRepository.addLog(
                    "INFO",
                    LOG_TAG,
                    "${definition.name}: system event ${event.storageKey} hold started",
                )
            }
        }
    }

    private suspend fun handleWidgetPress(
        triggerId: String,
        pressKind: AutomationWidgetPressKind,
    ) {
        definitions.values.forEach { definition ->
            val evaluator = evaluators[definition.id] ?: return@forEach
            val fire = evaluator.onWidgetPress(triggerId, pressKind) ?: return@forEach
            dispatch(definition, evaluator, fire)
        }
    }

    private suspend fun handleHardKey(keyCode: Int, keyStatus: AutomationHardKeyStatus) {
        definitions.values.forEach { definition ->
            val evaluator = evaluators[definition.id] ?: return@forEach
            val fire = evaluator.onHardKey(keyCode, keyStatus) ?: return@forEach
            dispatch(definition, evaluator, fire)
        }
    }

    private suspend fun handleEspBleBtn(mac: String, btn: Int, act: AutomationEspBleBtnAction) {
        definitions.values.forEach { definition ->
            val evaluator = evaluators[definition.id] ?: return@forEach
            val fire = evaluator.onEspBleBtn(mac, btn, act) ?: return@forEach
            dispatch(definition, evaluator, fire)
        }
    }

    private suspend fun handleEspGpioBtn(channel: Int, status: AutomationHardKeyStatus) {
        definitions.values.forEach { definition ->
            val evaluator = evaluators[definition.id] ?: return@forEach
            val fire = evaluator.onEspGpioBtn(channel, status) ?: return@forEach
            dispatch(definition, evaluator, fire)
        }
    }

    private suspend fun handleServiceReady(
        elapsedMillis: Long,
        kind: AutomationServiceReadyKind,
    ) {
        val existingUiReady = AutomationUiSnapshot.serviceReadyElapsedMsOrNull()
        val uiAlreadyReady = existingUiReady != null
        val plan = AutomationServiceReadyEffects.plan(kind, uiAlreadyReady = uiAlreadyReady)
        val anchorElapsed = when (kind) {
            AutomationServiceReadyKind.Full -> elapsedMillis
            AutomationServiceReadyKind.StickyRestore -> existingUiReady ?: elapsedMillis
        }
        serviceReady = true
        serviceReadyElapsedMillis = anchorElapsed
        if (plan.overwriteUiReadyAnchor) {
            AutomationUiSnapshot.setServiceReady(anchorElapsed)
        }
        if (plan.recordStartHistory) {
            // Persist start mark (wall epoch + elapsed + boot id) for "previous launch age".
            BackgroundServiceStartHistory.recordSuccessfulStart(appContext)
        }
        if (plan.markAdbBootReady) {
            vad.dashing.tbox.adb.LocalhostAdbBootReady.markServiceReady(anchorElapsed)
        }
        when (kind) {
            AutomationServiceReadyKind.Full ->
                TboxRepository.addLog(
                    "INFO",
                    LOG_TAG,
                    "ServiceReady handled elapsed=$anchorElapsed evaluators=${evaluators.size}",
                )
            AutomationServiceReadyKind.StickyRestore ->
                TboxRepository.addLog(
                    "INFO",
                    LOG_TAG,
                    "ServiceRestored sticky Ready elapsed=$anchorElapsed " +
                        "evaluators=${evaluators.size} (no BACKGROUND_SERVICE_STARTED edge)",
                )
        }
        val now = SystemClock.elapsedRealtime()
        evaluators.values.forEach { evaluator ->
            evaluator.initializeIntervals(
                anchorElapsedMillis = anchorElapsed,
                nowElapsedMillis = now,
                skipElapsedBoundaries = plan.skipIntervalElapsedBoundaries,
            )
        }
        if (plan.emitBackgroundServiceStartedEdge) {
            handleSystemEvent(AutomationSystemEvent.BACKGROUND_SERVICE_STARTED)
        }
        val interests = collectSignalInterests(definitions.values)
        signalProvider.replaceInterests(interests)
        publishObdAutomationInterest(interests)
    }

    private suspend fun handleTick() {
        val now = SystemClock.elapsedRealtime()
        definitions.values.forEach { definition ->
            val evaluator = evaluators[definition.id] ?: return@forEach
            val fire = evaluator.onTick(now) ?: return@forEach
            val trigger = definition.triggers.firstOrNull { it.id == fire.triggerId }
            if (
                trigger is AutomationTrigger.SystemEvent &&
                trigger.holdMillis > 0L
            ) {
                TboxRepository.addLog(
                    "INFO",
                    LOG_TAG,
                    "${definition.name}: system event ${trigger.event.storageKey} hold completed " +
                        "trigger=${fire.triggerId}",
                )
            }
            dispatch(definition, evaluator, fire)
        }
    }

    private suspend fun handleDefinitionUpdate(snapshot: AutomationStoreSnapshot) {
        if (snapshot.loadError != null) {
            TboxRepository.addLog("ERROR", LOG_TAG, "Configuration update: ${snapshot.loadError}")
        }
        val incoming = snapshot.document.automations.associateBy { it.id }
        val removedOrChanged = definitions.keys.filter { id -> definitions[id] != incoming[id] }.toSet()
        removedOrChanged.forEach { id ->
            cancelExecutions(id)
            dispatchGuard.clear(id)
        }

        val nextEvaluators = linkedMapOf<String, AutomationEvaluator>()
        val catchUpAutomationIds = mutableListOf<String>()
        snapshot.document.automations.forEach { definition ->
            if (!AutomationValidator.isRunnable(definition)) {
                return@forEach
            }
            val previousDefinition = definitions[definition.id]
            val previousEvaluator = evaluators[definition.id]
            val reused = previousDefinition == definition && previousEvaluator != null
            if (reused) {
                nextEvaluators[definition.id] = previousEvaluator
            } else {
                val evaluator = AutomationEvaluator(
                    definition = definition,
                    // Enabling/editing always establishes a baseline and never runs immediately
                    // for signal triggers; system-event ServiceReady is synthesized below when sticky.
                    allowStartupFire = false,
                )
                val now = SystemClock.elapsedRealtime()
                serviceReadyElapsedMillis?.let { anchor ->
                    evaluator.initializeIntervals(
                        anchorElapsedMillis = anchor,
                        nowElapsedMillis = now,
                        skipElapsedBoundaries = true,
                    )
                }
                latestSamples.forEach { (key, value) ->
                    if (key in definition.signalInterests()) {
                        evaluator.onSignalSample(
                            AutomationSignalSample(
                                key = key,
                                value = value,
                                observedAtElapsedMillis = now,
                            ),
                        )
                    }
                }
                nextEvaluators[definition.id] = evaluator
                if (
                    AutomationServiceReadyCatchUp.shouldSynthesize(
                        serviceReady = serviceReady,
                        reusedExistingEvaluator = false,
                        definition = definition,
                        previousDefinition = previousDefinition,
                    )
                ) {
                    catchUpAutomationIds += definition.id
                }
            }
        }

        definitions.clear()
        snapshot.document.automations.forEach { definitions[it.id] = it }
        AutomationEnabledLookup.replaceAll(snapshot.document.automations)
        evaluators.clear()
        evaluators.putAll(nextEvaluators)
        AutomationRuntimeState.retainAutomationIds(definitions.keys)
        AutomationLastRunStore.retain(definitions.keys, appContext)
        dispatchGuard.retain(definitions.keys)

        val interests = collectSignalInterests(definitions.values)
        latestSamples = latestSamples.filterKeys { it in interests }
        if (serviceReady) {
            signalProvider.replaceInterests(interests)
        }
        refreshHardKeyInterest()
        refreshRoadMatchInterest()
        refreshObdInterest()

        if (catchUpAutomationIds.isNotEmpty()) {
            synthesizeBackgroundServiceStartedCatchUp(catchUpAutomationIds)
        }
    }

    /**
     * One-shot ServiceReady already passed; deliver [BACKGROUND_SERVICE_STARTED] to rules that
     * newly became runnable or newly gained this trigger (including holdMillis) so
     * enable-after-boot still works. Rewrites of an already-on rule do not re-fire.
     * Skipped while the vehicle is clearly moving (speed gate) to avoid mid-drive side effects.
     */
    private suspend fun synthesizeBackgroundServiceStartedCatchUp(
        automationIds: List<String>,
    ) {
        val now = SystemClock.elapsedRealtime()
        val event = AutomationSystemEvent.BACKGROUND_SERVICE_STARTED
        val speedKmh = AutomationServiceReadyCatchUpVehicle.speedKmh()
        val gearMode = AutomationServiceReadyCatchUpVehicle.gearMode()
        val vehicleAllows = AutomationServiceReadyCatchUp.allowsVehicleStateForCatchUp(
            speedKmh = speedKmh,
            gearMode = gearMode,
        )
        automationIds.forEach { automationId ->
            val definition = definitions[automationId] ?: return@forEach
            val evaluator = evaluators[automationId] ?: return@forEach
            if (!vehicleAllows) {
                TboxRepository.addLog(
                    "INFO",
                    LOG_TAG,
                    "${definition.name}: skipping ${event.storageKey} catch-up while moving " +
                        "(speedKmh=${speedKmh ?: "n/a"} gear=${gearMode ?: "n/a"})",
                )
                return@forEach
            }
            TboxRepository.addLog(
                "INFO",
                LOG_TAG,
                "${definition.name}: synthesizing ${event.storageKey} catch-up after ServiceReady",
            )
            val fire = evaluator.onSystemEvent(event, now)
            if (fire != null) {
                TboxRepository.addLog(
                    "INFO",
                    LOG_TAG,
                    "${definition.name}: system event ${event.storageKey} fired " +
                        "trigger=${fire.triggerId} (catch-up)",
                )
                dispatch(definition, evaluator, fire)
            } else if (evaluator.hasPendingSystemEventHold(event)) {
                TboxRepository.addLog(
                    "INFO",
                    LOG_TAG,
                    "${definition.name}: system event ${event.storageKey} hold started (catch-up)",
                )
            }
        }
    }

    private suspend fun dispatch(
        definition: AutomationDefinition,
        evaluator: AutomationEvaluator,
        fire: AutomationTriggerFire,
    ) {
        if (!definition.enabled) return
        val context = AutomationTriggerContext(
            automationId = definition.id,
            triggerId = fire.triggerId,
            firedAtEpochMillis = System.currentTimeMillis(),
            oldValue = fire.oldValue,
            newValue = fire.newValue,
        )
        if (!evaluator.isReadyToRun(context) && definition.conditionWaitMillis <= 0L) {
            TboxRepository.addLog(
                "DEBUG",
                LOG_TAG,
                "${definition.name}: conditions rejected trigger=${fire.triggerId}",
            )
            val message = ruEn("Условия не выполнены", "Conditions not met")
            val now = System.currentTimeMillis()
            AutomationRuntimeState.markRejected(definition.id, message, now)
            recordAttempt(
                definition = definition,
                fire = fire,
                context = context,
                evaluator = evaluator,
                outcome = AutomationLastRunOutcome.CONDITION_REJECTED,
                message = message,
                startedAtEpochMs = context.firedAtEpochMillis,
                finishedAtEpochMs = now,
            )
            return
        }
        val state = executionStates.getOrPut(definition.id, ::ExecutionState)
        when (
            AutomationRunAdmissionPolicy.decide(
                runMode = definition.runMode,
                activeCount = state.active.size,
                queuedCount = state.queued.size,
                maxRuns = definition.maxRuns,
            )
        ) {
            AutomationRunAdmission.SKIP -> {
                val message = ruEn(
                    "Пропуск: уже выполняется (режим ${definition.runMode.storageKey})",
                    "Skipped: already running (mode ${definition.runMode.storageKey})",
                )
                val now = System.currentTimeMillis()
                AutomationRuntimeState.markRejected(definition.id, message, now)
                recordAttempt(
                    definition = definition,
                    fire = fire,
                    context = context,
                    evaluator = evaluator,
                    outcome = AutomationLastRunOutcome.SKIP,
                    message = message,
                    startedAtEpochMs = context.firedAtEpochMillis,
                    finishedAtEpochMs = now,
                )
            }
            AutomationRunAdmission.LAUNCH ->
                launchRun(definition, evaluator, context, state)
            AutomationRunAdmission.ENQUEUE ->
                state.queued.addLast(context)
            AutomationRunAdmission.CANCEL_ACTIVE_AND_LAUNCH -> {
                state.active.values.forEach(Job::cancel)
                state.active.clear()
                state.queued.clear()
                launchRun(definition, evaluator, context, state)
            }
        }
    }

    private fun handleRunNow(automationId: String) {
        val definition = definitions[automationId]
        val reason = AutomationRunNow.rejection(definition)
        if (reason != null) {
            val now = System.currentTimeMillis()
            AutomationRuntimeState.markRejected(automationId, reason, now)
            TboxRepository.addLog(
                "WARN",
                LOG_TAG,
                "${definition?.name ?: automationId}: $reason",
            )
            recordRunNowRejected(automationId, reason, now, definition)
            return
        }
        val def = requireNotNull(definition)
        if (!loopGuard.tryAcquire(SystemClock.elapsedRealtime())) {
            TboxRepository.addLog("ERROR", LOG_TAG, "Global loop guard blocked ${def.name}")
            val message = ruEn("Слишком много запусков, подождите", "Too many runs, please wait")
            val now = System.currentTimeMillis()
            AutomationRuntimeState.markRejected(automationId, message, now)
            recordAttempt(
                definition = def,
                fire = null,
                context = AutomationTriggerContext(
                    automationId = def.id,
                    triggerId = AutomationRunNow.triggerId(def),
                    firedAtEpochMillis = now,
                ),
                evaluator = evaluators[def.id],
                outcome = AutomationLastRunOutcome.LOOP_GUARD,
                message = message,
                startedAtEpochMs = now,
                finishedAtEpochMs = now,
            )
            return
        }
        val nowElapsed = SystemClock.elapsedRealtime()
        if (!dispatchGuard.tryAcquire(def.id, nowElapsed)) {
            val message = ruEn("Подождите ${AUTOMATION_MIN_LAUNCH_INTERVAL_MS / 1000} с после предыдущего запуска", "Wait ${AUTOMATION_MIN_LAUNCH_INTERVAL_MS / 1000} s after the previous run")
            TboxRepository.addLog("WARN", LOG_TAG, "${def.name}: $message")
            val now = System.currentTimeMillis()
            AutomationRuntimeState.markRejected(automationId, message, now)
            recordAttempt(
                definition = def,
                fire = null,
                context = AutomationTriggerContext(
                    automationId = def.id,
                    triggerId = AutomationRunNow.triggerId(def),
                    firedAtEpochMillis = now,
                ),
                evaluator = evaluators[def.id],
                outcome = AutomationLastRunOutcome.COOLDOWN,
                message = message,
                startedAtEpochMs = now,
                finishedAtEpochMs = now,
            )
            return
        }
        val state = executionStates.getOrPut(def.id, ::ExecutionState)
        state.active.values.forEach(Job::cancel)
        state.active.clear()
        state.queued.clear()
        val context = AutomationTriggerContext(
            automationId = def.id,
            triggerId = AutomationRunNow.triggerId(def),
            firedAtEpochMillis = System.currentTimeMillis(),
        )
        launchRun(
            definition = def,
            evaluator = evaluators[def.id],
            context = context,
            state = state,
            skipGuards = true,
            skipConditions = true,
            countFailures = false,
        )
    }

    private fun launchRun(
        definition: AutomationDefinition,
        evaluator: AutomationEvaluator?,
        context: AutomationTriggerContext,
        state: ExecutionState,
        skipGuards: Boolean = false,
        skipConditions: Boolean = false,
        countFailures: Boolean = true,
    ) {
        val fire = AutomationTriggerFire(
            triggerId = context.triggerId,
            oldValue = context.oldValue,
            newValue = context.newValue,
        )
        if (!skipGuards && !loopGuard.tryAcquire(SystemClock.elapsedRealtime())) {
            TboxRepository.addLog(
                "ERROR",
                LOG_TAG,
                "Global loop guard blocked ${definition.name}",
            )
            val message = ruEn("Слишком много запусков, подождите", "Too many runs, please wait")
            val now = System.currentTimeMillis()
            AutomationRuntimeState.markRejected(definition.id, message, now)
            recordAttempt(
                definition = definition,
                fire = fire,
                context = context,
                evaluator = evaluator,
                outcome = AutomationLastRunOutcome.LOOP_GUARD,
                message = message,
                startedAtEpochMs = context.firedAtEpochMillis,
                finishedAtEpochMs = now,
            )
            return
        }
        val nowElapsed = SystemClock.elapsedRealtime()
        if (!skipGuards && !dispatchGuard.tryAcquire(definition.id, nowElapsed)) {
            TboxRepository.addLog(
                "WARN",
                LOG_TAG,
                ruEn("${definition.name}: skipped, cooldown ${AUTOMATION_MIN_LAUNCH_INTERVAL_MS} мс", "${definition.name}: skipped, cooldown ${AUTOMATION_MIN_LAUNCH_INTERVAL_MS} ms"),
            )
            val message = ruEn(
                "Подождите ${AUTOMATION_MIN_LAUNCH_INTERVAL_MS / 1000} с после предыдущего запуска",
                "Wait ${AUTOMATION_MIN_LAUNCH_INTERVAL_MS / 1000} s after the previous run",
            )
            val now = System.currentTimeMillis()
            AutomationRuntimeState.markRejected(definition.id, message, now)
            recordAttempt(
                definition = definition,
                fire = fire,
                context = context,
                evaluator = evaluator,
                outcome = AutomationLastRunOutcome.COOLDOWN,
                message = message,
                startedAtEpochMs = context.firedAtEpochMillis,
                finishedAtEpochMs = now,
            )
            return
        }
        val runId = UUID.randomUUID().toString()
        val job = scope.launch {
            AutomationRuntimeState.markStarted(
                automationId = definition.id,
                triggerId = context.triggerId,
                startedAtEpochMillis = context.firedAtEpochMillis,
            )
            TboxRepository.addLog(
                "DEBUG",
                LOG_TAG,
                "${definition.name}: started trigger=${context.triggerId}" +
                    if (skipConditions) " (run now)" else "",
            )
            var result: AutomationActionResult? = null
            var actionSteps: List<AutomationLastRunActionTrace> = emptyList()
            var waitTrace: AutomationLastRunConditionWaitTrace? = null
            var conditionTimedOut = false
            var cancelled = false
            try {
                val conditionsReady = if (skipConditions) {
                    true
                } else {
                    val readyEvaluator = requireNotNull(evaluator) {
                        "Automation evaluator required unless skipConditions"
                    }
                    // Bound in RAM during wait: first + last only (UX #685 ellipsis).
                    // Poll backs off after long waits; do not append every tick (up to 24 h).
                    val waitSamples = AutomationWaitSampleBuffer()
                    fun captureWaitSummary(): String {
                        val conditions = AutomationRunTraceCapture.captureConditions(
                            definition = definition,
                            context = context,
                            snapshot = latestSamples.toMap(),
                        )
                        return AutomationRunTraceCapture.waitSampleSummary(conditions)
                    }
                    val ready = awaitAutomationConditionWindow(
                        waitMillis = definition.conditionWaitMillis,
                        isReady = { readyEvaluator.isReadyToRun(context) },
                        nowElapsedMillis = { SystemClock.elapsedRealtime() },
                        delayFor = { delay(it) },
                        pollMillis = TICK_MS,
                        onSample = { elapsed, sampleReady ->
                            if (definition.conditionWaitMillis > 0L) {
                                waitSamples.record(
                                    elapsedFromWaitStartMs = elapsed,
                                    ready = sampleReady,
                                    firstSummary = ::captureWaitSummary,
                                )
                            }
                        },
                    )
                    if (definition.conditionWaitMillis > 0L) {
                        waitTrace = AutomationLastRunConditionWaitTrace(
                            waitMillis = definition.conditionWaitMillis,
                            timedOut = !ready,
                            samples = waitSamples.snapshots(lastSummary = ::captureWaitSummary),
                        )
                    }
                    ready
                }
                if (!conditionsReady) {
                    conditionTimedOut = true
                    TboxRepository.addLog(
                        "DEBUG",
                        LOG_TAG,
                        "${definition.name}: condition wait timed out trigger=${context.triggerId}",
                    )
                    result = AutomationActionResult.ok(
                        ruEn(
                            "Условие не выполнилось за время ожидания",
                            "The condition was not met within the wait time",
                        ),
                    )
                } else {
                    val report = actionExecutor.executeTraced(
                        actions = definition.actions,
                        context = context,
                        signalSnapshot = { latestSamples.toMap() },
                    )
                    result = report.result
                    actionSteps = report.steps
                    TboxRepository.addLog(
                        if (result.success) "DEBUG" else "ERROR",
                        LOG_TAG,
                        "${definition.name}: ${result.message}",
                    )
                }
            } catch (cancelledRun: CancellationException) {
                cancelled = true
                throw cancelledRun
            } catch (error: Exception) {
                result = AutomationActionResult.failure(
                    error.message ?: error.javaClass.simpleName,
                )
                TboxRepository.addLog(
                    "ERROR",
                    LOG_TAG,
                    "${definition.name}: ${result.message}",
                )
            } finally {
                val success = result?.success == true && !conditionTimedOut
                val shouldDisable = when {
                    cancelled || conditionTimedOut -> false
                    countFailures -> dispatchGuard.recordOutcome(definition.id, success)
                    else -> {
                        if (success) {
                            dispatchGuard.recordOutcome(definition.id, true)
                        }
                        false
                    }
                }
                val message = when {
                    shouldDisable ->
                        ruEn("Отключена после ${AUTOMATION_MAX_CONSECUTIVE_FAILURES} ошибок подряд", "Turned off after ${AUTOMATION_MAX_CONSECUTIVE_FAILURES} errors in a row")
                    cancelled -> result?.message ?: ruEn("Выполнение отменено", "Run cancelled")
                    else -> result?.message.orEmpty()
                }
                val finishedAt = System.currentTimeMillis()
                AutomationRuntimeState.markFinished(
                    automationId = definition.id,
                    success = success,
                    message = message,
                    finishedAtEpochMillis = finishedAt,
                )
                val outcome = when {
                    cancelled -> AutomationLastRunOutcome.CANCELLED
                    conditionTimedOut -> AutomationLastRunOutcome.CONDITION_WAIT_TIMEOUT
                    success -> AutomationLastRunOutcome.SUCCESS
                    else -> AutomationLastRunOutcome.ERROR
                }
                recordAttempt(
                    definition = definition,
                    fire = fire,
                    context = context,
                    evaluator = evaluator,
                    outcome = outcome,
                    message = message,
                    startedAtEpochMs = context.firedAtEpochMillis,
                    finishedAtEpochMs = finishedAt,
                    runId = runId,
                    conditionWait = waitTrace,
                    actions = actionSteps,
                )
                if (shouldDisable) {
                    TboxRepository.addLog("ERROR", LOG_TAG, "${definition.name}: $message")
                    cancelExecutions(definition.id)
                    scope.launch {
                        store.setEnabled(definition.id, false)
                            .onFailure { error ->
                                TboxRepository.addLog(
                                    "ERROR",
                                    LOG_TAG,
                                    "Auto-disable failed: ${error.message ?: error.javaClass.simpleName}",
                                )
                            }
                    }
                }
                events.trySend(EngineEvent.RunFinished(definition.id, runId))
            }
        }
        state.active[runId] = job
    }

    private fun handleRunFinished(automationId: String, runId: String) {
        val state = executionStates[automationId] ?: return
        state.active.remove(runId)
        val definition = definitions[automationId]
        val evaluator = evaluators[automationId]
        if (
            definition != null &&
            evaluator != null &&
            AutomationRunAdmissionPolicy.shouldLaunchQueuedNext(
                runMode = definition.runMode,
                enabled = definition.enabled,
                activeCount = state.active.size,
                queuedCount = state.queued.size,
            )
        ) {
            val context = state.queued.removeFirst()
            launchRun(definition, evaluator, context, state)
        }
        if (state.active.isEmpty() && state.queued.isEmpty()) {
            executionStates.remove(automationId)
        }
    }

    private fun cancelExecutions(automationId: String) {
        val state = executionStates.remove(automationId) ?: return
        state.active.values.forEach(Job::cancel)
        state.queued.clear()
    }

    private fun collectSignalInterests(
        definitions: Collection<AutomationDefinition>,
    ): Set<AutomationSignalKey> =
        definitions.asSequence()
            .filter { AutomationValidator.isRunnable(it) }
            .flatMap { it.signalInterests().asSequence() }
            .toSet()

    private fun recordRunNowRejected(
        automationId: String,
        message: String,
        now: Long,
        definition: AutomationDefinition? = definitions[automationId],
    ) {
        val def = definition ?: return
        recordAttempt(
            definition = def,
            fire = null,
            context = AutomationTriggerContext(
                automationId = automationId,
                triggerId = AutomationRunNow.triggerId(def),
                firedAtEpochMillis = now,
            ),
            evaluator = evaluators[automationId],
            outcome = AutomationLastRunOutcome.RUN_NOW_REJECTED,
            message = message,
            startedAtEpochMs = now,
            finishedAtEpochMs = now,
        )
    }

    private fun recordAttempt(
        definition: AutomationDefinition,
        fire: AutomationTriggerFire?,
        context: AutomationTriggerContext,
        evaluator: AutomationEvaluator?,
        outcome: AutomationLastRunOutcome,
        message: String,
        startedAtEpochMs: Long,
        finishedAtEpochMs: Long,
        runId: String = UUID.randomUUID().toString(),
        conditionWait: AutomationLastRunConditionWaitTrace? = null,
        actions: List<AutomationLastRunActionTrace> = emptyList(),
    ) {
        val snapshot = latestSamples.toMap()
        val matching: (String) -> Boolean = { id ->
            evaluator?.triggerStillMatching(id) ?: false
        }
        val trace = AutomationRunTraceCapture.buildRejectedAttempt(
            definition = definition,
            fire = fire,
            outcome = outcome,
            message = message,
            snapshot = snapshot,
            triggerStillMatching = matching,
            context = context,
            startedAtEpochMs = startedAtEpochMs,
            finishedAtEpochMs = finishedAtEpochMs,
            runId = runId,
            conditionWait = conditionWait,
            actions = actions,
        )
        AutomationLastRunStore.record(trace, appContext)
    }

    companion object {
        private const val LOG_TAG = "Automation"
        private const val TICK_MS = 250L
        private const val EVENT_BUFFER_CAPACITY = 256
    }
}

private fun publishObdAutomationInterest(interests: Set<AutomationSignalKey>) {
    val pids = interests.asSequence()
        .filter { it.signal == AutomationSignalId.ELM327_METRIC }
        .mapNotNull { it.elmPidId }
        .toSet()
    ObdInterestAggregator.setSourcePids("automations", pids)
}

private fun AutomationDefinition.signalInterests(): Set<AutomationSignalKey> = buildSet {
    triggers.forEach { trigger ->
        when (trigger) {
            is AutomationTrigger.SystemEvent -> Unit
            is AutomationTrigger.WidgetPressed -> Unit
            is AutomationTrigger.HardKey -> Unit
            is AutomationTrigger.EspBleBtn -> Unit
            is AutomationTrigger.EspGpioBtn -> Unit
            is AutomationTrigger.Interval -> Unit
            is AutomationTrigger.NumericThreshold ->
                add(
                    AutomationSignalKey(
                        trigger.signal,
                        trigger.source,
                        mac = automationSignalMacOrNull(trigger.signal, trigger.mac),
                        elmPidId = automationElmPidIdOrNull(trigger.signal, trigger.elmPidId),
                    ),
                )

            is AutomationTrigger.StateEquals ->
                add(
                    bleRelaySignalKey(
                        trigger.signal,
                        trigger.source,
                        trigger.relayId,
                        trigger.relayChannel,
                    ),
                )

            is AutomationTrigger.Geofence,
            is AutomationTrigger.Solar,
            -> add(AUTOMATION_GEO_DISPLAY_KEY)
            is AutomationTrigger.Time -> Unit
        }
    }
    conditions.forEach { addConditionInterests(it) }
    actions.forEach { addActionInterests(it) }
}

private fun MutableSet<AutomationSignalKey>.addConditionInterests(
    condition: AutomationCondition,
) {
    when (condition) {
        AutomationCondition.Always,
        is AutomationCondition.TriggeredBy,
        is AutomationCondition.Time,
        is AutomationCondition.UiState,
        is AutomationCondition.TriggerWidget,
        is AutomationCondition.AutomationEnabled,
        is AutomationCondition.AdbTcp,
        -> Unit

        is AutomationCondition.Solar -> add(AUTOMATION_GEO_DISPLAY_KEY)
        is AutomationCondition.Geofence -> add(AUTOMATION_GEO_DISPLAY_KEY)

        is AutomationCondition.Numeric ->
            add(
                AutomationSignalKey(
                    condition.signal,
                    condition.source,
                    mac = automationSignalMacOrNull(condition.signal, condition.mac),
                    elmPidId = automationElmPidIdOrNull(condition.signal, condition.elmPidId),
                ),
            )

        is AutomationCondition.State ->
            add(
                bleRelaySignalKey(
                    condition.signal,
                    condition.source,
                    condition.relayId,
                    condition.relayChannel,
                ),
            )

        is AutomationCondition.All -> condition.conditions.forEach(::addConditionInterests)
        is AutomationCondition.Any -> condition.conditions.forEach(::addConditionInterests)
        is AutomationCondition.Not -> addConditionInterests(condition.condition)
    }
}

private fun MutableSet<AutomationSignalKey>.addActionInterests(action: AutomationAction) {
    when (action) {
        is AutomationAction.IfThenElse -> {
            addConditionInterests(action.condition)
            action.thenActions.forEach(::addActionInterests)
            action.elseActions.forEach(::addActionInterests)
        }

        else -> Unit
    }
}
