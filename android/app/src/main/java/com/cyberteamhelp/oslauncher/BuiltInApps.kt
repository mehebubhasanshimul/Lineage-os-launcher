package com.cyberteamhelp.oslauncher

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.provider.Telephony
import android.telephony.SmsManager
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

/**
 * Built-in themed apps (About phone, Dialer, Messages, Contacts, Clock,
 * Calculator, Gallery) sharing the launcher's futuristic/horror theme.
 * Honest limit: a launcher cannot retheme other apps' internal UI without
 * root — the theme covers the launcher, these built-in apps, icons,
 * Dynamic Island and the lock overlay.
 */
abstract class ThemedActivity : Activity() {
    protected fun t(bn: String, en: String) = Store.t(this, bn, en)
    protected lateinit var container: LinearLayout
    protected fun scaffold(title: String): LinearLayout {
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        val scroll = ScrollView(this)
        scroll.background = Ui.screenBackground(this)
        container = Ui.col(this)
        container.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 30))
        scroll.setOnApplyWindowInsetsListener { _, insets ->
            val top: Int; val bottom: Int
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() or
                    android.view.WindowInsets.Type.displayCutout())
                top = bars.top; bottom = bars.bottom
            } else {
                @Suppress("DEPRECATION") top = insets.systemWindowInsetTop
                @Suppress("DEPRECATION") bottom = insets.systemWindowInsetBottom
            }
            container.setPadding(Ui.dp(this, 18), top + Ui.dp(this, 12),
                Ui.dp(this, 18), bottom + Ui.dp(this, 24))
            insets
        }
        scroll.addView(container)
        setContentView(scroll)
        val row = Ui.row(this)
        val back = Ui.label(this, "←", 24f, true)
        back.setPadding(0, 0, Ui.dp(this, 14), 0)
        back.setOnClickListener { finish() }
        row.addView(back)
        row.addView(Ui.label(this, title, 24f, true))
        container.addView(row)
        container.addView(Ui.spacer(this, 12))
        return container
    }
    protected fun card(): LinearLayout {
        val c = Ui.col(this)
        c.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14))
        c.background = Ui.futuristicGradient(this, 20)
        val lp = LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, Ui.dp(this, 6), 0, Ui.dp(this, 6))
        c.layoutParams = lp
        container.addView(c)
        return c
    }
    protected fun infoRow(parent: LinearLayout, label: String, value: String) {
        val r = Ui.row(this)
        r.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 7))
        r.addView(Ui.label(this, label, 14f, false, Ui.subText(this)),
            LinearLayout.LayoutParams(0, -2, 1f))
        r.addView(Ui.label(this, value, 15f, true))
        parent.addView(r)
    }
    protected fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    protected fun hasPerm(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    protected fun requestRole(role: String, code: Int) {
        try {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && Build.VERSION.SDK_INT >= 29 && rm.isRoleAvailable(role) &&
                !rm.isRoleHeld(role)) {
                startActivityForResult(rm.createRequestRoleIntent(role), code); return
            }
            toast(t("ইতিমধ্যে ডিফল্ট আছে বা সাপোর্ট নেই", "Already default or not supported"))
        } catch (e: Exception) { toast(t("খোলা গেল না", "Could not open")) }
    }
    protected fun searchBox(hint: String, onChange: (String) -> Unit): EditText {
        val e = EditText(this)
        e.hint = hint
        e.setTextColor(Ui.text(this)); e.setHintTextColor(Ui.subText(this))
        e.background = Ui.rounded(Ui.card(this), 16, this)
        e.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12))
        e.layoutParams = LinearLayout.LayoutParams(-1, -2)
        e.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = onChange(s?.toString() ?: "")
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
        })
        container.addView(e)
        return e
    }
}

