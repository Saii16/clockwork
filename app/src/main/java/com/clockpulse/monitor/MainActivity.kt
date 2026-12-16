package com.clockpulse.monitor

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.clockpulse.monitor.ui.ClockPulseScreen
import com.clockpulse.monitor.ui.ClockViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: ClockViewModel = viewModel()
            val state by vm.uiState.collectAsState()

            LaunchedEffect(state.keepScreenOn) {
                if (state.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            MaterialTheme(colorScheme = darkColorScheme()) {
                ClockPulseScreen(
                    state = state,
                    onSelectBackend = vm::setBackend,
                    onRequestShizuku = vm::requestShizukuPermission,
                    onRetryRoot = vm::retryRoot,
                    onSelectInterval = vm::setInterval,
                    onTogglePause = vm::togglePause,
                    onToggleKeepScreenOn = vm::toggleKeepScreenOn
                )
            }
        }
    }
}
