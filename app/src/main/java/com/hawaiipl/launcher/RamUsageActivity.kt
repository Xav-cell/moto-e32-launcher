package com.hawaiipl.launcher

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class RamUsageActivity : Activity() {

    private lateinit var ramUpdatedText: TextView
    private lateinit var ramListText: TextView

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "hawaiipl-ram").apply { isDaemon = true }
    }
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val pssRegex = Regex("^([0-9,]+)K:\\s+(\\S+)\\s+\\(pid.*$")

    private var isFetching = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ram_usage)

        ramUpdatedText = findViewById(R.id.ramUpdatedText)
        ramListText = findViewById(R.id.ramListText)

        findViewById<Button>(R.id.refreshRamButton).setOnClickListener {
            loadRamUsage()
        }
    }

    override fun onStart() {
        super.onStart()
        loadRamUsage()
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun loadRamUsage() {
        if (isFetching) return
        if (!GameBooster.hasPermission()) {
            ramUpdatedText.text = "Shizuku required"
            ramListText.text =
                "Per-app RAM usage requires Shizuku.\n\n" +
                "1. Start Shizuku.\n" +
                "2. Open Launcher Settings → Enable Game Boost (grants Shizuku permission).\n" +
                "3. Return here and tap Refresh."
            return
        }

        isFetching = true
        ramUpdatedText.text = "Sampling dumpsys meminfo…"
        val pm = applicationContext.packageManager

        executor.execute {
            val raw = GameBooster.runShellOutput("dumpsys meminfo", timeoutSeconds = 6L)
            val resultText = if (raw == null) {
                "Could not read dumpsys meminfo. Make sure Shizuku is running."
            } else {
                parseMeminfo(raw, pm)
            }
            mainHandler.post {
                isFetching = false
                if (!isFinishing && !isDestroyed) {
                    ramUpdatedText.text = "Updated ${timeFormat.format(Date())} (Total PSS)"
                    ramListText.text = resultText
                }
            }
        }
    }

    private fun parseMeminfo(raw: String, pm: android.content.pm.PackageManager): String {
        val byPkgKb = LinkedHashMap<String, Long>()
        var inSection = false

        for (line in raw.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("Total PSS by process:")) {
                inSection = true
                continue
            }
            if (inSection) {
                if (trimmed.isEmpty() || trimmed.startsWith("Total PSS by ")) {
                    break
                }
                val match = pssRegex.matchEntire(trimmed) ?: continue
                val kb = match.groupValues[1].replace(",", "").toLongOrNull() ?: continue
                val procName = match.groupValues[2]
                val basePkg = procName.substringBefore(':')
                byPkgKb[basePkg] = (byPkgKb[basePkg] ?: 0L) + kb
            }
        }

        if (byPkgKb.isEmpty()) {
            return "No process memory entries parsed."
        }

        val sorted = byPkgKb.entries.sortedByDescending { it.value }
        val totalMb = sorted.sumOf { it.value } / 1024.0

        return buildString {
            append(String.format(Locale.US, "Processes tracked: %d | Sum: %.0f MB\n\n", sorted.size, totalMb))
            for ((idx, entry) in sorted.take(40).withIndex()) {
                val pkg = entry.key
                val mb = entry.value / 1024.0
                val label = try {
                    val ai = pm.getApplicationInfo(pkg, 0)
                    pm.getApplicationLabel(ai).toString()
                } catch (_: Exception) {
                    pkg
                }
                append(String.format(Locale.US, "%2d. %6.1f MB  %s\n", idx + 1, mb, label))
            }
        }.trimEnd()
    }
}