/** Settings > About phone — beautiful themed device + launcher info. */
class AboutActivity : ThemedActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scaffold(t("ফোন সম্পর্কে", "About phone"))
        val hero = card()
        val logo = Ui.label(this, "👁️", 54f, true, Ui.accent(this))
        logo.gravity = Gravity.CENTER; hero.addView(logo)
        val name = Ui.label(this, "Lineage OS Launcher", 27f, true, Ui.accent(this))
        name.gravity = Gravity.CENTER; hero.addView(name)
        val ver = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "3.2.0" }
        val sub = Ui.label(this, "Version $ver • Horror Face Lock", 15f, true)
        sub.gravity = Gravity.CENTER; hero.addView(sub)
        val dev = Ui.label(this, "CYBER TEAM HELP\nDeveloper: MEHEBUB HASAN SHIMUL",
            14f, false, Ui.subText(this))
        dev.gravity = Gravity.CENTER; hero.addView(dev)

        val device = card()
        device.addView(Ui.label(this, t("📱 ডিভাইস", "📱 Device"), 17f, true, Ui.accent(this)))
        infoRow(device, t("মডেল", "Model"), "${Build.MANUFACTURER} ${Build.MODEL}")
        infoRow(device, t("ডিভাইস কোড", "Device"), Build.DEVICE ?: "-")
        infoRow(device, "Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        infoRow(device, t("বিল্ড", "Build"), Build.DISPLAY ?: "-")
        infoRow(device, "CPU / ABI", Build.SUPPORTED_ABIS?.firstOrNull() ?: "-")
        try {
            val am = getSystemService(ActivityManager::class.java)
            val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
            infoRow(device, "RAM", "%.1f GB".format(mi.totalMem / 1073741824.0))
        } catch (e: Exception) { }
        try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.totalBytes / 1073741824.0
            val free = stat.availableBytes / 1073741824.0
            infoRow(device, t("স্টোরেজ", "Storage"), "%.0f GB • %.0f GB free".format(total, free))
        } catch (e: Exception) { }
        try {
            val i = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            if (level >= 0) infoRow(device, t("ব্যাটারি", "Battery"),
                "${level * 100 / scale}%" + if (status == BatteryManager.BATTERY_STATUS_CHARGING)
                    " • " + t("চার্জ হচ্ছে", "Charging") else "")
        } catch (e: Exception) { }
        val dm = resources.displayMetrics
        infoRow(device, t("ডিসপ্লে", "Display"), "${dm.widthPixels} × ${dm.heightPixels}")

        val sys = card()
        sys.addView(Ui.label(this, t("⚙️ সিস্টেম", "⚙️ System"), 17f, true, Ui.accent(this)))
        infoRow(sys, t("থিম", "Theme"), Ui.theme(this).replaceFirstChar { it.uppercase() })
        infoRow(sys, t("ভাষা", "Language"), if (Store.lang(this) == "bn") "বাংলা" else "English")
        infoRow(sys, t("ডিফল্ট হোম", "Default home"),
            try {
                if (getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true)
                    "Lineage OS Launcher ✅" else t("সেট করা নেই", "Not set")
            } catch (e: Exception) { "-" })
        container.addView(Ui.button(this, t("⚙️ লঞ্চার সেটিংস", "⚙️ Launcher settings"), true) {
            startActivity(Intent(this, SettingsActivity::class.java))
        })
        container.addView(Ui.label(this, t(
            "সৎ কথা: এটা লঞ্চার অ্যাপ — আসল ROM/অফিসিয়াল LineageOS নয়। অন্য অ্যাপের ভিতরের UI রুট ছাড়া বদলানো যায় না; থিমটা লঞ্চার, বিল্ট-ইন অ্যাপ, আইকন, Dynamic Island আর লক স্ক্রিনে যাবে।",
            "Honest note: this is a launcher app — not a real ROM or official LineageOS. Other apps' internal UI cannot be rethemed without root; the theme covers the launcher, built-in apps, icons, Dynamic Island and the lock screen."),
            13f, false, Ui.subText(this)))
    }
}

data class ContactItem(val name: String, val number: String)

fun loadContacts(a: Activity): List<ContactItem> {
    val out = mutableListOf<ContactItem>()
    try {
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val cols = arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER)
        a.contentResolver.query(uri, cols, null, null,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC")?.use { c ->
            val seen = HashSet<String>()
            while (c.moveToNext() && out.size < 500) {
                val name = c.getString(0) ?: continue
                val num = c.getString(1) ?: continue
                if (seen.add("$name|$num")) out.add(ContactItem(name, num))
            }
        }
    } catch (e: Exception) { }
    return out
}

