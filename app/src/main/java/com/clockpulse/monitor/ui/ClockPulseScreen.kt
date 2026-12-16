package com.clockpulse.monitor.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.clockpulse.monitor.model.ActiveMode
import com.clockpulse.monitor.model.CpuCoreInfo
import com.clockpulse.monitor.model.GpuInfo
import com.clockpulse.monitor.model.PrivilegeBackend

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClockPulseScreen(
    state: ClockUiState,
    onSelectBackend: (PrivilegeBackend) -> Unit,
    onRequestShizuku: () -> Unit,
    onRetryRoot: () -> Unit,
    onSelectInterval: (Long) -> Unit,
    onTogglePause: () -> Unit,
    onToggleKeepScreenOn: () -> Unit
) {
    val snap = state.snapshot

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("ClockPulse", fontWeight = FontWeight.Bold)
                        Text(
                            text = snap.activeMode.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = when (snap.activeMode) {
                                ActiveMode.ROOT, ActiveMode.SHIZUKU -> Color(0xFF34D399)
                                ActiveMode.UNPRIVILEGED -> Color(0xFFFBBF24)
                                ActiveMode.PERMISSION_REQUIRED -> Color(0xFFF87171)
                            }
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onTogglePause) {
                        Icon(
                            imageVector = if (state.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                            contentDescription = if (state.isPaused) "Resume" else "Pause"
                        )
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 12.dp)
        ) {
            item {
                BackendControlCard(
                    selectedBackend = state.preferredBackend,
                    intervalMs = state.intervalMs,
                    keepScreenOn = state.keepScreenOn,
                    errorMessage = snap.errorMessage,
                    onSelectBackend = onSelectBackend,
                    onRequestShizuku = onRequestShizuku,
                    onRetryRoot = onRetryRoot,
                    onSelectInterval = onSelectInterval,
                    onToggleKeepScreenOn = onToggleKeepScreenOn
                )
            }

            item {
                GpuCard(
                    gpu = snap.gpu,
                    historyMhz = state.gpuHistoryMhz,
                    socTempC = snap.socTemperatureC
                )
            }

            item {
                CpuSummaryCard(
                    cores = snap.cpuCores,
                    peakHistoryMhz = state.cpuPeakHistoryMhz
                )
            }

            items(snap.cpuCores, key = { it.coreIndex }) { core ->
                CpuCoreRow(core)
            }
        }
    }
}

@Composable
private fun BackendControlCard(
    selectedBackend: PrivilegeBackend,
    intervalMs: Long,
    keepScreenOn: Boolean,
    errorMessage: String?,
    onSelectBackend: (PrivilegeBackend) -> Unit,
    onRequestShizuku: () -> Unit,
    onRetryRoot: () -> Unit,
    onSelectInterval: (Long) -> Unit,
    onToggleKeepScreenOn: () -> Unit
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Privilege Backend", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                PrivilegeBackend.entries.forEach { backend ->
                    FilterChip(
                        selected = selectedBackend == backend,
                        onClick = { onSelectBackend(backend) },
                        label = { Text(backend.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onRequestShizuku) {
                    Text("Grant Shizuku")
                }
                OutlinedButton(onClick = onRetryRoot) {
                    Text("Test Root")
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Poll Rate", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(250L, 500L, 1000L, 2000L).forEach { ms ->
                        FilterChip(
                            selected = intervalMs == ms,
                            onClick = { onSelectInterval(ms) },
                            label = { Text("${ms}ms", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Keep Screen On", style = MaterialTheme.typography.labelMedium)
                Switch(checked = keepScreenOn, onCheckedChange = { onToggleKeepScreenOn() })
            }
        }
    }
}

@Composable
private fun GpuCard(
    gpu: GpuInfo?,
    historyMhz: List<Int>,
    socTempC: Float?
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("GPU", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = gpu?.vendorHint ?: "Not detected",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (gpu != null && gpu.currentMhz > 0) "${gpu.currentMhz} MHz" else "— MHz",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFF38BDF8)
                    )
                    val loadText = gpu?.loadPercent?.let { "Load $it%" } ?: ""
                    val tempText = socTempC?.let { " • ${String.format("%.1f", it)}°C" } ?: ""
                    if (loadText.isNotEmpty() || tempText.isNotEmpty()) {
                        Text(
                            text = "$loadText$tempText".trimStart(' ', '•'),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { gpu?.utilizationRatio ?: 0f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = Color(0xFF38BDF8)
            )

            if (historyMhz.size >= 2) {
                SparklineChart(
                    values = historyMhz,
                    maxValue = (gpu?.maxMhz ?: 1000).coerceAtLeast(100),
                    lineColor = Color(0xFF38BDF8),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                )
            }

            if (gpu != null && gpu.sysfsPath.isNotBlank()) {
                Text(
                    text = gpu.sysfsPath,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CpuSummaryCard(
    cores: List<CpuCoreInfo>,
    peakHistoryMhz: List<Int>
) {
    val peakCore = cores.filter { it.isOnline }.maxByOrNull { it.currentMhz }
    val globalMax = cores.maxOfOrNull { it.maxMhz }?.coerceAtLeast(1000) ?: 3000

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("CPU Cores (${cores.count { it.isOnline }}/${cores.size} online)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = if (peakCore != null) "Peak ${peakCore.currentMhz} MHz" else "— MHz",
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFA78BFA)
                )
            }

            if (peakHistoryMhz.size >= 2) {
                SparklineChart(
                    values = peakHistoryMhz,
                    maxValue = globalMax,
                    lineColor = Color(0xFFA78BFA),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                )
            }
        }
    }
}

@Composable
private fun CpuCoreRow(core: CpuCoreInfo) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (core.isOnline) Color(0xFF34D399) else Color(0xFF64748B))
                    )
                    Text("CPU ${core.coreIndex}", fontWeight = FontWeight.SemiBold)
                    Text(
                        text = core.governor,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Text(
                    text = if (core.isOnline) "${core.currentMhz} / ${core.maxMhz} MHz" else "OFFLINE",
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold
                )
            }

            LinearProgressIndicator(
                progress = { core.utilizationRatio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = if (core.utilizationRatio > 0.85f) Color(0xFFF87171) else Color(0xFFA78BFA)
            )
        }
    }
}

@Composable
private fun SparklineChart(
    values: List<Int>,
    maxValue: Int,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (values.size < 2) return@Canvas
        val maxVal = maxValue.coerceAtLeast(1).toFloat()
        val stepX = size.width / (values.size - 1).coerceAtLeast(1)
        val path = Path()

        values.forEachIndexed { index, v ->
            val x = index * stepX
            val y = size.height - ((v.toFloat() / maxVal).coerceIn(0f, 1f) * size.height)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }

        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 3.5f, cap = StrokeCap.Round)
        )
    }
}
