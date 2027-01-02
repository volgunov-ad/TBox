package vad.dashing.tbox

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/**
 * Transparent trampoline so a floating-panel tap can start stock AVM from a visible Activity.
 * Overlay tiles compose in a Service context; on API 28 `startService` from that process is a
 * background start and often fails.
 */
class StockAvmLaunchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val result = if (stockAvmA9BlockedByCamdHold(
                camdInstalled = isCamdPackageInstalled(packageManager),
                status = CamdStatusRepository.status.value,
            )
        ) {
            StockAvmLaunchResult.HeldOff
        } else {
            startA9StockAvmFromVisibleContext(this)
        }
        val message = when (result) {
            StockAvmLaunchResult.Opened -> null
            StockAvmLaunchResult.Missing -> getString(R.string.widget_stock_avm_missing)
            StockAvmLaunchResult.HeldOff -> getString(R.string.widget_stock_avm_held_off)
            StockAvmLaunchResult.Failed -> getString(R.string.widget_stock_avm_failed)
        }
        if (message != null) {
            Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    companion object {
        fun start(context: Context): Boolean =
            runCatching {
                context.startActivity(
                    Intent(context, StockAvmLaunchActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                true
            }.getOrDefault(false)
    }
}
