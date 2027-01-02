package vad.dashing.tbox.automation

import vad.dashing.tbox.FloatingScreenController
import vad.dashing.tbox.FloatingScreenOp
import vad.dashing.tbox.FloatingScreens
import vad.dashing.tbox.errorMessage
import vad.dashing.tbox.ruEn

/** `stringValue` is the screen id; `intValue` is 0 toggle, 1 show, 2 hide. */
internal fun executeFloatingScreenVisibility(action: AutomationAction.Builtin): AutomationActionResult {
    val id = action.stringValue.trim()
    val op = FloatingScreenOp.fromCode(action.intValue)
        ?: return AutomationActionResult.failure(invalidFloatingScreenOpMessage())
    FloatingScreenController.apply(id, op).errorMessage()?.let { return AutomationActionResult.failure(it) }
    val name = FloatingScreens.defaultName(FloatingScreens.numberOf(id))
    return AutomationActionResult.ok(
        if (FloatingScreenController.policy.value.isRequested(id)) {
            ruEn("$name показан", "$name shown")
        } else {
            ruEn("$name скрыт", "$name hidden")
        },
    )
}

internal fun invalidFloatingScreenOpMessage(): String =
    ruEn("Недопустимая операция для плавающего экрана", "Invalid operation for a floating screen")
