package com.clockpulse.monitor.data

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.clockpulse.monitor.BuildConfig
import com.clockpulse.monitor.IClockMonitorService
import com.clockpulse.monitor.model.ActiveMode
import com.clockpulse.monitor.model.CpuCoreInfo
import com.clockpulse.monitor.model.GpuInfo
import com.clockpulse.monitor.model.HardwareSnapshot
import com.clockpulse.monitor.model.PrivilegeBackend
import com.clockpulse.monitor.shizuku.ClockMonitorUserService
import org.json.JSONObject
import rikka.shizuku.Shizuku

class TelemetryRepository(private val context: Context) {

    private val rootShell = RootShellReader()
    private var shizukuService: IClockMonitorService? = null
    private var isShizukuBound = false
    private var rootChecked = false
    private var rootAvailable = false

    private val userServiceArgs = Shizuku.UserServiceArgs(
        ComponentName(context.packageName, ClockMonitorUserService::class.java.name)
    )
        .daemon(false)
        .processNameSuffix("clock_service")
        .debuggable(BuildConfig.DEBUG)
        .version(BuildConfig.VERSION_CODE)

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            shizukuService = IClockMonitorService.Stub.asInterface(service)
            isShizukuBound = true
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            shizukuService = null
            isShizukuBound = false
        }
    }

    fun bindShizukuIfPermitted(): Boolean {
        if (!Shizuku.pingBinder()) return false
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) return false
        if (!isShizukuBound) {
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
        }
        return true
    }

    fun requestShizukuPermission(requestCode: Int) {
        if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            Shizuku.requestPermission(requestCode)
        }
    }

    fun isShizukuRunning(): Boolean = Shizuku.pingBinder()

    fun hasShizukuPermission(): Boolean {
        return try {
            Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }
    }

    fun recheckRoot(): Boolean {
        rootChecked = true
        rootAvailable = rootShell.isRootAvailable()
        return rootAvailable
    }

    fun fetchSnapshot(preferred: PrivilegeBackend): HardwareSnapshot {
        return when (preferred) {
            PrivilegeBackend.ROOT -> fetchViaRoot() ?: HardwareSnapshot(
                activeMode = ActiveMode.PERMISSION_REQUIRED,
                errorMessage = "Root (su) access denied or unavailable."
            )
            PrivilegeBackend.SHIZUKU -> fetchViaShizuku() ?: HardwareSnapshot(
                activeMode = ActiveMode.PERMISSION_REQUIRED,
                errorMessage = "Shizuku is not running or permission not granted."
            )
            PrivilegeBackend.UNPRIVILEGED -> fetchDirect()
            PrivilegeBackend.AUTO -> {
                fetchViaShizuku()
                    ?: fetchViaRootIfCheckedOrProbe()
                    ?: fetchDirect()
            }
        }
    }

    private fun fetchViaRootIfCheckedOrProbe(): HardwareSnapshot? {
        if (!rootChecked) {
            recheckRoot()
        }
        return if (rootAvailable) fetchViaRoot() else null
    }

    private fun fetchViaShizuku(): HardwareSnapshot? {
        if (!hasShizukuPermission()) return null
        bindShizukuIfPermitted()
        val svc = shizukuService ?: return null
        return try {
            val json = svc.readTelemetryJson()
            parseJsonSnapshot(json, ActiveMode.SHIZUKU)
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchViaRoot(): HardwareSnapshot? {
        val raw = rootShell.readTelemetry() ?: return null
        return parseRootShellOutput(raw)
    }

    private fun fetchDirect(): HardwareSnapshot {
        val json = SysfsTelemetryReader.readTelemetryJson()
        val snap = parseJsonSnapshot(json, ActiveMode.UNPRIVILEGED)
        val hasReadableCpu = snap.cpuCores.any { it.currentFreqKhz > 0 }
        return if (!hasReadableCpu && snap.gpu == null) {
            snap.copy(
                activeMode = ActiveMode.PERMISSION_REQUIRED,
                errorMessage = "SELinux blocks direct sysfs reads. Grant Shizuku or Root access."
            )
        } else {
            snap
        }
    }

    private fun parseJsonSnapshot(jsonStr: String, mode: ActiveMode): HardwareSnapshot {
        val root = JSONObject(jsonStr)
        val cpus = mutableListOf<CpuCoreInfo>()
        val cpuArr = root.optJSONArray("cpus")
        if (cpuArr != null) {
            for (i in 0 until cpuArr.length()) {
                val obj = cpuArr.getJSONObject(i)
                cpus.add(
                    CpuCoreInfo(
                        coreIndex = obj.getInt("core"),
                        currentFreqKhz = obj.optLong("cur", 0L),
                        minFreqKhz = obj.optLong("min", 0L),
                        maxFreqKhz = obj.optLong("max", 0L),
                        governor = obj.optString("gov", "unknown"),
                        isOnline = obj.optBoolean("online", true)
                    )
                )
            }
        }

        val gpuObj = root.optJSONObject("gpu")
        val gpu = gpuObj?.let {
            GpuInfo(
                vendorHint = it.optString("vendor", "GPU"),
                currentFreqHz = it.optLong("cur", 0L),
                maxFreqHz = it.optLong("max", 0L),
                minFreqHz = it.optLong("min", 0L),
                loadPercent = if (it.has("load")) it.optInt("load") else null,
                sysfsPath = it.optString("path", "")
            )
        }

        val temp = if (root.has("temp")) root.optDouble("temp").toFloat() else null
        return HardwareSnapshot(
            cpuCores = cpus.sortedBy { it.coreIndex },
            gpu = gpu,
            socTemperatureC = temp,
            activeMode = mode
        )
    }

    private fun parseRootShellOutput(raw: String): HardwareSnapshot {
        val cpus = mutableListOf<CpuCoreInfo>()
        var gpu: GpuInfo? = null
        var section = ""

        for (line in raw.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            when (trimmed) {
                "---CPUS---" -> { section = "CPUS"; continue }
                "---GPU---" -> { section = "GPU"; continue }
            }
            if (section == "CPUS") {
                val parts = trimmed.split("|")
                if (parts.size >= 6) {
                    val idx = parts[0].toIntOrNull() ?: continue
                    val on = parts[1].toIntOrNull() == 1
                    val cur = parts[2].toLongOrNull() ?: 0L
                    val min = parts[3].toLongOrNull() ?: 0L
                    val max = parts[4].toLongOrNull() ?: 0L
                    val gov = parts[5]
                    cpus.add(CpuCoreInfo(idx, cur, min, max, gov, on))
                }
            } else if (section == "GPU") {
                val parts = trimmed.split("|")
                if (parts.size >= 6) {
                    val loadMatch = Regex("(\\d+)").find(parts[4])
                    gpu = GpuInfo(
                        vendorHint = parts[0],
                        currentFreqHz = parts[1].toLongOrNull() ?: 0L,
                        maxFreqHz = parts[2].toLongOrNull() ?: 0L,
                        minFreqHz = parts[3].toLongOrNull() ?: 0L,
                        loadPercent = loadMatch?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0, 100),
                        sysfsPath = parts[5]
                    )
                }
            }
        }
        return HardwareSnapshot(
            cpuCores = cpus.sortedBy { it.coreIndex },
            gpu = gpu,
            activeMode = ActiveMode.ROOT
        )
    }

    fun cleanup() {
        try {
            if (isShizukuBound) {
                Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
                isShizukuBound = false
            }
        } catch (_: Exception) {
        }
        rootShell.close()
    }
}
