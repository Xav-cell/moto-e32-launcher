package com.hawaiipl.launcher

import android.Manifest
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
    private var installedApps: List<AppEntry> = emptyList()
    private var displayedApps: List<AppEntry> = emptyList()
    private var drawerOpen: Boolean = false
    private var selectedCategory: String = CATEGORY_ALL
    private var appliedColumns: Int = -1
    private var appliedIconSizeDp: Int = -1
    private var appliedSort: String = ""
    private var boostUnavailableNotified: Boolean = false
    private var isLaunchingGame: Boolean = false
    private var timeReceiverRegistered: Boolean = false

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

    private val timeTickReceiver = object : BroadcastReceiver() {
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

        homeClockContainer.setOnClickListener {
            try {
                startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }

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

        updateHomeClock()
        refreshCategoryChips()
        applySettingsIfChanged()
        loadApps(forceReload = false)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        isLaunchingGame = false
        if (drawerOpen || searchInput.text.isNotEmpty()) {
            setDrawerVisible(false)
        }
        hideKeyboard()
        updateHomeClock()
    }

    override fun onStart() {
        super.onStart()
        updateHomeClock()
        if (!timeReceiverRegistered) {
            val timeFilter = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(timeTickReceiver, timeFilter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(timeTickReceiver, timeFilter)
            }
            timeReceiverRegistered = true
        }
    }

    override fun onStop() {
        super.onStop()
        if (timeReceiverRegistered) {
            try {
                unregisterReceiver(timeTickReceiver)
            } catch (_: Exception) {
            }
            timeReceiverRegistered = false
        }
    }

    override fun onResume() {
        super.onResume()
        isLaunchingGame = false
        updateHomeClock()
        prefs.invalidateCache()
        applySettingsIfChanged()
        refreshCategoryChips()
        if (AppRepository.consumeReloadFlag() || installedApps.isEmpty()) {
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
        val timePattern = if (DateFormat.is24HourFormat(this)) "HH:mm" else "h:mm a"
        homeClockText.text = SimpleDateFormat(timePattern, Locale.getDefault()).format(now)
        homeDateText.text = SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(now)
    }

    private fun allEntries(): List<AppEntry> {
        val webEntries = prefs.getWebShortcuts().map { it.toAppEntry() }
        return if (webEntries.isEmpty()) installedApps else installedApps + webEntries
    }

    private fun loadApps(forceReload: Boolean) {
        AppRepository.loadApps(this, forceReload) { apps ->
            installedApps = apps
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
        adapter.submit(displayedApps, iconPx, prefs.gridColumns <= 1, forceNotify)
    }

    private fun refreshDock() {
        dockContainer.removeAllViews()
        val pinned = prefs.getPinnedPackages()
        if (pinned.isEmpty()) return

        val entryByPkg = allEntries().associateBy { it.packageName }
        val iconPx = dpToPx(44)
        val padPx = dpToPx(6)

        for (pkg in pinned) {
            val app = entryByPkg[pkg] ?: continue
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
            val options = arrayOf(
                pinLabel,
                catLabel,
                hideLabel,
                getString(R.string.menu_delete_shortcut)
            )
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
            val options = arrayOf(
                pinLabel,
                catLabel,
                hideLabel,
                getString(R.string.menu_remove_pinned_shortcut)
            )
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

        val options = arrayOf(
            getString(R.string.menu_app_info),
            getString(R.string.menu_permissions),
            getString(R.string.menu_pause_app),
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
                    1 -> showPermissionsDialog(app)
                    2 -> confirmPauseApp(app)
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

    private fun confirmPauseApp(app: AppEntry) {
        if (GameBooster.isProtectedPackage(app.packageName)) {
            Toast.makeText(this, "${app.label} is a protected system app", Toast.LENGTH_SHORT).show()
            return
        }
        if (!GameBooster.isShizukuRunning()) {
            Toast.makeText(this, "Start Shizuku first to pause apps", Toast.LENGTH_LONG).show()
            return
        }
        if (!GameBooster.hasPermission()) {
            GameBooster.requestPermission()
            Toast.makeText(this, "Grant Shizuku permission, then tap Pause app again", Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Pause ${app.label}?")
            .setMessage("This freezes ${app.label} completely until you manually tap Resume in Launcher Settings → Paused apps.")
            .setPositiveButton("Pause") { _, _ ->
                GameBooster.pauseAppAsync(app.packageName) { ok, msg ->
                    if (ok) {
                        IconCache.evict(app.packageName)
                        AppRepository.invalidate()
                        loadApps(forceReload = true)
                        Toast.makeText(this, "Paused ${app.label} (resume in Settings)", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "Could not pause: $msg", Toast.LENGTH_LONG).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showPermissionsDialog(app: AppEntry) {
        val pkgInfo = try {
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
            Toast.makeText(this, "Could not read permissions for ${app.label}", Toast.LENGTH_SHORT).show()
            return
        }

        val reqPerms = pkgInfo.requestedPermissions ?: emptyArray()
        val reqFlags = pkgInfo.requestedPermissionsFlags ?: IntArray(0)
        val statusByPerm = HashMap<String, Boolean>()
        for (i in reqPerms.indices) {
            val granted = i < reqFlags.size &&
                (reqFlags[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0
            statusByPerm[reqPerms[i]] = granted
        }

        val groups = listOf(
            "Camera" to listOf(Manifest.permission.CAMERA),
            "Microphone" to listOf(Manifest.permission.RECORD_AUDIO),
            "Location" to listOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
                "android.permission.ACCESS_BACKGROUND_LOCATION"
            ),
            "Contacts" to listOf(
                Manifest.permission.READ_CONTACTS,
                Manifest.permission.WRITE_CONTACTS,
                Manifest.permission.GET_ACCOUNTS
            ),
            "SMS / Phone" to listOf(
                Manifest.permission.READ_SMS,
                Manifest.permission.SEND_SMS,
                Manifest.permission.RECEIVE_SMS,
                Manifest.permission.READ_CALL_LOG,
                Manifest.permission.CALL_PHONE,
                Manifest.permission.READ_PHONE_STATE
            ),
            "Storage / Media" to listOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
                "android.permission.READ_MEDIA_IMAGES",
                "android.permission.READ_MEDIA_VIDEO",
                "android.permission.READ_MEDIA_AUDIO"
            )
        )

        val lines = mutableListOf<String>()
        for ((groupName, perms) in groups) {
            val requested = perms.filter { it in statusByPerm }
            if (requested.isEmpty()) continue
            val anyGranted = requested.any { statusByPerm[it] == true }
            val state = if (anyGranted) "GRANTED" else "Not granted"
            lines.add("$groupName: $state")
        }

        val message = if (lines.isEmpty()) {
            "No sensitive permissions (Camera, Microphone, Location, Contacts, SMS/Phone, Storage) requested."
        } else {
            lines.joinToString("\n")
        }

        AlertDialog.Builder(this)
            .setTitle("Permissions: ${app.label}")
            .setMessage(message)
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
            data = Uri.fromParts("package", packageName, null)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Could not launch uninstaller", Toast.LENGTH_SHORT).show()
        }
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
