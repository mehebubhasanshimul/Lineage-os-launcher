package com.cyberteamhelp.oslauncher

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.WallpaperManager
import android.app.role.RoleManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.*
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.*
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.*
import android.provider.ContactsContract
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.*
import android.widget.*
import org.json.JSONObject
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*

class LauncherActivity : Activity() {
    private var apps: List<AppItem> = emptyList()
    private lateinit var root: FrameLayout
    private lateinit var homeLayer: LinearLayout
    private lateinit var drawerLayer: LinearLayout
    private lateinit var qsLayer: LinearLayout
    private lateinit var homeGrid: GridView
    private lateinit var dockRow: LinearLayout
    private lateinit var drawerGrid: GridView
    private lateinit var clockTv: TextView
    private lateinit var dateTv: TextView
    private lateinit var pageDots: TextView
    private lateinit var widgetBox: LinearLayout
    private lateinit var drawerChips: LinearLayout
    private lateinit var searchResults: LinearLayout
    private lateinit var roleBanner: LinearLayout
    private var page = 0
    private var drawerCat = "all"
    private var query = ""
    private var moveKey: String? = null
    private var torchOn = false
    private val iconCache = HashMap<String, android.graphics.drawable.Drawable?>()
    private lateinit var widgetHost: AppWidgetHost
    private lateinit var widgetManager: AppWidgetManager
    private var pendingWidgetId = -1
    private var pendingWidgetInfo: AppWidgetProviderInfo? = null
    private val clockHandler = Handler(Looper.getMainLooper())
    private val clockTick = object : Runnable {
        override fun run() { updateGlance(); clockHandler.postDelayed(this, 20000) }
    }
    private var downX = 0f; private var downY = 0f; private var downTime = 0L
    private lateinit var scaleDetector: ScaleGestureDetector

