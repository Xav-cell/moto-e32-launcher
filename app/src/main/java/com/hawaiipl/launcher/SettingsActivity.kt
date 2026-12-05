package com.hawaiipl.launcher

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.RadioGroup

class SettingsActivity : Activity() {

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
    }
}
