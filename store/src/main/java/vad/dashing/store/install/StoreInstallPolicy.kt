package vad.dashing.store.install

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
 * Install branching. ADB availability is decided by the existing Store localhost
 * session (`StoreAdbShell` on 127.0.0.1:5555), not by a new client.
 */
object StoreInstallPolicy {
    fun onInstallTap(adbAvailable: Boolean): InstallTapDecision =
        if (adbAvailable) {
            InstallTapDecision.ASK_COMPILE_AFTER_INSTALL
        } else {
            InstallTapDecision.SYSTEM_INSTALL
        }

    fun onCompilePrompt(answer: CompilePromptAnswer): CompilePromptDecision =
        if (answer == CompilePromptAnswer.YES) {
            CompilePromptDecision.QUIET_INSTALL_THEN_COMPILE
        } else {
            CompilePromptDecision.SYSTEM_INSTALL
        }
}
