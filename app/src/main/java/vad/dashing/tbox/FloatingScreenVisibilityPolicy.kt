package vad.dashing.tbox

/** Runtime visibility command of a floating screen; never changes the stored `enabled` flag. */
enum class FloatingScreenOp(val code: Int, val storageKey: String) {
    TOGGLE(0, "toggle"),
    SHOW(1, "show"),
    HIDE(2, "hide");

    companion object {
        fun fromCode(code: Int): FloatingScreenOp? = entries.firstOrNull { it.code == code }

        fun fromStorageKey(raw: String?): FloatingScreenOp =
            entries.firstOrNull { it.storageKey == raw?.trim()?.lowercase() } ?: TOGGLE
    }
}

/**
 * Decides which floating screens are on screen and in what order. [requested] is the user's
 * intent, bottom to top; temporary holds ([editorOpen], [suspended], [themeApplying]) hide
 * windows without touching it, so commands given meanwhile apply afterwards in the same order.
 */
data class FloatingScreenVisibilityPolicy(
    val requested: List<String> = emptyList(),
    val editorOpen: Boolean = false,
    val suspended: Boolean = false,
    val themeApplying: Boolean = false,
    /** Screens whose startup show is still waiting, with the time it is due. */
    val pendingStart: Map<String, Long> = emptyMap(),
    private val enabledAtLastSync: Map<String, Boolean>? = null,
    /** Commands given before the first [sync] win over the startup show. */
    private val commandedBeforeSync: Set<String> = emptySet(),
) {
    val visible: List<String>
        get() = if (editorOpen || suspended || themeApplying) emptyList() else requested

    fun isRequested(id: String): Boolean = id in requested

    fun apply(id: String, op: FloatingScreenOp): FloatingScreenVisibilityPolicy {
        if (!FloatingScreens.isKnownId(id)) return this
        val show = when (op) {
            FloatingScreenOp.SHOW -> true
            FloatingScreenOp.HIDE -> false
            FloatingScreenOp.TOGGLE -> id !in requested
        }
        val next = when {
            !show -> requested - id
            id in requested -> requested
            else -> requested + id
        }
        val early = if (enabledAtLastSync == null) commandedBeforeSync + id else commandedBeforeSync
        return copy(requested = next, pendingStart = pendingStart - id, commandedBeforeSync = early)
    }

    fun hideAll(): FloatingScreenVisibilityPolicy = copy(
        requested = emptyList(),
        pendingStart = emptyMap(),
        commandedBeforeSync = if (enabledAtLastSync == null) FloatingScreens.IDS.toSet() else emptySet(),
    )

    /**
     * First call schedules the startup show. Later calls react only to changes of `enabled`:
     * switching on shows the screen, switching off hides it.
     */
    fun sync(
        screens: List<FloatingScreenConfig>,
        nowMs: Long,
        firstShowAllowedAtMs: Long = nowMs,
    ): FloatingScreenVisibilityPolicy {
        val enabled = screens.associate { it.id to it.enabled }
        val previous = enabledAtLastSync
            ?: return copy(
                enabledAtLastSync = enabled,
                pendingStart = startupSchedule(screens, nowMs, firstShowAllowedAtMs) - commandedBeforeSync,
                commandedBeforeSync = emptySet(),
            )
        var next = copy(enabledAtLastSync = enabled)
        FloatingScreens.IDS.forEach { id ->
            val now = enabled[id] ?: false
            if (now != (previous[id] ?: false)) {
                next = next.apply(id, if (now) FloatingScreenOp.SHOW else FloatingScreenOp.HIDE)
            }
        }
        return next
    }

    fun showDue(nowMs: Long): FloatingScreenVisibilityPolicy {
        var next = this
        pendingStart.entries
            .filter { it.value <= nowMs }
            .sortedWith(compareBy({ it.value }, { FloatingScreens.numberOf(it.key) }))
            .forEach { next = next.apply(it.key, FloatingScreenOp.SHOW) }
        return next
    }

    val nextDueAtMs: Long? get() = pendingStart.values.minOrNull()

    companion object {
        fun startupSchedule(
            screens: List<FloatingScreenConfig>,
            nowMs: Long,
            firstShowAllowedAtMs: Long,
        ): Map<String, Long> = screens
            .filter { it.enabled && it.settings.openOnStart }
            .associate { screen ->
                val due = nowMs + screen.settings.openOnStartDelaySeconds * 1000L
                screen.id to maxOf(due, firstShowAllowedAtMs)
            }
    }
}
