package vad.dashing.tbox.automation

import vad.dashing.tbox.mbcan.VehicleGearDomain

/**
 * When automations are (re)installed after [AutomationEngine] already handled ServiceReady,
 * [BACKGROUND_SERVICE_STARTED] must be synthesized for rules that **newly** become eligible —
 * the real edge is one-shot per service session and is not on [AutomationSystemEventBus].
 *
 * Catch-up is for enable-after-Ready / newly gaining the trigger, **not** for rewriting an
 * already-runnable rule that already had this trigger (name/actions/conditions/hold edits).
 *
 * While the vehicle is clearly moving (known speed above [MOVING_SPEED_KMH] and not in P),
 * catch-up is skipped so enable/edit while driving does not fire unlock/launch/camd actions.
 * Parked (P), stopped (speed ≤ threshold), or unknown speed still allow catch-up so
 * enable-after-boot keeps working.
 */
object AutomationServiceReadyCatchUp {
    /** Treat speeds above this as driving; ≤ this (or null) is safe for catch-up. */
    const val MOVING_SPEED_KMH: Float = 1.0f

    fun shouldSynthesize(
        serviceReady: Boolean,
        reusedExistingEvaluator: Boolean,
        definition: AutomationDefinition,
        previousDefinition: AutomationDefinition?,
    ): Boolean {
        if (!serviceReady || reusedExistingEvaluator) return false
        if (!hasBackgroundServiceStartedTrigger(definition)) return false
        // Already listening while runnable: evaluator rebuild from a rewrite must not re-fire.
        if (
            previousDefinition != null &&
            AutomationValidator.isRunnable(previousDefinition) &&
            hasBackgroundServiceStartedTrigger(previousDefinition)
        ) {
            return false
        }
        return true
    }

    /**
     * UI helper: true when saving/enabling [definition] after ServiceReady would queue catch-up
     * (runnable + newly eligible). Does not consider vehicle motion — the engine gate handles that.
     */
    fun wouldCatchUpAfterUpdate(
        serviceReady: Boolean,
        definition: AutomationDefinition,
        previousDefinition: AutomationDefinition?,
    ): Boolean {
        if (!AutomationValidator.isRunnable(definition)) return false
        return shouldSynthesize(
            serviceReady = serviceReady,
            reusedExistingEvaluator = false,
            definition = definition,
            previousDefinition = previousDefinition,
        )
    }

    /**
     * Whether the current vehicle state is safe for ServiceReady catch-up.
     *
     * - Gear **P** → allow (parked).
     * - Known speed > [MOVING_SPEED_KMH] → deny (driving).
     * - Speed null / non-finite / ≤ threshold → allow (boot before CAN, stopped at lights).
     */
    fun allowsVehicleStateForCatchUp(
        speedKmh: Float?,
        gearMode: String?,
    ): Boolean {
        if (VehicleGearDomain.normalizePrnd(gearMode) == "P") return true
        val speed = speedKmh ?: return true
        if (!speed.isFinite()) return true
        return speed <= MOVING_SPEED_KMH
    }

    fun hasBackgroundServiceStartedTrigger(definition: AutomationDefinition): Boolean =
        definition.triggers.any {
            it is AutomationTrigger.SystemEvent &&
                it.event == AutomationSystemEvent.BACKGROUND_SERVICE_STARTED
        }
}
