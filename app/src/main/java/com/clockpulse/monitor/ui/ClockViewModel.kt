package com.clockpulse.monitor.ui

import android.app.Application
import android.content.pm.PackageManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.clockpulse.monitor.data.TelemetryRepository
import com.clockpulse.monitor.model.HardwareSnapshot
import com.clockpulse.monitor.model.PrivilegeBackend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku

data class ClockUiState(
    val snapshot: HardwareSnapshot = HardwareSnapshot(),
    val preferredBackend: PrivilegeBackend = PrivilegeBackend.AUTO,
    val intervalMs: Long = 500L,
    val isPaused: Boolean = false,
    val keepScreenOn: Boolean = true,
    val cpuPeakHistoryMhz: List<Int> = emptyList(),
    val gpuHistoryMhz: List<Int> = emptyList()
)

class ClockViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = TelemetryRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(ClockUiState())
    val uiState: StateFlow<ClockUiState> = _uiState.asStateFlow()

    private var pollingJob: Job? = null

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == SHIZUKU_REQ_CODE && grantResult == PackageManager.PERMISSION_GRANTED) {
            repository.bindShizukuIfPermitted()
        }
    }

    private val shizukuBinderListener = Shizuku.OnBinderReceivedListener {
        repository.bindShizukuIfPermitted()
    }

    init {
        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
        Shizuku.addBinderReceivedListenerSticky(shizukuBinderListener)
        repository.bindShizukuIfPermitted()
        startPolling()
    }

    fun setBackend(backend: PrivilegeBackend) {
        _uiState.update { it.copy(preferredBackend = backend) }
        if (backend == PrivilegeBackend.ROOT) {
            viewModelScope.launch(Dispatchers.IO) { repository.recheckRoot() }
        } else if (backend == PrivilegeBackend.SHIZUKU) {
            requestShizukuPermission()
        }
    }

    fun requestShizukuPermission() {
        repository.requestShizukuPermission(SHIZUKU_REQ_CODE)
        repository.bindShizukuIfPermitted()
    }

    fun retryRoot() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.recheckRoot()
        }
    }

    fun setInterval(ms: Long) {
        _uiState.update { it.copy(intervalMs = ms) }
    }

    fun togglePause() {
        _uiState.update { it.copy(isPaused = !it.isPaused) }
    }

    fun toggleKeepScreenOn() {
        _uiState.update { it.copy(keepScreenOn = !it.keepScreenOn) }
    }

    private fun startPolling() {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                val state = _uiState.value
                if (!state.isPaused) {
                    val snap = repository.fetchSnapshot(state.preferredBackend)
                    val peakCpu = snap.cpuCores.maxOfOrNull { it.currentMhz } ?: 0
                    val gpuMhz = snap.gpu?.currentMhz ?: 0

                    _uiState.update { current ->
                        current.copy(
                            snapshot = snap,
                            cpuPeakHistoryMhz = (current.cpuPeakHistoryMhz + peakCpu).takeLast(40),
                            gpuHistoryMhz = (current.gpuHistoryMhz + gpuMhz).takeLast(40)
                        )
                    }
                }
                delay(_uiState.value.intervalMs)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        pollingJob?.cancel()
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        Shizuku.removeBinderReceivedListener(shizukuBinderListener)
        repository.cleanup()
    }

    companion object {
        private const val SHIZUKU_REQ_CODE = 1001
    }
}
