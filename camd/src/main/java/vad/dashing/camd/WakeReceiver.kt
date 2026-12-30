package vad.dashing.camd

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Starts the camera service for a client signed with a different key.
 * Unlike [StartReceiver], this broadcast has no permission: it can only launch
 * the service. The command port stays localhost-only, same as before.
 */
class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION) return
        val service = Intent(context, CamdService::class.java)
        try {
            context.startForegroundService(service)
            Log.i(TAG, "служба запущена по WAKE")
        } catch (error: Exception) {
            Log.e(TAG, "startForegroundService", error)
            try {
                context.startService(service)
            } catch (fallback: Exception) {
                Log.e(TAG, "startService", fallback)
            }
        }
    }

    companion object {
        const val ACTION = "vad.dashing.camd.WAKE"
        private const val TAG = "CamdWake"
    }
}