class DialerActivity : ThemedActivity() {
    private lateinit var numberTv: TextView
    private var number = ""
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scaffold(t("📞 ডায়ালার", "📞 Dialer"))
        val card = card()
        numberTv = Ui.label(this, "", 34f, true, Ui.accent(this))
        numberTv.gravity = Gravity.CENTER
        card.addView(numberTv)
        val grid = GridLayout(this); grid.columnCount = 3
        grid.layoutParams = LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL }
        for (key in listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")) {
            val b = Ui.label(this, key, 26f, true)
            b.gravity = Gravity.CENTER
            b.background = Ui.rounded(Ui.card(this), 999, this, Ui.accent(this))
            val lp = GridLayout.LayoutParams()
            lp.width = Ui.dp(this, 78); lp.height = Ui.dp(this, 78)
            lp.setMargins(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6))
            b.layoutParams = lp
            b.setOnClickListener { number += key; numberTv.text = number }
            grid.addView(b)
        }
        container.addView(grid)
        val row = Ui.row(this); row.gravity = Gravity.CENTER
        val call = Ui.label(this, "📞", 26f, true, Color.BLACK)
        call.gravity = Gravity.CENTER
        call.background = Ui.rounded(Color.parseColor("#00E676"), 999, this)
        call.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 84), Ui.dp(this, 64))
        call.setOnClickListener { placeCall() }
        row.addView(call)
        val del = Ui.label(this, "⌫", 24f, true)
        del.gravity = Gravity.CENTER
        del.setPadding(Ui.dp(this, 22), Ui.dp(this, 14), Ui.dp(this, 22), Ui.dp(this, 14))
        del.setOnClickListener {
            if (number.isNotEmpty()) number = number.dropLast(1); numberTv.text = number
        }
        del.setOnLongClickListener { number = ""; numberTv.text = ""; true }
        row.addView(del)
        container.addView(row)
        container.addView(Ui.button(this, t("ডিফল্ট ডায়ালার হিসেবে সেট করো", "Set as default dialer")) {
            if (Build.VERSION.SDK_INT >= 29) requestRole(RoleManager.ROLE_DIALER, 61)
        })
        // contacts quick search
        container.addView(Ui.label(this, t("কন্টাক্ট খুঁজো", "Search contacts"), 16f, true, Ui.accent(this)))
        val listBox = Ui.col(this); container.addView(listBox)
        fun render(q: String) {
            listBox.removeAllViews()
            if (!hasPerm(Manifest.permission.READ_CONTACTS)) {
                listBox.addView(Ui.button(this, t("কন্টাক্ট অনুমতি দাও", "Grant contacts permission"), true) {
                    requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), 62)
                }); return
            }
            val items = loadContacts(this).filter {
                q.isEmpty() || it.name.contains(q, true) || it.number.contains(q)
            }.take(30)
            if (items.isEmpty()) listBox.addView(Ui.label(this,
                t("কন্টাক্ট নেই", "No contacts"), 14f, false, Ui.subText(this)))
            for (c in items) {
                val r = Ui.row(this); r.setPadding(0, Ui.dp(this, 9), 0, Ui.dp(this, 9))
                val col = Ui.col(this)
                col.addView(Ui.label(this, c.name, 16f, true))
                col.addView(Ui.label(this, c.number, 13f, false, Ui.subText(this)))
                r.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
                r.addView(Ui.label(this, "📞", 20f, true, Ui.accent(this)))
                r.setOnClickListener { number = c.number; numberTv.text = number }
                listBox.addView(r)
            }
        }
        searchBox(t("নাম বা নম্বর…", "Name or number…")) { render(it) }
        render("")
    }
    private fun placeCall() {
        if (number.isEmpty()) { toast(t("নম্বর লেখো", "Enter a number")); return }
        try {
            if (hasPerm(Manifest.permission.CALL_PHONE)) {
                startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:$number")))
            } else {
                startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
            }
        } catch (e: Exception) { toast(t("কল হয়নি", "Call failed")) }
    }
    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        recreate()
    }
}

