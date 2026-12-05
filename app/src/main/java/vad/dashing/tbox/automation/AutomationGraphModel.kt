package vad.dashing.tbox.automation

/**
 * Pure view-model for the automation definition graph.
 * [IfBranch] keeps Then / Else as sibling branches; nested Ifs nest inside a branch.
 */
sealed class AutomationGraphActionNode {
    data class Step(
        val index: Int,
        val title: String,
        val body: String,
    ) : AutomationGraphActionNode()

    data class IfBranch(
        val index: Int,
        val conditionBody: String,
        val thenBranch: List<AutomationGraphActionNode>,
        val elseBranch: List<AutomationGraphActionNode>,
    ) : AutomationGraphActionNode()
}

fun buildAutomationGraphActions(
    actions: List<AutomationAction>,
): List<AutomationGraphActionNode> =
    actions.mapIndexed { index, action -> action.toGraphNode(index) }

private fun AutomationAction.toGraphNode(index: Int): AutomationGraphActionNode = when (this) {
    is AutomationAction.IfThenElse -> AutomationGraphActionNode.IfBranch(
        index = index,
        conditionBody = AutomationDisplayFormat.conditionSummary(condition),
        thenBranch = thenActions.mapIndexed { nested, child -> child.toGraphNode(nested) },
        elseBranch = elseActions.mapIndexed { nested, child -> child.toGraphNode(nested) },
    )
    else -> AutomationGraphActionNode.Step(
        index = index,
        title = AutomationDisplayFormat.actionKindLabel(this),
        body = AutomationDisplayFormat.actionSummary(this),
    )
}
