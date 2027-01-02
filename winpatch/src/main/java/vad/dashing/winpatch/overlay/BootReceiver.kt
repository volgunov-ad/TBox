package vad.dashing.winpatch.overlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Restarts the Android Auto floating toggle service after head unit boot and restores
 * the user's configured default launch mode.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == "android.intent.action.QUICKBOOT_POWERON"
        ) {
            if (OverlayPrefs.isEnabled(context)) {
                FloatingToggleService.start(context, resetDefaultLayout = true)
            }
        }
    }
}
