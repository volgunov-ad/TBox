package vad.dashing.tbox.automation

/**
 * When automations are (re)installed after [AutomationEngine] already handled ServiceReady,
 * [BACKGROUND_SERVICE_STARTED] must be synthesized for rules that **newly** become eligible —
 * the real edge is one-shot per service session and is not on [AutomationSystemEventBus].
 *
 * Catch-up is for enable-after-Ready / newly gaining the trigger, **not** for rewriting an
 * already-runnable rule that already had this trigger (name/actions/conditions/hold edits).
 */
object AutomationServiceReadyCatchUp {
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

    fun hasBackgroundServiceStartedTrigger(definition: AutomationDefinition): Boolean =
        definition.triggers.any {
            it is AutomationTrigger.SystemEvent &&
                it.event == AutomationSystemEvent.BACKGROUND_SERVICE_STARTED
        }
}
