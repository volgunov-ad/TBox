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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.MutableStateFlow
import vad.dashing.voice.ui.VoiceHomeScreen
import vad.dashing.voice.ui.VoiceHomeViewModel
import vad.dashing.voice.ui.VoiceHomeViewModelFactory
import java.util.concurrent.atomic.AtomicLong

class MainActivity : ComponentActivity() {
    private val listenIds = AtomicLong()
    private val listenRequests = MutableStateFlow<ListenRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        publishListenIntent(intent)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val vm: VoiceHomeViewModel = viewModel(
                        factory = VoiceHomeViewModelFactory(application),
                    )
                    val request by listenRequests.collectAsStateWithLifecycle()
                    var consumedId by rememberSaveable { mutableStateOf(0L) }
                    val pending = request?.takeIf { it.id != consumedId }?.source
                    VoiceHomeScreen(
                        viewModel = vm,
                        autoListenSource = pending,
                        onAutoListenConsumed = { consumedId = request?.id ?: consumedId },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        publishListenIntent(intent)
    }

    private fun publishListenIntent(intent: Intent?) {
        val source = VoiceIntents.listenSource(intent) ?: return
        listenRequests.value = ListenRequest(id = listenIds.incrementAndGet(), source = source)
    }

    private data class ListenRequest(val id: Long, val source: String)
}
