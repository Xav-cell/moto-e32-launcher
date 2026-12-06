package com.hawaiipl.launcher

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import java.io.File
import java.util.Locale

enum class HealthLevel {
    GOOD,
    FAIR,
    BAD,
    NEUTRAL
}

data class StatBlock(
    val badge: String,
    val level: HealthLevel,
    val detail: String
)

data class SystemStats(
    val battery: StatBlock,
    val thermal: StatBlock,
    val network: StatBlock,
    val ram: StatBlock,
    val storage: StatBlock,
    val cpuUsage: StatBlock,
    val cpuCores: StatBlock
)

object SystemMonitor {

    private var prevCpuTotal: Long = -1L
    private var prevCpuIdle: Long = -1L
    private var prevRxBytes: Long = -1L
    private var prevTxBytes: Long = -1L
    private var prevNetTimeMs: Long = -1L
    private val cpuDirRegex = Regex("^cpu(\\d+)$")

    fun resetSamples() {
        prevCpuTotal = -1L
        prevCpuIdle = -1L
        prevRxBytes = -1L
        prevTxBytes = -1L
        prevNetTimeMs = -1L
    }

    fun readStats(context: Context): SystemStats {
        return SystemStats(
            battery = readBattery(context),
            thermal = readThermalStatus(context),
            network = readNetwork(context),
            ram = readRam(),
            storage = readStorage(),
            cpuUsage = readAggregateCpu(),
            cpuCores = readPerCoreFrequencies()
        )
    }

    fun formatThermalStat(status: Int): StatBlock {
        return when (status) {
            PowerManager.THERMAL_STATUS_NONE ->
                StatBlock("GOOD", HealthLevel.GOOD, "NONE — Normal temperature, no throttling")
            PowerManager.THERMAL_STATUS_LIGHT ->
                StatBlock("FAIR", HealthLevel.FAIR, "LIGHT — Slightly warm, minor throttling")
            PowerManager.THERMAL_STATUS_MODERATE ->
                StatBlock("WARM", HealthLevel.FAIR, "MODERATE — Warm, performance reduced")
            PowerManager.THERMAL_STATUS_SEVERE ->
                StatBlock("HOT", HealthLevel.BAD, "SEVERE — Hot, close heavy apps & let cool")
            PowerManager.THERMAL_STATUS_CRITICAL ->
                StatBlock("CRITICAL", HealthLevel.BAD, "CRITICAL — Overheating, stop heavy tasks")
            PowerManager.THERMAL_STATUS_EMERGENCY ->
                StatBlock("CRITICAL", HealthLevel.BAD, "EMERGENCY — Extreme heat")
            PowerManager.THERMAL_STATUS_SHUTDOWN ->
                StatBlock("CRITICAL", HealthLevel.BAD, "SHUTDOWN — Thermal shutdown imminent")
            else ->
                StatBlock("N/A", HealthLevel.NEUTRAL, "UNKNOWN ($status)")
        }
    }

    private fun readBattery(context: Context): StatBlock {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return StatBlock("N/A", HealthLevel.NEUTRAL, "Unavailable")

        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = if (level >= 0) (level * 100) / scale else -1

        val statusCode = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val isCharging = statusCode == BatteryManager.BATTERY_STATUS_CHARGING ||
            statusCode == BatteryManager.BATTERY_STATUS_FULL
        val status = when (statusCode) {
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

        val healthCode = intent.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)
        val health = when (healthCode) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Unknown"
        }

        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val tempC = if (tempTenths != Int.MIN_VALUE) tempTenths / 10.0 else null
        val tempStr = if (tempC != null) String.format(Locale.US, "%.1f °C", tempC) else "N/A"

        val voltageMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
        val voltStr = if (voltageMv > 0) String.format(Locale.US, "%.2f V", voltageMv / 1000.0) else "N/A"

