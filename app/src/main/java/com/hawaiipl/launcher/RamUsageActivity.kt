package com.hawaiipl.launcher

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RamUsageActivity : Activity() {

    private lateinit var prefs: LauncherPrefs
    private lateinit var headerText: TextView
    private lateinit var summaryText: TextView
    private lateinit var grantUsageButton: Button
    private lateinit var rowsContainer: LinearLayout

    private val mainHandler = Handler(Looper.getMainLooper())
    private val pssLineRegex = Regex("^\\s*([0-9,]+)K:\\s+([^\\s(]+)")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ram_usage)

        prefs = LauncherPrefs(this)
        headerText = findViewById(R.id.ramHeaderText)
        summaryText = findViewById(R.id.ramSummaryText)
        grantUsageButton = findViewById(R.id.ramGrantUsageButton)
        rowsContainer = findViewById(R.id.ramRowsContainer)

        findViewById<Button>(R.id.ramRefreshButton).setOnClickListener { refreshData() }
        grantUsageButton.setOnClickListener {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
    }

    override fun onResume() {
        super.onResume()
        prefs.invalidateCache()
        refreshData()
    }

    private fun refreshData() {
        val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val totalMb = mi.totalMem / (1024L * 1024L)
        val availMb = mi.availMem / (1024L * 1024L)
        val usedMb = (totalMb - availMb).coerceAtLeast(0L)

        if (GameBooster.hasPermission()) {
            grantUsageButton.visibility = View.GONE
            headerText.text = "Updated $timeStr (Live RAM via Shizuku)"
            summaryText.text = "Device RAM: ${usedMb} MB used / ${totalMb} MB total (${availMb} MB free)\nReading per-app PSS…"
            rowsContainer.removeAllViews()

            GameBooster.readMeminfoAsync { raw ->
                if (raw == null) {
                    renderZeroShizukuFallback(timeStr, usedMb, totalMb, availMb)
                    return@readMeminfoAsync
                }
                renderShizukuMeminfo(raw, usedMb, totalMb, availMb)
            }
        } else {
            renderZeroShizukuFallback(timeStr, usedMb, totalMb, availMb)
        }
    }

    private fun renderShizukuMeminfo(raw: String, usedMb: Long, totalMb: Long, availMb: Long) {
        val byPkg = LinkedHashMap<String, Long>()
        var inSection = false
        var procCount = 0

        for (line in raw.lineSequence()) {
            if (line.contains("Total PSS by process:")) {
                inSection = true
                continue
            }
            if (inSection) {
                if (line.isBlank() || line.contains("Total PSS by OOM") || line.contains("Total PSS by category")) {
                    break
                }
                val m = pssLineRegex.find(line) ?: continue
                val kb = m.groupValues[1].replace(",", "").toLongOrNull() ?: continue
                val proc = m.groupValues[2].substringBefore(':')
                byPkg[proc] = (byPkg[proc] ?: 0L) + kb
                procCount++
            }
        }

        val sorted = byPkg.entries.sortedByDescending { it.value }.take(45)
        val sumMb = byPkg.values.sum() / 1024L
        summaryText.text = "Device: ${usedMb}/${totalMb} MB (${availMb} MB free) | Tracked: $procCount procs (${sumMb} MB)\nTap any app to Pause (0 MB), Force Stop, or open App Info."
        rowsContainer.removeAllViews()

        val paused = prefs.getPausedPackages()
        sorted.forEachIndexed { idx, (pkg, kb) ->
            val mb = kb / 1024.0
            val label = resolveLabel(pkg)
            val pausedTag = if (pkg in paused) " [PAUSED]" else ""
            val lineText = String.format(Locale.US, "%2d. %6.1f MB  %s%s", idx + 1, mb, label, pausedTag)
            addInteractiveRow(pkg, label, lineText, isShizukuMode = true)
        }
    }

    private fun renderZeroShizukuFallback(timeStr: String, usedMb: Long, totalMb: Long, availMb: Long) {
        headerText.text = "Updated $timeStr (Zero-Shizuku Mode)"
        rowsContainer.removeAllViews()

        if (!hasUsageStatsPermission()) {
            grantUsageButton.visibility = View.VISIBLE
            summaryText.text = "Device RAM: ${usedMb} MB used / ${totalMb} MB total (${availMb} MB free)\n" +
                "Shizuku is offline. Grant one-time Usage Access below to see recently active apps offline without Shizuku."
            return
        }

        grantUsageButton.visibility = View.GONE
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 24L * 3600L * 1000L, now)
            ?: emptyList()

        val latestByPkg = LinkedHashMap<String, Long>()
        for (s in stats) {
            if (s.lastTimeUsed <= 0L || s.packageName == packageName) continue
            val prev = latestByPkg[s.packageName] ?: 0L
            if (s.lastTimeUsed > prev) latestByPkg[s.packageName] = s.lastTimeUsed
        }

        val sorted = latestByPkg.entries.sortedByDescending { it.value }.take(40)
        summaryText.text = "Device RAM: ${usedMb}/${totalMb} MB (${availMb} MB free)\n" +
            "Recently active apps (last 24h, offline). Tap any app to Pause or Force Stop."

        val paused = prefs.getPausedPackages()
        sorted.forEachIndexed { idx, (pkg, lastUsed) ->
            val label = resolveLabel(pkg)
            val ago = formatAgo(now - lastUsed)
            val pausedTag = if (pkg in paused) " [PAUSED]" else ""
            val lineText = String.format(Locale.US, "%2d. %-8s  %s%s", idx + 1, ago, label, pausedTag)
            addInteractiveRow(pkg, label, lineText, isShizukuMode = false)
        }
    }

    private fun addInteractiveRow(pkg: String, label: String, text: String, isShizukuMode: Boolean) {
        val tv = TextView(this).apply {
            this.text = text
            textSize = 13f
            typeface = android.graphics.Typeface.MONOSPACE
            setPadding(8, 16, 8, 16)
            if (pkg in prefs.getPausedPackages()) {
                setTextColor(Color.parseColor("#AAAAAA"))
            }
            setOnClickListener { showRowActions(pkg, label, isShizukuMode) }
        }
        rowsContainer.addView(tv)
    }

    private fun showRowActions(pkg: String, label: String, isShizukuMode: Boolean) {
        val isPaused = prefs.isPaused(pkg)
        val pauseLabel = if (isPaused) "Resume app" else "Pause app"
        val options = if (isShizukuMode) {
            arrayOf(pauseLabel, "Force Stop now (Shizuku)", "Open App Info")
        } else {
            arrayOf(pauseLabel, "Open App Info (Force Stop / Disable)")
        }

        AlertDialog.Builder(this)
            .setTitle(label)
            .setItems(options) { _, which ->
                when {
                    which == 0 -> {
                        if (!isPaused && GameBooster.isProtected(pkg)) {
                            Toast.makeText(this, "$label is a protected system app", Toast.LENGTH_SHORT).show()
                            return@setItems
                        }
                        val nowPaused = prefs.togglePaused(pkg)
                        if (nowPaused) {
                            if (GameBooster.hasPermission()) {
                                GameBooster.smartPauseAsync(this, pkg) { ok, msg ->
                                    if (ok) AppRepository.invalidate()
                                    Toast.makeText(this, if (ok) "$label: $msg" else "Paused $label", Toast.LENGTH_SHORT).show()
                                    mainHandler.postDelayed({ refreshData() }, 400L)
                                }
                            } else {
                                Toast.makeText(this, "Paused $label (offline)", Toast.LENGTH_SHORT).show()
                                refreshData()
                            }
                        } else {
                            if (GameBooster.hasPermission()) {
                                GameBooster.resumeAppAsync(pkg) { ok, _ ->
                                    if (ok) AppRepository.invalidate()
                                    Toast.makeText(this, "Resumed $label", Toast.LENGTH_SHORT).show()
                                    mainHandler.postDelayed({ refreshData() }, 400L)
                                }
                            } else {
                                Toast.makeText(this, "Resumed $label", Toast.LENGTH_SHORT).show()
                                refreshData()
                            }
                        }
                    }
                    isShizukuMode && which == 1 -> {
                        GameBooster.forceStopAsync(pkg) { ok ->
                            Toast.makeText(
                                this,
                                if (ok) "Force-stopped $label" else "Protected or could not stop $label",
                                Toast.LENGTH_SHORT
                            ).show()
                            mainHandler.postDelayed({ refreshData() }, 400L)
                        }
                    }
                    else -> {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", pkg, null)
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        })
                    }
                }
            }
            .show()
    }

    private fun hasUsageStatsPermission(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        val mode = appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun resolveLabel(pkg: String): String {
        return try {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        } catch (_: Exception) {
            pkg
        }
    }

    private fun formatAgo(diffMs: Long): String {
        val mins = (diffMs / 60_000L).coerceAtLeast(0L)
        return when {
            mins < 1 -> "just now"
            mins < 60 -> "${mins}m ago"
            else -> "${mins / 60}h ago"
        }
    }
}
