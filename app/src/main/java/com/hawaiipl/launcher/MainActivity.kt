package com.hawaiipl.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.AlarmClock
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.text.format.DateFormat
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var prefs: LauncherPrefs
    private lateinit var searchInput: EditText
    private lateinit var systemMonitorButton: Button
    private lateinit var settingsButton: Button
    private lateinit var homeClockContainer: LinearLayout
    private lateinit var homeClockHitbox: LinearLayout
    private lateinit var homeClockText: TextView
    private lateinit var homeDateText: TextView
    private lateinit var drawerContainer: LinearLayout
    private lateinit var categoryChipsContainer: LinearLayout
    private lateinit var addWebsiteButton: Button
    private lateinit var drawerRecycler: RecyclerView
    private lateinit var dockContainer: LinearLayout
    private lateinit var drawerToggleButton: Button
    private lateinit var adapter: AppGridAdapter

    private val mainHandler = Handler(Looper.getMainLooper())
    private val grayscaleFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
    private var installedApps: List<AppEntry> = emptyList()
    private var displayedApps: List<AppEntry> = emptyList()
    private var drawerOpen: Boolean = false
    private var selectedCategory: String = CATEGORY_ALL
    private var appliedColumns: Int = -1
    private var appliedIconSizeDp: Int = -1
    private var appliedSort: String = ""
    private var boostUnavailableNotified: Boolean = false
    private var isLaunchingGame: Boolean = false
    private var clockReceiverRegistered: Boolean = false

    private val debouncedPackageReload = Runnable {
        AppRepository.invalidate()
        loadApps(forceReload = true)
    }

    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_PACKAGE_CHANGED &&
                intent.getBooleanExtra(Intent.EXTRA_DONT_KILL_APP, false)
            ) {
                return
            }
            val changedPkg = intent.data?.schemeSpecificPart
            if (!changedPkg.isNullOrBlank()) {
                IconCache.evict(changedPkg)
            }
            mainHandler.removeCallbacks(debouncedPackageReload)
            mainHandler.postDelayed(debouncedPackageReload, 600L)
        }
    }

    private val clockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            updateHomeClock()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = LauncherPrefs(this)
        searchInput = findViewById(R.id.searchInput)
        systemMonitorButton = findViewById(R.id.systemMonitorButton)
        settingsButton = findViewById(R.id.settingsButton)
        homeClockContainer = findViewById(R.id.homeClockContainer)
        homeClockHitbox = findViewById(R.id.homeClockHitbox)
        homeClockText = findViewById(R.id.homeClockText)
        homeDateText = findViewById(R.id.homeDateText)
        drawerContainer = findViewById(R.id.drawerContainer)
        categoryChipsContainer = findViewById(R.id.categoryChipsContainer)
        addWebsiteButton = findViewById(R.id.addWebsiteButton)
        drawerRecycler = findViewById(R.id.appDrawerRecycler)
        dockContainer = findViewById(R.id.dockContainer)
        drawerToggleButton = findViewById(R.id.drawerToggleButton)

        adapter = AppGridAdapter(
            onAppClick = { launchApp(it) },
            onAppLongClick = { showAppMenu(it) }
        )
        drawerRecycler.adapter = adapter
        drawerRecycler.itemAnimator = null

        homeClockHitbox.setOnClickListener { openClockApp() }

        systemMonitorButton.setOnClickListener {
            startActivity(Intent(this, SystemMonitorActivity::class.java))
        }

        settingsButton.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        addWebsiteButton.setOnClickListener {
            showAddWebsiteDialog()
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

        installedApps = AppRepository.loadCachedSync(this)
        updateHomeClock()
        refreshCategoryChips()
        applySettingsIfChanged()
        refreshDrawerList()
        refreshDock()

        loadApps(forceReload = true)
    }

    override fun onStart() {
        super.onStart()
        updateHomeClock()
        if (!clockReceiverRegistered) {
            val f = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
            registerReceiver(clockReceiver, f)
            clockReceiverRegistered = true
        }
    }

    override fun onStop() {
        super.onStop()
        if (clockReceiverRegistered) {
            try {
                unregisterReceiver(clockReceiver)
            } catch (_: Exception) {
            }
            clockReceiverRegistered = false
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        isLaunchingGame = false
        if (drawerOpen || searchInput.text.isNotEmpty()) {
            searchInput.setText("")
            setDrawerVisible(false)
            hideKeyboard()
        }
    }

    override fun onResume() {
        super.onResume()
        isLaunchingGame = false
        prefs.invalidateCache()
        updateHomeClock()
        applySettingsIfChanged()
        refreshCategoryChips()
        if (installedApps.isEmpty() || AppRepository.consumeReloadFlag()) {
            loadApps(forceReload = true)
        } else {
            refreshDrawerList()
            refreshDock()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacks(debouncedPackageReload)
        try {
            unregisterReceiver(packageChangeReceiver)
        } catch (_: Exception) {
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                IconCache.trim()
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                IconCache.trimHalf()
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (drawerOpen || searchInput.text.isNotEmpty()) {
            searchInput.setText("")
            setDrawerVisible(false)
            hideKeyboard()
        }
    }

    private fun updateHomeClock() {
        val now = Date()
        val timeFmt = if (DateFormat.is24HourFormat(this)) "HH:mm" else "h:mm a"
        homeClockText.text = SimpleDateFormat(timeFmt, Locale.getDefault()).format(now)
        homeDateText.text = SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(now)
    }

    private fun openClockApp() {
        try {
            startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            })
        } catch (_: Exception) {
            Toast.makeText(this, "No Clock app found", Toast.LENGTH_SHORT).show()
        }
    }

    private fun allEntries(): List<AppEntry> {
        val webEntries = prefs.getWebShortcuts().map { it.toAppEntry() }
        return if (webEntries.isEmpty()) installedApps else installedApps + webEntries
    }

    private fun loadApps(forceReload: Boolean) {
        AppRepository.loadApps(this, forceReload) { apps ->
            if (apps != installedApps) {
                installedApps = apps
                refreshDrawerList()
                refreshDock()
            }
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
        homeClockContainer.visibility = if (visible) View.GONE else View.VISIBLE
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

    private fun refreshDrawerList(forceNotify: Boolean = false) {
        val query = searchInput.text.toString().trim().lowercase()
        val hidden = prefs.getHiddenPackages()
        val paused = prefs.getPausedPackages()
        val filtered = allEntries().filter { app ->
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
        adapter.submit(displayedApps, iconPx, prefs.gridColumns <= 1, paused, forceNotify)
    }

    private fun refreshDock() {
        dockContainer.removeAllViews()
        val pinned = prefs.getPinnedPackages()
        if (pinned.isEmpty()) return

        val entryByPkg = allEntries().associateBy { it.packageName }
        val paused = prefs.getPausedPackages()
        val iconPx = dpToPx(44)
        val padPx = dpToPx(6)

        for (pkg in pinned) {
            val app = entryByPkg[pkg] ?: continue
            val isPaused = pkg in paused
            val iv = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(iconPx + padPx * 2, iconPx + padPx * 2).apply {
                    gravity = Gravity.CENTER
                }
                setPadding(padPx, padPx, padPx, padPx)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = app.label
                colorFilter = if (isPaused) grayscaleFilter else null
                alpha = if (isPaused) 0.45f else 1.0f
                setOnClickListener { launchApp(app) }
                setOnLongClickListener {
                    showAppMenu(app)
                    true
                }
            }
            IconCache.loadIcon(this, app.packageName, app.activityName, iconPx, iv)
            dockContainer.addView(iv)
        }
    }

    private fun launchApp(app: AppEntry) {
        if (app.isWebShortcut) {
            startWebShortcut(app)
            return
        }
        if (app.isPinnedShortcut) {
            startPinnedShortcut(app)
            return
        }

        if (prefs.isPaused(app.packageName)) {
            AlertDialog.Builder(this)
                .setTitle("${app.label} is paused")
                .setMessage("Resume ${app.label} to open it, or open App Info to force stop it.")
                .setPositiveButton("Resume & Open") { _, _ ->
                    prefs.setPaused(app.packageName, false)
                    refreshDrawerList()
                    refreshDock()
                    if (GameBooster.hasPermission()) {
                        GameBooster.resumeAppAsync(app.packageName) { _, _ -> }
                    }
                    launchRealApp(app)
                }
                .setNeutralButton("Force Stop (App Info)") { _, _ ->
                    openAppInfo(app.packageName)
                }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }

        launchRealApp(app)
    }

    private fun launchRealApp(app: AppEntry) {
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

    private fun startWebShortcut(app: AppEntry) {
        val url = app.webUrl ?: return
        prefs.incrementLaunchCount(app.packageName)
        val intent = Intent(this, WebShortcutActivity::class.java).apply {
            putExtra(WebShortcutActivity.EXTRA_URL, url)
            putExtra(WebShortcutActivity.EXTRA_ENABLE_JS, app.enableJs)
        }
        startActivity(intent)
        setDrawerVisible(false)
    }

    private fun startPinnedShortcut(app: AppEntry) {
        val pkg = app.shortcutPkg ?: return
        val id = app.shortcutId ?: return
        val launcherApps = getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
        try {
            if (launcherApps == null) throw IllegalStateException("LauncherApps unavailable")
            prefs.incrementLaunchCount(app.packageName)
            launcherApps.startShortcut(pkg, id, null, null, Process.myUserHandle())
            setDrawerVisible(false)
        } catch (_: Exception) {
            Toast.makeText(this, "Could not open ${app.label}", Toast.LENGTH_SHORT).show()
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

    private fun showAddWebsiteDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dpToPx(16)
            setPadding(pad, pad, pad, 0)
        }
        val urlInput = EditText(this).apply {
            hint = "URL (e.g. wikipedia.org)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
        }
        val labelInput = EditText(this).apply {
            hint = "Label (optional)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            setSingleLine(true)
        }
        val jsCheck = CheckBox(this).apply {
            text = "Enable JavaScript"
            isChecked = true
        }
        val jsHelper = TextView(this).apply {
            text = "Enable for most web apps — required for offline support."
            textSize = 12f
            setPadding(dpToPx(8), 0, dpToPx(8), dpToPx(4))
        }
        container.addView(urlInput)
        container.addView(labelInput)
        container.addView(jsCheck)
        container.addView(jsHelper)

        AlertDialog.Builder(this)
            .setTitle("Add website shortcut")
            .setView(container)
            .setPositiveButton("Add") { _, _ ->
                var rawUrl = urlInput.text.toString().trim()
                if (rawUrl.isEmpty()) {
                    Toast.makeText(this, "Enter a URL", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (!rawUrl.startsWith("http://", ignoreCase = true) &&
                    !rawUrl.startsWith("https://", ignoreCase = true)
                ) {
                    rawUrl = "https://$rawUrl"
                }
                val host = try {
                    Uri.parse(rawUrl).host.orEmpty()
                } catch (_: Exception) {
                    ""
                }
                if (host.isBlank()) {
                    Toast.makeText(this, "Invalid URL", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val label = labelInput.text.toString().trim()
                    .ifEmpty { host.removePrefix("www.") }
                val id = System.currentTimeMillis().toString()
                val shortcut = WebShortcut(id, rawUrl, label, jsCheck.isChecked)
                prefs.addWebShortcut(shortcut)
                refreshDrawerList()
                FaviconFetcher.fetchAsync(this, shortcut) {
                    refreshDrawerList(forceNotify = true)
                    refreshDock()
                }
                Toast.makeText(this, "Added $label", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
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

        if (app.isWebShortcut) {
            val options = arrayOf(pinLabel, catLabel, hideLabel, getString(R.string.menu_delete_shortcut))
            AlertDialog.Builder(this)
                .setTitle(app.label)
                .setItems(options) { _, which ->
                    when (which) {
                        0 -> {
                            val added = prefs.togglePinned(app.packageName)
                            if (!pinned && !added) {
                                Toast.makeText(this, "Dock is full (max ${LauncherPrefs.MAX_DOCK_ITEMS})", Toast.LENGTH_SHORT).show()
                            }
                            refreshDock()
                        }
                        1 -> showCategoryPicker(app)
                        2 -> {
                            val nowHidden = prefs.toggleHidden(app.packageName)
                            Toast.makeText(
                                this,
                                if (nowHidden) "Hidden ${app.label} (unhide in Settings)" else "Restored ${app.label}",
                                Toast.LENGTH_SHORT
                            ).show()
                            refreshDrawerList()
                        }
                        3 -> {
                            val id = app.packageName.removePrefix(WebShortcut.WEB_PREFIX)
                            prefs.deleteWebShortcut(id)
                            FaviconFetcher.deleteFavicon(this, id)
                            IconCache.evict(app.packageName)
                            refreshDrawerList()
                            refreshDock()
                            Toast.makeText(this, "Deleted ${app.label}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                .show()
            return
        }

        if (app.isPinnedShortcut) {
            val options = arrayOf(pinLabel, catLabel, hideLabel, getString(R.string.menu_remove_pinned_shortcut))
            AlertDialog.Builder(this)
                .setTitle(app.label)
                .setItems(options) { _, which ->
                    when (which) {
                        0 -> {
                            val added = prefs.togglePinned(app.packageName)
                            if (!pinned && !added) {
                                Toast.makeText(this, "Dock is full (max ${LauncherPrefs.MAX_DOCK_ITEMS})", Toast.LENGTH_SHORT).show()
                            }
                            refreshDock()
                        }
                        1 -> showCategoryPicker(app)
                        2 -> {
                            val nowHidden = prefs.toggleHidden(app.packageName)
                            Toast.makeText(
                                this,
                                if (nowHidden) "Hidden ${app.label} (unhide in Settings)" else "Restored ${app.label}",
                                Toast.LENGTH_SHORT
                            ).show()
                            refreshDrawerList()
                        }
                        3 -> {
                            val pkg = app.shortcutPkg
                            val id = app.shortcutId
                            if (pkg != null && id != null && AppRepository.unpinShortcut(this, pkg, id)) {
                                prefs.removePinned(app.packageName)
                                prefs.setHidden(app.packageName, false)
                                loadApps(forceReload = true)
                                Toast.makeText(this, "Removed ${app.label}", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(this, "Could not remove ${app.label}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
                .show()
            return
        }

        val isPaused = prefs.isPaused(app.packageName)
        val pauseLabel = getString(if (isPaused) R.string.menu_resume_app else R.string.menu_pause_app)

        val options = arrayOf(
            pauseLabel,
            getString(R.string.menu_app_info),
            getString(R.string.menu_permissions),
            getString(R.string.menu_uninstall),
            pinLabel,
            catLabel,
            hideLabel
        )

        AlertDialog.Builder(this)
            .setTitle(app.label)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> togglePauseApp(app)
                    1 -> openAppInfo(app.packageName)
                    2 -> showPermissionsDialog(app)
                    3 -> uninstallApp(app.packageName)
                    4 -> {
                        val added = prefs.togglePinned(app.packageName)
                        if (!pinned && !added) {
                            Toast.makeText(this, "Dock is full (max ${LauncherPrefs.MAX_DOCK_ITEMS})", Toast.LENGTH_SHORT).show()
                        }
                        refreshDock()
                    }
                    5 -> showCategoryPicker(app)
                    6 -> {
                        val nowHidden = prefs.toggleHidden(app.packageName)
                        Toast.makeText(
                            this,
                            if (nowHidden) "Hidden ${app.label} (unhide in Settings)" else "Restored ${app.label}",
                            Toast.LENGTH_SHORT
                        ).show()
                        refreshDrawerList()
                    }
                }
            }
            .show()
    }

    private fun togglePauseApp(app: AppEntry) {
        if (!prefs.isPaused(app.packageName) && GameBooster.isProtected(app.packageName)) {
            Toast.makeText(this, "${app.label} is a protected system app", Toast.LENGTH_SHORT).show()
            return
        }
        val nowPaused = prefs.togglePaused(app.packageName)
        refreshDrawerList()
        refreshDock()
        if (nowPaused) {
            if (GameBooster.hasPermission()) {
                GameBooster.smartPauseAsync(this, app.packageName) { ok, msg ->
                    if (ok) AppRepository.invalidate()
                    Toast.makeText(
                        this,
                        if (ok) "Paused ${app.label} ($msg)" else "Paused ${app.label} (offline)",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                Toast.makeText(this, "Paused ${app.label} (offline)", Toast.LENGTH_SHORT).show()
            }
        } else {
            if (GameBooster.hasPermission()) {
                GameBooster.resumeAppAsync(app.packageName) { ok, _ ->
                    if (ok) AppRepository.invalidate()
                }
            }
            Toast.makeText(this, "Resumed ${app.label}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showPermissionsDialog(app: AppEntry) {
        val pi = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(
                    app.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
            }
        } catch (_: Exception) {
            null
        }

        val req = pi?.requestedPermissions ?: emptyArray()
        val flags = pi?.requestedPermissionsFlags ?: IntArray(0)
        val granted = mutableSetOf<String>()
        val requested = mutableSetOf<String>()
        for (i in req.indices) {
            val p = req[i]
            requested.add(p)
            if (i < flags.size && (flags[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0) {
                granted.add(p)
            }
        }

        val groups = listOf(
            "Camera" to listOf("android.permission.CAMERA"),
            "Microphone" to listOf("android.permission.RECORD_AUDIO"),
            "Location" to listOf(
                "android.permission.ACCESS_FINE_LOCATION",
                "android.permission.ACCESS_COARSE_LOCATION",
                "android.permission.ACCESS_BACKGROUND_LOCATION"
            ),
            "Contacts" to listOf("android.permission.READ_CONTACTS", "android.permission.WRITE_CONTACTS"),
            "SMS / Phone" to listOf(
                "android.permission.READ_SMS",
                "android.permission.SEND_SMS",
                "android.permission.CALL_PHONE",
                "android.permission.READ_CALL_LOG"
            ),
            "Storage / Media" to listOf(
                "android.permission.READ_EXTERNAL_STORAGE",
                "android.permission.WRITE_EXTERNAL_STORAGE",
                "android.permission.READ_MEDIA_IMAGES",
                "android.permission.READ_MEDIA_VIDEO"
            )
        )

        val summary = buildString {
            var any = false
            for ((name, perms) in groups) {
                val hasReq = perms.any { it in requested }
                if (!hasReq) continue
                any = true
                val isGranted = perms.any { it in granted }
                append(if (isGranted) "● " else "○ ")
                append(name)
                append(if (isGranted) " — GRANTED\n" else " — Not granted\n")
            }
            if (!any) append("No sensitive permissions requested.")
        }.trim()

        AlertDialog.Builder(this)
            .setTitle("Permissions: ${app.label}")
            .setMessage(summary)
            .setPositiveButton("Manage in App Info") { _, _ -> openAppInfo(app.packageName) }
            .setNegativeButton("Close", null)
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
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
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
