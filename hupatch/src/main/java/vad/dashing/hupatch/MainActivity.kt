package vad.dashing.hupatch

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import vad.dashing.hupatch.ui.HuPatchScreen
import vad.dashing.hupatch.ui.theme.HuPatchTheme

class MainActivity : ComponentActivity() {
    private val viewModel: HuPatchViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            HuPatchTheme(dark = isSystemInDarkTheme()) {
                HuPatchScreen(
                    state = state,
                    onRefresh = viewModel::refresh,
                    onApply = viewModel::applyPatches,
                    onRestore = viewModel::restoreStock,
                    onPerf = viewModel::setPerf,
                    onFlag = viewModel::setFlag,
                    onDuckPct = viewModel::setDuckPct,
                )
            }
        }
    }
}
