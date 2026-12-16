package com.clockpulse.monitor.model

enum class PrivilegeBackend(val label: String) {
    AUTO("Auto"),
    SHIZUKU("Shizuku"),
    ROOT("Root (su)"),
    UNPRIVILEGED("Direct Sysfs")
}

enum class ActiveMode(val label: String) {
    ROOT("Root Active"),
    SHIZUKU("Shizuku Active"),
    UNPRIVILEGED("Limited (No Root/Shizuku)"),
    PERMISSION_REQUIRED("Permission Required")
}

data class CpuCoreInfo(
    val coreIndex: Int,
    val currentFreqKhz: Long,
    val minFreqKhz: Long,
    val maxFreqKhz: Long,
    val governor: String,
    val isOnline: Boolean
) {
    val currentMhz: Int get() = (currentFreqKhz / 1000L).toInt()
    val maxMhz: Int get() = (maxFreqKhz / 1000L).toInt()
    val minMhz: Int get() = (minFreqKhz / 1000L).toInt()
    val utilizationRatio: Float
        get() = if (maxFreqKhz > 0 && isOnline) {
            (currentFreqKhz.toFloat() / maxFreqKhz.toFloat()).coerceIn(0f, 1f)
        } else 0f
}

data class GpuInfo(
    val vendorHint: String,
    val currentFreqHz: Long,
    val maxFreqHz: Long,
    val minFreqHz: Long,
    val loadPercent: Int?,
    val sysfsPath: String
) {
    val currentMhz: Int get() = normalizeToMhz(currentFreqHz)
    val maxMhz: Int get() = normalizeToMhz(maxFreqHz)
    val minMhz: Int get() = normalizeToMhz(minFreqHz)

    val utilizationRatio: Float
        get() = if (maxMhz > 0) {
            (currentMhz.toFloat() / maxMhz.toFloat()).coerceIn(0f, 1f)
        } else 0f

    private fun normalizeToMhz(raw: Long): Int {
        if (raw <= 0L) return 0
        return when {
            raw >= 10_000_000L -> (raw / 1_000_000L).toInt() // Hz -> MHz
            raw >= 10_000L -> (raw / 1_000L).toInt()         // kHz -> MHz
            else -> raw.toInt()                               // already MHz
        }
    }
}

data class HardwareSnapshot(
    val cpuCores: List<CpuCoreInfo> = emptyList(),
    val gpu: GpuInfo? = null,
    val socTemperatureC: Float? = null,
    val timestampMs: Long = System.currentTimeMillis(),
    val activeMode: ActiveMode = ActiveMode.PERMISSION_REQUIRED,
    val errorMessage: String? = null
)
