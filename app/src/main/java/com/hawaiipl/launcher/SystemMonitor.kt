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

data class BasicSystemStats(
    val batterySummary: String,
    val thermalStatus: String,
    val ramSummary: String,
    val storageSummary: String,
    val cpuUsageSummary: String
)

data class ShizukuSystemStats(
    val available: Boolean,
    val cpuCoresText: String,
    val thermalZonesText: String
)

object SystemMonitor {

    private var prevCpuTotal: Long = -1L
    private var prevCpuIdle: Long = -1L

    private const val SHIZUKU_MONITOR_SCRIPT =
        "echo '===CPU==='\n" +
        "for d in /sys/devices/system/cpu/cpu[0-9]*; do\n" +
        "  c=\$(basename \"\$d\")\n" +
        "  cur=\$(cat \"\$d/cpufreq/scaling_cur_freq\" 2>/dev/null)\n" +
        "  max=\$(cat \"\$d/cpufreq/cpuinfo_max_freq\" 2>/dev/null)\n" +
        "  gov=\$(cat \"\$d/cpufreq/scaling_governor\" 2>/dev/null)\n" +
        "  [ -n \"\$cur\$max\$gov\" ] && echo \"\$c|\$cur|\$max|\$gov\"\n" +
        "done\n" +
        "echo '===THERMAL==='\n" +
        "for z in /sys/class/thermal/thermal_zone*; do\n" +
        "  t=\$(cat \"\$z/type\" 2>/dev/null)\n" +
        "  v=\$(cat \"\$z/temp\" 2>/dev/null)\n" +
        "  [ -n \"\$t\" ] && [ -n \"\$v\" ] && echo \"\$t|\$v\"\n" +
        "done\n"

    fun resetCpuSample() {
        prevCpuTotal = -1L
        prevCpuIdle = -1L
    }

    fun readBasicStats(context: Context): BasicSystemStats {
        return BasicSystemStats(
            batterySummary = readBattery(context),
            thermalStatus = readThermalStatus(context),
            ramSummary = readRam(),
            storageSummary = readStorage(),
            cpuUsageSummary = readAggregateCpu()
        )
    }

    fun readShizukuStats(): ShizukuSystemStats {
        if (!GameBooster.hasPermission()) {
            val msg = "Shizuku not available"
            return ShizukuSystemStats(
                available = false,
                cpuCoresText = msg,
                thermalZonesText = msg
            )
        }

        val raw = GameBooster.runShellOutput(SHIZUKU_MONITOR_SCRIPT, timeoutSeconds = 3L)
            ?: return ShizukuSystemStats(
                available = false,
                cpuCoresText = "Shizuku not available",
                thermalZonesText = "Shizuku not available"
            )

        val cpuLines = mutableListOf<String>()
        val thermalLines = mutableListOf<String>()
        var section = ""

        for (line in raw.lineSequence()) {
            val trimmed = line.trim()
            when {
                trimmed == "===CPU===" -> section = "CPU"
                trimmed == "===THERMAL===" -> section = "THERMAL"
                trimmed.isEmpty() -> continue
                section == "CPU" -> formatCpuLine(trimmed)?.let { cpuLines.add(it) }
                section == "THERMAL" -> formatThermalLine(trimmed)?.let { thermalLines.add(it) }
            }
        }

        return ShizukuSystemStats(
            available = true,
            cpuCoresText = if (cpuLines.isEmpty()) "No per-core cpufreq entries found" else cpuLines.joinToString("\n"),
            thermalZonesText = if (thermalLines.isEmpty()) "No readable thermal zones found" else thermalLines.joinToString("\n")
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
            append("Health: ").append(health).append(" | Temp: ").append(tempStr).append(" | ").append(voltStr)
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
            "Unavailable (restricted by Android)"
        }
    }

    private fun formatCpuLine(raw: String): String? {
        val parts = raw.split("|")
        if (parts.size < 4) return null
        val core = parts[0].trim()
        val curMhz = parts[1].trim().toLongOrNull()?.let { "${it / 1000} MHz" } ?: "offline"
        val maxMhz = parts[2].trim().toLongOrNull()?.let { "${it / 1000} MHz" } ?: "?"
        val gov = parts[3].trim().ifEmpty { "?" }
        return String.format(Locale.US, "%-5s %8s / %-8s [%s]", core, curMhz, maxMhz, gov)
    }

    private fun formatThermalLine(raw: String): String? {
        val parts = raw.split("|")
        if (parts.size < 2) return null
        val name = parts[0].trim()
        val rawVal = parts[1].trim().toDoubleOrNull() ?: return null
        val tempC = if (kotlin.math.abs(rawVal) > 1000.0) rawVal / 1000.0 else rawVal
        if (tempC <= -40.0 || tempC >= 150.0 || tempC == 0.0) return null
        return String.format(Locale.US, "%-20s %5.1f °C", name.take(20), tempC)
    }
}