class ContactsActivity : ThemedActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scaffold(t("👥 কন্টাক্ট", "👥 Contacts"))
        val listBox = Ui.col(this)
        fun render(q: String) {
            listBox.removeAllViews()
            if (!hasPerm(Manifest.permission.READ_CONTACTS)) {
                listBox.addView(Ui.button(this, t("কন্টাক্ট অনুমতি দাও", "Grant contacts permission"), true) {
                    requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), 63)
                }); return
            }
            val items = loadContacts(this).filter {
                q.isEmpty() || it.name.contains(q, true) || it.number.contains(q)
            }
            listBox.addView(Ui.label(this, "${items.size} " + t("টা কন্টাক্ট", "contacts"),
                13f, false, Ui.subText(this)))
            for (c in items.take(200)) {
                val card = Ui.col(this)
                card.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12))
                card.background = Ui.futuristicGradient(this, 18)
                val lp = LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, Ui.dp(this, 5), 0, Ui.dp(this, 5))
                card.layoutParams = lp
                card.addView(Ui.label(this, "👤 ${c.name}", 16f, true))
                card.addView(Ui.label(this, c.number, 14f, false, Ui.subText(this)))
                val row = Ui.row(this)
                row.addView(Ui.button(this, "📞 " + t("কল", "Call"), true) {
                    try { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${c.number}"))) }
                    catch (e: Exception) { toast(t("কল হয়নি", "Call failed")) }
                }, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(Ui.button(this, "💬 SMS") {
                    try { startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${c.number}"))) }
                    catch (e: Exception) { toast(t("SMS হয়নি", "SMS failed")) }
                }, LinearLayout.LayoutParams(0, -2, 1f))
                card.addView(row)
                listBox.addView(card)
            }
        }
        searchBox(t("নাম বা নম্বর খুঁজো…", "Search name or number…")) { render(it) }
        container.addView(listBox)
        render("")
    }
    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res); recreate()
    }
}

