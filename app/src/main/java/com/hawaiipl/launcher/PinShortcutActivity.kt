package com.hawaiipl.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.pm.LauncherApps
import android.os.Bundle
import android.widget.Toast

class PinShortcutActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val launcherApps = getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
        val request = launcherApps?.getPinItemRequest(intent)
        if (request == null || !request.isValid ||
            request.requestType != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT
        ) {
            finish()
            return
        }

        val info = request.shortcutInfo
        if (info == null) {
            finish()
            return
        }

        val label = (info.shortLabel ?: info.longLabel)?.toString()?.trim().orEmpty()
            .ifEmpty { info.id }
        val icon = try {
            launcherApps.getShortcutIconDrawable(info, resources.displayMetrics.densityDpi)
        } catch (_: Exception) {
            null
        }

        val builder = AlertDialog.Builder(this)
            .setTitle("Add shortcut?")
            .setMessage("\"$label\" will be added to Hawaiipl Launcher's app drawer.")
            .setPositiveButton("Add") { _, _ ->
                val accepted = try {
                    request.accept()
                } catch (_: Exception) {
                    false
                }
                if (accepted) {
                    AppRepository.invalidate()
                    Toast.makeText(applicationContext, "Added $label", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(applicationContext, "Could not add $label", Toast.LENGTH_SHORT).show()
                }
                finish()
            }
            .setNegativeButton("Cancel") { _, _ -> finish() }
            .setOnCancelListener { finish() }

        if (icon != null) {
            builder.setIcon(icon)
        }
        builder.show()
    }
}
