package com.hawaiipl.launcher

import android.app.Activity
import android.content.Context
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
    private lateinit var batteryText: TextView
    private lateinit var thermalStatusText: TextView
    private lateinit var ramText: TextView
    private lateinit var storageText: TextView
    private lateinit var cpuUsageText: TextView
    private lateinit var shizukuCpuText: TextView
    private lateinit var shizukuThermalText: TextView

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
        batteryText = findViewById(R.id.batteryText)
        thermalStatusText = findViewById(R.id.thermalStatusText)
        ramText = findViewById(R.id.ramText)
        storageText = findViewById(R.id.storageText)
        cpuUsageText = findViewById(R.id.cpuUsageText)
        shizukuCpuText = findViewById(R.id.shizukuCpuText)
        shizukuThermalText = findViewById(R.id.shizukuThermalText)

        findViewById<Button>(R.id.refreshMonitorButton).setOnClickListener {
            refreshNow()
        }
    }

    override fun onStart() {
        super.onStart()
        isActive = true
        SystemMonitor.resetCpuSample()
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
            val basic = SystemMonitor.readBasicStats(appContext)
            mainHandler.post {
                if (!isActive) return@post
                batteryText.text = basic.batterySummary
                thermalStatusText.text = basic.thermalStatus
                ramText.text = basic.ramSummary
                storageText.text = basic.storageSummary
                cpuUsageText.text = basic.cpuUsageSummary
                lastUpdatedText.text = "Updated ${timeFormat.format(Date())}"
            }

            val shizuku = SystemMonitor.readShizukuStats()
            mainHandler.post {
                isFetching = false
                if (!isActive) return@post
                shizukuCpuText.text = shizuku.cpuCoresText
                shizukuThermalText.text = shizuku.thermalZonesText
            }
        }
    }

    private fun registerThermalListener() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        val listener = PowerManager.OnThermalStatusChangedListener { status ->
            mainHandler.post {
                if (isActive) {
                    thermalStatusText.text = SystemMonitor.formatThermalCode(status)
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