class MessagesActivity : ThemedActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scaffold(t("💬 মেসেজ", "💬 Messages"))
        val isDefault = try {
            Telephony.Sms.getDefaultSmsPackage(this) == packageName
        } catch (e: Exception) { false }
        container.addView(Ui.label(this, t(
            "SMS পড়তে/পাঠাতে অনুমতি লাগবে। ডিফল্ট SMS অ্যাপ হলে এখান থেকেই পাঠানো যাবে, নইলে সিস্টেম মেসেজ অ্যাপ খুলবে।",
            "Reading/sending SMS needs permission. As the default SMS app you can send from here; otherwise the system Messages app opens."),
            13f, false, Ui.subText(this)))
        if (!isDefault) container.addView(Ui.button(this,
            t("ডিফল্ট SMS অ্যাপ হিসেবে সেট করো", "Set as default SMS app")) {
            if (Build.VERSION.SDK_INT >= 29) requestRole(RoleManager.ROLE_SMS, 64)
            else try {
                startActivity(Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT)
                    .putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, packageName))
            } catch (e: Exception) { toast(t("খোলা গেল না", "Could not open")) }
        })
        // compose
        val toBox = EditText(this); toBox.hint = t("নম্বর", "Number")
        toBox.inputType = android.text.InputType.TYPE_CLASS_PHONE
        styleInput(toBox); container.addView(toBox)
        val msgBox = EditText(this); msgBox.hint = t("মেসেজ লেখো…", "Write message…")
        styleInput(msgBox); container.addView(msgBox)
        container.addView(Ui.button(this, "➤ " + t("পাঠাও", "Send"), true) {
            val to = toBox.text.toString().trim(); val msg = msgBox.text.toString().trim()
            if (to.isEmpty() || msg.isEmpty()) { toast(t("নম্বর ও মেসেজ লেখো", "Enter number and message")); return@button }
            if (hasPerm(Manifest.permission.SEND_SMS)) {
                try {
                    val sm = if (Build.VERSION.SDK_INT >= 31)
                        getSystemService(SmsManager::class.java) else @Suppress("DEPRECATION") SmsManager.getDefault()
                    sm.sendTextMessage(to, null, msg, null, null)
                    toast(t("পাঠানো হয়েছে ✅", "Sent ✅")); msgBox.setText("")
                } catch (e: Exception) { toast(t("পাঠানো হয়নি", "Send failed")) }
            } else {
                requestPermissions(arrayOf(Manifest.permission.SEND_SMS), 65)
                try {
                    startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$to"))
                        .putExtra("sms_body", msg))
                } catch (e: Exception) { }
            }
        })
        container.addView(Ui.label(this, t("ইনবক্স", "Inbox"), 17f, true, Ui.accent(this)))
        val listBox = Ui.col(this); container.addView(listBox)
        if (!hasPerm(Manifest.permission.READ_SMS)) {
            listBox.addView(Ui.button(this, t("SMS পড়ার অনুমতি দাও", "Grant SMS read permission"), true) {
                requestPermissions(arrayOf(Manifest.permission.READ_SMS), 66)
            })
        } else {
            try {
                contentResolver.query(Telephony.Sms.Inbox.CONTENT_URI,
                    arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                    null, null, Telephony.Sms.DATE + " DESC")?.use { c ->
                    var n = 0
                    while (c.moveToNext() && n < 60) {
                        n++
                        val card = Ui.col(this)
                        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12))
                        card.background = Ui.futuristicGradient(this, 18)
                        val lp = LinearLayout.LayoutParams(-1, -2)
                        lp.setMargins(0, Ui.dp(this, 5), 0, Ui.dp(this, 5)); card.layoutParams = lp
                        val date = SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH)
                            .format(Date(c.getLong(2)))
                        card.addView(Ui.label(this, "💬 ${c.getString(0) ?: ""} • $date", 14f, true, Ui.accent(this)))
                        card.addView(Ui.label(this, c.getString(1) ?: "", 14f, false))
                        listBox.addView(card)
                    }
                    if (n == 0) listBox.addView(Ui.label(this, t("মেসেজ নেই", "No messages"),
                        14f, false, Ui.subText(this)))
                }
            } catch (e: Exception) {
                listBox.addView(Ui.label(this, t("ইনবক্স পড়া গেল না", "Could not read inbox"),
                    14f, false, Ui.subText(this)))
            }
        }
    }
    private fun styleInput(e: EditText) {
        e.setTextColor(Ui.text(this)); e.setHintTextColor(Ui.subText(this))
        e.background = Ui.rounded(Ui.card(this), 16, this)
        e.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12))
        val lp = LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, Ui.dp(this, 5), 0, Ui.dp(this, 5))
        e.layoutParams = lp
    }
    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res); recreate()
    }
}

