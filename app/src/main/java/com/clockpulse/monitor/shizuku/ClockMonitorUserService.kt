package com.clockpulse.monitor.shizuku

import com.clockpulse.monitor.IClockMonitorService
import com.clockpulse.monitor.data.SysfsTelemetryReader
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's privileged process (uid 2000 ADB or uid 0 Root).
 * Keeps file reads fast without spawning shell sub-processes on every tick.
 */
class ClockMonitorUserService : IClockMonitorService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun readTelemetryJson(): String {
        return SysfsTelemetryReader.readTelemetryJson()
    }

    override fun detectGpuPaths(): String {
        return SysfsTelemetryReader.discoverGpuPaths()
    }
}
