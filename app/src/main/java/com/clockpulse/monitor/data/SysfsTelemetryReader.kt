package com.clockpulse.monitor.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Reads CPU and GPU sysfs nodes directly.
 * Designed to run inside:
 *  1) Shizuku UserService (privileged uid 2000 / uid 0)
 *  2) Or as a fallback in unprivileged app process (when SELinux permits).
 */
object SysfsTelemetryReader {

    private var cachedGpuCurPath: String? = null
    private var cachedGpuMaxPath: String? = null
    private var cachedGpuMinPath: String? = null
    private var cachedGpuLoadPath: String? = null
    private var cachedGpuVendor: String = "Unknown GPU"

    fun discoverGpuPaths(): String {
        // 1. Qualcomm Adreno (KGSL)
        val kgslCur = File("/sys/class/kgsl/kgsl-3d0/gpuclk")
        if (kgslCur.exists() && kgslCur.canRead()) {
            cachedGpuCurPath = kgslCur.absolutePath
            cachedGpuMaxPath = firstExisting(
                "/sys/class/kgsl/kgsl-3d0/max_gpuclk",
                "/sys/class/kgsl/kgsl-3d0/devfreq/max_freq"
            )
            cachedGpuMinPath = firstExisting(
                "/sys/class/kgsl/kgsl-3d0/min_gpuclk",
                "/sys/class/kgsl/kgsl-3d0/devfreq/min_freq"
            )
            cachedGpuLoadPath = firstExisting("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage")
            cachedGpuVendor = "Adreno (KGSL)"
            return cachedGpuCurPath!!
        }

        // 2. Generic devfreq GPU nodes (ARM Mali, Exynos, Tensor, MediaTek)
        val devfreqDir = File("/sys/class/devfreq")
        if (devfreqDir.exists() && devfreqDir.isDirectory) {
            val candidates = devfreqDir.listFiles()?.filter { dir ->
                val name = dir.name.lowercase()
                name.contains("gpu") || name.contains("mali") || name.contains("kgsl") || name.contains("pvrsrvkm")
            }.orEmpty()

            for (dir in candidates) {
                val cur = File(dir, "cur_freq")
                if (cur.exists() && cur.canRead()) {
                    cachedGpuCurPath = cur.absolutePath
                    cachedGpuMaxPath = firstExisting(File(dir, "max_freq").absolutePath)
                    cachedGpuMinPath = firstExisting(File(dir, "min_freq").absolutePath)
                    cachedGpuLoadPath = firstExisting(
                        File(dir, "load").absolutePath,
                        File(dir, "utilization").absolutePath
                    )
                    cachedGpuVendor = when {
                        dir.name.contains("mali", ignoreCase = true) -> "ARM Mali"
                        dir.name.contains("kgsl", ignoreCase = true) -> "Adreno (Devfreq)"
                        else -> "GPU (${dir.name})"
                    }
                    return cachedGpuCurPath!!
                }
            }
        }

        // 3. MediaTek GED / Mali misc fallback
        val mtkPaths = listOf(
            "/sys/kernel/ged/hal/current_freqency",
            "/proc/gpufreq/gpufreq_opp_dump",
            "/sys/class/misc/mali0/device/clock"
        )
        for (path in mtkPaths) {
            val f = File(path)
            if (f.exists() && f.canRead()) {
                cachedGpuCurPath = f.absolutePath
                cachedGpuVendor = "Mali / MediaTek"
                return cachedGpuCurPath!!
            }
        }

        return ""
    }

    fun readTelemetryJson(): String {
        if (cachedGpuCurPath == null) {
            discoverGpuPaths()
        }

        val root = JSONObject()
        val cpuArray = JSONArray()

        val cpuCount = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        for (i in 0 until cpuCount) {
            val base = "/sys/devices/system/cpu/cpu$i"
            val online = if (i == 0) true else readLong("$base/online", 1L) == 1L
            val cur = if (online) {
                readLong("$base/cpufreq/scaling_cur_freq", readLong("$base/cpufreq/cpuinfo_cur_freq", 0L))
            } else 0L
            val min = readLong("$base/cpufreq/cpuinfo_min_freq", readLong("$base/cpufreq/scaling_min_freq", 0L))
            val max = readLong("$base/cpufreq/cpuinfo_max_freq", readLong("$base/cpufreq/scaling_max_freq", 0L))
            val gov = readText("$base/cpufreq/scaling_governor", "unknown")

            val coreObj = JSONObject().apply {
                put("core", i)
                put("cur", cur)
                put("min", min)
                put("max", max)
                put("gov", gov)
                put("online", online)
            }
            cpuArray.put(coreObj)
        }
        root.put("cpus", cpuArray)

        val gpuCurPath = cachedGpuCurPath
        if (!gpuCurPath.isNullOrEmpty()) {
            val gpuCur = readLong(gpuCurPath, 0L)
            val gpuMax = cachedGpuMaxPath?.let { readLong(it, 0L) } ?: 0L
            val gpuMin = cachedGpuMinPath?.let { readLong(it, 0L) } ?: 0L
            val gpuLoad = cachedGpuLoadPath?.let { parsePercent(readText(it, "")) }

            val gpuObj = JSONObject().apply {
                put("vendor", cachedGpuVendor)
                put("cur", gpuCur)
                put("max", gpuMax)
                put("min", gpuMin)
                put("path", gpuCurPath)
                if (gpuLoad != null) put("load", gpuLoad)
            }
            root.put("gpu", gpuObj)
        }

        val temp = readSocTemp()
        if (temp != null) {
            root.put("temp", temp.toDouble())
        }

        return root.toString()
    }

    private fun readSocTemp(): Float? {
        val thermalDir = File("/sys/class/thermal")
        val zones = thermalDir.listFiles { f -> f.name.startsWith("thermal_zone") } ?: return null
        for (zone in zones.sortedBy { it.name }) {
            val type = readText("${zone.absolutePath}/type", "").lowercase()
            if (type.contains("cpu") || type.contains("soc") || type.contains("tsens") || type.contains("ap")) {
                val raw = readLong("${zone.absolutePath}/temp", -1L)
                if (raw > 0) {
                    return if (raw > 1000) raw / 1000f else raw.toFloat()
                }
            }
        }
        return null
    }

    private fun firstExisting(vararg paths: String): String? {
        return paths.firstOrNull { path ->
            val f = File(path)
            f.exists() && f.canRead()
        }
    }

    private fun readLong(path: String, default: Long): Long {
        return try {
            File(path).readText().trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull() ?: default
        } catch (_: Exception) {
            default
        }
    }

    private fun readText(path: String, default: String): String {
        return try {
            File(path).readText().trim().ifEmpty { default }
        } catch (_: Exception) {
            default
        }
    }

    private fun parsePercent(raw: String): Int? {
        val match = Regex("(\\d+)").find(raw) ?: return null
        return match.groupValues[1].toIntOrNull()?.coerceIn(0, 100)
    }
}