class ClockActivity : ThemedActivity() {
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private lateinit var clockTv: TextView
    private lateinit var dateTv: TextView
    private var swStart = 0L; private var swRunning = false; private var swElapsed = 0L
    private lateinit var swTv: TextView
    private val tick = object : Runnable {
        override fun run() {
            val now = Date()
            clockTv.text = SimpleDateFormat("h:mm:ss", Locale.ENGLISH).format(now)
            dateTv.text = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(now)
            if (swRunning) {
                val ms = swElapsed + (System.currentTimeMillis() - swStart)
                swTv.text = "%02d:%02d.%02d".format(ms / 60000, (ms / 1000) % 60, (ms % 1000) / 10)
            }
            handler.postDelayed(this, 100)
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scaffold(t("🕐 ঘড়ি", "🕐 Clock"))
        val card = card()
        clockTv = Ui.label(this, "", 56f, true, Ui.accent(this))
        clockTv.gravity = Gravity.CENTER; card.addView(clockTv)
        dateTv = Ui.label(this, "", 16f, false, Ui.subText(this))
        dateTv.gravity = Gravity.CENTER; card.addView(dateTv)
        val sw = card()
        sw.addView(Ui.label(this, t("⏱️ স্টপওয়াচ", "⏱️ Stopwatch"), 17f, true, Ui.accent(this)))
        swTv = Ui.label(this, "00:00.00", 42f, true)
        swTv.gravity = Gravity.CENTER; sw.addView(swTv)
        val row = Ui.row(this)
        row.addView(Ui.button(this, "▶/⏸", true) {
            if (swRunning) { swElapsed += System.currentTimeMillis() - swStart; swRunning = false }
            else { swStart = System.currentTimeMillis(); swRunning = true }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Ui.button(this, "↺ " + t("রিসেট", "Reset")) {
            swRunning = false; swElapsed = 0; swTv.text = "00:00.00"
        }, LinearLayout.LayoutParams(0, -2, 1f))
        sw.addView(row)
        container.addView(Ui.button(this, t("সিস্টেম অ্যালার্ম খোলো", "Open system alarms")) {
            try { startActivity(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)) }
            catch (e: Exception) { toast(t("অ্যালার্ম অ্যাপ নেই", "No alarm app")) }
        })
        handler.post(tick)
    }
    override fun onDestroy() { handler.removeCallbacks(tick); super.onDestroy() }
}

class CalculatorActivity : ThemedActivity() {
    private var expr = ""
    private lateinit var display: TextView
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scaffold(t("🧮 ক্যালকুলেটর", "🧮 Calculator"))
        val card = card()
        display = Ui.label(this, "0", 40f, true, Ui.accent(this))
        display.gravity = Gravity.END; card.addView(display)
        val grid = GridLayout(this); grid.columnCount = 4
        grid.layoutParams = LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL }
        for (key in listOf("C", "(", ")", "÷", "7", "8", "9", "×", "4", "5", "6", "−",
            "1", "2", "3", "+", "0", ".", "⌫", "=")) {
            val primary = key == "="
            val b = Ui.label(this, key, 24f, true, if (primary) Color.BLACK else Ui.text(this))
            b.gravity = Gravity.CENTER
            b.background = Ui.rounded(if (primary) Ui.accent(this) else Ui.card(this), 20, this,
                if (primary) 0 else Ui.accent(this))
            val lp = GridLayout.LayoutParams()
            lp.width = Ui.dp(this, 76); lp.height = Ui.dp(this, 72)
            lp.setMargins(Ui.dp(this, 6), Ui.dp(this, 5), Ui.dp(this, 6), Ui.dp(this, 5))
            b.layoutParams = lp
            b.setOnClickListener { press(key) }
            grid.addView(b)
        }
        container.addView(grid)
    }
    private fun press(key: String) {
        when (key) {
            "C" -> expr = ""
            "⌫" -> if (expr.isNotEmpty()) expr = expr.dropLast(1)
            "=" -> {
                val r = eval(expr)
                expr = if (r == null) "" else formatNum(r)
                display.text = if (r == null) t("ভুল হিসাব", "Error") else expr.ifEmpty { "0" }
                return
            }
            else -> expr += key
        }
        display.text = expr.ifEmpty { "0" }
    }
    private fun formatNum(v: Double): String =
        if (v == v.toLong().toDouble() && kotlin.math.abs(v) < 1e15) v.toLong().toString()
        else "%.8f".format(v).trimEnd('0').trimEnd('.')
    /** Small recursive-descent evaluator: + − × ÷, brackets, unary minus. */
    private fun eval(input: String): Double? {
        val s = input.replace("×", "*").replace("÷", "/").replace("−", "-")
        if (s.isBlank()) return null
        var pos = 0
        fun peek(): Char? = if (pos < s.length) s[pos] else null
        lateinit var parseExpr: () -> Double?
        lateinit var parseTerm: () -> Double?
        lateinit var parseFactor: () -> Double?
        parseFactor = {
            val c = peek()
            when {
                c == null -> null
                c == '-' -> { pos++; parseFactor()?.unaryMinus() }
                c == '(' -> {
                    pos++; val v = parseExpr()
                    if (v == null || peek() != ')') null else { pos++; v }
                }
                c.isDigit() || c == '.' -> {
                    val start = pos
                    while (peek()?.let { it.isDigit() || it == '.' } == true) pos++
                    s.substring(start, pos).toDoubleOrNull()
                }
                else -> null
            }
        }
        parseTerm = {
            var v = parseFactor()
            var ok = v != null
            while (ok && (peek() == '*' || peek() == '/')) {
                val op = s[pos++]; val r = parseFactor()
                if (r == null || (op == '/' && r == 0.0)) ok = false
                else v = if (op == '*') v!! * r else v!! / r
            }
            if (ok) v else null
        }
        parseExpr = {
            var v = parseTerm()
            var ok = v != null
            while (ok && (peek() == '+' || peek() == '-')) {
                val op = s[pos++]; val r = parseTerm()
                if (r == null) ok = false else v = if (op == '+') v!! + r else v!! - r
            }
            if (ok) v else null
        }
        val v = parseExpr() ?: return null
        return if (pos == s.length && v.isFinite()) v else null
    }
}

