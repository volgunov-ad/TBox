package vad.dashing.tbox.ui

import android.content.Context
import android.widget.Toast
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import vad.dashing.tbox.automation.WifiStaController
import vad.dashing.tbox.bluetooth.BluetoothController

internal object RadioTileActions {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val wifiBusy = AtomicBoolean(false)
    private val bluetoothBusy = AtomicBoolean(false)

    fun toggleWifi(context: Context) {
        if (!wifiBusy.compareAndSet(false, true)) return
        val app = context.applicationContext
        scope.launch {
            try {
                WifiStaController.start(app)
                val enable = !WifiStaController.snapshot(app).radioEnabled
                val result = WifiStaController.setRadioEnabled(app, enable)
                if (!result.success) {
                    Toast.makeText(app, result.message, Toast.LENGTH_SHORT).show()
                } else if (
                    enable && (
                        result.message.contains("hotspot", ignoreCase = true) ||
                            result.message.contains("точка доступа", ignoreCase = true)
                        )
                ) {
                    Toast.makeText(app, result.message, Toast.LENGTH_SHORT).show()
                }
            } finally {
                wifiBusy.set(false)
            }
        }
    }

    fun toggleBluetooth(context: Context) {
        if (BluetoothController.toggling.value) return
        if (!bluetoothBusy.compareAndSet(false, true)) return
        val app = context.applicationContext
        scope.launch {
            try {
                BluetoothController.start(app)
                val result = BluetoothController.toggle(app)
                if (!result.success) {
                    Toast.makeText(app, result.message, Toast.LENGTH_SHORT).show()
                }
            } finally {
                bluetoothBusy.set(false)
            }
        }
    }
}
