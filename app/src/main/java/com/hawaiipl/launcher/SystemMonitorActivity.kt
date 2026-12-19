package com.hawaiipl.launcher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.widget.Button
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class SystemMonitorActivity : Activity() {

    private lateinit var lastUpdatedText: TextView
    private lateinit var batteryBadge: TextView
    private lateinit var batteryText: TextView
    private lateinit var thermalBadge: TextView
    private lateinit var thermalStatusText: TextView
    private lateinit var networkBadge: TextView
    private lateinit var networkText: TextView
    private lateinit var ramBadge: TextView
    private lateinit var ramText: TextView
    private lateinit var storageBadge: TextView
    private lateinit var storageText: TextView
    private lateinit var cpuUsageBadge: TextView
    private lateinit var cpuUsageText: TextView
    private lateinit var cpuCoresBadge: TextView
    private lateinit var cpuCoresText: TextView

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    private var isActive = false
    private var isFetching = false
    private var thermalListener: Any? = null

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!isActive) return
            refreshNow()
            mainHandler.postDelayed(this, REFRESH_INTERVAL_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_system_monitor)

        lastUpdatedText = findViewById(R.id.lastUpdatedText)
        batteryBadge = findViewById(R.id.batteryBadge)
        batteryText = findViewById(R.id.batteryText)
        thermalBadge = findViewById(R.id.thermalBadge)
        thermalStatusText = findViewById(R.id.thermalStatusText)
        networkBadge = findViewById(R.id.networkBadge)
        networkText = findViewById(R.id.networkText)
        ramBadge = findViewById(R.id.ramBadge)
        ramText = findViewById(R.id.ramText)
        storageBadge = findViewById(R.id.storageBadge)
        storageText = findViewById(R.id.storageText)
        cpuUsageBadge = findViewById(R.id.cpuUsageBadge)
        cpuUsageText = findViewById(R.id.cpuUsageText)
        cpuCoresBadge = findViewById(R.id.cpuCoresBadge)
        cpuCoresText = findViewById(R.id.cpuCoresText)

        findViewById<Button>(R.id.refreshMonitorButton).setOnClickListener {
            refreshNow()
        }

        findViewById<Button>(R.id.openRamUsageButton).setOnClickListener {
            startActivity(Intent(this, RamUsageActivity::class.java))
        }
    }

    override fun onStart() {
        super.onStart()
        isActive = true
        SystemMonitor.resetSamples()
        registerThermalListener()
        mainHandler.post(pollRunnable)
    }

    override fun onStop() {
        super.onStop()
        isActive = false
        mainHandler.removeCallbacks(pollRunnable)
        unregisterThermalListener()
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun refreshNow() {
        if (isFetching) return
        isFetching = true
        val appContext = applicationContext

        executor.execute {
            val stats = SystemMonitor.readStats(appContext)
            mainHandler.post {
                isFetching = false
                if (!isActive) return@post
                applyStat(batteryBadge, batteryText, stats.battery)
                applyStat(thermalBadge, thermalStatusText, stats.thermal)
                applyStat(networkBadge, networkText, stats.network)
                applyStat(ramBadge, ramText, stats.ram)
                applyStat(storageBadge, storageText, stats.storage)
                applyStat(cpuUsageBadge, cpuUsageText, stats.cpuUsage)
                applyStat(cpuCoresBadge, cpuCoresText, stats.cpuCores)
                lastUpdatedText.text = "Updated ${timeFormat.format(Date())}"
            }
        }
    }

    private fun applyStat(badgeView: TextView, bodyView: TextView, stat: StatBlock) {
        badgeView.text = stat.badge
        badgeView.setBackgroundColor(badgeColor(stat.level))
        bodyView.text = stat.detail
    }

    private fun badgeColor(level: HealthLevel): Int {
        return when (level) {
            HealthLevel.GOOD -> Color.parseColor("#2E7D32")
            HealthLevel.FAIR -> Color.parseColor("#EF6C00")
            HealthLevel.BAD -> Color.parseColor("#C62828")
            HealthLevel.NEUTRAL -> Color.parseColor("#616161")
        }
    }

    private fun registerThermalListener() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        val listener = PowerManager.OnThermalStatusChangedListener { status ->
            mainHandler.post {
                if (isActive) {
                    applyStat(thermalBadge, thermalStatusText, SystemMonitor.formatThermalStat(status))
                }
            }
        }
        thermalListener = listener
        pm.addThermalStatusListener(listener)
    }

    private fun unregisterThermalListener() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val listener = thermalListener as? PowerManager.OnThermalStatusChangedListener ?: return
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.removeThermalStatusListener(listener)
        thermalListener = null
    }

    companion object {
        private const val REFRESH_INTERVAL_MS = 2500L
    }
}
