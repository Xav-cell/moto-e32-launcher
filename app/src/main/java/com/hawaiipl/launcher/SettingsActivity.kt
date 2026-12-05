package com.hawaiipl.launcher

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Button
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku

class SettingsActivity : Activity() {

    private lateinit var gameBoostStatus: TextView
    private lateinit var enableGameBoostButton: Button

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val prefs = LauncherPrefs(this)

        val iconGroup = findViewById<RadioGroup>(R.id.iconSizeGroup)
        when (prefs.iconSizeDp) {
            40 -> iconGroup.check(R.id.iconSmall)
            56 -> iconGroup.check(R.id.iconLarge)
            else -> iconGroup.check(R.id.iconMedium)
        }
        iconGroup.setOnCheckedChangeListener { _, checkedId ->
            prefs.iconSizeDp = when (checkedId) {
                R.id.iconSmall -> 40
                R.id.iconLarge -> 56
                else -> 48
            }
        }

        val colsGroup = findViewById<RadioGroup>(R.id.columnsGroup)
        when (prefs.gridColumns) {
            1 -> colsGroup.check(R.id.cols1)
            3 -> colsGroup.check(R.id.cols3)
            5 -> colsGroup.check(R.id.cols5)
            else -> colsGroup.check(R.id.cols4)
        }
        colsGroup.setOnCheckedChangeListener { _, checkedId ->
            prefs.gridColumns = when (checkedId) {
                R.id.cols1 -> 1
                R.id.cols3 -> 3
                R.id.cols5 -> 5
                else -> 4
            }
        }

        val sortGroup = findViewById<RadioGroup>(R.id.sortGroup)
        when (prefs.sortOrder) {
            LauncherPrefs.SORT_MOST_USED -> sortGroup.check(R.id.sortMostUsed)
            else -> sortGroup.check(R.id.sortAlpha)
        }
        sortGroup.setOnCheckedChangeListener { _, checkedId ->
            prefs.sortOrder = when (checkedId) {
                R.id.sortMostUsed -> LauncherPrefs.SORT_MOST_USED
                else -> LauncherPrefs.SORT_ALPHA
            }
        }

        findViewById<Button>(R.id.changeWallpaperButton).setOnClickListener {
            val intent = Intent(Intent.ACTION_SET_WALLPAPER)
            startActivity(Intent.createChooser(intent, getString(R.string.change_wallpaper)))
        }

        gameBoostStatus = findViewById(R.id.gameBoostStatus)
        enableGameBoostButton = findViewById(R.id.enableGameBoostButton)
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

        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
        updateGameBoostUi()
    }

    override fun onResume() {
        super.onResume()
        updateGameBoostUi()
    }

    override fun onDestroy() {
        super.onDestroy()
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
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
}
