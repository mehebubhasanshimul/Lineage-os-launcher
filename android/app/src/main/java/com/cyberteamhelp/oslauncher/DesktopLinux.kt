package com.cyberteamhelp.oslauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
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
import android.widget.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

/**
 * Desktop Mode: PC-like desktop inside the launcher — desktop icons,
 * taskbar + start menu, system tray clock/battery, draggable floating
 * panels (Clock / Calculator / Files / About), long-press context menu and
 * split-screen launch where Android allows it.
 *
 * Linux Mode: original terminal-style desktop with commands. Honest limit:
 * it is NOT a real Linux kernel/root — for real Kali it opens the
 * CTH Kali Terminal app if installed.
 */

class DesktopActivity : Activity() {
    private fun t(bn: String, en: String) = Store.t(this, bn, en)
    private lateinit var root: FrameLayout
    private lateinit var trayClock: TextView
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
        if (level < 0) "" else "🔋 ${level * 100 / scale}%"
    } catch (e: Exception) { "" }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private data class DeskIcon(val icon: String, val label: String, val action: () -> Unit)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        root = FrameLayout(this)
        root.addView(LockBackgroundView(this), FrameLayout.LayoutParams(-1, -1))

        // Desktop icons (left column flow, PC style)
        val iconsBox = GridLayout(this)
        iconsBox.columnCount = 4
        val iconLp = FrameLayout.LayoutParams(-1, -2)
        iconLp.setMargins(Ui.dp(this, 14), Ui.dp(this, 54), Ui.dp(this, 14), Ui.dp(this, 90))
        iconsBox.layoutParams = iconLp
        val icons = listOf(
            DeskIcon("ℹ️", t("ফোন সম্পর্কে", "About")) { open(AboutActivity::class.java) },
            DeskIcon("📞", t("ডায়ালার", "Dialer")) { open(DialerActivity::class.java) },
            DeskIcon("💬", t("মেসেজ", "Messages")) { open(MessagesActivity::class.java) },
            DeskIcon("👥", t("কন্টাক্ট", "Contacts")) { open(ContactsActivity::class.java) },
            DeskIcon("🕐", t("ঘড়ি", "Clock")) { openWindow(t("ঘড়ি", "Clock")) { clockPanel(it) } },
            DeskIcon("🧮", t("ক্যালকুলেটর", "Calculator")) { open(CalculatorActivity::class.java) },
            DeskIcon("🖼️", t("গ্যালারি", "Gallery")) { open(GalleryActivity::class.java) },
            DeskIcon("📁", t("ফাইল", "Files")) { openWindow(t("ফাইল ম্যানেজার", "File Manager")) { filesPanel(it) } },
            DeskIcon("🐧", "Linux") { open(LinuxActivity::class.java) },
            DeskIcon("⚙️", t("সেটিংস", "Settings")) { open(SettingsActivity::class.java) },
            DeskIcon("👤", t("ফেস লক", "Face Lock")) { LockPrefs.show(this) },
            DeskIcon("🏠", t("হোম", "Home")) { finish() }
        )
        val cellW = (resources.displayMetrics.widthPixels - Ui.dp(this, 28)) / 4
        for (d in icons) {
            val cell = Ui.col(this); cell.gravity = Gravity.CENTER_HORIZONTAL
            cell.setPadding(Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10))
            val ic = Ui.label(this, d.icon, 34f, true, Ui.accent(this))
            ic.gravity = Gravity.CENTER
            ic.background = Ui.rounded(Color.argb(120, 10, 4, 10), 18, this, Ui.accent(this))
            ic.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 62), Ui.dp(this, 62))
            ic.gravity = Gravity.CENTER
            cell.addView(ic)
            val lb = Ui.label(this, d.label, 12f, true, Color.WHITE)
            lb.gravity = Gravity.CENTER
            lb.setShadowLayer(6f, 0f, 0f, Color.BLACK)
            cell.addView(lb)
            cell.layoutParams = GridLayout.LayoutParams().apply { width = cellW }
            cell.setOnClickListener { d.action() }
            cell.setOnLongClickListener { contextMenu(d); true }
            iconsBox.addView(cell)
        }
        root.addView(iconsBox)
        root.setOnLongClickListener { desktopMenu(); true }

        // Taskbar
        val bar = Ui.row(this)
        bar.background = Ui.rounded(Color.argb(225, 8, 3, 8), 0, this, Ui.accent(this))
        bar.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8))
        val start = Ui.label(this, "👁️ Start", 16f, true, Color.BLACK)
        start.gravity = Gravity.CENTER
        start.background = Ui.rounded(Ui.accent(this), 14, this)
        start.setPadding(Ui.dp(this, 16), Ui.dp(this, 11), Ui.dp(this, 16), Ui.dp(this, 11))
        start.setOnClickListener { toggleStartMenu() }
        bar.addView(start)
        for ((icon, act) in listOf<Pair<String, () -> Unit>>(
            "📞" to { open(DialerActivity::class.java) },
            "💬" to { open(MessagesActivity::class.java) },
            "🖼️" to { open(GalleryActivity::class.java) },
            "🐧" to { open(LinuxActivity::class.java) },
            "⚙️" to { open(SettingsActivity::class.java) }
        )) {
            val b = Ui.label(this, icon, 20f, true)
            b.gravity = Gravity.CENTER
            b.background = Ui.rounded(Ui.card(this), 14, this, Ui.accent(this))
            val lp = LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 48))
            lp.setMargins(Ui.dp(this, 6), 0, 0, 0); b.layoutParams = lp
            b.setOnClickListener { act() }
            bar.addView(b)
        }
        bar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        trayClock = Ui.label(this, "", 12f, true, Color.WHITE)
        trayClock.gravity = Gravity.END
        bar.addView(trayClock)
        val barLp = FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)
        root.addView(bar, barLp)

        setContentView(root)
        handler.post(tick)
    }
    override fun onDestroy() { handler.removeCallbacks(tick); super.onDestroy() }

    private fun open(cls: Class<*>) {
        try { startActivity(Intent(this, cls)) } catch (e: Exception) { toast(t("খোলা গেল না", "Could not open")) }
    }
    private fun openSplit(app: AppItem) {
        // Multi-window: launch adjacent (split-screen) where Android allows.
        try {
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(android.content.ComponentName(app.pkg, app.cls))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
            startActivity(i)
            toast(t("স্প্লিট-স্ক্রিনে খোলার চেষ্টা — অ্যাপ সাপোর্ট না করলে পুরো স্ক্রিনে খুলবে",
                "Split-screen launch tried — full screen if the app does not support it"))
        } catch (e: Exception) { Store.launch(this, app) }
    }

    private fun toggleStartMenu() {
        startPanel?.let { root.removeView(it); startPanel = null; return }
        val panel = Ui.col(this)
        panel.background = Ui.futuristicGradient(this, 22)
        panel.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14))
        val w = minOf(resources.displayMetrics.widthPixels - Ui.dp(this, 24), Ui.dp(this, 420))
        val lp = FrameLayout.LayoutParams(w, Ui.dp(this, 520), Gravity.BOTTOM or Gravity.START)
        lp.setMargins(Ui.dp(this, 12), 0, 0, Ui.dp(this, 78))
        panel.layoutParams = lp
        panel.addView(Ui.label(this, "👁️ Lineage OS", 20f, true, Ui.accent(this)))
        panel.addView(Ui.label(this, "MEHEBUB HASAN SHIMUL • CYBER TEAM HELP",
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
                r.addView(Ui.label(this, "⧉", 18f, true, Ui.accent(this)))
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
        row.addView(Ui.button(this, "🐧 Linux", true) { open(LinuxActivity::class.java) },
            LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Ui.button(this, "⏻ " + t("লক", "Lock")) { LockPrefs.show(this) },
            LinearLayout.LayoutParams(0, -2, 1f))
        panel.addView(row)
        startPanel = panel
        root.addView(panel)
    }

    /** Draggable floating window panel inside the desktop. */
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
            r.addView(Ui.label(this, "📁 $name", 15f, true), LinearLayout.LayoutParams(0, -2, 1f))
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
        AlertDialog.Builder(this).setTitle(d.label).setItems(arrayOf(
            t("খোলো", "Open"), t("ডেস্কটপ থিম বদলাও (হরর/ফিউচারিস্টিক)", "Toggle theme (Horror/Futuristic)"),
            t("লঞ্চার সেটিংস", "Launcher settings")
        )) { _, which ->
            when (which) {
                0 -> d.action()
                1 -> toggleTheme()
                2 -> open(SettingsActivity::class.java)
            }
        }.show()
    }
    private fun desktopMenu() {
        AlertDialog.Builder(this).setTitle("Desktop").setItems(arrayOf(
            t("🖼️ ওয়ালপেপার", "🖼️ Wallpaper"),
            t("👁️ থিম: হরর / ফিউচারিস্টিক", "👁️ Theme: Horror / Futuristic"),
            t("🐧 Linux Mode", "🐧 Linux Mode"),
            t("⚙️ সেটিংস", "⚙️ Settings"),
            t("🏠 হোমে ফিরো", "🏠 Back to Home")
        )) { _, which ->
            when (which) {
                0 -> try { startActivity(Intent(Intent.ACTION_SET_WALLPAPER)) } catch (e: Exception) { }
                1 -> toggleTheme()
                2 -> open(LinuxActivity::class.java)
                3 -> open(SettingsActivity::class.java)
                4 -> finish()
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
        titleRow.addView(Ui.label(this, "🐧 Linux Mode — Lineage OS Terminal", 18f, true, Ui.accent(this)))
        root.addView(titleRow)
        // terminal window
        val term = Ui.col(this)
        term.background = Ui.rounded(Color.argb(238, 4, 8, 6), 18, this, Ui.accent(this))
        term.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12))
        val dots = Ui.label(this, "● ● ●   mehebub@lineage-os: ~", 13f, true, Color.parseColor("#EF4444"))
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
            |   👁️  mehebub@lineage-os
            |  ─────────────────────────
            |  OS: Lineage OS Launcher v3.2.0 (Horror Face Lock)
            |  Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})
            |  Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})
            |  Kernel: ${System.getProperty("os.version") ?: "-"} (phone kernel, not Linux Mode)
            |  RAM: $ram   Storage: $storage
            |  Theme: ${Ui.theme(this)}   Shell: lineage-sh 1.0
            |  Developer: MEHEBUB HASAN SHIMUL • CYBER TEAM HELP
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
                |  help            this list
                |  neofetch        system info
                |  ls              list folders
                |  apps            list installed apps
                |  open <name>     open app / dialer / messages / contacts / clock / calc / gallery / about
                |  settings        launcher settings
                |  about           About phone
                |  pkg list        launcher features (packages)
                |  kali            open CTH Kali Terminal (real Kali, if installed)
                |  desktop         Desktop Mode
                |  theme           toggle Horror / Futuristic
                |  date            date & time
                |  whoami          who are you
                |  echo <text>     print text
                |  clear           clear terminal
                |  exit            close Linux Mode
            """.trimMargin())
            "neofetch", "about" -> if (parts[0] == "about" && parts.size > 1 && parts[1] == "phone") {
                startActivity(Intent(this, AboutActivity::class.java)); print("Opening About phone…")
            } else print(neofetch())
            "ls" -> {
                val dirs = listOf("Download", "DCIM", "Pictures", "Documents", "Music", "Android")
                print(dirs.joinToString("   ") { name ->
                    val n = try {
                        File(Environment.getExternalStorageDirectory(), name).listFiles()?.size ?: 0
                    } catch (e: Exception) { 0 }
                    "📁$name($n)"
                })
            }
            "apps" -> {
                val apps = Store.loadApps(this)
                print("${apps.size} apps installed:")
                print(apps.take(60).joinToString("\n") { "  ${it.label}  (${it.pkg})" })
                if (apps.size > 60) print("  … and ${apps.size - 60} more. Use: open <name>")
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
                |  lineage-os-launcher 3.2.0
                |  horror-face-lock (fingerprint opens face scan)
                |  dynamic-island, desktop-mode, linux-mode
                |  dialer, messages, contacts, clock, calculator, gallery
                |  themes: horror, futuristic, dark, light, amoled
                |  wallpapers: horror pack + CTH pack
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
            "whoami" -> print("mehebub — MEHEBUB HASAN SHIMUL • CYBER TEAM HELP 👁️")
            "echo" -> print(parts.drop(1).joinToString(" "))
            "clear" -> output.text = ""
            "exit" -> finish()
            "sudo" -> print("sudo: nice try 😄 Linux Mode has no root — real security stays with your phone PIN/fingerprint.")
            else -> print("${parts[0]}: command not found — type 'help'")
        }
    }
}
