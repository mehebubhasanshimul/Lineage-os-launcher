package com.cyberteamhelp.oslauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.RectF
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

/**
 * Desktop Mode v3.3.0: true fullscreen PC-like desktop — wallpaper fills the
 * whole display, real vector icons (no emoji), full-width taskbar, visible
 * mouse cursor (touch drag / Bluetooth-USB mouse), tap select highlight,
 * drag rubber-band multi-select, Ctrl-style multi-select toggle, select all,
 * context menu (open / copy shortcut / move / remove shortcut).
 * Linux Mode below: terminal-style, not a real Linux kernel/root.
 */

class DesktopActivity : Activity() {
    private fun t(bn: String, en: String) = Store.t(this, bn, en)
    private lateinit var root: FrameLayout
    private lateinit var trayClock: TextView
    private lateinit var cursor: MouseCursorView
    private lateinit var selBox: SelectionBoxView
    private var startPanel: LinearLayout? = null
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            trayClock.text = SimpleDateFormat("h:mm a\nd MMM", Locale.ENGLISH).format(Date()) +
                "\n" + batteryText()
            handler.postDelayed(this, 5000)
        }
    }
    private fun batteryText(): String = try {
        val i = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        if (level < 0) "" else "${level * 100 / scale}%"
    } catch (e: Exception) { "" }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private data class DeskIcon(val kind: String, val label: String, val action: () -> Unit)
    private val iconViews = mutableListOf<Pair<DeskIcon, LinearLayout>>()
    private val selected = mutableSetOf<String>()
    private var multiSelect = false
    private var lastTapLabel = ""
    private var lastTapTime = 0L
    private var dragStartX = 0f; private var dragStartY = 0f
    private var dragging = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
        root = FrameLayout(this)
        root.addView(LockBackgroundView(this), FrameLayout.LayoutParams(-1, -1))

        // Desktop icons grid (top, PC style) — real vector icons, no emoji
        val iconsBox = GridLayout(this)
        iconsBox.columnCount = 4
        val iconLp = FrameLayout.LayoutParams(-1, -2, Gravity.TOP)
        iconLp.setMargins(Ui.dp(this, 10), Ui.dp(this, 34), Ui.dp(this, 10), 0)
        iconsBox.layoutParams = iconLp
        val icons = listOf(
            DeskIcon("about", t("ফোন সম্পর্কে", "About")) { open(AboutActivity::class.java) },
            DeskIcon("dialer", t("ডায়ালার", "Dialer")) { open(DialerActivity::class.java) },
            DeskIcon("messages", t("মেসেজ", "Messages")) { open(MessagesActivity::class.java) },
            DeskIcon("contacts", t("কন্টাক্ট", "Contacts")) { open(ContactsActivity::class.java) },
            DeskIcon("clock", t("ঘড়ি", "Clock")) { openWindow(t("ঘড়ি", "Clock")) { clockPanel(it) } },
            DeskIcon("calculator", t("ক্যালকুলেটর", "Calculator")) { open(CalculatorActivity::class.java) },
            DeskIcon("gallery", t("গ্যালারি", "Gallery")) { open(GalleryActivity::class.java) },
            DeskIcon("files", t("ফাইল", "Files")) { openWindow(t("ফাইল ম্যানেজার", "File Manager")) { filesPanel(it) } },
            DeskIcon("linux", "Linux") { open(LinuxActivity::class.java) },
            DeskIcon("settings", t("সেটিংস", "Settings")) { open(SettingsActivity::class.java) },
            DeskIcon("facelock", t("ফেস লক", "Face Lock")) { LockPrefs.show(this) },
            DeskIcon("home", t("হোম", "Home")) { finish() }
        )
        val cellW = (resources.displayMetrics.widthPixels - Ui.dp(this, 20)) / 4
        for (d in icons) {
            val cell = Ui.col(this); cell.gravity = Gravity.CENTER_HORIZONTAL
            cell.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8))
            val ic = IconView(this, d.kind)
            ic.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 58), Ui.dp(this, 58))
            cell.addView(ic)
            val lb = Ui.label(this, d.label, 12f, true, Color.WHITE)
            lb.gravity = Gravity.CENTER; lb.maxLines = 1
            lb.setShadowLayer(6f, 0f, 0f, Color.BLACK)
            cell.addView(lb)
            cell.layoutParams = GridLayout.LayoutParams().apply { width = cellW }
            cell.setOnClickListener { onIconTap(d) }
            cell.setOnLongClickListener { selected.add(d.label); refreshSelection(); contextMenu(d); true }
            iconsBox.addView(cell)
            iconViews.add(d to cell)
        }
        root.addView(iconsBox)

        // Selection hint + multi-select toggle (Ctrl-style)
        val hint = Ui.label(this, t("ট্যাপ = সিলেক্ট, ডাবল-ট্যাপ = খোলো, ড্র্যাগ = বক্স সিলেক্ট",
            "Tap select - double-tap open - drag box select"), 11f, true, Color.argb(210, 255, 255, 255))
        hint.gravity = Gravity.CENTER
        hint.setShadowLayer(6f, 0f, 0f, Color.BLACK)
        val hintLp = FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)
        hintLp.setMargins(0, 0, 0, Ui.dp(this, 78))
        root.addView(hint, hintLp)

        // Taskbar: full width, fixed height, never cut off
        val bar = Ui.row(this)
        bar.background = Ui.rounded(Color.argb(232, 8, 3, 8), 0, this, Ui.accent(this))
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 7), Ui.dp(this, 10), Ui.dp(this, 7))
        val start = Ui.row(this)
        start.background = Ui.rounded(Ui.accent(this), 14, this)
        start.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8))
        val startIcon = IconView(this, "eye")
        startIcon.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 30))
        start.addView(startIcon)
        start.addView(Ui.label(this, " Start", 16f, true, Color.BLACK))
        start.setOnClickListener { toggleStartMenu() }
        bar.addView(start)
        for ((kind, act) in listOf<Pair<String, () -> Unit>>(
            "dialer" to { open(DialerActivity::class.java) },
            "messages" to { open(MessagesActivity::class.java) },
            "gallery" to { open(GalleryActivity::class.java) },
            "linux" to { open(LinuxActivity::class.java) },
            "settings" to { open(SettingsActivity::class.java) }
        )) {
            val b = IconView(this, kind)
            val lp = LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46))
            lp.setMargins(Ui.dp(this, 6), 0, 0, 0); b.layoutParams = lp
            b.setOnClickListener { act() }
            bar.addView(b)
        }
        bar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        trayClock = Ui.label(this, "", 11f, true, Color.WHITE)
        trayClock.gravity = Gravity.END
        bar.addView(trayClock)
        val barLp = FrameLayout.LayoutParams(-1, Ui.dp(this, 64), Gravity.BOTTOM)
        root.addView(bar, barLp)

        // Selection box + mouse cursor on top (non-clickable)
        selBox = SelectionBoxView(this)
        root.addView(selBox, FrameLayout.LayoutParams(-1, -1))
        cursor = MouseCursorView(this)
        cursor.style = Store.prefs(this).getInt("cursor_style", 0)
        root.addView(cursor, FrameLayout.LayoutParams(-1, -1))

        root.setOnLongClickListener { desktopMenu(); true }
        setContentView(root)
        handler.post(tick)
        root.post { cursor.moveTo(root.width / 2f, root.height / 2f) }
    }
    override fun onDestroy() { handler.removeCallbacks(tick); super.onDestroy() }

    // ---- Mouse system: touch drag + real mouse hover/buttons ----
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        cursor.moveTo(ev.x, ev.y)
        cursor.isDown = ev.actionMasked == MotionEvent.ACTION_DOWN ||
            ev.actionMasked == MotionEvent.ACTION_MOVE
        if (ev.actionMasked == MotionEvent.ACTION_UP ||
            ev.actionMasked == MotionEvent.ACTION_CANCEL) cursor.isDown = false
        // Rubber-band selection when drag starts on empty desktop area
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { dragStartX = ev.x; dragStartY = ev.y; dragging = false }
            MotionEvent.ACTION_MOVE -> {
                val dx = kotlin.math.abs(ev.x - dragStartX)
                val dy = kotlin.math.abs(ev.y - dragStartY)
                if ((dx > Ui.dp(this, 24) || dy > Ui.dp(this, 24)) &&
                    dragStartY > Ui.dp(this, 330) && dragStartY < root.height - Ui.dp(this, 80)) {
                    dragging = true
                    selBox.rect = RectF(minOf(dragStartX, ev.x), minOf(dragStartY, ev.y),
                        maxOf(dragStartX, ev.x), maxOf(dragStartY, ev.y))
                    selBox.invalidate()
                    selectInRect(selBox.rect!!)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    selBox.rect = null; selBox.invalidate(); dragging = false
                    toast(t("${selected.size}টা সিলেক্ট হয়েছে", "${selected.size} selected"))
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }
    override fun onGenericMotionEvent(ev: MotionEvent): Boolean {
        // Real Bluetooth/USB mouse: hover moves cursor, right-click = context menu
        if (ev.actionMasked == MotionEvent.ACTION_HOVER_MOVE ||
            ev.actionMasked == MotionEvent.ACTION_MOVE) {
            cursor.moveTo(ev.x, ev.y)
        }
        if (ev.actionMasked == MotionEvent.ACTION_BUTTON_PRESS &&
            ev.buttonState and MotionEvent.BUTTON_SECONDARY != 0) {
            desktopMenu(); return true
        }
        return super.onGenericMotionEvent(ev)
    }

    private fun onIconTap(d: DeskIcon) {
        val now = System.currentTimeMillis()
        val doubleTap = d.label == lastTapLabel && now - lastTapTime < 450
        lastTapLabel = d.label; lastTapTime = now
        if (doubleTap && !multiSelect) { d.action(); return }
        if (multiSelect) {
            if (selected.contains(d.label)) selected.remove(d.label) else selected.add(d.label)
        } else {
            selected.clear(); selected.add(d.label)
        }
        refreshSelection()
    }
    private fun selectInRect(r: RectF) {
        if (!multiSelect) selected.clear()
        val loc = IntArray(2)
        for ((d, cell) in iconViews) {
            cell.getLocationOnScreen(loc)
            val rootLoc = IntArray(2); root.getLocationOnScreen(rootLoc)
            val cx = loc[0] - rootLoc[0] + cell.width / 2f
            val cy = loc[1] - rootLoc[1] + cell.height / 2f
            if (r.contains(cx, cy)) selected.add(d.label)
        }
        refreshSelection()
    }
    private fun refreshSelection() {
        for ((d, cell) in iconViews) {
            cell.background = if (selected.contains(d.label))
                Ui.rounded(Color.argb(90, Color.red(Ui.accent(this)),
                    Color.green(Ui.accent(this)), Color.blue(Ui.accent(this))), 16, this, Ui.accent(this))
            else null
        }
    }
    private fun selectAll() {
        selected.clear(); iconViews.forEach { selected.add(it.first.label) }
        refreshSelection()
        toast(t("সব সিলেক্ট হয়েছে (${selected.size})", "All selected (${selected.size})"))
    }

    private fun open(cls: Class<*>) {
        try { startActivity(Intent(this, cls)) } catch (e: Exception) { toast(t("খোলা গেল না", "Could not open")) }
    }
    private fun openSplit(app: AppItem) {
        try {
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(android.content.ComponentName(app.pkg, app.cls))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
            startActivity(i)
            toast(t("স্প্লিট-স্ক্রিনে খোলার চেষ্টা", "Split-screen launch tried"))
        } catch (e: Exception) { Store.launch(this, app) }
    }

    private fun toggleStartMenu() {
        startPanel?.let { root.removeView(it); startPanel = null; return }
        val panel = Ui.col(this)
        panel.background = Ui.futuristicGradient(this, 22)
        panel.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14))
        val w = minOf(resources.displayMetrics.widthPixels - Ui.dp(this, 24), Ui.dp(this, 420))
        val lp = FrameLayout.LayoutParams(w, Ui.dp(this, 520), Gravity.BOTTOM or Gravity.START)
        lp.setMargins(Ui.dp(this, 12), 0, 0, Ui.dp(this, 72))
        panel.layoutParams = lp
        val titleRow = Ui.row(this)
        val eye = IconView(this, "eye")
        eye.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34))
        titleRow.addView(eye)
        titleRow.addView(Ui.label(this, " Lineage OS", 20f, true, Ui.accent(this)))
        panel.addView(titleRow)
        panel.addView(Ui.label(this, "MEHEBUB HASAN SHIMUL - CYBER TEAM HELP",
            12f, false, Ui.subText(this)))
        val search = EditText(this)
        search.hint = t("অ্যাপ খুঁজো…", "Search apps…")
        search.setTextColor(Ui.text(this)); search.setHintTextColor(Ui.subText(this))
        search.background = Ui.rounded(Ui.card(this), 14, this)
        search.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10))
        panel.addView(search)
        val scroll = ScrollView(this)
        val list = Ui.col(this)
        scroll.addView(list)
        panel.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val apps = Store.loadApps(this)
        fun render(q: String) {
            list.removeAllViews()
            for (app in apps.filter { q.isEmpty() || it.label.contains(q, true) }.take(80)) {
                val r = Ui.row(this); r.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8))
                val iv = ImageView(this)
                iv.setImageDrawable(Store.shapedIcon(this, app.icon, Ui.dp(this, 40)))
                iv.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40))
                r.addView(iv)
                r.addView(Ui.label(this, app.label, 15f, true),
                    LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(Ui.dp(this@DesktopActivity, 12), 0, 0, 0) })
                r.setOnClickListener { Store.launch(this, app) }
                r.setOnLongClickListener { openSplit(app); true }
                list.addView(r)
            }
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = render(s?.toString() ?: "")
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
        })
        render("")
        panel.addView(Ui.label(this, t("লং-প্রেস = স্প্লিট-স্ক্রিন", "Long-press = split-screen"),
            12f, false, Ui.subText(this)))
        val row = Ui.row(this)
        row.addView(Ui.button(this, "Linux Mode", true) { open(LinuxActivity::class.java) },
            LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Ui.button(this, t("লক", "Lock")) { LockPrefs.show(this) },
            LinearLayout.LayoutParams(0, -2, 1f))
        panel.addView(row)
        startPanel = panel
        root.addView(panel)
        // keep cursor/selection on top
        root.bringChildToFront(selBox); root.bringChildToFront(cursor)
    }

    private fun openWindow(title: String, fill: (LinearLayout) -> Unit) {
        val win = Ui.col(this)
        win.background = Ui.futuristicGradient(this, 18)
        win.elevation = Ui.dp(this, 14).toFloat()
        val titleBar = Ui.row(this)
        titleBar.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10))
        titleBar.addView(Ui.label(this, title, 16f, true, Ui.accent(this)),
            LinearLayout.LayoutParams(0, -2, 1f))
        val close = Ui.label(this, "✕", 17f, true, Color.parseColor("#EF4444"))
        close.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4))
        close.setOnClickListener { root.removeView(win) }
        titleBar.addView(close)
        win.addView(titleBar)
        val body = Ui.col(this)
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 16))
        fill(body)
        win.addView(body)
        val w = minOf(resources.displayMetrics.widthPixels - Ui.dp(this, 40), Ui.dp(this, 400))
        val lp = FrameLayout.LayoutParams(w, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        lp.setMargins(0, Ui.dp(this, 120), 0, 0)
        win.layoutParams = lp
        var dx = 0f; var dy = 0f
        titleBar.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dx = ev.rawX - win.x; dy = ev.rawY - win.y; true }
                MotionEvent.ACTION_MOVE -> {
                    win.x = (ev.rawX - dx).coerceIn(0f,
                        (root.width - win.width).coerceAtLeast(0).toFloat())
                    win.y = (ev.rawY - dy).coerceIn(0f,
                        (root.height - win.height).coerceAtLeast(0).toFloat())
                    true
                }
                else -> false
            }
        }
        root.addView(win)
        root.bringChildToFront(selBox); root.bringChildToFront(cursor)
    }

    private fun clockPanel(body: LinearLayout) {
        val tv = Ui.label(this, SimpleDateFormat("h:mm:ss a", Locale.ENGLISH).format(Date()),
            38f, true, Ui.accent(this))
        tv.gravity = Gravity.CENTER; body.addView(tv)
        val d = Ui.label(this, SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(Date()),
            14f, false, Ui.subText(this))
        d.gravity = Gravity.CENTER; body.addView(d)
        body.addView(Ui.button(this, t("ঘড়ি অ্যাপ খোলো", "Open Clock app"), true) {
            open(ClockActivity::class.java)
        })
    }
    private fun filesPanel(body: LinearLayout) {
        val dirs = listOf("Download", "DCIM", "Pictures", "Documents", "Music")
        for (name in dirs) {
            val dir = File(Environment.getExternalStorageDirectory(), name)
            val count = try { dir.listFiles()?.size ?: 0 } catch (e: Exception) { 0 }
            val r = Ui.row(this); r.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8))
            val ic = IconView(this, "files")
            ic.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34))
            r.addView(ic)
            r.addView(Ui.label(this, " $name", 15f, true), LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(Ui.label(this, "$count", 13f, false, Ui.subText(this)))
            r.setOnClickListener { open(GalleryActivity::class.java) }
            body.addView(r)
        }
        body.addView(Ui.button(this, t("সিস্টেম ফাইল ম্যানেজার", "System file manager"), true) {
            try {
                startActivity(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                    .addCategory(Intent.CATEGORY_OPENABLE))
            } catch (e: Exception) { toast(t("ফাইল অ্যাপ নেই", "No file app")) }
        })
    }

    private fun contextMenu(d: DeskIcon) {
        val selText = if (selected.size > 1) " (${selected.size} selected)" else ""
        AlertDialog.Builder(this).setTitle(d.label + selText).setItems(arrayOf(
            t("খোলো", "Open"),
            t("শর্টকাট কপি (হোমে যোগ)", "Copy shortcut to Home"),
            t("সিলেক্ট সব", "Select all"),
            if (multiSelect) t("মাল্টি-সিলেক্ট বন্ধ (Ctrl)", "Multi-select OFF (Ctrl)")
            else t("মাল্টি-সিলেক্ট চালু (Ctrl)", "Multi-select ON (Ctrl)"),
            t("সিলেকশন মুছো", "Clear selection"),
            t("থিম বদলাও (হরর/ফিউচারিস্টিক)", "Toggle theme (Horror/Futuristic)"),
            t("লঞ্চার সেটিংস", "Launcher settings")
        )) { _, which ->
            when (which) {
                0 -> d.action()
                1 -> toast(t("শর্টকাট হোমে যোগের জন্য হোমে লং-প্রেস করো",
                    "Long-press on Home to add shortcut"))
                2 -> selectAll()
                3 -> { multiSelect = !multiSelect
                    toast(if (multiSelect) "Multi-select ON" else "Multi-select OFF") }
                4 -> { selected.clear(); refreshSelection() }
                5 -> toggleTheme()
                6 -> open(SettingsActivity::class.java)
            }
        }.show()
    }
    private fun desktopMenu() {
        AlertDialog.Builder(this).setTitle("Desktop").setItems(arrayOf(
            t("ওয়ালপেপার", "Wallpaper"),
            t("থিম: হরর / ফিউচারিস্টিক", "Theme: Horror / Futuristic"),
            t("মাউস কার্সর স্টাইল বদলাও", "Change mouse cursor style"),
            t("সিলেক্ট সব", "Select all"),
            if (multiSelect) t("মাল্টি-সিলেক্ট বন্ধ (Ctrl)", "Multi-select OFF (Ctrl)")
            else t("মাল্টি-সিলেক্ট চালু (Ctrl)", "Multi-select ON (Ctrl)"),
            "Linux Mode",
            t("সেটিংস", "Settings"),
            t("হোমে ফিরো", "Back to Home")
        )) { _, which ->
            when (which) {
                0 -> try { startActivity(Intent(Intent.ACTION_SET_WALLPAPER)) } catch (e: Exception) { }
                1 -> toggleTheme()
                2 -> {
                    cursor.style = (cursor.style + 1) % 3
                    Store.prefs(this).edit().putInt("cursor_style", cursor.style).apply()
                    cursor.invalidate()
                    toast("Cursor: " + listOf("Arrow", "Horror Red", "Neon Ring")[cursor.style])
                }
                3 -> selectAll()
                4 -> { multiSelect = !multiSelect
                    toast(if (multiSelect) "Multi-select ON" else "Multi-select OFF") }
                5 -> open(LinuxActivity::class.java)
                6 -> open(SettingsActivity::class.java)
                7 -> finish()
            }
        }.show()
    }
    private fun toggleTheme() {
        val next = if (Ui.isHorror(this)) "futuristic" else "horror"
        Store.prefs(this).edit().putString("theme", next).apply()
        toast("Theme: $next"); recreate()
    }
}

