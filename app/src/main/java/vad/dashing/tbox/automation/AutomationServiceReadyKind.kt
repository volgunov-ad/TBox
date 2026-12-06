package vad.dashing.tbox.automation

/**
 * How [AutomationEngine] finishes becoming Ready after the engine is (re)created.
 *
 * [Full] — real startup-pipeline Ready: start-history, ADB boot window, and a live
 * [AutomationSystemEvent.BACKGROUND_SERVICE_STARTED] edge to every listening rule.
 *
 * [StickyRestore] — mid-session ensure-engine (Running without an engine): sticky Ready for
 * catch-up / intervals / signal interests, **without** re-emitting the system-event edge so
 * boot rules do not storm again.
 */
enum class AutomationServiceReadyKind {
    Full,
    StickyRestore,
}

/**
 * Side-effects of a [AutomationServiceReadyKind] Ready handling pass.
 * Pure policy so unit tests can cover ensure-path vs pipeline Ready without Android.
 */
object AutomationServiceReadyEffects {
    data class Plan(
        val emitBackgroundServiceStartedEdge: Boolean,
        val recordStartHistory: Boolean,
        val markAdbBootReady: Boolean,
        val overwriteUiReadyAnchor: Boolean,
        /** Skip missed interval boundaries when restoring mid-session. */
        val skipIntervalElapsedBoundaries: Boolean,
    )

    fun plan(
        kind: AutomationServiceReadyKind,
        uiAlreadyReady: Boolean,
    ): Plan = when (kind) {
        AutomationServiceReadyKind.Full -> Plan(
            emitBackgroundServiceStartedEdge = true,
            recordStartHistory = true,
            markAdbBootReady = true,
            overwriteUiReadyAnchor = true,
            skipIntervalElapsedBoundaries = false,
        )
        AutomationServiceReadyKind.StickyRestore -> Plan(
            emitBackgroundServiceStartedEdge = false,
            recordStartHistory = false,
            markAdbBootReady = false,
            // Keep the original Running anchor when the snapshot survived engine loss.
            overwriteUiReadyAnchor = !uiAlreadyReady,
            skipIntervalElapsedBoundaries = true,
        )
    }
}
