package com.cyberteamhelp.oslauncher

import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL

class SettingsActivity : Activity() {
    private fun t(bn: String, en: String) = Store.t(this, bn, en)
    private fun prefs() = Store.prefs(this)
    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        build()
    }
    override fun onResume() { super.onResume(); build() }

    private fun build() {
        val scroll = ScrollView(this)
        scroll.background = Ui.screenBackground(this)
        container = Ui.col(this)
        container.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 30))
        scroll.setOnApplyWindowInsetsListener { _, insets ->
            val top: Int; val bottom: Int
            if (android.os.Build.VERSION.SDK_INT >= 30) {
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

        val titleRow = Ui.row(this)
        val back = Ui.label(this, "←", 24f, true)
        back.setPadding(0, 0, Ui.dp(this, 14), 0)
        back.setOnClickListener { finish() }
        titleRow.addView(back)
        titleRow.addView(Ui.label(this, t("লঞ্চার সেটিংস", "Launcher settings"), 24f, true))
        container.addView(titleRow)
        container.addView(Ui.label(this, "Lineage OS Launcher v3.2.0 • Horror Fake Lock • CYBER TEAM HELP", 13f, false, Ui.subText(this)))
        container.addView(Ui.spacer(this, 16))

        section(t("ডিফল্ট হোম", "Default home"))
        val isDefault = try {
            getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true
        } catch (e: Exception) { false }
        container.addView(Ui.label(this,
            if (isDefault) t("✅ Lineage OS এখন ডিফল্ট হোম", "✅ Lineage OS is your default home")
            else t("⚠️ এখনো ডিফল্ট হোম নয়", "⚠️ Not the default home yet"), 15f, true))
        container.addView(Ui.button(this, t("ডিফল্ট হোম সেট করো", "Set as default home"), true) { requestHome() })

        section(t("ভাষা / Language", "Language / ভাষা"))
        choiceRow(listOf("en" to "English", "bn" to "বাংলা"), prefs().getString("lang", "en") ?: "en") {
            prefs().edit().putString("lang", it).apply(); build()
        }

        section(t("থিম", "Theme"))
        choiceRow(listOf("horror" to t("👁️ হরর", "👁️ Horror"), "futuristic" to t("ফিউচারিস্টিক", "Futuristic"), "dark" to t("ডার্ক", "Dark"), "light" to t("লাইট", "Light"), "amoled" to "AMOLED"),
            prefs().getString("theme", "futuristic") ?: "futuristic") {
            prefs().edit().putString("theme", it).apply(); build()
        }
        container.addView(Ui.label(this, t("অ্যাকসেন্ট রঙ", "Accent colour"), 14f, true))
        val accentRow = Ui.row(this)
        val accents = listOf("#00E676", "#22D3EE", "#FACC15", "#F472B6", "#A855F7", "#F97316", "#EF4444", "#FFFFFF")
        for (hex in accents) {
            val dot = TextView(this)
            dot.text = if (Ui.accent(this) == Color.parseColor(hex)) "✓" else ""
            dot.gravity = Gravity.CENTER
            dot.setTextColor(Color.BLACK); dot.typeface = android.graphics.Typeface.DEFAULT_BOLD
            dot.background = Ui.rounded(Color.parseColor(hex), 999, this)
            val lp = LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40))
            lp.setMargins(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6))
            dot.layoutParams = lp
            dot.setOnClickListener { prefs().edit().putInt("accent", Color.parseColor(hex)).apply(); build() }
            accentRow.addView(dot)
        }
        container.addView(accentRow)
        toggle(t("গ্লাস ডক (স্বচ্ছ)", "Glass dock (translucent)"), "glass_dock", true)
        toggle(t("কম অ্যানিমেশন (Reduced motion)", "Reduced motion"), "reduced_motion", false)
        toggle(t("ফুলস্ক্রিন ROM মোড", "Fullscreen ROM mode"), "fullscreen_rom", true)

        section(t("গ্রিড ও আইকন", "Grid & icons"))
        container.addView(Ui.label(this, t("কলাম সংখ্যা", "Columns"), 14f, true))
        choiceRow(listOf("0" to t("অটো (ঠিক সাইজ)", "Auto (right size)"), "4" to "4", "5" to "5", "6" to "6"),
            prefs().getInt("grid_cols", 0).toString()) {
            prefs().edit().putInt("grid_cols", it.toInt()).apply(); build()
        }
        container.addView(Ui.label(this, t("আইকন সাইজ", "Icon size"), 14f, true))
        choiceRow(listOf("48" to t("ছোট", "Small"), "56" to t("মাঝারি", "Medium"), "64" to t("বড়", "Large")),
            prefs().getInt("icon_dp", 56).toString()) {
            prefs().edit().putInt("icon_dp", it.toInt()).apply(); build()
        }
        container.addView(Ui.label(this, t("আইকন আকার", "Icon shape"), 14f, true))
        choiceRow(listOf("squircle" to "Squircle", "circle" to t("গোল", "Circle"),
            "rounded" to t("রাউন্ডেড", "Rounded"), "square" to t("চারকোণা", "Square"),
            "original" to t("আসল", "Original")),
            prefs().getString("icon_shape", "squircle") ?: "squircle") {
            prefs().edit().putString("icon_shape", it).apply(); build()
        }
        toggle(t("অ্যাপের নাম দেখাও", "Show app labels"), "labels", true)
        container.addView(Ui.button(this, t("আইকন প্যাক বাছো", "Choose icon pack")) { iconPackPicker() })
        val pack = prefs().getString("icon_pack", "") ?: ""
        container.addView(Ui.label(this,
            if (pack.isEmpty()) t("আইকন প্যাক: নেই (আসল আইকন)", "Icon pack: none (original icons)")
            else t("আইকন প্যাক: ", "Icon pack: ") + pack, 13f, false, Ui.subText(this)))

        section(t("জেসচার", "Gestures"))
        toggle(t("ডাবল-ট্যাপে স্ক্রিন লক", "Double-tap to lock"), "double_tap_sleep", true)
        toggle(t("নিচে সোয়াইপে নোটিফিকেশন শেড", "Swipe down opens notification shade"), "swipe_down_notif", false)
        container.addView(Ui.label(this, t(
            "নোটিফিকেশন শেড ও ডাবল-ট্যাপ লকের জন্য Gesture সার্ভিস চালু করতে হবে। সার্ভিস কোনো লেখা পড়ে না, কিছু পাঠায় না — শুধু সিস্টেম অ্যাকশন চালায়।",
            "Notification shade and double-tap lock need the gesture service. It reads no content and sends nothing — it only runs system actions."),
            13f, false, Ui.subText(this)))
        container.addView(Ui.button(this, t("Gesture সার্ভিস চালু করো", "Enable gesture service")) {
            try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            catch (e: Exception) { toast(t("খোলা গেল না", "Could not open")) }
        })

        section(t("নোটিফিকেশন ডট", "Notification dots"))
        toggle(t("আইকনে নোটিফিকেশন সংখ্যা দেখাও", "Show notification counts on icons"), "notif_dots", true)
        container.addView(Ui.label(this, t(
            "সংখ্যা দেখাতে নোটিফিকেশন অ্যাক্সেস অনুমতি লাগবে। শুধু কোন অ্যাপে কয়টা নোটিফিকেশন, সেটাই গোনা হয়।",
            "Counts need notification access. Only how many notifications per app is counted."),
            13f, false, Ui.subText(this)))
        container.addView(Ui.button(this, t("নোটিফিকেশন অ্যাক্সেস দাও", "Grant notification access")) {
            try { startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")) }
            catch (e: Exception) { toast(t("খোলা গেল না", "Could not open")) }
        })

        section(t("🏝️ ডায়নামিক আইল্যান্ড", "🏝️ Dynamic Island"))
        container.addView(Ui.label(this, t(
            "ক্যামেরার পাশে ছোট পিলে গান, মেসেজ, চার্জিং, টাইমার, কল দেখা যাবে — ট্যাপে বড় হবে, উপরে সোয়াইপে লুকাবে, লং-প্রেসে সেটিংস। চালু করতে দুটো অনুমতি লাগবে: অন্য অ্যাপের উপরে দেখানো (overlay) আর নোটিফিকেশন অ্যাক্সেস (গান/মেসেজের জন্য)। সব তথ্য ফোনেই থাকে, কোথাও পাঠানো হয় না। যেকোনো সময় এখান থেকে বন্ধ করা যাবে।",
            "A small pill by the camera shows music, messages, charging, timer and calls — tap to expand, swipe up to hide, long-press for settings. Needs two permissions: draw over other apps (overlay) and notification access (for music/messages). Everything stays on the phone, nothing is sent anywhere. Turn it off here anytime."),
            13f, false, Ui.subText(this)))
        toggle(t("ডায়নামিক আইল্যান্ড চালু", "Dynamic Island on"), "island_enabled", true)
        toggle(t("সবসময় ছোট পিল দেখাও (ঘড়ি/ব্যাটারি)", "Always show small pill (clock/battery)"), "island_always_show", true)
        toggle(t("গান দেখাও (প্লে/পজ/নেক্সট)", "Show music (play/pause/next)"), "island_music", true)
        toggle(t("মেসেজ/নোটিফিকেশন দেখাও", "Show messages/notifications"), "island_message", true)
        toggle(t("মেসেজের লেখা লুকাও (শুধু অ্যাপের নাম)", "Hide message text (app name only)"), "island_hide_sensitive", false)
        toggle(t("চার্জিং দেখাও", "Show charging"), "island_charging", true)
        toggle(t("টাইমার/অ্যালার্ম দেখাও", "Show timer/alarm"), "island_timer", true)
        toggle(t("কল দেখাও", "Show calls"), "island_call", true)
        toggle(t("ডাউনলোড প্রগ্রেস দেখাও", "Show download progress"), "island_download", true)
        toggle(t("টর্চ চালু থাকলে দেখাও", "Show when torch is on"), "island_torch", true)
        val overlayOk = android.provider.Settings.canDrawOverlays(this)
        container.addView(Ui.label(this,
            if (overlayOk) t("✅ Overlay অনুমতি দেওয়া আছে", "✅ Overlay permission granted")
            else t("⚠️ Overlay অনুমতি দেওয়া নেই — আইল্যান্ড দেখা যাবে না", "⚠️ Overlay permission missing — island cannot show"),
            14f, true))
        container.addView(Ui.button(this, t("Overlay অনুমতি দাও", "Grant overlay permission"), !overlayOk) {
            try { startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName"))) }
            catch (e: Exception) { toast(t("খোলা গেল না", "Could not open")) }
        })
        container.addView(Ui.button(this, t("নোটিফিকেশন অ্যাক্সেস দাও (গান/মেসেজ)", "Grant notification access (music/messages)")) {
            try { startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")) }
            catch (e: Exception) { toast(t("খোলা গেল না", "Could not open")) }
        })
        container.addView(Ui.button(this, t("🏝️ আইল্যান্ড টেস্ট করো", "🏝️ Test the island"), true) {
            if (!android.provider.Settings.canDrawOverlays(this)) {
                toast(t("আগে overlay অনুমতি দাও", "Grant overlay permission first"))
            } else {
                prefs().edit().putBoolean("island_enabled", true).apply()
                try {
                    val i = Intent(this, IslandService::class.java).setAction("test")
                    if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
                    toast(t("উপরে আইল্যান্ড দেখো", "Look at the island on top"))
                } catch (e: Exception) { toast(t("চালু হয়নি", "Could not start")) }
            }
        })


        section(t("🔐 লক স্ক্রিন (3D ফিঙ্গারপ্রিন্ট)", "🔐 Lock screen (3D fingerprint)"))
        container.addView(Ui.label(this, t(
            "ফিউচারিস্টিক লক স্ক্রিন: বড় ঘড়ি, 3D ফিঙ্গারপ্রিন্ট অ্যানিমেশন, গান/নোটিফিকেশন, টর্চ/ক্যামেরা। সৎ কথা: Android কোনো অ্যাপকে আসল সিস্টেম লক স্ক্রিন বদলাতে দেয় না — এটা লঞ্চারের লক স্ক্রিন, ফোনের নিজের PIN/ফিঙ্গারপ্রিন্টই আসল সুরক্ষা। আনলকে আসল BiometricPrompt (ফিঙ্গারপ্রিন্ট/মুখ) + ফোনের PIN fallback চলবে।",
            "Futuristic lock screen: big clock, 3D fingerprint animation, music/notifications, torch/camera. Honest note: Android does not let any app replace the secure system lock screen — this is the launcher lock screen, and your phone PIN/fingerprint remains the real protection. Unlock uses the real BiometricPrompt (fingerprint/face) with device PIN fallback."),
            13f, false, Ui.subText(this)))
        toggle(t("লক স্ক্রিন চালু", "Lock screen on"), "lock_enabled", true)
        toggle(t("স্ক্রিন জাগলে লক স্ক্রিন দেখাও", "Show on wake / screen on"), "lock_on_wake", true)
        toggle(t("নোটিফিকেশনের লেখা লুকাও", "Hide notification content"), "lock_hide_notif", true)
        toggle(t("আনলক সাউন্ড", "Unlock sound"), "lock_sound", true)
        toggle(t("Always-on ঘড়ি (ডিম, burn-in সুরক্ষা)", "Always-on clock (dim, burn-in protection)"), "lock_aod", false)
        container.addView(Ui.label(this, t("ফিঙ্গারপ্রিন্ট অ্যানিমেশন স্টাইল", "Fingerprint animation style"), 14f, true))
        choiceRow(listOf("rings" to "Neon Rings", "wave" to "3D Wave", "particle" to "Particle"),
            prefs().getString("lock_style", "rings") ?: "rings") {
            prefs().edit().putString("lock_style", it).apply(); build()
        }
        container.addView(Ui.label(this, t("লক স্ক্রিন রঙ", "Lock screen colour"), 14f, true))
        val lockRow = Ui.row(this)
        for (hex in listOf("#22D3EE", "#00E676", "#A855F7", "#F472B6", "#FACC15", "#F97316")) {
            val dot = TextView(this)
            dot.text = if (LockPrefs.color(this) == Color.parseColor(hex)) "✓" else ""
            dot.gravity = Gravity.CENTER
            dot.setTextColor(Color.BLACK); dot.typeface = android.graphics.Typeface.DEFAULT_BOLD
            dot.background = Ui.rounded(Color.parseColor(hex), 999, this)
            val lp = LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40))
            lp.setMargins(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6))
            dot.layoutParams = lp
            dot.setOnClickListener { prefs().edit().putInt("lock_color", Color.parseColor(hex)).apply(); build() }
            lockRow.addView(dot)
        }
        container.addView(lockRow)
        container.addView(Ui.button(this,
            if (LockPrefs.hasPin(this)) t("অ্যাপ PIN বদলাও / মোছো", "Change / remove app PIN")
            else t("অ্যাপ PIN সেট করো (ঐচ্ছিক)", "Set app PIN (optional)")) { pinDialog() })
        container.addView(Ui.button(this, t("🔐 লক স্ক্রিন টেস্ট করো", "🔐 Test lock screen"), true) {
            LockPrefs.show(this)
        })

        section(t("👁️ হরর ফেস লক (সব অ্যাপের সামনে)", "👁️ Horror Face Lock (in front of all apps)"))
        container.addView(Ui.label(this, t(
            "👤 ফেস লক অ্যানিমেশন: ফেস স্ক্যান ফ্রেম/3D মেশ ঘুরবে, ফিঙ্গারপ্রিন্ট সেন্সর সফল হলেই ফেস লক খুলে যাবে (ফোনে ফেস আনলক সেট থাকলে আসল ফেস বায়োমেট্রিকও চলতে পারে)। চালু করলে হরর লকটা অন্য অ্যাপের উপরেও (overlay) দেখা যাবে। সৎ কথা: আসল সুরক্ষা ফোনের নিজের PIN/ফিঙ্গারপ্রিন্টই, এটা লঞ্চারের লক। শুধু নিজের ফোনে ব্যবহার করো। চালু থাকলে নোটিফিকেশনে Stop বাটন থাকবে, লক স্ক্রিনের উপরে-বামে '✕ hold' লং-প্রেস করলেও বন্ধ হবে — কখনো আটকে থাকবে না, লুকানো মোড নেই। Overlay অনুমতি লাগবে।",
            "👤 Face Lock animation: a face-scan frame/3D mesh scans, and when the fingerprint sensor succeeds the Face Lock opens (real face biometric too, if enrolled on the phone). When on, the horror lock shows over other apps too (overlay). Honest note: real security is your phone PIN/fingerprint; this is the launcher lock. Own phone only. While it runs, the notification has a Stop button, and long-pressing '✕ hold' at the lock's top-left also turns it off — you can never get trapped, and there is no hidden mode. Needs overlay permission."),
            13f, false, Ui.subText(this)))
        toggle(t("👁️ হরর লক থিম (লাল/কুয়াশা/চোখ/ফাটা কাচ)", "👁️ Horror lock theme (red/fog/eyes/cracked glass)"), "lock_horror", true)
        toggle(t("সব অ্যাপের সামনে ফেস লক চালু", "Face Lock in front of all apps"), "fake_lock_enabled", false)
        toggle(t("স্ক্রিন জাগলে ফেস লক দেখাও", "Show Face Lock on wake"), "fake_lock_wake", true)
        toggle(t("অন্য অ্যাপ খুললেই আবার লক (Gesture সার্ভিস লাগবে)", "Re-lock when opening other apps (needs gesture service)"), "fake_lock_app_open", false)
        toggle(t("হার্টবিট ভাইব্রেশন", "Heartbeat vibration"), "horror_heartbeat", true)
        toggle(t("ভয়ের সাউন্ড (ডিফল্ট বন্ধ)", "Scary sound (off by default)"), "horror_sound", false)
        container.addView(Ui.label(this, t("আনলকের পর আবার লক হতে সময়", "Auto re-lock after unlock"), 14f, true))
        choiceRow(listOf("0" to t("সাথে সাথে", "Immediately"), "1" to "1 min", "5" to "5 min", "15" to "15 min"),
            prefs().getInt("fake_lock_timeout_min", 1).toString()) {
            prefs().edit().putInt("fake_lock_timeout_min", it.toInt()).apply(); build()
        }
        val fakeOverlayOk = android.provider.Settings.canDrawOverlays(this)
        container.addView(Ui.label(this,
            if (fakeOverlayOk) t("✅ Overlay অনুমতি দেওয়া আছে", "✅ Overlay permission granted")
            else t("⚠️ Overlay অনুমতি নেই — ফেস লক সামনে আসবে না", "⚠️ Overlay permission missing — Face Lock cannot show in front"),
            14f, true))
        container.addView(Ui.button(this, t("Overlay অনুমতি দাও", "Grant overlay permission"), !fakeOverlayOk) {
            try { startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName"))) }
            catch (e: Exception) { toast(t("খোলা গেল না", "Could not open")) }
        })
        container.addView(Ui.button(this, t("👁️ এখনই ফেস লক দেখাও (টেস্ট)", "👁️ Show Face Lock now (test)"), true) {
            if (!android.provider.Settings.canDrawOverlays(this)) {
                toast(t("আগে overlay অনুমতি দাও", "Grant overlay permission first"))
            } else {
                prefs().edit().putBoolean("fake_lock_enabled", true)
                    .putLong("fake_unlocked_until", 0L).apply()
                FakeLockPrefs.show(this)
                toast(t("হরর লক আসছে — ফিঙ্গারপ্রিন্টে খোলো", "Horror lock incoming — unlock with fingerprint"))
            }
        })
        container.addView(Ui.button(this, t("⏹ ফেস লক বন্ধ করো", "⏹ Turn Face Lock off")) {
            prefs().edit().putBoolean("fake_lock_enabled", false).apply()
            FakeLockPrefs.stop(this); build()
        })

        section(t("📱 ফোন সম্পর্কে ও বিল্ট-ইন অ্যাপ", "📱 About phone & built-in apps"))
        container.addView(Ui.label(this, t(
            "ডায়ালার, মেসেজ, কন্টাক্ট, ঘড়ি, ক্যালকুলেটর, গ্যালারি — সব লঞ্চারের থিমেই। সৎ কথা: অন্য অ্যাপের ভিতরের UI রুট ছাড়া বদলানো যায় না; থিম যাবে লঞ্চার + এই বিল্ট-ইন অ্যাপ + আইকন + Dynamic Island + লক স্ক্রিনে।",
            "Dialer, Messages, Contacts, Clock, Calculator, Gallery — all in the launcher theme. Honest note: other apps' internal UI cannot be rethemed without root; the theme covers the launcher + these built-in apps + icons + Dynamic Island + lock screen."),
            13f, false, Ui.subText(this)))
        container.addView(Ui.button(this, t("ℹ️ ফোন সম্পর্কে (About phone)", "ℹ️ About phone"), true) {
            startActivity(Intent(this, AboutActivity::class.java))
        })
        val appRow1 = Ui.row(this)
        appRow1.addView(Ui.button(this, t("📞 ডায়ালার", "📞 Dialer")) {
            startActivity(Intent(this, DialerActivity::class.java))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        appRow1.addView(Ui.button(this, t("💬 মেসেজ", "💬 Messages")) {
            startActivity(Intent(this, MessagesActivity::class.java))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        container.addView(appRow1)
        val appRow2 = Ui.row(this)
        appRow2.addView(Ui.button(this, t("👥 কন্টাক্ট", "👥 Contacts")) {
            startActivity(Intent(this, ContactsActivity::class.java))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        appRow2.addView(Ui.button(this, t("🕐 ঘড়ি", "🕐 Clock")) {
            startActivity(Intent(this, ClockActivity::class.java))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        container.addView(appRow2)
        val appRow3 = Ui.row(this)
        appRow3.addView(Ui.button(this, t("🧮 ক্যালকুলেটর", "🧮 Calculator")) {
            startActivity(Intent(this, CalculatorActivity::class.java))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        appRow3.addView(Ui.button(this, t("🖼️ গ্যালারি", "🖼️ Gallery")) {
            startActivity(Intent(this, GalleryActivity::class.java))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        container.addView(appRow3)
        val appRow4 = Ui.row(this)
        appRow4.addView(Ui.button(this, t("🖥️ ডেস্কটপ মোড", "🖥️ Desktop Mode"), true) {
            startActivity(Intent(this, DesktopActivity::class.java))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        appRow4.addView(Ui.button(this, t("🐧 লিনাক্স মোড", "🐧 Linux Mode"), true) {
            startActivity(Intent(this, LinuxActivity::class.java))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        container.addView(appRow4)
        container.addView(Ui.label(this, t(
            "ডেস্কটপ মোড: PC-স্টাইল ডেস্কটপ, টাস্কবার/Start মেনু, ভাসমান উইন্ডো, স্প্লিট-স্ক্রিন। লিনাক্স মোড: টার্মিনাল-স্টাইল ডেস্কটপ (help/neofetch/apps/open/kali) — আসল Linux kernel/root নয়, আসল Kali-র জন্য CTH Kali Terminal অ্যাপ খুলবে।",
            "Desktop Mode: PC-style desktop, taskbar/Start menu, floating windows, split-screen. Linux Mode: terminal-style desktop (help/neofetch/apps/open/kali) — not a real Linux kernel/root; for real Kali it opens the CTH Kali Terminal app."),
            13f, false, Ui.subText(this)))

        section(t("ব্যাকআপ", "Backup"))
        container.addView(Ui.button(this, t("লেআউট ব্যাকআপ সেভ করো (JSON)", "Save layout backup (JSON)")) {
            val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_TITLE, "lineage-os-layout.json")
                addCategory(Intent.CATEGORY_OPENABLE)
            }
            try { startActivityForResult(i, 71) } catch (e: Exception) { toast(t("সেভ করা গেল না", "Save failed")) }
        })
        container.addView(Ui.button(this, t("ব্যাকআপ থেকে ফিরিয়ে আনো", "Restore from backup")) {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                type = "application/json"; addCategory(Intent.CATEGORY_OPENABLE)
            }
            try { startActivityForResult(i, 72) } catch (e: Exception) { toast(t("খোলা গেল না", "Could not open")) }
        })
        container.addView(Ui.button(this, t("সব রিসেট করো", "Reset everything")) {
            AlertDialog.Builder(this)
                .setTitle(t("রিসেট নিশ্চিত?", "Reset everything?"))
                .setMessage(t("হোম, ডক, ফোল্ডার, সেটিংস সব আগের মতো হয়ে যাবে।",
                    "Home, dock, folders and settings return to defaults."))
                .setPositiveButton(t("রিসেট", "Reset")) { _, _ ->
                    prefs().edit().clear().apply(); toast(t("রিসেট হয়েছে", "Reset done")); build()
                }
                .setNegativeButton(t("বাতিল", "Cancel"), null).show()
        })

        section(t("আপডেট ও সম্পর্কে", "Update & about"))
        container.addView(Ui.button(this, t("আপডেট চেক করো", "Check for update"), true) { checkUpdate() })
        val banner = Ui.col(this)
        banner.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16))
        banner.background = Ui.rounded(Ui.card(this), 20, this, Ui.accent(this))
        banner.addView(Ui.label(this, "🧠⚡ Lineage OS Launcher", 19f, true))
        banner.addView(Ui.label(this, "Developer: MEHEBUB HASAN SHIMUL", 15f, true, Ui.accent(this)))
        banner.addView(Ui.label(this, "CYBER TEAM HELP", 14f, false, Ui.subText(this)))
        banner.addView(Ui.label(this, t(
            "এটা একটা লঞ্চার অ্যাপ — আসল ROM নয়, অফিসিয়াল LineageOS-ও নয়। পরিষ্কার AOSP-ধাঁচের নিজস্ব ডিজাইন; LineageOS-এর লোগো/ওয়ালপেপার/অ্যাসেট ব্যবহার হয়নি।",
            "This is a launcher app — not a real ROM and not official LineageOS. Original clean AOSP-style design; no LineageOS logo, wallpapers or assets are used."),
            13f, false, Ui.subText(this)))
        banner.addView(Ui.label(this, t(
            "প্রাইভেসি: কোনো ডেটা সংগ্রহ/পাঠানো হয় না। নোটিফিকেশন/আইল্যান্ডের তথ্য ফোনেই থাকে।",
            "Privacy: no data is collected or sent. Notification and island data stays on this phone."),
            13f, false, Ui.subText(this)))
        val lp = LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, Ui.dp(this, 10), 0, 0)
        banner.layoutParams = lp
        container.addView(banner)
    }

    private fun section(title: String) {
        val tv = Ui.label(this, title, 17f, true, Ui.accent(this))
        tv.setPadding(0, Ui.dp(this, 20), 0, Ui.dp(this, 8))
        container.addView(tv)
    }
    private fun choiceRow(options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
        val scroll = HorizontalScrollView(this)
        scroll.isHorizontalScrollBarEnabled = false
        val row = Ui.row(this)
        for ((value, label) in options) row.addView(Ui.chip(this, label, value == selected) { onPick(value) })
        scroll.addView(row)
        container.addView(scroll)
    }
    private fun toggle(label: String, key: String, default: Boolean) {
        val row = Ui.row(this)
        row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8))
        row.addView(Ui.label(this, label, 15f), LinearLayout.LayoutParams(0, -2, 1f))
        val sw = Switch(this)
        sw.isChecked = prefs().getBoolean(key, default)
        sw.setOnCheckedChangeListener { _, checked ->
            prefs().edit().putBoolean(key, checked).apply()
            if (key == "island_enabled") {
                if (checked) IslandService.startIfEnabled(this) else IslandService.stop(this)
            }
            if (key == "fake_lock_enabled") {
                if (checked) FakeLockPrefs.startIfEnabled(this) else FakeLockPrefs.stop(this)
            }
            if (key.startsWith("island_")) IslandState.poke()
        }
        row.addView(sw)
        container.addView(row)
    }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()


    private fun pinDialog() {
        val input = EditText(this)
        input.inputType = android.text.InputType.TYPE_CLASS_NUMBER or
            android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        input.hint = t("৪-৮ সংখ্যার PIN", "4-8 digit PIN")
        val builder = AlertDialog.Builder(this)
            .setTitle(t("অ্যাপ PIN", "App PIN"))
            .setMessage(t("PIN শুধু hashed হয়ে ফোনে থাকে, আসল PIN কোথাও সেভ/পাঠানো হয় না। ৫ বার ভুল হলে ৩০ সেকেন্ড বন্ধ থাকবে।",
                "The PIN is stored only as a hash on this phone; the real PIN is never saved or sent. 5 wrong tries = 30 second cooldown."))
            .setView(input)
            .setPositiveButton(t("সেভ", "Save")) { _, _ ->
                val pin = input.text.toString()
                if (pin.length in 4..8 && pin.all { it.isDigit() }) {
                    LockPrefs.setPin(this, pin)
                    toast(t("PIN সেট হয়েছে", "PIN set")); build()
                } else toast(t("৪-৮ সংখ্যার PIN দাও", "Enter a 4-8 digit PIN"))
            }
            .setNegativeButton(t("বাতিল", "Cancel"), null)
        if (LockPrefs.hasPin(this)) builder.setNeutralButton(t("PIN মোছো", "Remove PIN")) { _, _ ->
            LockPrefs.clearPin(this); toast(t("PIN মোছা হয়েছে", "PIN removed")); build()
        }
        builder.show()
    }

    private fun requestHome() {
        try {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), 51); return
            }
        } catch (e: Exception) { }
        try { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) } catch (e: Exception) { }
    }

    private fun iconPackPicker() {
        val packs = Store.iconPacks(this)
        val labels = (listOf(t("নেই (আসল আইকন)", "None (original icons)")) + packs.map { it.second }).toTypedArray()
        AlertDialog.Builder(this).setTitle(t("আইকন প্যাক", "Icon pack"))
            .setItems(labels) { _, which ->
                val value = if (which == 0) "" else packs[which - 1].first
                prefs().edit().putString("icon_pack", value).apply()
                toast(t("আইকন প্যাক সেট হয়েছে", "Icon pack set")); build()
            }.show()
        if (packs.isEmpty()) toast(t("ফোনে কোনো আইকন প্যাক ইনস্টল নেই", "No icon packs installed"))
    }

    private fun checkUpdate() {
        toast(t("চেক হচ্ছে…", "Checking…"))
        Thread {
            try {
                val conn = URL("https://api.github.com/repos/mehebubhasanshimul/Lineage-os-launcher/releases/latest")
                    .openConnection()
                conn.setRequestProperty("User-Agent", "Lineage-OS-Launcher")
                conn.connectTimeout = 8000; conn.readTimeout = 8000
                val o = JSONObject(conn.getInputStream().bufferedReader().readText())
                val tag = o.optString("tag_name").removePrefix("v")
                val current = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "3.1.0" }
                    catch (e: Exception) { "3.1.0" }
                val url = o.optJSONArray("assets")?.optJSONObject(0)?.optString("browser_download_url")
                    ?: o.optString("html_url")
                runOnUiThread {
                    if (tag.isNotEmpty() && isNewer(tag, current)) {
                        AlertDialog.Builder(this)
                            .setTitle(t("নতুন আপডেট v$tag", "Update v$tag"))
                            .setPositiveButton(t("ডাউনলোড", "Download")) { _, _ ->
                                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) { }
                            }.setNegativeButton(t("পরে", "Later"), null).show()
                    } else toast(t("সর্বশেষ ভার্সনই আছে (v$current)", "Already latest (v$current)"))
                }
            } catch (e: Exception) {
                runOnUiThread { toast(t("আপডেট চেক হয়নি — ইন্টারনেট দেখো", "Update check failed — check internet")) }
            }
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

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            71 -> {
                try {
                    val o = JSONObject()
                    for ((k, v) in prefs().all) {
                        if (k == "lock_pin_hash" || k == "lock_pin_salt") continue
                        when (v) {
                            is String -> o.put(k, JSONObject().put("s", v))
                            is Int -> o.put(k, JSONObject().put("i", v))
                            is Long -> o.put(k, JSONObject().put("l", v))
                            is Boolean -> o.put(k, JSONObject().put("b", v))
                        }
                    }
                    contentResolver.openOutputStream(uri)?.use { it.write(o.toString().toByteArray()) }
                    toast(t("ব্যাকআপ সেভ হয়েছে", "Backup saved"))
                } catch (e: Exception) { toast(t("সেভ হয়নি", "Save failed")) }
            }
            72 -> {
                try {
                    val text = contentResolver.openInputStream(uri)?.bufferedReader()?.readText() ?: ""
                    val o = JSONObject(text)
                    val edit = prefs().edit()
                    for (k in o.keys()) {
                        if (k == "lock_pin_hash" || k == "lock_pin_salt") continue
                        val v = o.getJSONObject(k)
                        when {
                            v.has("s") -> edit.putString(k, v.getString("s"))
                            v.has("i") -> edit.putInt(k, v.getInt("i"))
                            v.has("l") -> edit.putLong(k, v.getLong("l"))
                            v.has("b") -> edit.putBoolean(k, v.getBoolean("b"))
                        }
                    }
                    edit.apply()
                    toast(t("ব্যাকআপ ফিরিয়ে আনা হয়েছে", "Backup restored")); build()
                } catch (e: Exception) { toast(t("ফাইল পড়া যায়নি", "Could not read file")) }
            }
            51 -> build()
        }
    }
}
