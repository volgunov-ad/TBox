package vad.dashing.store.install

import java.io.File

/**
 * Records the three Install branches for unit tests and for the ViewModel:
 * ADB down → system install; ADB up + no → system install;
 * ADB up + yes → quiet install, then compile, then the Store result.
 */
class StoreInstallFlow(
    private val adbAvailable: () -> Boolean,
    private val systemInstall: () -> Unit,
    private val quietInstall: (File) -> Unit,
    private val compile: (String) -> Unit,
) {
    var askedCompile: Boolean = false
        private set
    var showedOwnResult: Boolean = false
        private set
    var lastQuietPackage: String? = null
        private set

    fun onInstallTap() {
        askedCompile = false
        showedOwnResult = false
        lastQuietPackage = null
        when (
            StoreInstallPolicy.onInstallTap(
                adbAvailable = adbAvailable(),
                isHeadUnit = true,
                isSelfUpdate = false,
                apkBytes = 1L,
                compileBusy = false,
            )
        ) {
            InstallTapDecision.SYSTEM_INSTALL -> systemInstall()
            InstallTapDecision.ASK_COMPILE_AFTER_INSTALL -> askedCompile = true
        }
    }

    fun onCompileAnswer(answer: CompilePromptAnswer, apkFile: File, packageName: String) {
        check(askedCompile) { "compile prompt is not showing" }
        askedCompile = false
        when (StoreInstallPolicy.onCompilePrompt(answer)) {
            CompilePromptDecision.SYSTEM_INSTALL -> systemInstall()
            CompilePromptDecision.QUIET_INSTALL_THEN_COMPILE -> {
                quietInstall(apkFile)
                compile(packageName)
                lastQuietPackage = packageName
                showedOwnResult = true
            }
        }
    }
}