class GalleryActivity : ThemedActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scaffold(t("🖼️ গ্যালারি", "🖼️ Gallery"))
        container.addView(Ui.button(this, t("সিস্টেম গ্যালারি খোলো", "Open system gallery"), true) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW,
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI))
            } catch (e: Exception) { toast(t("গ্যালারি অ্যাপ নেই", "No gallery app")) }
        })
        container.addView(Ui.button(this, t("ফাইল ম্যানেজার খোলো", "Open file manager")) {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.externalstorage.documents/root/primary"))) }
            catch (e: Exception) {
                try { startActivity(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                    .addCategory(Intent.CATEGORY_OPENABLE)) }
                catch (e2: Exception) { toast(t("ফাইল অ্যাপ নেই", "No file app")) }
            }
        })
        val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
            else Manifest.permission.READ_EXTERNAL_STORAGE
        val gridBox = Ui.col(this); container.addView(gridBox)
        if (!hasPerm(perm)) {
            gridBox.addView(Ui.button(this, t("ছবি দেখার অনুমতি দাও", "Grant photo permission"), true) {
                requestPermissions(arrayOf(perm), 67)
            })
            return
        }
        // Recent photos grid (thumbnails via content resolver)
        val uris = mutableListOf<Uri>()
        try {
            contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Images.Media._ID), null, null,
                MediaStore.Images.Media.DATE_ADDED + " DESC")?.use { c ->
                while (c.moveToNext() && uris.size < 60) {
                    uris.add(Uri.withAppendedPath(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0).toString()))
                }
            }
        } catch (e: Exception) { }
        if (uris.isEmpty()) {
            gridBox.addView(Ui.label(this, t("ছবি নেই", "No photos"), 14f, false, Ui.subText(this)))
            return
        }
        gridBox.addView(Ui.label(this, t("সাম্প্রতিক ছবি", "Recent photos"), 16f, true, Ui.accent(this)))
        val grid = GridLayout(this); grid.columnCount = 3
        val cell = (resources.displayMetrics.widthPixels - Ui.dp(this, 60)) / 3
        for (uri in uris) {
            val iv = ImageView(this)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            iv.background = Ui.rounded(Ui.card(this), 14, this, Ui.accent(this))
            val lp = GridLayout.LayoutParams()
            lp.width = cell; lp.height = cell
            lp.setMargins(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4))
            iv.layoutParams = lp
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    iv.setImageBitmap(contentResolver.loadThumbnail(uri,
                        android.util.Size(cell, cell), null))
                } else {
                    @Suppress("DEPRECATION")
                    iv.setImageBitmap(MediaStore.Images.Thumbnails.getThumbnail(
                        contentResolver, uri.lastPathSegment?.toLong() ?: 0,
                        MediaStore.Images.Thumbnails.MINI_KIND, null))
                }
            } catch (e: Exception) { }
            iv.setOnClickListener {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "image/*")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                } catch (e: Exception) { toast(t("ছবি খোলা গেল না", "Could not open photo")) }
            }
            grid.addView(iv)
        }
        gridBox.addView(grid)
        // storage summary
        try {
            val stat = StatFs(Environment.getDataDirectory().path)
            gridBox.addView(Ui.label(this,
                "💾 " + "%.0f GB • %.0f GB free".format(
                    stat.totalBytes / 1073741824.0, stat.availableBytes / 1073741824.0),
                13f, false, Ui.subText(this)))
        } catch (e: Exception) { }
    }
    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res); recreate()
    }
}
