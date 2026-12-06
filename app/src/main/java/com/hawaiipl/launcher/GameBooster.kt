package com.hawaiipl.launcher

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

object GameBooster {

    const val SHIZUKU_PERMISSION_REQUEST_CODE = 3001

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val safePkgRegex = Regex("^[a-zA-Z0-9._]+$")

    private val NEVER_TOUCH = setOf(
        "com.android.systemui",
        "com.android.phone",
        "com.android.settings",
        "com.android.shell",
        "com.android.providers.settings",
        "com.android.server.telecom",
        "com.hawaiipl.launcher",
        "moe.shizuku.privileged.api",
        "com.termux",
        "com.android.vending",
        "com.android.permissioncontroller",
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.android.bluetooth",
        "com.android.nfc",
        "com.mediatek.ims",
        "com.mediatek.telephony"
    )

    private val KEEP_RUNNING = setOf(
        "com.whatsapp",
        "org.telegram.messenger"
    )

    fun isShizukuRunning(): Boolean {
        return try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }
    }

    fun hasPermission(): Boolean {
        if (!isShizukuRunning()) return false
        return try {
            if (Shizuku.isPreV11()) false
            else Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
    }

    fun requestPermission() {
        if (!isShizukuRunning()) return
        try {
            if (!Shizuku.isPreV11() && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
            }
        } catch (_: Throwable) {
        }
    }

    /**
     * Force-stops all other non-system packages not in NEVER_TOUCH / KEEP_RUNNING,
     * trims caches via `pm trim-caches 2G`, then invokes [onComplete] on the main thread.
     *
     * Note: Uses Shizuku.newProcess via reflection (marked private/legacy in Shizuku-API 13.1.5).
     * Known future migration point: switch to Shizuku UserService (AIDL) if newProcess is removed.
     */
    fun boostAsync(context: Context, targetPackage: String, onComplete: () -> Unit) {
        val appContext = context.applicationContext
        executor.execute {
            try {
                if (hasPermission()) {
                    val pm = appContext.packageManager
                    val installed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getInstalledApplications(0)
                    }

                    val toStop = installed
                        .asSequence()
                        .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
                        .map { it.packageName }
                        .filter { pkg ->
                            pkg != targetPackage &&
                                pkg !in NEVER_TOUCH &&
                                pkg !in KEEP_RUNNING &&
                                safePkgRegex.matches(pkg)
                        }
                        .toList()

                    val script = buildString {
                        for (pkg in toStop) {
                            append("am force-stop ").append(pkg).append('\n')
                        }
                        append("pm trim-caches 2G\n")
                    }

                    runShizukuShell(script)
                }
            } catch (_: Throwable) {
                // Degrade gracefully: never block launching the game
            } finally {
                mainHandler.post { onComplete() }
            }
        }
    }

    /**
     * Shared Shizuku shell runner reused by Phase 6 System Monitor (no duplicate Shizuku plumbing).
     * Must be called on a background thread. Returns stdout text, or null if Shizuku is unavailable.
     */
    fun runShellOutput(script: String, timeoutSeconds: Long = 3L): String? {
        if (!hasPermission()) return null
        return try {
            val process = createShizukuProcess(script)
            try {
                val out = process.inputStream.bufferedReader(Charsets.UTF_8).readText()
                process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
                out
            } finally {
                process.destroy()
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun runShizukuShell(script: String) {
        val process = createShizukuProcess(script)
        try {
            process.waitFor(4, TimeUnit.SECONDS)
        } finally {
            process.destroy()
        }
    }

    private fun createShizukuProcess(script: String): Process {
        val method = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        )
        method.isAccessible = true
        return method.invoke(null, arrayOf("sh", "-c", script), null, null) as Process
    }
}
