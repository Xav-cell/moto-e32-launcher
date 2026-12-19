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

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "hawaiipl-shizuku").apply { isDaemon = true }
    }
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

    fun isProtectedPackage(packageName: String): Boolean = packageName in NEVER_TOUCH

    fun boostAsync(context: Context, targetPackage: String, onComplete: () -> Unit) {
        val appContext = context.applicationContext
        executor.execute {
            try {
                if (hasPermission()) {
                    val keepRunning = LauncherPrefs(appContext).getKeepRunningPackages().toSet()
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
                                pkg !in keepRunning &&
                                safePkgRegex.matches(pkg)
                        }
                        .toList()

                    val script = buildString {
                        for (pkg in toStop) {
                            append("am force-stop ").append(pkg).append('\n')
                        }
                        append("pm trim-caches 128G\n")
                    }

                    runShellOutput(script, timeoutSeconds = 4L)
                }
            } catch (_: Throwable) {
            } finally {
                mainHandler.post { onComplete() }
            }
        }
    }

    fun pauseAppAsync(packageName: String, onResult: (Boolean, String) -> Unit) {
        if (!safePkgRegex.matches(packageName)) {
            onResult(false, "Invalid package name")
            return
        }
        if (packageName in NEVER_TOUCH) {
            onResult(false, "Protected system package cannot be paused")
            return
        }
        if (!hasPermission()) {
            onResult(false, "Shizuku not running or not granted")
            return
        }
        executor.execute {
            val res = runShellWithExit(
                "pm disable-user --user 0 $packageName 2>&1 && am force-stop $packageName 2>&1",
                timeoutSeconds = 4L
            )
            val ok = res != null && (res.first == 0 || res.second.contains("disabled", ignoreCase = true))
            val msg = if (ok) "Paused" else (res?.second?.trim()?.ifEmpty { "Failed to pause app" } ?: "Shizuku unavailable")
            mainHandler.post { onResult(ok, msg) }
        }
    }

    fun resumeAppAsync(packageName: String, onResult: (Boolean, String) -> Unit) {
        if (!safePkgRegex.matches(packageName)) {
            onResult(false, "Invalid package name")
            return
        }
        if (!hasPermission()) {
            onResult(false, "Shizuku not running or not granted")
            return
        }
        executor.execute {
            val res = runShellWithExit("pm enable --user 0 $packageName 2>&1", timeoutSeconds = 4L)
            val ok = res != null && (res.first == 0 || res.second.contains("enabled", ignoreCase = true))
            val msg = if (ok) "Resumed" else (res?.second?.trim()?.ifEmpty { "Failed to resume app" } ?: "Shizuku unavailable")
            mainHandler.post { onResult(ok, msg) }
        }
    }

    fun runShellOutput(script: String, timeoutSeconds: Long = 5L): String? {
        return runShellWithExit(script, timeoutSeconds)?.second
    }

    private fun runShellWithExit(script: String, timeoutSeconds: Long): Pair<Int, String>? {
        if (!hasPermission()) return null
        return try {
            val process = createShizukuProcess(script)
            try {
                val out = process.inputStream.bufferedReader(Charsets.UTF_8).readText()
                val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
                val code = if (finished) process.exitValue() else -1
                code to out
            } finally {
                process.destroy()
            }
        } catch (_: Throwable) {
            null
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
