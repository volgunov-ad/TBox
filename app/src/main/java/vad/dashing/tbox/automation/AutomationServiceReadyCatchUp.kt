package vad.dashing.tbox.automation

/**
 * When automations are (re)installed after [AutomationEngine] already handled ServiceReady,
 * [BACKGROUND_SERVICE_STARTED] must be synthesized for the new evaluator — the real edge is
 * one-shot per service session and is not on [AutomationSystemEventBus].
 */
object AutomationServiceReadyCatchUp {
    fun shouldSynthesize(
        serviceReady: Boolean,
        reusedExistingEvaluator: Boolean,
        definition: AutomationDefinition,
    ): Boolean {
        if (!serviceReady || reusedExistingEvaluator) return false
        return definition.triggers.any {
            it is AutomationTrigger.SystemEvent &&
                it.event == AutomationSystemEvent.BACKGROUND_SERVICE_STARTED
        }
    }
}