        val (badge, rating, hint) = when {
            healthCode == BatteryManager.BATTERY_HEALTH_OVERHEAT ||
                healthCode == BatteryManager.BATTERY_HEALTH_DEAD ||
                healthCode == BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE ->
                Triple("BAD", HealthLevel.BAD, "Battery health warning ($health)")
            tempC != null && tempC >= 42.0 ->
                Triple("HOT", HealthLevel.BAD, "Battery is hot — unplug or pause heavy apps")
            pct in 0..14 && !isCharging ->
                Triple("LOW", HealthLevel.BAD, "Battery low — plug in soon")
            tempC != null && tempC >= 37.0 ->
                Triple("WARM", HealthLevel.FAIR, "Battery is warm (normal under load/charging)")
            pct in 15..29 && !isCharging ->
                Triple("FAIR", HealthLevel.FAIR, "Battery getting low")
            else ->
                Triple("GOOD", HealthLevel.GOOD, "Battery & temperature look healthy")
        }

        val detail = buildString {
            append("Level: ").append(if (pct >= 0) "$pct%" else "N/A").append(" ($status, $plugged)\n")
            append("Battery temp: ").append(tempStr).append(" | Health: ").append(health).append(" | ").append(voltStr).append('\n')
            append("Status: ").append(hint)
        }
        return StatBlock(badge, rating, detail)
    }

    private fun readThermalStatus(context: Context): StatBlock {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return StatBlock("N/A", HealthLevel.NEUTRAL, "Requires Android 10+")
        }
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return StatBlock("N/A", HealthLevel.NEUTRAL, "Unavailable")
        return formatThermalStat(pm.currentThermalStatus)
    }

    private fun readNetwork(context: Context): StatBlock {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNet = cm?.activeNetwork
        val caps = if (activeNet != null) cm.getNetworkCapabilities(activeNet) else null

        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        val nowMs = SystemClock.elapsedRealtime()
        val trafficSupported = rx != TrafficStats.UNSUPPORTED.toLong() && tx != TrafficStats.UNSUPPORTED.toLong()

        val speedLine = if (trafficSupported) {
            val line = if (prevNetTimeMs > 0L && nowMs > prevNetTimeMs && prevRxBytes >= 0L && prevTxBytes >= 0L) {
                val sec = (nowMs - prevNetTimeMs) / 1000.0
                val rxRate = (rx - prevRxBytes).coerceAtLeast(0L) / sec
                val txRate = (tx - prevTxBytes).coerceAtLeast(0L) / sec
                "Speed: ↓ ${formatRate(rxRate)} | ↑ ${formatRate(txRate)}"
            } else {
                "Speed: Sampling… (updates on next tick)"
            }
            prevRxBytes = rx
            prevTxBytes = tx
            prevNetTimeMs = nowMs
            line
        } else {
            "Speed: Unavailable"
        }

        val totalsLine = if (trafficSupported) {
            "Since boot: ↓ ${formatBytes(rx)} | ↑ ${formatBytes(tx)}"
        } else {
            "Since boot: N/A"
        }

        if (caps == null) {
            return StatBlock(
                "OFFLINE",
                HealthLevel.BAD,
                "Connection: Offline (no active network)\n$speedLine\n$totalsLine"
            )
        }

        val transports = mutableListOf<String>()
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) transports.add("Wi-Fi")
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) transports.add("Mobile data")
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) transports.add("Ethernet")
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) transports.add("VPN")
        val typeStr = if (transports.isEmpty()) "Connected" else transports.joinToString(" + ")

        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val meterStr = if (metered) "Metered" else "Unmetered"

        val downKbps = caps.linkDownstreamBandwidthKbps
        val upKbps = caps.linkUpstreamBandwidthKbps
        val capLine = if (downKbps > 0 || upKbps > 0) {
            "Link est: ↓ ${formatKbps(downKbps)} | ↑ ${formatKbps(upKbps)}"
        } else {
            null
        }

        val (badge, level, hint) = when {
            !hasInternet -> Triple("NO NET", HealthLevel.BAD, "Connected, no internet capability")
            !validated -> Triple("LIMITED", HealthLevel.FAIR, "Connected, checking internet access")
            metered -> Triple("ONLINE", HealthLevel.GOOD, "$typeStr ($meterStr) — connected")
            else -> Triple("GOOD", HealthLevel.GOOD, "$typeStr ($meterStr) — online")
        }

        val detail = buildString {
            append("Connection: ").append(typeStr).append(" (").append(meterStr).append(")\n")
            if (capLine != null) append(capLine).append('\n')
            append(speedLine).append('\n')
            append(totalsLine).append('\n')
            append("Status: ").append(hint)
        }
        return StatBlock(badge, level, detail)
    }

    private fun readRam(): StatBlock {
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

            if (totalKb <= 0L) return StatBlock("N/A", HealthLevel.NEUTRAL, "Unavailable")
            if (availKb < 0L) availKb = freeKb + buffersKb + cachedKb
            val usedKb = (totalKb - availKb).coerceAtLeast(0L)
            val usedPct = (usedKb * 100.0) / totalKb
            val availMb = availKb / 1024.0

            val (badge, level, hint) = when {
                availMb < 500.0 || usedPct >= 85.0 ->
                    Triple("LOW FREE", HealthLevel.BAD, "Low free RAM — close unused apps or use Game Boost")
                availMb < 1000.0 || usedPct >= 72.0 ->
                    Triple("FAIR", HealthLevel.FAIR, "Moderate RAM use — normal on 4 GB devices")
                else ->
                    Triple("GOOD", HealthLevel.GOOD, "Plenty of free RAM available")
            }

            val detail = String.format(
                Locale.US,
                "Used: %.0f MB / %.0f MB (%.0f%%)\nAvailable: %.0f MB\nStatus: %s",
                usedKb / 1024.0,
                totalKb / 1024.0,
                usedPct,
                availMb,
                hint
            )
            StatBlock(badge, level, detail)
        } catch (_: Exception) {
            StatBlock("N/A", HealthLevel.NEUTRAL, "Unavailable")
        }
    }

    private fun parseMeminfoKb(line: String): Long {
        val parts = line.trim().split(Regex("\\s+"))
        return parts.getOrNull(1)?.toLongOrNull() ?: -1L
    }

    private fun readStorage(): StatBlock {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val totalBytes = stat.totalBytes
            val freeBytes = stat.availableBytes
            val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
            val usedPct = if (totalBytes > 0L) (usedBytes * 100.0) / totalBytes else 0.0
            val gb = 1024.0 * 1024.0 * 1024.0
            val freeGb = freeBytes / gb

            val (badge, level, hint) = when {
                usedPct >= 90.0 || freeGb < 2.0 ->
                    Triple("LOW", HealthLevel.BAD, "Storage nearly full — phone may slow down")
                usedPct >= 75.0 || freeGb < 5.0 ->
                    Triple("FAIR", HealthLevel.FAIR, "Getting full — consider freeing space")
                else ->
                    Triple("GOOD", HealthLevel.GOOD, "Healthy free storage space")
            }

            val detail = String.format(
                Locale.US,
                "Used: %.2f GB / %.2f GB (%.0f%%)\nFree: %.2f GB\nStatus: %s",
                usedBytes / gb,
                totalBytes / gb,
                usedPct,
                freeGb,
                hint
            )
            StatBlock(badge, level, detail)
        } catch (_: Exception) {
            StatBlock("N/A", HealthLevel.NEUTRAL, "Unavailable")
        }
    }

    private fun readAggregateCpu(): StatBlock {
        return try {
            val firstLine = File("/proc/stat").useLines { it.firstOrNull() }
                ?: return StatBlock("N/A", HealthLevel.NEUTRAL, "Unavailable")
            if (!firstLine.startsWith("cpu ")) return StatBlock("N/A", HealthLevel.NEUTRAL, "Unavailable")
            val nums = firstLine.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
            if (nums.size < 4) return StatBlock("N/A", HealthLevel.NEUTRAL, "Unavailable")

            val idle = nums[3] + (nums.getOrNull(4) ?: 0L)
            val total = nums.sum()

            val block = if (prevCpuTotal >= 0L && total > prevCpuTotal) {
                val deltaTotal = total - prevCpuTotal
                val deltaIdle = (idle - prevCpuIdle).coerceAtLeast(0L)
                val busyPct = ((deltaTotal - deltaIdle).coerceAtLeast(0L) * 100.0) / deltaTotal
                val (badge, level, hint) = when {
                    busyPct >= 75.0 -> Triple("HIGH", HealthLevel.BAD, "Heavy CPU load — higher battery & heat")
                    busyPct >= 40.0 -> Triple("MODERATE", HealthLevel.FAIR, "Active workload")
                    else -> Triple("GOOD", HealthLevel.GOOD, "Light CPU load")
                }
                StatBlock(badge, level, String.format(Locale.US, "Busy: %.1f%%\nStatus: %s", busyPct, hint))
            } else {
                StatBlock("SAMPLING", HealthLevel.NEUTRAL, "Sampling… (updates on next tick)")
            }

            prevCpuTotal = total
            prevCpuIdle = idle
            block
        } catch (_: Exception) {
            StatBlock("N/A", HealthLevel.NEUTRAL, "Unavailable")
        }
    }

    private fun readPerCoreFrequencies(): StatBlock {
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

        if (indices.isEmpty()) return StatBlock("N/A", HealthLevel.NEUTRAL, "N/A")

        val pcts = mutableListOf<Int>()
        var highCoreCount = 0
        val lines = indices.map { idx ->
            val curKhz = readSysLong("/sys/devices/system/cpu/cpu$idx/cpufreq/scaling_cur_freq")
            val maxKhz = readSysLong("/sys/devices/system/cpu/cpu$idx/cpufreq/cpuinfo_max_freq")
            when {
                curKhz != null && maxKhz != null && maxKhz > 0L -> {
                    val pct = ((curKhz * 100L) / maxKhz).toInt().coerceIn(0, 100)
                    pcts.add(pct)
                    val tag = when {
                        pct >= 85 -> {
                            highCoreCount++
                            "Max"
                        }
                        pct >= 55 -> {
                            highCoreCount++
                            "High"
                        }
                        pct >= 30 -> "Mid"
                        else -> "Idle"
                    }
                    String.format(
                        Locale.US,
                        "cpu%-2d %4d/%4d MHz (%3d%% %s)",
                        idx,
                        curKhz / 1000L,
                        maxKhz / 1000L,
                        pct,
                        tag
                    )
                }
                curKhz != null ->
                    String.format(Locale.US, "cpu%-2d %4d MHz", idx, curKhz / 1000L)
                else ->
                    String.format(Locale.US, "cpu%-2d N/A", idx)
            }
        }

        val (badge, level, summary) = if (pcts.isEmpty()) {
            Triple("N/A", HealthLevel.NEUTRAL, "Core frequencies unavailable")
        } else {
            val avgPct = pcts.average()
            when {
                avgPct >= 85.0 ->
                    Triple("MAX", HealthLevel.BAD, String.format(Locale.US, "Avg %.0f%% of max clock (%d/%d cores high) — heavy load", avgPct, highCoreCount, pcts.size))
                avgPct >= 60.0 ->
                    Triple("ACTIVE", HealthLevel.FAIR, String.format(Locale.US, "Avg %.0f%% of max clock (%d/%d cores high) — working hard", avgPct, highCoreCount, pcts.size))
                avgPct >= 30.0 ->
                    Triple("NORMAL", HealthLevel.GOOD, String.format(Locale.US, "Avg %.0f%% of max clock — balanced speed", avgPct))
                else ->
                    Triple("IDLE", HealthLevel.GOOD, String.format(Locale.US, "Avg %.0f%% of max clock — resting / power-saving", avgPct))
            }
        }

        val detail = summary + "\n" + lines.joinToString("\n")
        return StatBlock(badge, level, detail)
    }

    private fun readSysLong(path: String): Long? {
        return try {
            File(path).readText().trim().toLongOrNull()
        } catch (_: Exception) {
            null
        }
    }

    private fun formatRate(bytesPerSec: Double): String {
        return when {
            bytesPerSec >= 1024.0 * 1024.0 -> String.format(Locale.US, "%.2f MB/s", bytesPerSec / (1024.0 * 1024.0))
            bytesPerSec >= 1024.0 -> String.format(Locale.US, "%.1f KB/s", bytesPerSec / 1024.0)
            else -> String.format(Locale.US, "%.0f B/s", bytesPerSec)
        }
    }

    private fun formatBytes(bytes: Long): String {
        val b = bytes.coerceAtLeast(0L).toDouble()
        return when {
            b >= 1024.0 * 1024.0 * 1024.0 -> String.format(Locale.US, "%.2f GB", b / (1024.0 * 1024.0 * 1024.0))
            b >= 1024.0 * 1024.0 -> String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.0f KB", b / 1024.0)
        }
    }

    private fun formatKbps(kbps: Int): String {
        return when {
            kbps <= 0 -> "N/A"
            kbps >= 1000 -> String.format(Locale.US, "%.1f Mbps", kbps / 1000.0)
            else -> "$kbps Kbps"
        }
    }
}
