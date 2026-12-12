package vad.dashing.mqtt

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import vad.dashing.mqtt.service.MqttBridgeService
import vad.dashing.mqtt.settings.MqttSettingsStore
import vad.dashing.mqtt.ui.MqttHomeScreen
import vad.dashing.mqtt.ui.theme.TboxMqttTheme
import vad.dashing.tbox.daynight.rememberIsHeadUnitDarkTheme

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (MqttSettingsStore.get(this).load().normalized().active) {
            MqttBridgeService.start(this)
        }
        setContent {
            TboxMqttTheme(dark = rememberIsHeadUnitDarkTheme()) {
                MqttHomeScreen(
                    onSettingsSaved = {
                        if (MqttSettingsStore.get(this).load().normalized().active) {
                            MqttBridgeService.start(this)
                        }
                    },
                )
            }
        }
    }
}
