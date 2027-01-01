package vad.dashing.tbox

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import vad.dashing.tbox.newyear.NewYearGreetingOverlayController

/**
 * Event-less accessibility service. Hosts a window token for
 * [WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY] (floating panels above SystemUI
 * bars) and performs GLOBAL_ACTION_BACK / GLOBAL_ACTION_HOME for nav tiles.
 */
class OverlayAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        connectedWindowManager.value = getSystemService(WindowManager::class.java)
        attach(this)
        TboxRepository.addLog("INFO", TAG, "connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        detach(this)
        TboxRepository.addLog("INFO", TAG, "disconnected")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        detach(this)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "OverlayA11y"

        private val connectedWindowManager = MutableStateFlow<WindowManager?>(null)

        /** WindowManager bound to the service token while connected, else null. */
        val windowManager: StateFlow<WindowManager?> = connectedWindowManager.asStateFlow()

        @Volatile
        private var serviceRef: WeakReference<OverlayAccessibilityService>? = null

        private val connectedState = MutableStateFlow(false)

        /** True while this process's service instance is connected. */
        val connected: StateFlow<Boolean> = connectedState.asStateFlow()

        private fun attach(service: OverlayAccessibilityService) {
            serviceRef = WeakReference(service)
            connectedState.value = true
        }

        private fun detach(service: OverlayAccessibilityService) {
            val current = serviceRef?.get()
            if (current != null && current !== service) return
            serviceRef = null
            connectedState.value = false
            connectedWindowManager.value = null
            // System drops a11y-token windows; clear screensaver zombie state (H2)
            // and ambient when it was hosted on the same layer.
            ScreensaverOverlayController.onHostDisconnected()
            AmbientEffectOverlayController.onAccessibilityHostDisconnected()
            NewYearGreetingOverlayController.onAccessibilityHostDisconnected()
        }

        fun performGlobalAction(action: Int): Boolean {
            val service = serviceRef?.get() ?: return false
            return runCatching { service.performGlobalAction(action) }.getOrDefault(false)
        }

        fun performBack(): Boolean = performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)

        fun performHome(): Boolean = performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
    }
}
