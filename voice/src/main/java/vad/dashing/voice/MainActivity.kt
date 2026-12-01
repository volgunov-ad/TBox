package vad.dashing.voice

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.MutableStateFlow
import vad.dashing.voice.ui.VoiceHomeScreen
import vad.dashing.voice.ui.VoiceHomeViewModel
import vad.dashing.voice.ui.VoiceHomeViewModelFactory

class MainActivity : ComponentActivity() {
    private val listenGate = ListenSessionGate()
    private val pendingListen = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val restoring = savedInstanceState != null
        listenGate.open(
            restoring = restoring,
            launchSource = VoiceIntents.listenSource(intent),
            savedNextId = savedInstanceState?.getLong(STATE_NEXT_ID) ?: 0L,
            savedConsumedId = savedInstanceState?.getLong(STATE_CONSUMED_ID) ?: 0L,
            savedPendingId = savedInstanceState?.getLong(STATE_PENDING_ID) ?: 0L,
            savedPendingSource = savedInstanceState?.getString(STATE_PENDING_SOURCE),
        )
        pendingListen.value = listenGate.pendingSource()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val vm: VoiceHomeViewModel = viewModel(
                        factory = VoiceHomeViewModelFactory(application),
                    )
                    val autoListenSource by pendingListen.collectAsStateWithLifecycle()
                    VoiceHomeScreen(
                        viewModel = vm,
                        autoListenSource = autoListenSource,
                        onAutoListenConsumed = {
                            listenGate.consume()
                            pendingListen.value = listenGate.pendingSource()
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val source = VoiceIntents.listenSource(intent) ?: return
        listenGate.onNewListen(source)
        pendingListen.value = listenGate.pendingSource()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(STATE_NEXT_ID, listenGate.nextId)
        outState.putLong(STATE_CONSUMED_ID, listenGate.consumedId)
        val pending = listenGate.pendingRequest()
        if (pending != null) {
            outState.putLong(STATE_PENDING_ID, pending.id)
            outState.putString(STATE_PENDING_SOURCE, pending.source)
        }
    }

    companion object {
        private const val STATE_NEXT_ID = "listen_next_id"
        private const val STATE_CONSUMED_ID = "listen_consumed_id"
        private const val STATE_PENDING_ID = "listen_pending_id"
        private const val STATE_PENDING_SOURCE = "listen_pending_source"
    }
}
