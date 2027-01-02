package vad.dashing.camdbench

/**
 * Versions, launcher and head-unit model written into the report so two runs can be
 * compared without guessing which car and which packages they came from.
 */
class BenchIdentity(
    val tbmVersion: String,
    val benchVersion: String,
    /** Null when DCL is not installed. */
    val dclVersion: String?,
    val huModel: String,
) {
    companion object {
        const val TBM_PACKAGE = "vad.dashing.tbox"
        const val DCL_PACKAGE = OurApps.DCL_LAUNCHER
        const val STOCK_LAUNCHER = "com.wt.launcher3"
        const val UNKNOWN = "?"

        fun missing(): BenchIdentity = BenchIdentity(UNKNOWN, UNKNOWN, null, UNKNOWN)

        /**
         * Which launcher process the sampler actually saw. DCL and the stock launcher
         * can both be installed; the running process is what loaded the CPU.
         */
        fun launcherRunning(processNames: Collection<String>): String {
            val dcl = processNames.any { it == DCL_PACKAGE || it.startsWith("ras.dashing.") }
            val stock = processNames.any { it == STOCK_LAUNCHER }
            return when {
                dcl && stock -> "DCL ($DCL_PACKAGE) и штатный ($STOCK_LAUNCHER)"
                dcl -> "DCL ($DCL_PACKAGE)"
                stock -> "штатный ($STOCK_LAUNCHER)"
                else -> "не видно в списке процессов"
            }
        }

        fun formatVersion(versionName: String?, versionCode: Long?): String {
            if (versionName.isNullOrBlank()) return "не установлен"
            return if (versionCode != null && versionCode > 0) "$versionName ($versionCode)" else versionName
        }
    }
}
