package vad.dashing.winpatch.overlay

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

/**
 * Event-less accessibility service. Its window token hosts
 * [WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY], so the Android Auto mode button
 * stays above the head unit status and navigation bars.
 */
class WinPatchAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        connectedWindowManager.value = getSystemService(WindowManager::class.java)
        serviceRef = WeakReference(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        detach(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        detach(this)
        super.onDestroy()
    }

    companion object {
        private val connectedWindowManager = MutableStateFlow<WindowManager?>(null)

        /** WindowManager bound to this service while it is connected, otherwise null. */
        val windowManager: StateFlow<WindowManager?> = connectedWindowManager.asStateFlow()

        private var serviceRef: WeakReference<WinPatchAccessibilityService>? = null

        private fun detach(service: WinPatchAccessibilityService) {
            val current = serviceRef?.get()
            if (current != null && current !== service) return
            serviceRef = null
            connectedWindowManager.value = null
        }
    }
}
