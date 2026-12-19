package com.hawaiipl.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku

class SettingsActivity : Activity() {

    private lateinit var prefs: LauncherPrefs
    private lateinit var iconGroup: RadioGroup
    private lateinit var colsGroup: RadioGroup
    private lateinit var sortGroup: RadioGroup
    private lateinit var gameBoostStatus: TextView
    private lateinit var enableGameBoostButton: Button
    private lateinit var keepRunningContainer: LinearLayout
    private lateinit var pausedAppsContainer: LinearLayout
    private lateinit var hiddenAppsContainer: LinearLayout
    private var isBindingControls: Boolean = false

    private val shizukuPermissionListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == GameBooster.SHIZUKU_PERMISSION_REQUEST_CODE) {
                val msg = if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    "Game Boost enabled"
                } else {
                    "Shizuku permission denied"
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                updateGameBoostUi()
            }
        }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        runOnUiThread { updateGameBoostUi() }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        runOnUiThread { updateGameBoostUi() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        prefs = LauncherPrefs(this)
        iconGroup = findViewById(R.id.iconSizeGroup)
        colsGroup = findViewById(R.id.columnsGroup)
        sortGroup = findViewById(R.id.sortGroup)
        gameBoostStatus = findViewById(R.id.gameBoostStatus)
        enableGameBoostButton = findViewById(R.id.enableGameBoostButton)
        keepRunningContainer = findViewById(R.id.keepRunningContainer)
        pausedAppsContainer = findViewById(R.id.pausedAppsContainer)
        hiddenAppsContainer = findViewById(R.id.hiddenAppsContainer)

        syncPreferenceControls()

        iconGroup.setOnCheckedChangeListener { _, checkedId ->
            if (isBindingControls) return@setOnCheckedChangeListener
            prefs.iconSizeDp = when (checkedId) {
                R.id.iconSmall -> 40
                R.id.iconLarge -> 56
                else -> 48
            }
        }

        colsGroup.setOnCheckedChangeListener { _, checkedId ->
            if (isBindingControls) return@setOnCheckedChangeListener
            prefs.gridColumns = when (checkedId) {
                R.id.cols1 -> 1
                R.id.cols3 -> 3
                R.id.cols5 -> 5
                else -> 4
            }
        }

        sortGroup.setOnCheckedChangeListener { _, checkedId ->
            if (isBindingControls) return@setOnCheckedChangeListener
            prefs.sortOrder = when (checkedId) {
                R.id.sortMostUsed -> LauncherPrefs.SORT_MOST_USED
                else -> LauncherPrefs.SORT_ALPHA
            }
        }

        findViewById<Button>(R.id.changeWallpaperButton).setOnClickListener {
            val intent = Intent(Intent.ACTION_SET_WALLPAPER)
            startActivity(Intent.createChooser(intent, getString(R.string.change_wallpaper)))
        }

        findViewById<Button>(R.id.openSystemMonitorButton).setOnClickListener {
            startActivity(Intent(this, SystemMonitorActivity::class.java))
        }

        findViewById<Button>(R.id.openRamUsageButton).setOnClickListener {
            startActivity(Intent(this, RamUsageActivity::class.java))
        }

        enableGameBoostButton.setOnClickListener {
            when {
                !GameBooster.isShizukuRunning() -> {
                    Toast.makeText(this, "Start Shizuku first, then tap Enable Game Boost", Toast.LENGTH_SHORT).show()
                }
                GameBooster.hasPermission() -> {
                    Toast.makeText(this, "Game Boost is already enabled", Toast.LENGTH_SHORT).show()
                }
                else -> {
                    GameBooster.requestPermission()
                }
            }
            updateGameBoostUi()
        }

        findViewById<Button>(R.id.addKeepRunningButton).setOnClickListener {
            showAddKeepRunningPicker()
        }

        findViewById<Button>(R.id.exportSettingsButton).setOnClickListener {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
                putExtra(Intent.EXTRA_TITLE, "hawaiipl-launcher-backup.json")
            }
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_EXPORT_BACKUP)
        }

        findViewById<Button>(R.id.importSettingsButton).setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain"))
            }
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_IMPORT_BACKUP)
        }

        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        updateGameBoostUi()
        refreshKeepRunningUi()
        refreshPausedAppsUi()
        refreshHiddenAppsUi()
    }

    override fun onResume() {
        super.onResume()
        prefs.invalidateCache()
        updateGameBoostUi()
        refreshKeepRunningUi()
        refreshPausedAppsUi()
        refreshHiddenAppsUi()
    }

    override fun onDestroy() {
        super.onDestroy()
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQ_EXPORT_BACKUP -> writeBackup(uri)
            REQ_IMPORT_BACKUP -> readBackup(uri)
        }
    }

    private fun syncPreferenceControls() {
        isBindingControls = true
        when (prefs.iconSizeDp) {
            40 -> iconGroup.check(R.id.iconSmall)
            56 -> iconGroup.check(R.id.iconLarge)
            else -> iconGroup.check(R.id.iconMedium)
        }
        when (prefs.gridColumns) {
            1 -> colsGroup.check(R.id.cols1)
            3 -> colsGroup.check(R.id.cols3)
            5 -> colsGroup.check(R.id.cols5)
            else -> colsGroup.check(R.id.cols4)
        }
        when (prefs.sortOrder) {
            LauncherPrefs.SORT_MOST_USED -> sortGroup.check(R.id.sortMostUsed)
            else -> sortGroup.check(R.id.sortAlpha)
        }
        isBindingControls = false
    }

    private fun showAddKeepRunningPicker() {
        val current = prefs.getKeepRunningPackages().toSet()
        AppRepository.loadApps(this, forceReload = false) { apps ->
            val candidates = apps
                .filter { !it.isPinnedShortcut && !it.isWebShortcut }
                .distinctBy { it.packageName }
                .filter { it.packageName !in current }
                .sortedBy { it.label.lowercase() }

            if (candidates.isEmpty()) {
                Toast.makeText(this, "All apps are already exempted", Toast.LENGTH_SHORT).show()
                return@loadApps
            }

            val labels = candidates.map { it.label }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle("Exempt app from Game Boost")
                .setItems(labels) { _, which ->
                    val chosen = candidates[which]
                    prefs.addKeepRunningPackage(chosen.packageName)
                    Toast.makeText(this, "Exempted ${chosen.label}", Toast.LENGTH_SHORT).show()
                    refreshKeepRunningUi()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun refreshKeepRunningUi() {
        keepRunningContainer.removeAllViews()
        val pkgs = prefs.getKeepRunningPackages()
        if (pkgs.isEmpty()) {
            keepRunningContainer.addView(TextView(this).apply {
                text = getString(R.string.keep_running_empty)
                textSize = 13f
            })
            return
        }

        val resolved = pkgs.map { pkg ->
            val label = try {
                val ai = packageManager.getApplicationInfo(pkg, 0)
                packageManager.getApplicationLabel(ai).toString()
            } catch (_: Exception) {
                "$pkg (not installed)"
            }
            pkg to label
        }.sortedBy { it.second.lowercase() }

        for ((pkg, label) in resolved) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 6, 0, 6)
            }
            val labelView = TextView(this).apply {
                text = label
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val removeBtn = Button(this).apply {
                text = getString(R.string.remove)
                setOnClickListener {
                    prefs.removeKeepRunningPackage(pkg)
                    Toast.makeText(this@SettingsActivity, "Removed $label", Toast.LENGTH_SHORT).show()
                    refreshKeepRunningUi()
                }
            }
            row.addView(labelView)
            row.addView(removeBtn)
            keepRunningContainer.addView(row)
        }
    }

    private fun refreshPausedAppsUi() {
        pausedAppsContainer.removeAllViews()
        val launcherPaused = prefs.getPausedPackages()

        val installed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getInstalledApplications(
                PackageManager.ApplicationInfoFlags.of(PackageManager.MATCH_DISABLED_COMPONENTS.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS)
        }

        val osDisabledSet = mutableSetOf<String>()
        val labelMap = mutableMapOf<String, String>()
        for (ai in installed) {
            val state = try {
                packageManager.getApplicationEnabledSetting(ai.packageName)
            } catch (_: Exception) {
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            }
            val isUserApp = (ai.flags and ApplicationInfo.FLAG_SYSTEM) == 0
            val isDisabled = state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
                (isUserApp && !ai.enabled)
            if (isDisabled || ai.packageName in launcherPaused) {
                if (isDisabled) osDisabledSet.add(ai.packageName)
                labelMap[ai.packageName] = try {
                    packageManager.getApplicationLabel(ai).toString()
                } catch (_: Exception) {
                    ai.packageName
                }
            }
        }

        val combined = (launcherPaused + osDisabledSet)
            .mapNotNull { pkg ->
                val baseLabel = labelMap[pkg] ?: return@mapNotNull null
                val isOsDisabled = pkg in osDisabledSet
                val display = if (isOsDisabled) "$baseLabel (0 MB)" else baseLabel
                Triple(pkg, display, isOsDisabled)
            }
            .sortedBy { it.second.lowercase() }

        if (combined.isEmpty()) {
            pausedAppsContainer.addView(TextView(this).apply {
                text = getString(R.string.paused_apps_empty)
                textSize = 13f
            })
            return
        }

        for ((pkg, label, isOsDisabled) in combined) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 6, 0, 6)
            }
            val labelView = TextView(this).apply {
                text = label
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val resumeBtn = Button(this).apply {
                text = getString(R.string.resume)
                setOnClickListener {
                    prefs.setPaused(pkg, false)
                    if (!isOsDisabled) {
                        if (GameBooster.hasPermission()) {
                            GameBooster.resumeAppAsync(pkg) { _, _ -> }
                        }
                        Toast.makeText(this@SettingsActivity, "Resumed $label", Toast.LENGTH_SHORT).show()
                        refreshPausedAppsUi()
                    } else if (GameBooster.hasPermission()) {
                        GameBooster.resumeAppAsync(pkg) { ok, _ ->
                            if (ok) {
                                AppRepository.invalidate()
                                Toast.makeText(this@SettingsActivity, "Resumed $label", Toast.LENGTH_SHORT).show()
                                refreshPausedAppsUi()
                            } else {
                                openAppInfo(pkg)
                            }
                        }
                    } else {
                        Toast.makeText(
                            this@SettingsActivity,
                            "Shizuku offline — tap Enable here in App Info",
                            Toast.LENGTH_LONG
                        ).show()
                        openAppInfo(pkg)
                    }
                }
            }
            row.addView(labelView)
            row.addView(resumeBtn)
            pausedAppsContainer.addView(row)
        }
    }

    private fun openAppInfo(packageName: String) {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        })
    }

    private fun refreshHiddenAppsUi() {
        hiddenAppsContainer.removeAllViews()
        val hiddenPkgs = prefs.getHiddenPackages()
        val webByPkg = prefs.getWebShortcuts().associateBy { "${WebShortcut.WEB_PREFIX}${it.id}" }
        val launcherApps = getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps

        val resolved = hiddenPkgs.mapNotNull { pkg ->
            when {
                pkg.startsWith(WebShortcut.WEB_PREFIX) -> {
                    val label = webByPkg[pkg]?.label ?: return@mapNotNull null
                    pkg to label
                }
                pkg.startsWith(AppEntry.SHORTCUT_PREFIX) -> {
                    val parsed = AppEntry.parseShortcutKey(pkg) ?: return@mapNotNull null
                    if (launcherApps == null || !launcherApps.hasShortcutHostPermission()) {
                        return@mapNotNull null
                    }
                    val query = LauncherApps.ShortcutQuery().apply {
                        setPackage(parsed.first)
                        setShortcutIds(listOf(parsed.second))
                        setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
                    }
                    val sc = try {
                        launcherApps.getShortcuts(query, Process.myUserHandle())?.firstOrNull()
                    } catch (_: Exception) {
                        null
                    } ?: return@mapNotNull null
                    val label = (sc.shortLabel ?: sc.longLabel)?.toString()?.trim().orEmpty()
                        .ifEmpty { sc.id }
                    pkg to label
                }
                else -> {
                    try {
                        val ai = packageManager.getApplicationInfo(pkg, 0)
                        pkg to packageManager.getApplicationLabel(ai).toString()
                    } catch (_: PackageManager.NameNotFoundException) {
                        null
                    }
                }
            }
        }.sortedBy { it.second.lowercase() }

        if (resolved.isEmpty()) {
            hiddenAppsContainer.addView(TextView(this).apply {
                text = getString(R.string.hidden_apps_empty)
                textSize = 13f
            })
            return
        }

        for ((pkg, label) in resolved) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 6, 0, 6)
            }
            val labelView = TextView(this).apply {
                text = label
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val unhideBtn = Button(this).apply {
                text = getString(R.string.menu_unhide_app)
                setOnClickListener {
                    prefs.setHidden(pkg, false)
                    Toast.makeText(this@SettingsActivity, "Unhidden $label", Toast.LENGTH_SHORT).show()
                    refreshHiddenAppsUi()
                }
            }
            row.addView(labelView)
            row.addView(unhideBtn)
            hiddenAppsContainer.addView(row)
        }
    }

    private fun writeBackup(uri: Uri) {
        try {
            val json = prefs.exportToJson()
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
            } ?: throw IllegalStateException("Could not open output file")
            Toast.makeText(this, "Settings exported", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun readBackup(uri: Uri) {
        try {
            val raw = contentResolver.openInputStream(uri)?.use { input ->
                input.bufferedReader(Charsets.UTF_8).readText()
            } ?: throw IllegalStateException("Could not open file")

            val err = prefs.importFromJson(raw)
            if (err != null) {
                Toast.makeText(this, "Import failed: $err", Toast.LENGTH_LONG).show()
            } else {
                syncPreferenceControls()
                refreshKeepRunningUi()
                refreshPausedAppsUi()
                refreshHiddenAppsUi()
                Toast.makeText(this, "Settings restored", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Import failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun updateGameBoostUi() {
        when {
            GameBooster.hasPermission() -> {
                gameBoostStatus.text = "Status: Active (Shizuku granted)"
                enableGameBoostButton.isEnabled = false
            }
            GameBooster.isShizukuRunning() -> {
                gameBoostStatus.text = "Status: Shizuku running — tap below to grant permission"
                enableGameBoostButton.isEnabled = true
            }
            else -> {
                gameBoostStatus.text = "Status: Shizuku not running"
                enableGameBoostButton.isEnabled = true
            }
        }
    }

    companion object {
        private const val REQ_EXPORT_BACKUP = 4001
        private const val REQ_IMPORT_BACKUP = 4002
    }
}