    private fun t(bn: String, en: String) = Store.t(this, bn, en)
    private fun prefs() = Store.prefs(this)
    private fun cols(): Int {
        val chosen = prefs().getInt("grid_cols", 0)
        if (chosen in 4..6) return chosen
        // Auto: correct size for the actual screen (Redmi Note 12 5G ~393dp wide -> 4,
        // landscape / tablets -> more columns, nothing clipped)
        val w = resources.configuration.screenWidthDp
        return (w / 88).coerceIn(4, 7)
    }
    private fun iconDp(): Int {
        val chosen = prefs().getInt("icon_dp", 56)
        val cell = (resources.configuration.screenWidthDp - 28) / cols()
        return chosen.coerceAtMost((cell - 14).coerceAtLeast(40))
    }
    private fun showLabels() = prefs().getBoolean("labels", true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyFullscreen()
        widgetHost = AppWidgetHost(this, 1024)
        widgetManager = AppWidgetManager.getInstance(this)
        scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleEnd(d: ScaleGestureDetector) {
                if (d.scaleFactor < 0.8f) overview()
            }
        })
        buildUi()
        loadAppsAsync()
        try { registerReceiver(LockPrefs.wakeReceiver(), IntentFilter(Intent.ACTION_SCREEN_ON)) } catch (e: Exception) { }
        registerReceiver(packageReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED); addDataScheme("package")
        })
        maybeUpdateCheck()
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { iconCache.clear(); loadAppsAsync() }
    }

    override fun onDestroy() {
        try { unregisterReceiver(packageReceiver) } catch (e: Exception) { }
        clockHandler.removeCallbacks(clockTick)
        super.onDestroy()
    }
    override fun onStart() { super.onStart(); try { widgetHost.startListening() } catch (e: Exception) { } }
    override fun onStop() { try { widgetHost.stopListening() } catch (e: Exception) { }; super.onStop() }
    override fun onResume() {
        super.onResume()
        applyFullscreen()
        IslandService.startIfEnabled(this)
        clockHandler.removeCallbacks(clockTick); clockHandler.post(clockTick)
        refreshAll()
    }
    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        drawerLayer.visibility = View.GONE; qsLayer.visibility = View.GONE; page = 0; refreshHome()
    }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            qsLayer.visibility == View.VISIBLE -> qsLayer.visibility = View.GONE
            drawerLayer.visibility == View.VISIBLE -> drawerLayer.visibility = View.GONE
            moveKey != null -> { moveKey = null; toast(t("মুভ মোড বন্ধ", "Move mode off")) }
            else -> { /* launcher: stay home */ }
        }
    }

    /** Fullscreen ROM feel: edge-to-edge, transparent bars, cutout-safe insets. */
    private fun applyFullscreen() {
        try {
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = Color.TRANSPARENT
            if (Build.VERSION.SDK_INT >= 30) {
                window.setDecorFitsSystemWindows(false)
                val ctrl = window.insetsController
                ctrl?.setSystemBarsAppearance(0,
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)
            } else {
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility =
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            }
            if (Build.VERSION.SDK_INT >= 28) {
                window.attributes.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        } catch (e: Exception) { }
    }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun loadAppsAsync() {
        Thread {
            val loaded = try { Store.loadApps(this) } catch (e: Exception) { emptyList() }
            runOnUiThread { apps = loaded; ensureDefaults(); refreshAll() }
        }.start()
    }

    private fun appByKey(key: String) = apps.firstOrNull { it.key == key }

    private fun ensureDefaults() {
        if (apps.isEmpty()) return
        if (Store.getList(this, "home").isEmpty()) {
            val preferred = listOf("com.android.chrome", "com.google.android.youtube", "com.whatsapp",
                "com.facebook.katana", "com.google.android.gm", "com.google.android.apps.maps",
                "com.android.settings", "com.google.android.calendar", "com.google.android.apps.photos",
                "com.android.vending", "com.google.android.calculator", "com.cyberteamhelp.swissarmy")
            val home = ArrayList<String>()
            for (p in preferred) apps.firstOrNull { it.pkg == p }?.let { if (!home.contains(it.key)) home.add(it.key) }
            for (a in apps) { if (home.size >= 16) break; if (!home.contains(a.key)) home.add(a.key) }
            Store.putList(this, "home", home)
        }
        if (Store.getList(this, "dock").isEmpty()) {
            val dock = ArrayList<String>()
            fun addIntent(i: Intent) {
                try {
                    val ri = packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)
                    if (ri != null) {
                        val k = "${ri.activityInfo.packageName}/${ri.activityInfo.name}"
                        if (appByKey(k) != null && !dock.contains(k)) dock.add(k)
                    }
                } catch (e: Exception) { }
            }
            addIntent(Intent(Intent.ACTION_DIAL))
            addIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING))
            addIntent(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")))
            addIntent(Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE))
            for (a in apps) { if (dock.size >= 4) break; if (!dock.contains(a.key)) dock.add(a.key) }
            Store.putList(this, "dock", dock.take(5))
        }
    }

    // ---------- UI ----------
    private fun buildUi() {
        root = FrameLayout(this)
        root.background = if (Ui.isFuturistic(this)) Ui.screenBackground(this) else null
        if (!Ui.isFuturistic(this)) root.setBackgroundColor(Color.TRANSPARENT)
        homeLayer = buildHome()
        drawerLayer = buildDrawer()
        qsLayer = buildQs()
        drawerLayer.visibility = View.GONE
        qsLayer.visibility = View.GONE
        root.addView(homeLayer, FrameLayout.LayoutParams(-1, -1))
        root.addView(drawerLayer, FrameLayout.LayoutParams(-1, -1))
        root.addView(qsLayer, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        // Notch / punch-hole camera + status/nav bar safe areas: pad every layer
        // by the real insets so nothing hides under the camera or bars.
        root.setOnApplyWindowInsetsListener { _, insets ->
            val top: Int; val bottom: Int; val left: Int; val right: Int
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() or
                    android.view.WindowInsets.Type.displayCutout())
                top = bars.top; bottom = bars.bottom; left = bars.left; right = bars.right
            } else {
                @Suppress("DEPRECATION")
                top = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                bottom = insets.systemWindowInsetBottom
                @Suppress("DEPRECATION")
                left = insets.systemWindowInsetLeft
                @Suppress("DEPRECATION")
                right = insets.systemWindowInsetRight
            }
            homeLayer.setPadding(Ui.dp(this, 14) + left, top + Ui.dp(this, 8),
                Ui.dp(this, 14) + right, bottom + Ui.dp(this, 8))
            drawerLayer.setPadding(Ui.dp(this, 14) + left, top + Ui.dp(this, 8),
                Ui.dp(this, 6) + right, bottom + Ui.dp(this, 8))
            qsLayer.setPadding(Ui.dp(this, 16) + left, top + Ui.dp(this, 8),
                Ui.dp(this, 16) + right, bottom + Ui.dp(this, 12))
            insets
        }
        root.requestApplyInsets()
    }

    private fun buildHome(): LinearLayout {
        val col = Ui.col(this)
        col.setPadding(Ui.dp(this, 14), Ui.dp(this, 34), Ui.dp(this, 14), Ui.dp(this, 10))
        // At a Glance
        val glance = Ui.col(this)
        glance.setPadding(Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4))
        clockTv = Ui.label(this, "--:--", if (resources.configuration.screenWidthDp > 600) 56f else 42f, true, Color.WHITE)
        clockTv.setShadowLayer(8f, 0f, 2f, Color.argb(160, 0, 0, 0))
        dateTv = Ui.label(this, "", 15f, false, Color.WHITE)
        dateTv.setShadowLayer(6f, 0f, 1f, Color.argb(160, 0, 0, 0))
        glance.addView(clockTv); glance.addView(dateTv)
        glance.setOnClickListener {
            try { startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { toast(t("ক্যালেন্ডার নেই", "No calendar app")) }
        }
        glance.setOnLongClickListener { homeMenu(); true }
        col.addView(glance)
        roleBanner = Ui.row(this)
        col.addView(roleBanner)
        // Search bar
        val search = Ui.label(this, "🔍  " + t("অ্যাপ খুঁজো…", "Search apps…"), 15f, false, Ui.subText(this))
        search.setPadding(Ui.dp(this, 18), Ui.dp(this, 13), Ui.dp(this, 18), Ui.dp(this, 13))
        search.background = Ui.rounded(Color.argb(210, 255, 255, 255), 999, this)
        if (Ui.isLight(this)) search.setTextColor(Color.DKGRAY)
        val slp = LinearLayout.LayoutParams(-1, -2); slp.setMargins(0, Ui.dp(this, 8), 0, Ui.dp(this, 8))
        search.layoutParams = slp
        search.setOnClickListener { openDrawer(focusSearch = true) }
        val searchRow = Ui.row(this)
        searchRow.addView(search, LinearLayout.LayoutParams(0, -2, 1f))
        val camBtn = Ui.label(this, "📷", 20f, true, Color.WHITE)
        camBtn.gravity = Gravity.CENTER
        camBtn.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10))
        camBtn.background = Ui.rounded(Color.argb(150, 10, 18, 32), 999, this,
            Color.argb(80, 255, 255, 255))
        val camLp = LinearLayout.LayoutParams(-2, -2)
        camLp.setMargins(Ui.dp(this, 8), Ui.dp(this, 8), 0, Ui.dp(this, 8))
        camBtn.layoutParams = camLp
        camBtn.contentDescription = t("ক্যামেরা", "Camera")
        camBtn.setOnClickListener {
            try { startActivity(Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (e: Exception) { toast(t("ক্যামেরা নেই", "No camera")) }
        }
        searchRow.addView(camBtn)
        col.addView(searchRow)
        widgetBox = Ui.col(this)
        col.addView(widgetBox)
        homeGrid = GridView(this)
        homeGrid.numColumns = cols()
        homeGrid.verticalSpacing = Ui.dp(this, 10)
        homeGrid.horizontalSpacing = Ui.dp(this, 6)
        homeGrid.isVerticalScrollBarEnabled = false
        col.addView(homeGrid, LinearLayout.LayoutParams(-1, 0, 1f))
        pageDots = Ui.label(this, "", 16f, true, Color.WHITE)
        pageDots.gravity = Gravity.CENTER
        col.addView(pageDots)
        // Dock
        dockRow = Ui.row(this)
        dockRow.gravity = Gravity.CENTER
        dockRow.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8))
        dockRow.background = Ui.rounded(
            if (prefs().getBoolean("glass_dock", true)) Color.argb(110, 20, 30, 50) else Ui.panel(this), 28, this,
            Color.argb(70, 255, 255, 255))
        col.addView(dockRow)
        val hint = Ui.label(this, t("উপরে সোয়াইপ = সব অ্যাপ • নিচে সোয়াইপ = কুইক সেটিংস • লং প্রেস = মেনু",
            "Swipe up = all apps • Swipe down = quick settings • Long press = menu"), 11f, false, Color.argb(220, 255, 255, 255))
        hint.gravity = Gravity.CENTER
        hint.setPadding(0, Ui.dp(this, 6), 0, 0)
        col.addView(hint)
        col.setOnLongClickListener { homeMenu(); true }
        col.setOnClickListener { onEmptyTap() }
        return col
    }

    private fun buildDrawer(): LinearLayout {
        val col = Ui.col(this)
        col.setBackgroundColor(Ui.panel(this))
        col.setPadding(Ui.dp(this, 14), Ui.dp(this, 36), Ui.dp(this, 6), Ui.dp(this, 10))
        val titleRow = Ui.row(this)
        val title = Ui.label(this, t("সব অ্যাপ", "All apps"), 22f, true)
        titleRow.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        val close = Ui.label(this, "✕", 20f, true)
        close.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4))
        close.setOnClickListener { drawerLayer.visibility = View.GONE }
        titleRow.addView(close)
        col.addView(titleRow)
        val search = EditText(this)
        search.hint = t("অ্যাপ, সেটিংস, কন্টাক্ট খুঁজো…", "Search apps, settings, contacts…")
        search.setTextColor(Ui.text(this)); search.setHintTextColor(Ui.subText(this))
        search.background = Ui.rounded(Ui.card(this), 999, this)
        search.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 18), Ui.dp(this, 12))
        search.tag = "drawer_search"
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { query = s?.toString()?.trim() ?: ""; refreshDrawer() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        val slp = LinearLayout.LayoutParams(-1, -2); slp.setMargins(0, Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 6))
        search.layoutParams = slp
        col.addView(search)
        val chipScroll = HorizontalScrollView(this)
        chipScroll.isHorizontalScrollBarEnabled = false
        drawerChips = Ui.row(this)
        chipScroll.addView(drawerChips)
        col.addView(chipScroll)
        searchResults = Ui.col(this)
        col.addView(searchResults)
        val body = Ui.row(this)
        drawerGrid = GridView(this)
        drawerGrid.numColumns = cols()
        drawerGrid.verticalSpacing = Ui.dp(this, 12)
        drawerGrid.horizontalSpacing = Ui.dp(this, 6)
        drawerGrid.isVerticalScrollBarEnabled = false
        body.addView(drawerGrid, LinearLayout.LayoutParams(0, -1, 1f))
        // Alphabet rail
        val rail = Ui.col(this)
        rail.gravity = Gravity.CENTER_HORIZONTAL
        for (ch in ('A'..'Z')) {
            val tv = Ui.label(this, ch.toString(), 11f, true, Ui.subText(this))
            tv.setPadding(Ui.dp(this, 6), Ui.dp(this, 1), Ui.dp(this, 6), Ui.dp(this, 1))
            tv.setOnClickListener {
                val list = drawerItems()
                val idx = list.indexOfFirst { it.label.uppercase().startsWith(ch.toString()) }
                if (idx >= 0) drawerGrid.smoothScrollToPosition(idx)
            }
            rail.addView(tv)
        }
        val railScroll = ScrollView(this)
        railScroll.isVerticalScrollBarEnabled = false
        railScroll.addView(rail)
        body.addView(railScroll, LinearLayout.LayoutParams(-2, -1))
        col.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        return col
    }

    private fun buildQs(): LinearLayout {
        val col = Ui.col(this)
        col.setBackgroundColor(Ui.panel(this))
        col.setPadding(Ui.dp(this, 16), Ui.dp(this, 40), Ui.dp(this, 16), Ui.dp(this, 16))
        val titleRow = Ui.row(this)
        titleRow.addView(Ui.label(this, t("কুইক সেটিংস", "Quick settings"), 22f, true), LinearLayout.LayoutParams(0, -2, 1f))
        val close = Ui.label(this, "✕", 20f, true)
        close.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4))
        close.setOnClickListener { qsLayer.visibility = View.GONE }
        titleRow.addView(close)
        col.addView(titleRow)
        col.addView(Ui.spacer(this, 12))
        val grid = GridLayout(this)
        grid.columnCount = 3
        fun tile(icon: String, label: String, action: () -> Unit) {
            val cell = Ui.col(this)
            cell.gravity = Gravity.CENTER
            cell.setPadding(Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16))
            cell.background = Ui.rounded(Ui.card(this), 20, this)
            val ic = Ui.label(this, icon, 26f); ic.gravity = Gravity.CENTER
            val lb = Ui.label(this, label, 13f, true); lb.gravity = Gravity.CENTER
            cell.addView(ic); cell.addView(lb)
            val lp = GridLayout.LayoutParams()
            lp.width = 0; lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            lp.setMargins(Ui.dp(this, 5), Ui.dp(this, 5), Ui.dp(this, 5), Ui.dp(this, 5))
            cell.layoutParams = lp
            cell.setOnClickListener { action() }
            grid.addView(cell)
        }
        tile("🔦", t("টর্চ", "Torch")) { toggleTorch() }
        tile("📶", "Wi-Fi") { openPanel(Settings.Panel.ACTION_WIFI) }
        tile("🌐", t("ইন্টারনেট", "Internet")) { openPanel(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) }
        tile("🔵", "Bluetooth") { openSettings(Settings.ACTION_BLUETOOTH_SETTINGS) }
        tile("✈️", t("এয়ারপ্লেন", "Airplane")) { openSettings(Settings.ACTION_AIRPLANE_MODE_SETTINGS) }
        tile("🔔", t("নোটিফিকেশন", "Notifications")) {
            if (!GestureService.notifications()) {
                toast(t("নোটিফিকেশন শেডের জন্য Gesture সার্ভিস চালু করো (সেটিংসে)",
                    "Enable the gesture service in settings for the notification shade"))
                startActivity(Intent(this, SettingsActivity::class.java))
            }
        }
        tile("📷", t("ক্যামেরা", "Camera")) {
            try { startActivity(Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (e: Exception) { toast(t("ক্যামেরা নেই", "No camera")) }
        }
        tile("⚙️", t("সেটিংস", "Settings")) { openSettings(Settings.ACTION_SETTINGS) }
        tile("🔒", t("স্ক্রিন লক", "Lock")) {
            if (LockPrefs.enabled(this)) LockPrefs.show(this)
            if (!GestureService.lock() && !LockPrefs.enabled(this))
                toast(t("লকের জন্য Gesture সার্ভিস চালু করো", "Enable gesture service to lock"))
        }
        col.addView(grid)
        col.addView(Ui.spacer(this, 14))
        col.addView(Ui.label(this, t("উজ্জ্বলতা", "Brightness"), 15f, true))
        val bright = SeekBar(this)
        bright.max = 255
        bright.progress = try { Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) } catch (e: Exception) { 128 }
        bright.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, v: Int, fromUser: Boolean) {
                if (!fromUser) return
                if (Settings.System.canWrite(this@LauncherActivity)) {
                    try {
                        Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                        Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, v.coerceIn(10, 255))
                    } catch (e: Exception) { }
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {
                if (!Settings.System.canWrite(this@LauncherActivity)) {
                    toast(t("উজ্জ্বলতার জন্য অনুমতি দাও", "Allow modify system settings for brightness"))
                    try { startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                        Uri.parse("package:$packageName"))) } catch (e: Exception) { }
                }
            }
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        col.addView(bright)
        col.addView(Ui.button(this, t("লঞ্চার সেটিংস", "Launcher settings"), true) {
            qsLayer.visibility = View.GONE
            startActivity(Intent(this, SettingsActivity::class.java))
        })
        return col
    }

    private fun openPanel(action: String) {
        try { startActivity(Intent(action)) } catch (e: Exception) { openSettings(Settings.ACTION_SETTINGS) }
    }
    private fun openSettings(action: String) {
        try { startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Exception) { toast(t("খোলা গেল না", "Could not open")) }
    }
    private fun toggleTorch() {
        try {
            val cm = getSystemService(CameraManager::class.java)
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: run { toast(t("ফ্ল্যাশ নেই", "No flash")); return }
            torchOn = !torchOn
            cm.setTorchMode(id, torchOn)
            toast(if (torchOn) t("টর্চ চালু", "Torch on") else t("টর্চ বন্ধ", "Torch off"))
        } catch (e: Exception) { toast(t("টর্চ চলল না", "Torch failed")) }
    }

    // ---------- Refresh ----------
    private fun refreshAll() {
        if (!::homeGrid.isInitialized) return
        updateGlance(); refreshRoleBanner(); refreshHome(); refreshDrawer(); refreshWidgets()
    }

    private fun updateGlance() {
        if (!::clockTv.isInitialized) return
        val now = Date()
        clockTv.text = SimpleDateFormat("h:mm", Locale.getDefault()).format(now)
        val bm = getSystemService(BatteryManager::class.java)
        val level = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        val date = SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(now)
        dateTv.text = if (level >= 0) "$date  •  🔋 $level%" else date
    }

    private fun isDefaultHome(): Boolean {
        return try {
            val rm = getSystemService(RoleManager::class.java)
            rm?.isRoleHeld(RoleManager.ROLE_HOME) == true
        } catch (e: Exception) { false }
    }
    private fun refreshRoleBanner() {
        roleBanner.removeAllViews()
        if (isDefaultHome()) { roleBanner.visibility = View.GONE; return }
        roleBanner.visibility = View.VISIBLE
        roleBanner.background = Ui.rounded(Color.argb(225, 10, 18, 32), 18, this, Ui.accent(this))
        roleBanner.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10))
        roleBanner.addView(Ui.label(this, t("Lineage OS-কে ডিফল্ট হোম করো", "Make Lineage OS your default home"), 14f, true, Color.WHITE),
            LinearLayout.LayoutParams(0, -2, 1f))
        val btn = Ui.label(this, t("সেট করো", "Set"), 14f, true, Color.BLACK)
        btn.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8))
        btn.background = Ui.rounded(Ui.accent(this), 999, this)
        btn.setOnClickListener { requestHomeRole() }
        roleBanner.addView(btn)
    }
    fun requestHomeRole() {
        try {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), 51)
                return
            }
        } catch (e: Exception) { }
        openSettings(Settings.ACTION_HOME_SETTINGS)
    }

    private fun homeItems(): List<String> = Store.getList(this, "home")
    private fun refreshHome() {
        if (!::homeGrid.isInitialized) return
        homeGrid.numColumns = cols()
        val items = homeItems().filter { it.startsWith("folder:") || appByKey(it) != null }
        val pageSize = cols() * 4
        val pages = maxOf(1, (items.size + pageSize - 1) / pageSize)
        if (page >= pages) page = pages - 1
        val slice = items.drop(page * pageSize).take(pageSize)
        homeGrid.adapter = KeyAdapter(slice, inDrawer = false)
        homeGrid.setOnItemClickListener { _, _, pos, _ -> onHomeTap(slice[pos]) }
        homeGrid.setOnItemLongClickListener { _, _, pos, _ -> onHomeLongPress(slice[pos]); true }
        pageDots.text = (0 until pages).joinToString(" ") { if (it == page) "●" else "○" }
        // Dock
        dockRow.removeAllViews()
        val dock = Store.getList(this, "dock").filter { appByKey(it) != null }.take(5)
        for (key in dock) {
            val app = appByKey(key) ?: continue
            val cell = appCell(app, dockStyle = true)
            cell.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            cell.setOnClickListener { launchApp(app) }
            cell.setOnLongClickListener { appMenu(app, inDock = true); true }
            dockRow.addView(cell)
        }
        val drawerBtn = Ui.col(this)
        drawerBtn.gravity = Gravity.CENTER
        val dic = Ui.label(this, "⠿", 30f, true, Color.WHITE); dic.gravity = Gravity.CENTER
        drawerBtn.addView(dic)
        if (showLabels()) {
            val dl = Ui.label(this, t("অ্যাপ", "Apps"), 11f, false, Color.WHITE); dl.gravity = Gravity.CENTER
            drawerBtn.addView(dl)
        }
        drawerBtn.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        drawerBtn.setOnClickListener { openDrawer() }
        dockRow.addView(drawerBtn)
    }

    private fun onHomeTap(key: String) {
        if (moveKey != null && moveKey != key) {
            val home = homeItems().toMutableList()
            val from = home.indexOf(moveKey); val to = home.indexOf(key)
            if (from >= 0 && to >= 0) { home.removeAt(from); home.add(to, moveKey!!); Store.putList(this, "home", home) }
            moveKey = null; toast(t("সরানো হয়েছে", "Moved")); refreshHome(); return
        }
        if (key.startsWith("folder:")) openFolder(key.removePrefix("folder:"))
        else appByKey(key)?.let { launchApp(it) }
    }
    private fun onHomeLongPress(key: String) {
        if (key.startsWith("folder:")) {
            val name = key.removePrefix("folder:")
            AlertDialog.Builder(this).setTitle("📁 $name")
                .setItems(arrayOf(t("খোলো", "Open"), t("নাম বদলাও", "Rename"), t("হোম থেকে সরাও", "Remove from home"),
                    t("ফোল্ডার মুছো", "Delete folder"))) { _, which ->
                    when (which) {
                        0 -> openFolder(name)
                        1 -> renameFolder(name)
                        2 -> { val h = homeItems().toMutableList(); h.remove(key); Store.putList(this, "home", h); refreshHome() }
                        3 -> {
                            val f = Store.folders(this); f.remove(name); Store.putFolders(this, f)
                            val h = homeItems().toMutableList(); h.remove(key); Store.putList(this, "home", h); refreshHome()
                        }
                    }
                }.show()
        } else appByKey(key)?.let { appMenu(it, inHome = true) }
    }

    private fun launchApp(app: AppItem) {
        if (!Store.launch(this, app)) toast(t("অ্যাপ খোলা গেল না: ", "Could not open: ") + app.label)
        drawerLayer.visibility = View.GONE
    }

    private fun appMenu(app: AppItem, inHome: Boolean = false, inDock: Boolean = false) {
        val favs = Store.getSet(this, "favs")
        val hidden = Store.getSet(this, "hidden")
        val actions = arrayListOf<String>()
        actions.add(t("খোলো", "Open"))
        actions.add(if (favs.contains(app.key)) t("পছন্দ থেকে সরাও", "Remove favourite") else t("পছন্দে যোগ করো ⭐", "Add to favourites ⭐"))
        if (!inHome) actions.add(t("হোমে যোগ করো", "Add to home"))
        if (inHome) actions.add(t("সরাও (মুভ মোড)", "Move (move mode)"))
        if (inHome) actions.add(t("হোম থেকে সরাও", "Remove from home"))
        if (!inDock) actions.add(t("ডকে যোগ করো", "Add to dock"))
        if (inDock) actions.add(t("ডক থেকে সরাও", "Remove from dock"))
        actions.add(t("ফোল্ডারে যোগ করো 📁", "Add to folder 📁"))
        actions.add(if (hidden.contains(app.key)) t("দেখাও", "Unhide") else t("লুকাও", "Hide"))
        actions.add(t("অ্যাপ তথ্য", "App info"))
        actions.add(t("আনইনস্টল", "Uninstall"))
        AlertDialog.Builder(this).setTitle(app.label)
            .setItems(actions.toTypedArray()) { _, which ->
                when (actions[which]) {
                    t("খোলো", "Open") -> launchApp(app)
                    t("পছন্দে যোগ করো ⭐", "Add to favourites ⭐") -> { favs.add(app.key); Store.putSet(this, "favs", favs); refreshDrawer() }
                    t("পছন্দ থেকে সরাও", "Remove favourite") -> { favs.remove(app.key); Store.putSet(this, "favs", favs); refreshDrawer() }
                    t("হোমে যোগ করো", "Add to home") -> {
                        val h = homeItems().toMutableList()
                        if (!h.contains(app.key)) { h.add(app.key); Store.putList(this, "home", h); toast(t("হোমে যোগ হয়েছে", "Added to home")) }
                        refreshHome()
                    }
                    t("সরাও (মুভ মোড)", "Move (move mode)") -> {
                        moveKey = app.key
                        toast(t("যেখানে রাখতে চাও সেই অ্যাপে ট্যাপ করো", "Tap the app where you want to move it"))
                    }
                    t("হোম থেকে সরাও", "Remove from home") -> {
                        val h = homeItems().toMutableList(); h.remove(app.key); Store.putList(this, "home", h); refreshHome()
                    }
                    t("ডকে যোগ করো", "Add to dock") -> {
                        val d = Store.getList(this, "dock").toMutableList()
                        if (d.size >= 5) toast(t("ডক পূর্ণ (৫টা)", "Dock is full (5)"))
                        else if (!d.contains(app.key)) { d.add(app.key); Store.putList(this, "dock", d); refreshHome() }
                    }
                    t("ডক থেকে সরাও", "Remove from dock") -> {
                        val d = Store.getList(this, "dock").toMutableList(); d.remove(app.key); Store.putList(this, "dock", d); refreshHome()
                    }
                    t("ফোল্ডারে যোগ করো 📁", "Add to folder 📁") -> addToFolder(app)
                    t("লুকাও", "Hide") -> { hidden.add(app.key); Store.putSet(this, "hidden", hidden); refreshDrawer(); refreshHome() }
                    t("দেখাও", "Unhide") -> { hidden.remove(app.key); Store.putSet(this, "hidden", hidden); refreshDrawer() }
                    t("অ্যাপ তথ্য", "App info") -> {
                        try { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${app.pkg}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        catch (e: Exception) { toast(t("খোলা গেল না", "Could not open")) }
                    }
                    t("আনইনস্টল", "Uninstall") -> {
                        try { startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.pkg}"))) }
                        catch (e: Exception) { toast(t("আনইনস্টল করা গেল না", "Could not uninstall")) }
                    }
                }
            }.show()
    }

    private fun addToFolder(app: AppItem) {
        val folders = Store.folders(this)
        val names = folders.keys.toList() + t("➕ নতুন ফোল্ডার", "➕ New folder")
        AlertDialog.Builder(this).setTitle(t("ফোল্ডার বাছো", "Choose folder"))
            .setItems(names.toTypedArray()) { _, which ->
                if (which == names.size - 1) {
                    val input = EditText(this); input.hint = t("ফোল্ডারের নাম", "Folder name")
                    AlertDialog.Builder(this).setTitle(t("নতুন ফোল্ডার", "New folder")).setView(input)
                        .setPositiveButton(t("বানাও", "Create")) { _, _ ->
                            val name = input.text.toString().trim().ifEmpty { "Folder" }
                            val f = Store.folders(this)
                            val list = f.getOrPut(name) { mutableListOf() }
                            if (!list.contains(app.key)) list.add(app.key)
                            Store.putFolders(this, f)
                            val h = homeItems().toMutableList()
                            if (!h.contains("folder:$name")) { h.add("folder:$name"); Store.putList(this, "home", h) }
                            toast(t("ফোল্ডারে যোগ হয়েছে", "Added to folder")); refreshHome()
                        }.setNegativeButton(t("বাতিল", "Cancel"), null).show()
                } else {
                    val name = names[which]
                    val list = folders.getOrPut(name) { mutableListOf() }
                    if (!list.contains(app.key)) list.add(app.key)
                    Store.putFolders(this, folders)
                    val h = homeItems().toMutableList()
                    if (!h.contains("folder:$name")) { h.add("folder:$name"); Store.putList(this, "home", h) }
                    toast(t("ফোল্ডারে যোগ হয়েছে", "Added to folder")); refreshHome()
                }
            }.show()
    }

    private fun openFolder(name: String) {
        val keys = Store.folders(this)[name] ?: mutableListOf()
        val folderApps = keys.mapNotNull { appByKey(it) }
        if (folderApps.isEmpty()) { toast(t("ফোল্ডার খালি", "Folder is empty")); return }
        val grid = GridView(this)
        grid.numColumns = 4
        grid.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16))
        grid.adapter = AppAdapter(folderApps, darkText = true)
        val dialog = AlertDialog.Builder(this).setTitle("📁 $name").setView(grid)
            .setNegativeButton(t("বন্ধ", "Close"), null).create()
        grid.setOnItemClickListener { _, _, pos, _ -> dialog.dismiss(); launchApp(folderApps[pos]) }
        grid.setOnItemLongClickListener { _, _, pos, _ ->
            val app = folderApps[pos]
            AlertDialog.Builder(this).setTitle(app.label)
                .setItems(arrayOf(t("ফোল্ডার থেকে সরাও", "Remove from folder"), t("অ্যাপ মেনু", "App menu"))) { _, w ->
                    if (w == 0) {
                        val f = Store.folders(this); f[name]?.remove(app.key); Store.putFolders(this, f)
                        dialog.dismiss(); refreshHome()
                    } else { dialog.dismiss(); appMenu(app) }
                }.show()
            true
        }
        dialog.show()
    }

    private fun renameFolder(old: String) {
        val input = EditText(this); input.setText(old)
        AlertDialog.Builder(this).setTitle(t("নাম বদলাও", "Rename")).setView(input)
            .setPositiveButton(t("সেভ", "Save")) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty() && name != old) {
                    val f = Store.folders(this)
                    f[name] = f.remove(old) ?: mutableListOf()
                    Store.putFolders(this, f)
                    val h = homeItems().map { if (it == "folder:$old") "folder:$name" else it }
                    Store.putList(this, "home", h); refreshHome()
                }
            }.setNegativeButton(t("বাতিল", "Cancel"), null).show()
    }

    private fun homeMenu() {
        val items = arrayOf(
            t("🧩 উইজেট যোগ করো", "🧩 Add widget"),
            t("🖼️ ওয়ালপেপার", "🖼️ Wallpaper"),
            t("📁 নতুন ফোল্ডার", "📁 New folder"),
            t("⚙️ লঞ্চার সেটিংস", "⚙️ Launcher settings"),
            t("🏠 ডিফল্ট হোম সেট করো", "🏠 Set default home"),
            t("ℹ️ ফোন সম্পর্কে", "ℹ️ About phone"),
            t("📞 ডায়ালার", "📞 Dialer"),
            t("💬 মেসেজ", "💬 Messages"),
            t("👥 কন্টাক্ট", "👥 Contacts"),
            t("🕐 ঘড়ি", "🕐 Clock"),
            t("🧮 ক্যালকুলেটর", "🧮 Calculator"),
            t("🖼️ গ্যালারি", "🖼️ Gallery"),
            t("🖥️ ডেস্কটপ মোড", "🖥️ Desktop Mode"),
            t("🐧 লিনাক্স মোড", "🐧 Linux Mode")
        )
        AlertDialog.Builder(this).setTitle("Lineage OS Launcher").setItems(items) { _, which ->
            when (which) {
                0 -> widgetPicker()
                1 -> wallpaperMenu()
                2 -> {
                    val input = EditText(this); input.hint = t("ফোল্ডারের নাম", "Folder name")
                    AlertDialog.Builder(this).setTitle(t("নতুন ফোল্ডার", "New folder")).setView(input)
                        .setPositiveButton(t("বানাও", "Create")) { _, _ ->
                            val name = input.text.toString().trim().ifEmpty { "Folder" }
                            val f = Store.folders(this); f.getOrPut(name) { mutableListOf() }; Store.putFolders(this, f)
                            val h = homeItems().toMutableList()
                            if (!h.contains("folder:$name")) { h.add("folder:$name"); Store.putList(this, "home", h) }
                            refreshHome()
                        }.setNegativeButton(t("বাতিল", "Cancel"), null).show()
                }
                3 -> startActivity(Intent(this, SettingsActivity::class.java))
                4 -> requestHomeRole()
                5 -> startActivity(Intent(this, AboutActivity::class.java))
                6 -> startActivity(Intent(this, DialerActivity::class.java))
                7 -> startActivity(Intent(this, MessagesActivity::class.java))
                8 -> startActivity(Intent(this, ContactsActivity::class.java))
                9 -> startActivity(Intent(this, ClockActivity::class.java))
                10 -> startActivity(Intent(this, CalculatorActivity::class.java))
                11 -> startActivity(Intent(this, GalleryActivity::class.java))
                12 -> startActivity(Intent(this, DesktopActivity::class.java))
                13 -> startActivity(Intent(this, LinuxActivity::class.java))
            }
        }.show()
    }

    private fun wallpaperMenu() {
        val names = arrayOf(
            t("সিস্টেম ওয়ালপেপার বাছো", "Choose system wallpaper"),
            "CTH Emerald", "CTH Ocean", "CTH Sunset", "CTH AMOLED Black", "CTH Purple Nebula",
            "👁️ Horror Blood Moon", "👁️ Horror Cracked Glass", "👁️ Horror Dark Fog", "👁️ Horror Red Eyes"
        )
        val palettes = listOf(
            intArrayOf(Color.parseColor("#022C22"), Color.parseColor("#00E676")),
            intArrayOf(Color.parseColor("#082F49"), Color.parseColor("#22D3EE")),
            intArrayOf(Color.parseColor("#431407"), Color.parseColor("#F97316")),
            intArrayOf(Color.BLACK, Color.parseColor("#111827")),
            intArrayOf(Color.parseColor("#2E1065"), Color.parseColor("#A855F7")),
            intArrayOf(Color.parseColor("#0A0002"), Color.parseColor("#7F1D1D")),
            intArrayOf(Color.parseColor("#120106"), Color.parseColor("#991B1B")),
            intArrayOf(Color.parseColor("#050505"), Color.parseColor("#3F0A10")),
            intArrayOf(Color.parseColor("#070001"), Color.parseColor("#450A0A"))
        )
        AlertDialog.Builder(this).setTitle(t("ওয়ালপেপার", "Wallpaper")).setItems(names) { _, which ->
            if (which == 0) {
                try { startActivity(Intent(Intent.ACTION_SET_WALLPAPER)) }
                catch (e: Exception) { toast(t("ওয়ালপেপার পিকার নেই", "No wallpaper picker")) }
            } else {
                Thread {
                    try {
                        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(bmp)
                        val p = Paint()
                        p.shader = LinearGradient(0f, 0f, 1080f, 1920f, palettes[which - 1][0], palettes[which - 1][1], Shader.TileMode.CLAMP)
                        canvas.drawRect(0f, 0f, 1080f, 1920f, p)
                        p.shader = null; p.color = Color.argb(70, 255, 255, 255)
                        canvas.drawCircle(820f, 380f, 300f, p)
                        p.color = Color.argb(50, 0, 0, 0)
                        canvas.drawCircle(180f, 1550f, 380f, p)
                        if (which >= 6) {
                            // Original horror wallpaper art (drawn, no copied assets)
                            p.shader = null
                            p.color = Color.argb(235, 220, 38, 38)
                            canvas.drawCircle(800f, 360f, 150f, p)
                            p.color = Color.argb(90, 255, 80, 60)
                            canvas.drawCircle(800f, 360f, 230f, p)
                            p.color = Color.argb(255, 255, 90, 60)
                            canvas.drawOval(300f, 760f, 430f, 820f, p)
                            canvas.drawOval(560f, 760f, 690f, 820f, p)
                            p.color = Color.BLACK
                            canvas.drawCircle(365f, 790f, 22f, p)
                            canvas.drawCircle(625f, 790f, 22f, p)
                            p.style = Paint.Style.STROKE; p.strokeWidth = 4f
                            p.color = Color.argb(150, 255, 200, 200)
                            canvas.drawLine(150f, 180f, 520f, 620f, p)
                            canvas.drawLine(150f, 180f, 90f, 700f, p)
                            canvas.drawLine(150f, 180f, 760f, 300f, p)
                            canvas.drawLine(520f, 620f, 820f, 980f, p)
                            p.style = Paint.Style.FILL
                            p.color = Color.argb(70, 170, 170, 185)
                            canvas.drawOval(-200f, 1350f, 1280f, 1600f, p)
                            canvas.drawOval(-200f, 1550f, 1280f, 1850f, p)
                            p.color = Color.argb(220, 153, 27, 27)
                            canvas.drawRect(120f, 0f, 142f, 300f, p)
                            canvas.drawCircle(131f, 310f, 20f, p)
                            canvas.drawRect(640f, 0f, 662f, 210f, p)
                            canvas.drawCircle(651f, 220f, 20f, p)
                        }
                        WallpaperManager.getInstance(this).setBitmap(bmp)
                        runOnUiThread { toast(t("ওয়ালপেপার সেট হয়েছে", "Wallpaper set")) }
                    } catch (e: Exception) {
                        runOnUiThread { toast(t("ওয়ালপেপার সেট হয়নি", "Wallpaper failed")) }
                    }
                }.start()
            }
        }.show()
    }

    // ---------- Drawer ----------
    private fun openDrawer(focusSearch: Boolean = false) {
        drawerLayer.visibility = View.VISIBLE
        drawerLayer.alpha = 0f; drawerLayer.translationY = Ui.dp(this, 60).toFloat()
        drawerLayer.animate().alpha(1f).translationY(0f).setDuration(220).start()
        refreshDrawer()
        if (focusSearch) {
            val search = drawerLayer.findViewWithTag<EditText>("drawer_search")
            search?.requestFocus()
        }
    }

    private fun categoryName(cat: Int): String = when (cat) {
        ApplicationInfo.CATEGORY_GAME -> t("গেম", "Games")
        ApplicationInfo.CATEGORY_AUDIO -> t("অডিও", "Audio")
        ApplicationInfo.CATEGORY_VIDEO -> t("ভিডিও", "Video")
        ApplicationInfo.CATEGORY_IMAGE -> t("ছবি", "Images")
        ApplicationInfo.CATEGORY_SOCIAL -> t("সোশ্যাল", "Social")
        ApplicationInfo.CATEGORY_NEWS -> t("খবর", "News")
        ApplicationInfo.CATEGORY_MAPS -> t("ম্যাপ", "Maps")
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> t("কাজ", "Productivity")
        ApplicationInfo.CATEGORY_ACCESSIBILITY -> t("অ্যাক্সেস", "Accessibility")
        else -> t("অন্যান্য", "Other")
    }

    private fun drawerItems(): List<AppItem> {
        val hidden = Store.getSet(this, "hidden")
        var list = apps.filter { !hidden.contains(it.key) || drawerCat == "hidden" }
        list = when (drawerCat) {
            "fav" -> { val f = Store.getSet(this, "favs"); list.filter { f.contains(it.key) } }
            "freq" -> { val m = Store.counts(this, "freq"); list.sortedByDescending { m[it.key] ?: 0 }.take(30) }
            "recent" -> { val m = Store.counts(this, "recent"); list.filter { (m[it.key] ?: 0) > 0 }.sortedByDescending { m[it.key] ?: 0 } }
            "hidden" -> list.filter { hidden.contains(it.key) }
            "all" -> list
            else -> list.filter { categoryName(it.category) == drawerCat }
        }
        if (query.isNotEmpty()) {
            val q = query.lowercase()
            list = list.filter { it.label.lowercase().contains(q) || it.pkg.lowercase().contains(q) }
        }
        return list
    }

    private fun refreshDrawer() {
        if (!::drawerGrid.isInitialized) return
        drawerGrid.numColumns = cols()
        // chips
        drawerChips.removeAllViews()
        val cats = linkedMapOf(
            "all" to t("সব", "All"), "fav" to "⭐ " + t("পছন্দ", "Favourites"),
            "freq" to t("বেশি ব্যবহৃত", "Frequent"), "recent" to t("সাম্প্রতিক", "Recent"),
            "hidden" to t("লুকানো", "Hidden")
        )
        for (cat in apps.map { it.category }.distinct()) {
            if (cat != ApplicationInfo.CATEGORY_UNDEFINED) cats[categoryName(cat)] = categoryName(cat)
        }
        for ((key, label) in cats) {
            drawerChips.addView(Ui.chip(this, label, drawerCat == key) { drawerCat = key; refreshDrawer() })
        }
        val items = drawerItems()
        drawerGrid.adapter = AppAdapter(items, darkText = false)
        drawerGrid.setOnItemClickListener { _, _, pos, _ -> launchApp(items[pos]) }
        drawerGrid.setOnItemLongClickListener { _, _, pos, _ -> appMenu(items[pos]); true }
        refreshSearchResults()
    }

    private fun refreshSearchResults() {
        searchResults.removeAllViews()
        if (query.isEmpty()) return
        val q = query
        // Web search
        val web = Ui.label(this, "🌐  " + t("ওয়েবে খুঁজো: ", "Search web: ") + q, 15f, true)
        web.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12))
        web.background = Ui.rounded(Ui.card(this), 16, this)
        web.setOnClickListener {
            try { startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", q)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (e: Exception) {
                try { startActivity(Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://www.google.com/search?q=" + Uri.encode(q)))) } catch (e2: Exception) { }
            }
        }
        searchResults.addView(web)
        // Settings shortcuts
        val settingsList = listOf(
            t("Wi-Fi সেটিংস", "Wi-Fi settings") to Settings.ACTION_WIFI_SETTINGS,
            t("Bluetooth সেটিংস", "Bluetooth settings") to Settings.ACTION_BLUETOOTH_SETTINGS,
            t("ডিসপ্লে সেটিংস", "Display settings") to Settings.ACTION_DISPLAY_SETTINGS,
            t("ব্যাটারি সেটিংস", "Battery settings") to Settings.ACTION_BATTERY_SAVER_SETTINGS,
            t("অ্যাপ সেটিংস", "App settings") to Settings.ACTION_APPLICATION_SETTINGS,
            t("শব্দ সেটিংস", "Sound settings") to Settings.ACTION_SOUND_SETTINGS,
            t("লোকেশন সেটিংস", "Location settings") to Settings.ACTION_LOCATION_SOURCE_SETTINGS
        )
        for ((label, action) in settingsList) {
            if (label.lowercase().contains(q.lowercase())) {
                val tv = Ui.label(this, "⚙️  $label", 15f)
                tv.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10))
                tv.setOnClickListener { openSettings(action) }
                searchResults.addView(tv)
            }
        }
        // Contacts
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            try {
                val cursor = contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER),
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
                    arrayOf("%$q%"), null)
                cursor?.use {
                    var n = 0
                    while (it.moveToNext() && n < 5) {
                        val name = it.getString(0) ?: continue
                        val number = it.getString(1) ?: continue
                        val tv = Ui.label(this, "📞  $name — $number", 15f)
                        tv.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10))
                        tv.setOnClickListener {
                            try { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))) }
                            catch (e: Exception) { }
                        }
                        searchResults.addView(tv); n++
                    }
                }
            } catch (e: Exception) { }
        } else if (q.length >= 2) {
            val tv = Ui.label(this, "📞  " + t("কন্টাক্ট খুঁজতে অনুমতি দাও", "Allow contacts to search people"), 14f, false, Ui.subText(this))
            tv.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10))
            tv.setOnClickListener { requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), 61) }
            searchResults.addView(tv)
        }
    }

    // ---------- Widgets ----------
    private fun refreshWidgets() {
        if (!::widgetBox.isInitialized) return
        widgetBox.removeAllViews()
        val ids = Store.getList(this, "widgets").mapNotNull { it.toIntOrNull() }
        for (id in ids) {
            try {
                val info = widgetManager.getAppWidgetInfo(id) ?: continue
                val hostView: AppWidgetHostView = widgetHost.createView(this, id, info)
                hostView.setAppWidget(id, info)
                val h = prefs().getInt("widget_h_$id", 150)
                val lp = LinearLayout.LayoutParams(-1, Ui.dp(this, h))
                lp.setMargins(0, Ui.dp(this, 4), 0, Ui.dp(this, 4))
                hostView.layoutParams = lp
                try { hostView.updateAppWidgetSize(null, 300, h, 400, h) } catch (e: Exception) { }
                hostView.setOnLongClickListener {
                    AlertDialog.Builder(this).setTitle(info.loadLabel(packageManager))
                        .setItems(arrayOf(t("বড় করো", "Make taller"), t("ছোট করো", "Make shorter"),
                            t("সরাও", "Remove widget"))) { _, w ->
                            when (w) {
                                0 -> { prefs().edit().putInt("widget_h_$id", (h + 60).coerceAtMost(420)).apply(); refreshWidgets() }
                                1 -> { prefs().edit().putInt("widget_h_$id", (h - 60).coerceAtLeast(80)).apply(); refreshWidgets() }
                                2 -> {
                                    try { widgetHost.deleteAppWidgetId(id) } catch (e: Exception) { }
                                    val list = Store.getList(this, "widgets").toMutableList()
                                    list.remove(id.toString()); Store.putList(this, "widgets", list); refreshWidgets()
                                }
                            }
                        }.show()
                    true
                }
                widgetBox.addView(hostView)
            } catch (e: Exception) { }
        }
    }

    private fun widgetPicker() {
        val providers = try { widgetManager.installedProviders } catch (e: Exception) { emptyList() }
        if (providers.isEmpty()) { toast(t("কোনো উইজেট নেই", "No widgets found")); return }
        val sorted = providers.sortedBy { it.loadLabel(packageManager).lowercase() }
        val labels = sorted.map { "${it.loadLabel(packageManager)}  •  ${it.provider.packageName}" }.toTypedArray()
        AlertDialog.Builder(this).setTitle(t("উইজেট বাছো", "Choose widget"))
            .setItems(labels) { _, which -> addWidget(sorted[which]) }.show()
    }

    private fun addWidget(info: AppWidgetProviderInfo) {
        try {
            val id = widgetHost.allocateAppWidgetId()
            pendingWidgetId = id; pendingWidgetInfo = info
            if (widgetManager.bindAppWidgetIdIfAllowed(id, info.provider)) {
                configureOrFinish(id, info)
            } else {
                val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                }
                startActivityForResult(intent, 41)
            }
        } catch (e: Exception) { toast(t("উইজেট যোগ হয়নি", "Widget failed")) }
    }
    private fun configureOrFinish(id: Int, info: AppWidgetProviderInfo) {
        if (info.configure != null) {
            try {
                val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
                    component = info.configure
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                }
                startActivityForResult(intent, 42)
                return
            } catch (e: Exception) { }
        }
        finishWidget(id)
    }
    private fun finishWidget(id: Int) {
        val list = Store.getList(this, "widgets").toMutableList()
        if (!list.contains(id.toString())) list.add(id.toString())
        Store.putList(this, "widgets", list)
        toast(t("উইজেট যোগ হয়েছে", "Widget added"))
        refreshWidgets()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            41 -> {
                val info = pendingWidgetInfo
                if (resultCode == RESULT_OK && info != null) configureOrFinish(pendingWidgetId, info)
                else {
                    try { widgetHost.deleteAppWidgetId(pendingWidgetId) } catch (e: Exception) { }
                    toast(t("উইজেট অনুমতি পাওয়া যায়নি", "Widget permission denied"))
                }
            }
            42 -> if (resultCode == RESULT_OK) finishWidget(pendingWidgetId)
                else { try { widgetHost.deleteAppWidgetId(pendingWidgetId) } catch (e: Exception) { } }
            51 -> refreshRoleBanner()
        }
    }

    // ---------- Overview / gestures ----------
    private fun overview() {
        val items = arrayOf(
            t("🧩 উইজেট", "🧩 Widgets"), t("🖼️ ওয়ালপেপার", "🖼️ Wallpaper"),
            t("📱 সব অ্যাপ", "📱 All apps"), t("🗂️ সাম্প্রতিক অ্যাপ", "🗂️ Recent apps"),
            t("⚙️ লঞ্চার সেটিংস", "⚙️ Launcher settings")
        )
        AlertDialog.Builder(this).setTitle(t("ওভারভিউ", "Overview")).setItems(items) { _, w ->
            when (w) {
                0 -> widgetPicker()
                1 -> wallpaperMenu()
                2 -> openDrawer()
                3 -> if (!GestureService.recents()) toast(t("Gesture সার্ভিস চালু করো", "Enable gesture service"))
                4 -> startActivity(Intent(this, SettingsActivity::class.java))
            }
        }.show()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        try { scaleDetector.onTouchEvent(ev) } catch (e: Exception) { }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = ev.x; downY = ev.y; downTime = System.currentTimeMillis() }
            MotionEvent.ACTION_UP -> {
                val dx = ev.x - downX; val dy = ev.y - downY
                val dt = System.currentTimeMillis() - downTime
                if (dt < 450 && kotlin.math.abs(dy) > Ui.dp(this, 110) &&
                    kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.4f) {
                    if (dy < 0 && drawerLayer.visibility != View.VISIBLE && qsLayer.visibility != View.VISIBLE) {
                        openDrawer(); return true
                    }
                    if (dy > 0 && drawerLayer.visibility != View.VISIBLE && qsLayer.visibility != View.VISIBLE) {
                        if (prefs().getBoolean("swipe_down_notif", false) && GestureService.notifications()) return true
                        qsLayer.visibility = View.VISIBLE
                        qsLayer.alpha = 0f; qsLayer.translationY = -Ui.dp(this, 60).toFloat()
                        qsLayer.animate().alpha(1f).translationY(0f).setDuration(220).start()
                        return true
                    }
                    if (dy > 0 && drawerLayer.visibility == View.VISIBLE) {
                        drawerLayer.visibility = View.GONE; return true
                    }
                }
                if (dt < 450 && kotlin.math.abs(dx) > Ui.dp(this, 90) &&
                    kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.4f &&
                    drawerLayer.visibility != View.VISIBLE && qsLayer.visibility != View.VISIBLE) {
                    val items = homeItems()
                    val pages = maxOf(1, (items.size + cols() * 4 - 1) / (cols() * 4))
                    page = if (dx < 0) (page + 1).coerceAtMost(pages - 1) else (page - 1).coerceAtLeast(0)
                    refreshHome(); return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    // Double-tap on empty home area = lock (needs gesture service)
    private var lastTap = 0L
    fun onEmptyTap() {
        val now = System.currentTimeMillis()
        if (now - lastTap < 350 && prefs().getBoolean("double_tap_sleep", true)) {
            if (LockPrefs.enabled(this)) LockPrefs.show(this)
            if (!GestureService.lock() && !LockPrefs.enabled(this))
                toast(t("ডাবল-ট্যাপ লকের জন্য Gesture সার্ভিস চালু করো",
                    "Enable gesture service for double-tap lock"))
        }
        lastTap = now
    }

    // ---------- Cells / adapters ----------
    private fun notifCount(pkg: String): Int {
        if (!prefs().getBoolean("notif_dots", true)) return 0
        return try {
            val o = JSONObject(prefs().getString("notif_counts", "{}") ?: "{}")
            o.optInt(pkg, 0)
        } catch (e: Exception) { 0 }
    }

    private fun shaped(app: AppItem): android.graphics.drawable.Drawable? {
        val size = Ui.dp(this, iconDp())
        val cacheKey = app.key + "|" + (prefs().getString("icon_shape", "squircle")) + "|" + iconDp()
        if (!iconCache.containsKey(cacheKey)) iconCache[cacheKey] = Store.shapedIcon(this, app.icon, size)
        return iconCache[cacheKey]
    }

    private fun appCell(app: AppItem, dockStyle: Boolean = false, darkText: Boolean = false): FrameLayout {
        val frame = FrameLayout(this)
        val col = Ui.col(this)
        col.gravity = Gravity.CENTER
        col.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6))
        val iv = ImageView(this)
        val size = Ui.dp(this, if (dockStyle) iconDp() - 4 else iconDp())
        iv.layoutParams = LinearLayout.LayoutParams(size, size)
        iv.setImageDrawable(shaped(app))
        col.addView(iv)
        if (showLabels()) {
            val tv = Ui.label(this, app.label, 12f, false,
                if (darkText) Color.parseColor("#111827") else Color.WHITE)
            tv.gravity = Gravity.CENTER
            tv.maxLines = 1
            tv.ellipsize = android.text.TextUtils.TruncateAt.END
            if (!darkText) tv.setShadowLayer(5f, 0f, 1f, Color.argb(170, 0, 0, 0))
            col.addView(tv)
        }
        frame.addView(col, FrameLayout.LayoutParams(-1, -2))
        val count = notifCount(app.pkg)
        if (count > 0) {
            val dot = Ui.label(this, if (count > 9) "9+" else count.toString(), 10f, true, Color.WHITE)
            dot.gravity = Gravity.CENTER
            dot.background = Ui.rounded(Color.parseColor("#EF4444"), 999, this)
            dot.setPadding(Ui.dp(this, 5), Ui.dp(this, 1), Ui.dp(this, 5), Ui.dp(this, 1))
            val lp = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END)
            lp.setMargins(0, Ui.dp(this, 2), Ui.dp(this, 10), 0)
            dot.layoutParams = lp
            frame.addView(dot)
        }
        if (moveKey == app.key) frame.background = Ui.rounded(Color.argb(90, 0, 230, 118), 18, this, Ui.accent(this))
        return frame
    }

    private fun folderCell(name: String): FrameLayout {
        val frame = FrameLayout(this)
        val col = Ui.col(this)
        col.gravity = Gravity.CENTER
        col.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6))
        val box = GridLayout(this)
        box.columnCount = 2
        box.background = Ui.rounded(Color.argb(120, 255, 255, 255), 18, this)
        val size = Ui.dp(this, iconDp())
        box.layoutParams = LinearLayout.LayoutParams(size, size)
        box.setPadding(Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6), Ui.dp(this, 6))
        val keys = Store.folders(this)[name] ?: emptyList()
        for (key in keys.take(4)) {
            val app = appByKey(key) ?: continue
            val iv = ImageView(this)
            val s = (size - Ui.dp(this, 16)) / 2
            iv.layoutParams = GridLayout.LayoutParams().apply { width = s; height = s }
            iv.setImageDrawable(shaped(app))
            box.addView(iv)
        }
        if (keys.isEmpty()) {
            val tv = Ui.label(this, "📁", 26f); tv.gravity = Gravity.CENTER; box.addView(tv)
        }
        col.addView(box)
        if (showLabels()) {
            val tv = Ui.label(this, name, 12f, false, Color.WHITE)
            tv.gravity = Gravity.CENTER; tv.maxLines = 1
            tv.setShadowLayer(5f, 0f, 1f, Color.argb(170, 0, 0, 0))
            col.addView(tv)
        }
        frame.addView(col, FrameLayout.LayoutParams(-1, -2))
        return frame
    }

    inner class AppAdapter(private val items: List<AppItem>, private val darkText: Boolean) : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(pos: Int) = items[pos]
        override fun getItemId(pos: Int) = pos.toLong()
        override fun getView(pos: Int, convertView: View?, parent: ViewGroup?): View =
            appCell(items[pos], darkText = darkText)
    }
    inner class KeyAdapter(private val keys: List<String>, private val inDrawer: Boolean) : BaseAdapter() {
        override fun getCount() = keys.size
        override fun getItem(pos: Int) = keys[pos]
        override fun getItemId(pos: Int) = pos.toLong()
        override fun getView(pos: Int, convertView: View?, parent: ViewGroup?): View {
            val key = keys[pos]
            return if (key.startsWith("folder:")) folderCell(key.removePrefix("folder:"))
            else appByKey(key)?.let { appCell(it) } ?: FrameLayout(this@LauncherActivity)
        }
    }

    // ---------- Update check ----------
    private fun maybeUpdateCheck() {
        val last = prefs().getLong("update_checked", 0)
        if (System.currentTimeMillis() - last < 24 * 3600 * 1000L) return
        prefs().edit().putLong("update_checked", System.currentTimeMillis()).apply()
        Thread {
            try {
                val conn = URL("https://api.github.com/repos/mehebubhasanshimul/Lineage-os-launcher/releases/latest")
                    .openConnection()
                conn.setRequestProperty("User-Agent", "Lineage-OS-Launcher")
                conn.connectTimeout = 8000; conn.readTimeout = 8000
                val text = conn.getInputStream().bufferedReader().readText()
                val o = JSONObject(text)
                val tag = o.optString("tag_name").removePrefix("v")
                val current = packageManager.getPackageInfo(packageName, 0).versionName ?: "3.0.0"
                if (tag.isNotEmpty() && tag != current && isNewer(tag, current)) {
                    val url = o.optJSONArray("assets")?.optJSONObject(0)?.optString("browser_download_url")
                        ?: o.optString("html_url")
                    runOnUiThread {
                        AlertDialog.Builder(this)
                            .setTitle(t("নতুন আপডেট v$tag", "Update available v$tag"))
                            .setMessage(t("Lineage OS Launcher-এর নতুন ভার্সন এসেছে।", "A new Lineage OS Launcher version is available."))
                            .setPositiveButton(t("ডাউনলোড", "Download")) { _, _ ->
                                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) { }
                            }
                            .setNegativeButton(t("পরে", "Later"), null).show()
                    }
                }
            } catch (e: Exception) { }
        }.start()
    }
    private fun isNewer(a: String, b: String): Boolean {
        val pa = a.split(".").map { it.toIntOrNull() ?: 0 }
        val pb = b.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrElse(i) { 0 }; val y = pb.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}
