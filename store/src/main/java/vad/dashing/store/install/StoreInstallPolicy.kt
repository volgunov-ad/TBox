package vad.dashing.store.install

import vad.dashing.store.dexopt.DexoptCodec

/** What the Store does after the user taps Install. */
enum class InstallTapDecision {
    /** Current system installer (Intent + FileProvider). */
    SYSTEM_INSTALL,

    /** ADB is up: ask whether to compile right after a quiet install. */
    ASK_COMPILE_AFTER_INSTALL,
}

/** What the Store does after the compile-after-install question. */
enum class CompilePromptAnswer {
    YES,
    NO,
}

enum class CompilePromptDecision {
    SYSTEM_INSTALL,
    QUIET_INSTALL_THEN_COMPILE,
}

/**
 * Install branching. ADB availability is the Store quiet check: port 5555 open
 * and the Store key already authorized. No new ADB client.
 */
object StoreInstallPolicy {
    fun onInstallTap(
        adbAvailable: Boolean,
        isHeadUnit: Boolean,
        isSelfUpdate: Boolean,
        apkBytes: Long,
        compileBusy: Boolean,
    ): InstallTapDecision {
        if (!adbAvailable || !isHeadUnit || isSelfUpdate || compileBusy) {
            return InstallTapDecision.SYSTEM_INSTALL
        }
        if (apkBytes > DexoptCodec.SPEED_MAX_APK_BYTES) {
            return InstallTapDecision.SYSTEM_INSTALL
        }
        return InstallTapDecision.ASK_COMPILE_AFTER_INSTALL
    }

    fun onCompilePrompt(answer: CompilePromptAnswer): CompilePromptDecision =
        if (answer == CompilePromptAnswer.YES) {
            CompilePromptDecision.QUIET_INSTALL_THEN_COMPILE
        } else {
            CompilePromptDecision.SYSTEM_INSTALL
        }
}
