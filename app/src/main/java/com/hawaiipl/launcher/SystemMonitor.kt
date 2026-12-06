package com.hawaiipl.launcher

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import java.io.File
import java.util.Locale

data class SystemStats(
    val batterySummary: String,
    val thermalStatus: String,
    val ramSummary: String,
    val storageSummary: String,
    val cpuUsageSummary: String,
    val cpuCoresSummary: String
)

object SystemMonitor {

    private var prevCpuTotal: Long = -1L
    private var prevCpuIdle: Long = -1L
    private val cpuDirRegex = Regex("^cpu(\\d+)$")

    fun resetCpuSample() {
        prevCpuTotal = -1L
        prevCpuIdle = -1L
    }

    fun readStats(context: Context): SystemStats {
        return SystemStats(
            batterySummary = readBattery(context),
            thermalStatus = readThermalStatus(context),
            ramSummary = readRam(),
            storageSummary = readStorage(),
            cpuUsageSummary = readAggregateCpu(),
            cpuCoresSummary = readPerCoreFrequencies()
        )
    }

    fun formatThermalCode(status: Int): String {
        return when (status) {
            PowerManager.THERMAL_STATUS_NONE -> "NONE (Normal)"
            PowerManager.THERMAL_STATUS_LIGHT -> "LIGHT"
            PowerManager.THERMAL_STATUS_MODERATE -> "MODERATE"
            PowerManager.THERMAL_STATUS_SEVERE -> "SEVERE"
            PowerManager.THERMAL_STATUS_CRITICAL -> "CRITICAL"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "EMERGENCY"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "SHUTDOWN"
            else -> "UNKNOWN ($status)"
        }
    }

    private fun readBattery(context: Context): String {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return "Unavailable"

        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = if (level >= 0) (level * 100) / scale else -1

        val status = when (intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
            else -> "Unknown"
        }

        val plugged = when (intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> "Battery"
        }

        val health = when (intent.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Unknown"
        }

        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val tempStr = if (tempTenths != Int.MIN_VALUE) {
            String.format(Locale.US, "%.1f °C", tempTenths / 10.0)
        } else {
            "N/A"
        }

        val voltageMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
        val voltStr = if (voltageMv > 0) String.format(Locale.US, "%.2f V", voltageMv / 1000.0) else "N/A"

        return buildString {
            append("Level: ").append(if (pct >= 0) "$pct%" else "N/A").append(" ($status, $plugged)\n")
            append("Battery temp: ").append(tempStr).append(" | Health: ").append(health).append(" | ").append(voltStr)
        }
    }

    private fun readThermalStatus(context: Context): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return "Requires Android 10+"
        }
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return "Unavailable"
        return formatThermalCode(pm.currentThermalStatus)
    }

    private fun readRam(): String {
        return try {
            var totalKb = -1L
            var availKb = -1L
            var freeKb = 0L
            var buffersKb = 0L
            var cachedKb = 0L

            File("/proc/meminfo").forEachLine { line ->
                when {
                    line.startsWith("MemTotal:") -> totalKb = parseMeminfoKb(line)
                    line.startsWith("MemAvailable:") -> availKb = parseMeminfoKb(line)
                    line.startsWith("MemFree:") -> freeKb = parseMeminfoKb(line)
                    line.startsWith("Buffers:") -> buffersKb = parseMeminfoKb(line)
                    line.startsWith("Cached:") -> cachedKb = parseMeminfoKb(line)
                }
            }

            if (totalKb <= 0L) return "Unavailable"
            if (availKb < 0L) availKb = freeKb + buffersKb + cachedKb
            val usedKb = (totalKb - availKb).coerceAtLeast(0L)
            val usedPct = (usedKb * 100.0) / totalKb

            String.format(
                Locale.US,
                "Used: %.0f MB / %.0f MB (%.0f%%)\nAvailable: %.0f MB",
                usedKb / 1024.0,
                totalKb / 1024.0,
                usedPct,
                availKb / 1024.0
            )
        } catch (_: Exception) {
            "Unavailable"
        }
    }

    private fun parseMeminfoKb(line: String): Long {
        val parts = line.trim().split(Regex("\\s+"))
        return parts.getOrNull(1)?.toLongOrNull() ?: -1L
    }

    private fun readStorage(): String {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val totalBytes = stat.totalBytes
            val freeBytes = stat.availableBytes
            val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
            val usedPct = if (totalBytes > 0L) (usedBytes * 100.0) / totalBytes else 0.0
            val gb = 1024.0 * 1024.0 * 1024.0
            String.format(
                Locale.US,
                "Used: %.2f GB / %.2f GB (%.0f%%)\nFree: %.2f GB",
                usedBytes / gb,
                totalBytes / gb,
                usedPct,
                freeBytes / gb
            )
        } catch (_: Exception) {
            "Unavailable"
        }
    }

    private fun readAggregateCpu(): String {
        return try {
            val firstLine = File("/proc/stat").useLines { it.firstOrNull() } ?: return "Unavailable"
            if (!firstLine.startsWith("cpu ")) return "Unavailable"
            val nums = firstLine.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
            if (nums.size < 4) return "Unavailable"

            val idle = nums[3] + (nums.getOrNull(4) ?: 0L)
            val total = nums.sum()

            val result = if (prevCpuTotal >= 0L && total > prevCpuTotal) {
                val deltaTotal = total - prevCpuTotal
                val deltaIdle = (idle - prevCpuIdle).coerceAtLeast(0L)
                val busyPct = ((deltaTotal - deltaIdle).coerceAtLeast(0L) * 100.0) / deltaTotal
                String.format(Locale.US, "Busy: %.1f%%", busyPct)
            } else {
                "Sampling… (updates on next tick)"
            }

            prevCpuTotal = total
            prevCpuIdle = idle
            result
        } catch (_: Exception) {
            "Unavailable"
        }
    }

    private fun readPerCoreFrequencies(): String {
        val cpuRoot = File("/sys/devices/system/cpu")
        val coreIndices = try {
            cpuRoot.listFiles()
                ?.mapNotNull { dir ->
                    val match = cpuDirRegex.matchEntire(dir.name)
                    if (dir.isDirectory && match != null) match.groupValues[1].toIntOrNull() else null
                }
                ?.sorted()
                ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        val indices = if (coreIndices.isNotEmpty()) {
            coreIndices
        } else {
            (0 until Runtime.getRuntime().availableProcessors()).toList()
        }

        if (indices.isEmpty()) return "N/A"

        val lines = indices.map { idx ->
            val curKhz = readSysLong("/sys/devices/system/cpu/cpu$idx/cpufreq/scaling_cur_freq")
            val maxKhz = readSysLong("/sys/devices/system/cpu/cpu$idx/cpufreq/cpuinfo_max_freq")
            when {
                curKhz != null && maxKhz != null ->
                    String.format(Locale.US, "cpu%-2d %4d / %4d MHz", idx, curKhz / 1000L, maxKhz / 1000L)
                curKhz != null ->
                    String.format(Locale.US, "cpu%-2d %4d MHz", idx, curKhz / 1000L)
                else ->
                    String.format(Locale.US, "cpu%-2d N/A", idx)
            }
        }
        return lines.joinToString("\n")
    }

    private fun readSysLong(path: String): Long? {
        return try {
            File(path).readText().trim().toLongOrNull()
        } catch (_: Exception) {
            null
        }
    }
}
