package com.hawaiipl.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class MainActivity : Activity() {

    private lateinit var prefs: LauncherPrefs
    private lateinit var searchInput: EditText
    private lateinit var settingsButton: Button
    private lateinit var drawerContainer: LinearLayout
    private lateinit var categoryChipsContainer: LinearLayout
    private lateinit var drawerRecycler: RecyclerView
    private lateinit var dockContainer: LinearLayout
    private lateinit var drawerToggleButton: Button
    private lateinit var adapter: AppGridAdapter

    private var allApps: List<AppEntry> = emptyList()
    private var displayedApps: List<AppEntry> = emptyList()
    private var drawerOpen: Boolean = false
    private var selectedCategory: String = CATEGORY_ALL
    private var appliedColumns: Int = -1
    private var appliedIconSizeDp: Int = -1
    private var appliedSort: String = ""
    private var boostUnavailableNotified: Boolean = false
    private var isLaunchingGame: Boolean = false

    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            AppRepository.invalidate()
            IconCache.trim()
            loadApps(forceReload = true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = LauncherPrefs(this)
        searchInput = findViewById(R.id.searchInput)
        settingsButton = findViewById(R.id.settingsButton)
        drawerContainer = findViewById(R.id.drawerContainer)
        categoryChipsContainer = findViewById(R.id.categoryChipsContainer)
        drawerRecycler = findViewById(R.id.appDrawerRecycler)
        dockContainer = findViewById(R.id.dockContainer)
        drawerToggleButton = findViewById(R.id.drawerToggleButton)

        adapter = AppGridAdapter(
            pm = packageManager,
            onAppClick = { launchApp(it) },
            onAppLongClick = { showAppMenu(it) }
        )
        drawerRecycler.adapter = adapter
        drawerRecycler.itemAnimator = null // Zero animation overhead on low-end GPU

        settingsButton.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        drawerToggleButton.setOnClickListener {
            setDrawerVisible(!drawerOpen)
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s?.toString().orEmpty()
                if (query.isNotEmpty() && !drawerOpen) {
                    setDrawerVisible(true)
                }
                refreshDrawerList()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        searchInput.setOnEditorActionListener { _, actionId, event ->
            val isGo = actionId == EditorInfo.IME_ACTION_GO ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (isGo && displayedApps.isNotEmpty()) {
                launchApp(displayedApps.first())
                true
            } else {
                false
            }
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(packageChangeReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(packageChangeReceiver, filter)
        }

        refreshCategoryChips()
        applySettingsIfChanged()
        loadApps(forceReload = false)
    }

    override fun onResume() {
        super.onResume()
        prefs.invalidateCache()
        applySettingsIfChanged()
        refreshCategoryChips()
        refreshDrawerList()
        refreshDock()
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(packageChangeReceiver)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            IconCache.trim()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (drawerOpen || searchInput.text.isNotEmpty()) {
            searchInput.setText("")
            setDrawerVisible(false)
            hideKeyboard()
        }
        // Intentionally do not call super.onBackPressed() on home screen
    }

    private fun loadApps(forceReload: Boolean) {
        AppRepository.loadApps(this, forceReload) { apps ->
            allApps = apps
            refreshDrawerList()
            refreshDock()
        }
    }

    private fun applySettingsIfChanged() {
        val cols = prefs.gridColumns
        val iconDp = prefs.iconSizeDp
        val sort = prefs.sortOrder

        if (cols != appliedColumns) {
            drawerRecycler.layoutManager = if (cols <= 1) {
                LinearLayoutManager(this)
            } else {
                GridLayoutManager(this, cols)
            }
            appliedColumns = cols
        }

        if (iconDp != appliedIconSizeDp || sort != appliedSort) {
            appliedIconSizeDp = iconDp
            appliedSort = sort
            refreshDrawerList()
            refreshDock()
        }
    }

    private fun setDrawerVisible(visible: Boolean) {
        drawerOpen = visible
        drawerContainer.visibility = if (visible) View.VISIBLE else View.GONE
        drawerToggleButton.setText(if (visible) R.string.close_drawer else R.string.all_apps)
        if (!visible) {
            if (searchInput.text.isNotEmpty()) {
                searchInput.setText("")
            }
            hideKeyboard()
        } else {
            refreshCategoryChips()
            refreshDrawerList()
        }
    }

    private fun refreshCategoryChips() {
        categoryChipsContainer.removeAllViews()
        val categories = listOf(CATEGORY_ALL) + prefs.getAllCategories()
        if (!categories.contains(selectedCategory)) {
            selectedCategory = CATEGORY_ALL
        }

        val hPad = dpToPx(12)
        val vPad = dpToPx(6)
        val marginEnd = dpToPx(6)

        for (cat in categories) {
            val isSelected = cat == selectedCategory
            val chip = TextView(this).apply {
                text = if (cat == CATEGORY_ALL) getString(R.string.category_all) else cat
                textSize = 13f
                setPadding(hPad, vPad, hPad, vPad)
                setTextColor(if (isSelected) Color.BLACK else Color.WHITE)
                setBackgroundColor(if (isSelected) Color.WHITE else Color.parseColor("#33FFFFFF"))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    this.marginEnd = marginEnd
                }
                setOnClickListener {
                    if (selectedCategory != cat) {
                        selectedCategory = cat
                        refreshCategoryChips()
                        refreshDrawerList()
                    }
                }
            }
            categoryChipsContainer.addView(chip)
        }
    }

    private fun refreshDrawerList() {
        val query = searchInput.text.toString().trim().lowercase()
        val hidden = prefs.getHiddenPackages()
        val filtered = allApps.filter { app ->
            if (app.packageName in hidden) return@filter false
            val matchesCategory = selectedCategory == CATEGORY_ALL ||
                prefs.getEffectiveCategory(app) == selectedCategory
            val matchesQuery = query.isEmpty() || app.label.lowercase().contains(query)
            matchesCategory && matchesQuery
        }

        displayedApps = when (prefs.sortOrder) {
            LauncherPrefs.SORT_MOST_USED -> filtered.sortedWith(
                compareByDescending<AppEntry> { prefs.getLaunchCount(it.packageName) }
                    .thenBy { it.label.lowercase() }
            )
            else -> filtered.sortedBy { it.label.lowercase() }
        }

        val iconPx = dpToPx(prefs.iconSizeDp)
        adapter.submit(displayedApps, iconPx, prefs.gridColumns <= 1)
    }

    private fun refreshDock() {
        dockContainer.removeAllViews()
        val pinned = prefs.getPinnedPackages()
        if (pinned.isEmpty()) return

        val appByPkg = allApps.associateBy { it.packageName }
        val iconPx = dpToPx(44)
        val padPx = dpToPx(6)

        for (pkg in pinned) {
            val app = appByPkg[pkg] ?: continue
            val iv = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(iconPx + padPx * 2, iconPx + padPx * 2).apply {
                    gravity = Gravity.CENTER
                }
                setPadding(padPx, padPx, padPx, padPx)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = app.label
                setOnClickListener { launchApp(app) }
                setOnLongClickListener {
                    showAppMenu(app)
                    true
                }
            }
            IconCache.loadIcon(packageManager, resources, app.packageName, app.activityName, iconPx, iv)
            dockContainer.addView(iv)
        }
    }

    private fun launchApp(app: AppEntry) {
        val isGame = prefs.getEffectiveCategory(app) == LauncherPrefs.CAT_GAMES
        if (!isGame) {
            startAppNow(app)
            return
        }

        if (GameBooster.hasPermission()) {
            if (isLaunchingGame) return
            isLaunchingGame = true
            GameBooster.boostAsync(this, app.packageName) {
                isLaunchingGame = false
                startAppNow(app)
            }
        } else {
            if (!boostUnavailableNotified) {
                boostUnavailableNotified = true
                Toast.makeText(this, R.string.game_boost_unavailable_toast, Toast.LENGTH_SHORT).show()
            }
            startAppNow(app)
        }
    }

    private fun startAppNow(app: AppEntry) {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = ComponentName(app.packageName, app.activityName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        }
        try {
            prefs.incrementLaunchCount(app.packageName)
            startActivity(intent)
            setDrawerVisible(false)
        } catch (_: Exception) {
            Toast.makeText(this, "Could not open ${app.label}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAppMenu(app: AppEntry) {
        val pinned = prefs.isPinned(app.packageName)
        val pinLabel = getString(if (pinned) R.string.menu_unpin_home else R.string.menu_pin_home)
        val currentCat = prefs.getEffectiveCategory(app)
        val catLabel = if (currentCat != null) {
            "${getString(R.string.menu_set_category)} ($currentCat)"
        } else {
            getString(R.string.menu_set_category)
        }
        val hidden = prefs.isHidden(app.packageName)
        val hideLabel = getString(if (hidden) R.string.menu_unhide_app else R.string.menu_hide_app)

        val options = arrayOf(
            getString(R.string.menu_app_info),
            getString(R.string.menu_uninstall),
            pinLabel,
            catLabel,
            hideLabel
        )

        AlertDialog.Builder(this)
            .setTitle(app.label)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openAppInfo(app.packageName)
                    1 -> uninstallApp(app.packageName)
                    2 -> {
                        val added = prefs.togglePinned(app.packageName)
                        if (!pinned && !added) {
                            Toast.makeText(this, "Dock is full (max ${LauncherPrefs.MAX_DOCK_ITEMS})", Toast.LENGTH_SHORT).show()
                        }
                        refreshDock()
                    }
                    3 -> showCategoryPicker(app)
                    4 -> {
                        val nowHidden = prefs.toggleHidden(app.packageName)
                        val msg = if (nowHidden) {
                            "Hidden ${app.label} (unhide in Settings)"
                        } else {
                            "Restored ${app.label}"
                        }
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                        refreshDrawerList()
                    }
                }
            }
            .show()
    }

    private fun showCategoryPicker(app: AppEntry) {
        val categories = prefs.getAllCategories()
        val items = (categories + listOf(
            getString(R.string.category_add_new),
            getString(R.string.category_none)
        )).toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Category: ${app.label}")
            .setItems(items) { _, which ->
                when {
                    which < categories.size -> {
                        prefs.setCategoryOverride(app.packageName, categories[which])
                        refreshDrawerList()
                    }
                    which == categories.size -> showNewCategoryDialog(app)
                    else -> {
                        prefs.setCategoryOverride(app.packageName, null)
                        refreshDrawerList()
                    }
                }
            }
            .show()
    }

    private fun showNewCategoryDialog(app: AppEntry) {
        val input = EditText(this).apply {
            hint = "Category name"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle("New category")
            .setView(input)
            .setPositiveButton("Add") { _, _ ->
                val created = prefs.addCustomCategory(input.text.toString())
                if (created != null) {
                    prefs.setCategoryOverride(app.packageName, created)
                    refreshCategoryChips()
                    refreshDrawerList()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openAppInfo(packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(intent)
    }

    private fun uninstallApp(packageName: String) {
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:$packageName")
        }
        startActivity(intent)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(searchInput.windowToken, 0)
        searchInput.clearFocus()
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()

    companion object {
        private const val CATEGORY_ALL = "__ALL__"
    }
}
