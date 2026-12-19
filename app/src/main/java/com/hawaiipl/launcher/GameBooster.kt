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

                    runShizukuShell(script, 6)
                }
            } catch (_: Throwable) {
            } finally {
                mainHandler.post { onComplete() }
            }
        }
    }

    /**
     * Force-stops a single package via Shizuku without disabling it (safe even if Shizuku stops later).
     */
    fun forceStopAsync(packageName: String, onComplete: (Boolean) -> Unit) {
        if (!safePkgRegex.matches(packageName) || packageName in NEVER_TOUCH) {
            mainHandler.post { onComplete(false) }
            return
        }
        executor.execute {
            val ok = try {
                if (!hasPermission()) false
                else runShizukuShell("am force-stop $packageName 2>&1", 4).first == 0
            } catch (_: Throwable) {
                false
            }
            mainHandler.post { onComplete(ok) }
        }
    }

    /**
     * Re-enables a legacy OS-disabled package via Shizuku.
     */
    fun resumeAppAsync(packageName: String, onComplete: (Boolean, String) -> Unit) {
        if (!safePkgRegex.matches(packageName)) {
            mainHandler.post { onComplete(false, "Invalid package") }
            return
        }
        executor.execute {
            val result = try {
                if (!hasPermission()) {
                    false to "Shizuku unavailable"
                } else {
                    val (code, out) = runShizukuShell("pm enable --user 0 $packageName 2>&1", 5)
                    (code == 0) to out.ifBlank { if (code == 0) "Enabled" else "Exit $code" }
                }
            } catch (t: Throwable) {
                false to (t.message ?: "Error")
            }
            mainHandler.post { onComplete(result.first, result.second) }
        }
    }

    fun readMeminfoAsync(onComplete: (String?) -> Unit) {
        executor.execute {
            val output = try {
                if (!hasPermission()) null
                else {
                    val (code, out) = runShizukuShell("dumpsys meminfo", 8)
                    if (code == 0 && out.isNotBlank()) out else null
                }
            } catch (_: Throwable) {
                null
            }
            mainHandler.post { onComplete(output) }
        }
    }

    private fun runShizukuShell(script: String, timeoutSec: Long): Pair<Int, String> {
        val method = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        )
        method.isAccessible = true
        val process = method.invoke(null, arrayOf("sh", "-c", script), null, null) as Process
        return try {
            val out = process.inputStream.bufferedReader().use { it.readText() }
            val finished = process.waitFor(timeoutSec, TimeUnit.SECONDS)
            val code = if (finished) process.exitValue() else -1
            code to out.trim()
        } finally {
            process.destroy()
        }
    }
}
