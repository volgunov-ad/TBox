package vad.dashing.tbox.dcl

/**
 * Settings / first-run UI for «Работа в среде лаунчера DCL».
 *
 * Lock is based only on whether the DCL launcher package is installed.
 * A live preference is not cleared: existing runtime fallback still launches
 * apps with raw [android.app.Activity.startActivity] when the launcher is gone.
 * Adayo stock-window routing is unrelated.
 */
internal object DclLauncherEnvironmentUiPolicy {
    fun switchEnabled(packageInstalled: Boolean): Boolean = packageInstalled

    fun showNotInstalledNotice(packageInstalled: Boolean): Boolean = !packageInstalled
}