/** Linux Mode — terminal-style desktop (original, not a real Linux kernel). */
class LinuxActivity : Activity() {
 private fun t(bn: String, en: String) = Store.t(this, bn, en)
 private lateinit var output: TextView
 private lateinit var scroll: ScrollView
 private lateinit var input: EditText
 private val history = mutableListOf<String>()

 override fun onCreate(savedInstanceState: Bundle?) {
 super.onCreate(savedInstanceState)
 window.statusBarColor = Color.TRANSPARENT
 window.navigationBarColor = Color.TRANSPARENT
 if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
 val root = Ui.col(this)
 root.background = Ui.screenBackground(this)
 root.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14))
 root.setOnApplyWindowInsetsListener { _, insets ->
 val top: Int; val bottom: Int
 if (Build.VERSION.SDK_INT >= 30) {
 val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() or
 android.view.WindowInsets.Type.displayCutout())
 top = bars.top; bottom = bars.bottom
 } else {
 @Suppress("DEPRECATION") top = insets.systemWindowInsetTop
 @Suppress("DEPRECATION") bottom = insets.systemWindowInsetBottom
 }
 root.setPadding(Ui.dp(this, 14), top + Ui.dp(this, 10),
 Ui.dp(this, 14), bottom + Ui.dp(this, 10))
 insets
 }
 val titleRow = Ui.row(this)
 val back = Ui.label(this, "←", 22f, true)
 back.setPadding(0, 0, Ui.dp(this, 12), 0)
 back.setOnClickListener { finish() }
 titleRow.addView(back)
 titleRow.addView(Ui.label(this, " Linux Mode — Lineage OS Terminal", 18f, true, Ui.accent(this)))
 root.addView(titleRow)
 // terminal window
 val term = Ui.col(this)
 term.background = Ui.rounded(Color.argb(238, 4, 8, 6), 18, this, Ui.accent(this))
 term.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12))
 val dots = Ui.label(this, "● ● ● mehebub@lineage-os: ~", 13f, true, Color.parseColor("#EF4444"))
 term.addView(dots)
 scroll = ScrollView(this)
 output = TextView(this)
 output.typeface = android.graphics.Typeface.MONOSPACE
 output.textSize = 13.5f
 output.setTextColor(Color.parseColor("#4ADE80"))
 scroll.addView(output)
 term.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
 val inputRow = Ui.row(this)
 inputRow.addView(Ui.label(this, "mehebub@lineage-os:~$ ", 13.5f, true,
 Color.parseColor("#EF4444")).apply {
 typeface = android.graphics.Typeface.MONOSPACE
 })
 input = EditText(this)
 input.typeface = android.graphics.Typeface.MONOSPACE
 input.textSize = 13.5f
 input.setTextColor(Color.WHITE)
 input.setHintTextColor(Color.parseColor("#6B7280"))
 input.hint = "help"
 input.background = null
 input.setSingleLine(true)
 input.imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_GO
 input.setOnEditorActionListener { _, _, _ -> runCmd(input.text.toString()); true }
 inputRow.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
 val go = Ui.label(this, "⏎", 20f, true, Ui.accent(this))
 go.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6))
 go.setOnClickListener { runCmd(input.text.toString()) }
 inputRow.addView(go)
 term.addView(inputRow)
 root.addView(term, LinearLayout.LayoutParams(-1, 0, 1f))
 // quick command chips
 val chips = HorizontalScrollView(this)
 val chipRow = Ui.row(this)
 for (cmd in listOf("help", "neofetch", "apps", "ls", "pkg list", "kali", "desktop", "theme", "clear")) {
 chipRow.addView(Ui.chip(this, cmd, false) { runCmd(cmd) })
 }
 chips.addView(chipRow)
 root.addView(chips)
 setContentView(root)
 print(neofetch())
 print(t("সৎ কথা: এটা আসল Linux kernel/root নয় — লঞ্চারের টার্মিনাল-স্টাইল ডেস্কটপ। আসল Kali-র জন্য 'kali' লেখো (CTH Kali Terminal অ্যাপ থাকলে খুলবে)।",
 "Honest note: not a real Linux kernel/root — a terminal-style launcher desktop. For real Kali type 'kali' (opens CTH Kali Terminal if installed)."))
 print("Type 'help' for commands.")
 }

 private fun print(s: String) {
 output.append(s + "\n")
 scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
 }
 private fun neofetch(): String {
 val ram = try {
 val am = getSystemService(android.app.ActivityManager::class.java)
 val mi = android.app.ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
 "%.1f GB".format(mi.totalMem / 1073741824.0)
 } catch (e: Exception) { "-" }
 val storage = try {
 val st = android.os.StatFs(Environment.getDataDirectory().path)
 "%.0f GB (%.0f free)".format(st.totalBytes / 1073741824.0, st.availableBytes / 1073741824.0)
 } catch (e: Exception) { "-" }
 return """
 | mehebub@lineage-os
 | ─────────────────────────
 | OS: Lineage OS Launcher v3.3.0 (Horror Face Lock)
 | Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})
 | Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})
 | Kernel: ${System.getProperty("os.version") ?: "-"} (phone kernel, not Linux Mode)
 | RAM: $ram Storage: $storage
 | Theme: ${Ui.theme(this)} Shell: lineage-sh 1.0
 | Developer: MEHEBUB HASAN SHIMUL • CYBER TEAM HELP
 """.trimMargin()
 }

 private fun runCmd(raw: String) {
 val cmd = raw.trim()
 input.setText("")
 if (cmd.isEmpty()) return
 history.add(cmd)
 print("mehebub@lineage-os:~$ $cmd")
 val parts = cmd.split(Regex("\\s+"))
 when (parts[0].lowercase()) {
 "help" -> print("""
 |Commands:
 | help this list
 | neofetch system info
 | ls list folders
 | apps list installed apps
 | open <name> open app / dialer / messages / contacts / clock / calc / gallery / about
 | settings launcher settings
 | about About phone
 | pkg list launcher features (packages)
 | kali open CTH Kali Terminal (real Kali, if installed)
 | desktop Desktop Mode
 | theme toggle Horror / Futuristic
 | date date & time
 | whoami who are you
 | echo <text> print text
 | clear clear terminal
 | exit close Linux Mode
 """.trimMargin())
 "neofetch", "about" -> if (parts[0] == "about" && parts.size > 1 && parts[1] == "phone") {
 startActivity(Intent(this, AboutActivity::class.java)); print("Opening About phone…")
 } else print(neofetch())
 "ls" -> {
 val dirs = listOf("Download", "DCIM", "Pictures", "Documents", "Music", "Android")
 print(dirs.joinToString(" ") { name ->
 val n = try {
 File(Environment.getExternalStorageDirectory(), name).listFiles()?.size ?: 0
 } catch (e: Exception) { 0 }
 "$name($n)"
 })
 }
 "apps" -> {
 val apps = Store.loadApps(this)
 print("${apps.size} apps installed:")
 print(apps.take(60).joinToString("\n") { " ${it.label} (${it.pkg})" })
 if (apps.size > 60) print(" … and ${apps.size - 60} more. Use: open <name>")
 }
 "open" -> {
 val name = parts.drop(1).joinToString(" ").lowercase()
 val builtin = mapOf(
 "dialer" to DialerActivity::class.java, "phone" to DialerActivity::class.java,
 "messages" to MessagesActivity::class.java, "sms" to MessagesActivity::class.java,
 "contacts" to ContactsActivity::class.java, "clock" to ClockActivity::class.java,
 "calc" to CalculatorActivity::class.java, "calculator" to CalculatorActivity::class.java,
 "gallery" to GalleryActivity::class.java, "about" to AboutActivity::class.java,
 "settings" to SettingsActivity::class.java, "desktop" to DesktopActivity::class.java)
 val cls = builtin[name]
 if (cls != null) { startActivity(Intent(this, cls)); print("Opening $name…") }
 else {
 val app = Store.loadApps(this).firstOrNull { it.label.contains(name, true) }
 if (app != null) { Store.launch(this, app); print("Opening ${app.label}…") }
 else print("open: app not found: $name")
 }
 }
 "settings" -> { startActivity(Intent(this, SettingsActivity::class.java)); print("Opening settings…") }
 "pkg" -> print("""
 |Installed launcher packages:
 | lineage-os-launcher 3.3.0
 | horror-face-lock (fingerprint opens face scan)
 | dynamic-island, desktop-mode, linux-mode
 | dialer, messages, contacts, clock, calculator, gallery
 | themes: horror, futuristic, dark, light, amoled
 | wallpapers: horror pack + CTH pack
 """.trimMargin())
 "kali" -> {
 val pkg = "com.cyberteamhelp.kaliterminal"
 val i = packageManager.getLaunchIntentForPackage(pkg)
 if (i != null) { startActivity(i); print("Opening CTH Kali Terminal (real Kali NetHunter Rootless)…") }
 else print("CTH Kali Terminal app not installed. Install it for real Kali — Linux Mode here is terminal-style only, not a Linux kernel/root.")
 }
 "desktop" -> { startActivity(Intent(this, DesktopActivity::class.java)); print("Opening Desktop Mode…") }
 "theme" -> {
 val next = if (Ui.isHorror(this)) "futuristic" else "horror"
 Store.prefs(this).edit().putString("theme", next).apply()
 print("Theme: $next"); recreate()
 }
 "date" -> print(SimpleDateFormat("EEEE, d MMMM yyyy, h:mm:ss a", Locale.ENGLISH).format(Date()))
 "whoami" -> print("mehebub — MEHEBUB HASAN SHIMUL • CYBER TEAM HELP ")
 "echo" -> print(parts.drop(1).joinToString(" "))
 "clear" -> output.text = ""
 "exit" -> finish()
 "sudo" -> print("sudo: nice try Linux Mode has no root — real security stays with your phone PIN/fingerprint.")
 else -> print("${parts[0]}: command not found — type 'help'")
 }
 }
}
