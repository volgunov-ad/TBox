package vad.dashing.tbox

const val FLOATING_SCREEN_WIDGET_DATA_KEY = "floatingScreenWidget"

fun FloatingScreenOp.label(): String = when (this) {
    FloatingScreenOp.TOGGLE -> ruEn("Переключить", "Toggle")
    FloatingScreenOp.SHOW -> ruEn("Показать", "Show")
    FloatingScreenOp.HIDE -> ruEn("Скрыть", "Hide")
}

/** Message for a refused visibility command, or null when it succeeded. */
fun FloatingScreenCommandResult.errorMessage(): String? = when (this) {
    FloatingScreenCommandResult.OK -> null
    FloatingScreenCommandResult.UNKNOWN_SCREEN -> ruEn("Неизвестный плавающий экран", "Unknown floating screen")
    FloatingScreenCommandResult.NO_PERMISSION ->
        ruEn("Нет разрешения «Поверх других приложений»", "No permission to draw over other apps")
    FloatingScreenCommandResult.SERVICE_STOPPED -> ruEn("Служба остановлена", "Service stopped")
}
