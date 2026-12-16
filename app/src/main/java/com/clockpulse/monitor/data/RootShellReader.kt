package com.clockpulse.monitor.data

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter

/**
 * Persistent `su` shell session for ultra-low-overhead polling of /sys nodes.
 */
class RootShellReader {
    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null

    @Synchronized
    fun isRootAvailable(): Boolean {
        return try {
            ensureSession()
            val out = execCommand("id -u")
            out.trim() == "0"
        } catch (_: Exception) {
            close()
            false
        }
    }

    @Synchronized
    fun readTelemetry(): String? {
        return try {
            ensureSession()
            val script = buildString {
                append("echo '---CPUS---'; ")
                append("for d in /sys/devices/system/cpu/cpu[0-9]*; do ")
                append("c=${'$'}{d##*cpu}; ")
                append("on=1; [ -f "${'$'}d/online" ] && on=$(cat "${'$'}d/online" 2>/dev/null || echo 1); ")
                append("cur=$(cat "${'$'}d/cpufreq/scaling_cur_freq" 2>/dev/null || echo 0); ")
                append("min=$(cat "${'$'}d/cpufreq/cpuinfo_min_freq" 2>/dev/null || echo 0); ")
                append("max=$(cat "${'$'}d/cpufreq/cpuinfo_max_freq" 2>/dev/null || echo 0); ")
                append("gov=$(cat "${'$'}d/cpufreq/scaling_governor" 2>/dev/null || echo unknown); ")
                append("echo "${'$'}c|${'$'}on|${'$'}cur|${'$'}min|${'$'}max|${'$'}gov"; ")
                append("done; ")
                append("echo '---GPU---'; ")
                append("if [ -r /sys/class/kgsl/kgsl-3d0/gpuclk ]; then ")
                append("echo "Adreno (KGSL)|$(cat /sys/class/kgsl/kgsl-3d0/gpuclk 2>/dev/null)|$(cat /sys/class/kgsl/kgsl-3d0/max_gpuclk 2>/dev/null || echo 0)|$(cat /sys/class/kgsl/kgsl-3d0/min_gpuclk 2>/dev/null || echo 0)|$(cat /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage 2>/dev/null || echo '')|/sys/class/kgsl/kgsl-3d0/gpuclk"; ")
                append("else ")
                append("for g in /sys/class/devfreq/*gpu* /sys/class/devfreq/*mali*; do ")
                append("[ -r "${'$'}g/cur_freq" ] && echo "GPU (${'$'}{g##*/})|$(cat "${'$'}g/cur_freq" 2>/dev/null)|$(cat "${'$'}g/max_freq" 2>/dev/null || echo 0)|$(cat "${'$'}g/min_freq" 2>/dev/null || echo 0)|$(cat "${'$'}g/load" 2>/dev/null || echo '')|${'$'}g/cur_freq" && break; ")
                append("done; ")
                append("fi")
            }
            execCommand(script)
        } catch (_: Exception) {
            close()
            null
        }
    }

    private fun ensureSession() {
        val p = process
        if (p != null && p.isAlive) return
        val newProc = Runtime.getRuntime().exec(arrayOf("su"))
        process = newProc
        writer = BufferedWriter(OutputStreamWriter(newProc.outputStream))
        reader = BufferedReader(InputStreamReader(newProc.inputStream))
    }

    private fun execCommand(cmd: String): String {
        val w = writer ?: throw IllegalStateException("No root writer")
        val r = reader ?: throw IllegalStateException("No root reader")
        val marker = "__END_CLOCKPULSE__"
        w.write("$cmd; echo $marker
")
        w.flush()

        val sb = StringBuilder()
        while (true) {
            val line = r.readLine() ?: break
            if (line.trim() == marker) break
            sb.append(line).append('
')
        }
        return sb.toString()
    }

    @Synchronized
    fun close() {
        try {
            writer?.write("exit
")
            writer?.flush()
        } catch (_: Exception) {
        }
        try { process?.destroy() } catch (_: Exception) {}
        process = null
        writer = null
        reader = null
    }
}
