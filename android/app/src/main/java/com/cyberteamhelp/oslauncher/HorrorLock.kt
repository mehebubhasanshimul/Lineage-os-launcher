package com.cyberteamhelp.oslauncher

import android.app.*
import android.content.*
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import java.text.SimpleDateFormat
import java.util.*

/**
 * Horror "Face Lock" overlay — an original, clearly-labelled launcher lock
 * that can sit in front of other apps on the owner's own phone.
 *
 * Safety by design (never traps the user, nothing covert):
 *  - Only runs when the user turns it on in Settings and grants the overlay
 *    permission after reading the consent text (English + Bengali).
 *  - A permanent notification with a Stop action is shown while it runs.
 *  - Emergency exit: long-press the top-left "✕ hold" corner for ~2 seconds,
 *    or use the notification Stop, or turn it off in Settings.
 *  - Unlock: real BiometricPrompt (via LockActivity) or the optional app PIN
 *    (stored only as a salted hash). No credential capture, ever.
 *  - This is a FACE lock for looks/fun. The phone's system PIN/fingerprint
 *    remains the real security; Android does not let apps replace it.
 */
object FakeLockPrefs {
    fun enabled(c: Context) = Store.prefs(c).getBoolean("fake_lock_enabled", false)
    fun horror(c: Context) = Store.prefs(c).getBoolean("lock_horror", true)
    fun onWake(c: Context) = enabled(c) && Store.prefs(c).getBoolean("fake_lock_wake", true)
    fun onAppOpen(c: Context) = enabled(c) && Store.prefs(c).getBoolean("fake_lock_app_open", false)
    fun timeoutMin(c: Context) = Store.prefs(c).getInt("fake_lock_timeout_min", 1)
    fun scarySound(c: Context) = Store.prefs(c).getBoolean("horror_sound", false)
    fun heartbeat(c: Context) = Store.prefs(c).getBoolean("horror_heartbeat", true)
    fun unlockedNow(c: Context) =
        System.currentTimeMillis() < Store.prefs(c).getLong("fake_unlocked_until", 0L)

    fun markUnlocked(c: Context) {
        val mins = timeoutMin(c)
        val until = if (mins <= 0) System.currentTimeMillis() + 30_000
            else System.currentTimeMillis() + mins * 60_000L
        Store.prefs(c).edit().putLong("fake_unlocked_until", until).apply()
        FakeLockService.instance?.hideOverlay()
    }
    fun relock(c: Context) {
        Store.prefs(c).edit().putLong("fake_unlocked_until", 0L).apply()
    }
    fun show(c: Context) {
        if (!enabled(c) || !Settings.canDrawOverlays(c)) return
        try {
            val i = Intent(c, FakeLockService::class.java).setAction("show")
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
        } catch (e: Exception) { }
    }
    fun startIfEnabled(c: Context) {
        if (!enabled(c) || !Settings.canDrawOverlays(c)) return
        try {
            val i = Intent(c, FakeLockService::class.java)
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
        } catch (e: Exception) { }
    }
    fun stop(c: Context) {
        try { c.stopService(Intent(c, FakeLockService::class.java)) } catch (e: Exception) { }
    }
}

class FakeLockService : Service() {
    companion object {
        @Volatile var instance: FakeLockService? = null
    }
    private lateinit var wm: WindowManager
    private var overlay: FrameLayout? = null
    private var clockTv: TextView? = null
    private var statusTv: TextView? = null
    private var finger: FingerprintView? = null
    private var face: FaceScanView? = null
    private var pinEntry = ""
    private var wrong = 0
    private var cooldownUntil = 0L
    private val handler = Handler(Looper.getMainLooper())
    private val clockTick = object : Runnable {
        override fun run() {
            clockTv?.text = SimpleDateFormat("h:mm", Locale.ENGLISH).format(Date())
            handler.postDelayed(this, 1000)
        }
    }
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            when (i?.action) {
                Intent.ACTION_SCREEN_OFF -> FakeLockPrefs.relock(this@FakeLockService)
                Intent.ACTION_SCREEN_ON -> if (FakeLockPrefs.onWake(this@FakeLockService)) showOverlay()
            }
        }
    }
    private fun t(bn: String, en: String) = Store.t(this, bn, en)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        wm = getSystemService(WindowManager::class.java)
        startForegroundWithNotification()
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF)
        }
        try { registerReceiver(screenReceiver, f) } catch (e: Exception) { }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "show" -> showOverlay()
            "stop" -> {
                Store.prefs(this).edit().putBoolean("fake_lock_enabled", false).apply()
                hideOverlay(); stopSelf()
            }
            "relock" -> { FakeLockPrefs.relock(this); showOverlay() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(clockTick)
        try { unregisterReceiver(screenReceiver) } catch (e: Exception) { }
        hideOverlay()
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun startForegroundWithNotification() {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel(
                    "fake_lock", t("হরর ফেস লক", "Horror Face Lock"),
                    NotificationManager.IMPORTANCE_LOW))
            }
            val open = PendingIntent.getActivity(this, 81,
                Intent(this, SettingsActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val stop = PendingIntent.getService(this, 82,
                Intent(this, FakeLockService::class.java).setAction("stop"),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val relock = PendingIntent.getService(this, 83,
                Intent(this, FakeLockService::class.java).setAction("relock"),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notif = Notification.Builder(this, "fake_lock")
                .setContentTitle(t("👁️ হরর ফেস লক চালু", "👁️ Horror Face Lock is ON"))
                .setContentText(t("এটা ফেস লক — আসল সুরক্ষা ফোনের PIN/ফিঙ্গারপ্রিন্ট। বন্ধ করতে Stop চাপো।",
                    "Face Lock only — real security is your phone PIN/fingerprint. Tap Stop to turn off."))
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .setContentIntent(open)
                .addAction(Notification.Action.Builder(null, "🔒 " + t("এখন লক", "Lock now"), relock).build())
                .addAction(Notification.Action.Builder(null, "⏹ Stop", stop).build())
                .setOngoing(true)
                .build()
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(78, notif,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else startForeground(78, notif)
        } catch (e: Exception) { }
    }

    fun showOverlay() {
        if (overlay != null) return
        if (!FakeLockPrefs.enabled(this) || !Settings.canDrawOverlays(this)) return
        if (FakeLockPrefs.unlockedNow(this)) return
        pinEntry = ""
        val root = FrameLayout(this)
        root.addView(LockBackgroundView(this), FrameLayout.LayoutParams(-1, -1))

        val content = Ui.col(this)
        content.gravity = Gravity.CENTER_HORIZONTAL
        content.setPadding(Ui.dp(this, 24), Ui.dp(this, 56), Ui.dp(this, 24), Ui.dp(this, 28))
        root.setOnApplyWindowInsetsListener { _, insets ->
            val top: Int; val bottom: Int
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or
                    WindowInsets.Type.displayCutout())
                top = bars.top; bottom = bars.bottom
            } else {
                @Suppress("DEPRECATION") top = insets.systemWindowInsetTop
                @Suppress("DEPRECATION") bottom = insets.systemWindowInsetBottom
            }
            content.setPadding(Ui.dp(this, 24), top + Ui.dp(this, 30),
                Ui.dp(this, 24), bottom + Ui.dp(this, 20))
            insets
        }

        val date = Ui.label(this,
            SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(Date()),
            15f, true, Color.parseColor("#FCA5A5"))
        date.gravity = Gravity.CENTER
        content.addView(date)
        clockTv = Ui.label(this, "", 78f, true, Color.WHITE)
        clockTv!!.gravity = Gravity.CENTER
        clockTv!!.typeface = android.graphics.Typeface.create(
            android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD)
        clockTv!!.setShadowLayer(28f, 0f, 0f, Color.parseColor("#DC2626"))
        content.addView(clockTv)
        val warn = Ui.label(this, t("👁️ কেউ তাকিয়ে আছে…", "👁️ Someone is watching…"),
            15f, true, Color.parseColor("#EF4444"))
        warn.gravity = Gravity.CENTER
        content.addView(warn)
        content.addView(View(this), LinearLayout.LayoutParams(-1, 0, 1f))

        face = FaceScanView(this)
        val faceSize = Ui.dp(this, 185)
        face!!.layoutParams = LinearLayout.LayoutParams(faceSize, faceSize)
        face!!.setOnClickListener {
            face!!.state = "scanning"
            finger?.state = "scanning"
            statusTv?.text = t("ফেস স্ক্যান হচ্ছে — ফিঙ্গারপ্রিন্ট দাও…",
                "Face scanning — touch fingerprint…")
            heartbeat()
            LockPrefs.show(this)
        }
        content.addView(face)
        val faceLabel = Ui.label(this, t("👤 ফেস লক — ফিঙ্গারপ্রিন্টে খুলবে",
            "👤 Face Lock — opens with fingerprint"), 13f, true, Color.parseColor("#FCA5A5"))
        faceLabel.gravity = Gravity.CENTER
        content.addView(faceLabel)

        finger = FingerprintView(this)
        val fs = Ui.dp(this, 150)
        finger!!.layoutParams = LinearLayout.LayoutParams(fs, fs)
        finger!!.setOnClickListener {
            finger!!.state = "scanning"
            face?.state = "scanning"
            statusTv?.text = t("স্ক্যান হচ্ছে…", "Scanning…")
            heartbeat()
            // Real biometric needs an Activity: LockActivity shows the system
            // BiometricPrompt; on success it hides this overlay.
            LockPrefs.show(this)
        }
        content.addView(finger)
        statusTv = Ui.label(this, t("ফিঙ্গারপ্রিন্ট ছুঁয়ে আনলক করো", "Touch fingerprint to unlock"),
            15f, true, Color.WHITE)
        statusTv!!.gravity = Gravity.CENTER
        content.addView(statusTv)
        content.addView(Ui.label(this,
            t("ফেস লক — আসল সুরক্ষা ফোনের PIN/ফিঙ্গারপ্রিন্ট",
                "Face Lock — real security is your phone PIN/fingerprint"),
            12f, false, Color.parseColor("#9CA3AF")).apply { gravity = Gravity.CENTER })

        // Optional app-PIN pad (hashed check only)
        if (LockPrefs.hasPin(this)) {
            val dots = Ui.label(this, "", 24f, true, Color.parseColor("#EF4444"))
            dots.gravity = Gravity.CENTER
            content.addView(dots)
            val grid = GridLayout(this); grid.columnCount = 3
            grid.layoutParams = LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL }
            for (key in listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "✓")) {
                val b = Ui.label(this, key, 22f, true, Color.WHITE)
                b.gravity = Gravity.CENTER
                b.background = Ui.rounded(Color.argb(100, 40, 4, 8), 999, this,
                    Color.argb(160, 220, 38, 38))
                val lp = GridLayout.LayoutParams()
                lp.width = Ui.dp(this, 66); lp.height = Ui.dp(this, 66)
                lp.setMargins(Ui.dp(this, 7), Ui.dp(this, 5), Ui.dp(this, 7), Ui.dp(this, 5))
                b.layoutParams = lp
                b.setOnClickListener {
                    if (System.currentTimeMillis() < cooldownUntil) return@setOnClickListener
                    when (key) {
                        "⌫" -> if (pinEntry.isNotEmpty()) pinEntry = pinEntry.dropLast(1)
                        "✓" -> submitPin()
                        else -> {
                            if (pinEntry.length < 8) pinEntry += key
                            if (pinEntry.length >= 4) submitPin()
                        }
                    }
                    dots.text = "●".repeat(pinEntry.length) +
                        "○".repeat((4 - pinEntry.length).coerceAtLeast(0))
                }
                grid.addView(b)
            }
            content.addView(grid)
        }
        content.addView(Ui.label(this, "Lineage OS Launcher • CYBER TEAM HELP",
            11f, false, Color.parseColor("#6B7280")).apply { gravity = Gravity.CENTER })
        root.addView(content, FrameLayout.LayoutParams(-1, -1))

        // Emergency exit: visible corner, long-press ~2s disables Face Lock.
        val exit = Ui.label(this, "✕ hold", 13f, true, Color.argb(200, 252, 165, 165))
        exit.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10))
        exit.background = Ui.rounded(Color.argb(120, 40, 4, 8), 999, this,
            Color.argb(140, 220, 38, 38))
        val exitLp = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START)
        exitLp.setMargins(Ui.dp(this, 12), Ui.dp(this, 44), 0, 0)
        exit.layoutParams = exitLp
        exit.setOnLongClickListener {
            Store.prefs(this).edit().putBoolean("fake_lock_enabled", false).apply()
            Toast.makeText(this, t("ফেস লক বন্ধ হয়েছে", "Face Lock turned off"),
                Toast.LENGTH_SHORT).show()
            hideOverlay(); stopSelf()
            true
        }
        root.addView(exit)

        val type = if (Build.VERSION.SDK_INT >= 26)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT, type,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT)
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        overlay = root
        try {
            wm.addView(root, lp)
            handler.removeCallbacks(clockTick); handler.post(clockTick)
            heartbeat()
            if (FakeLockPrefs.scarySound(this)) scaryTone()
        } catch (e: Exception) { overlay = null }
    }

    private fun submitPin() {
        if (pinEntry.length < 4) return
        if (LockPrefs.checkPin(this, pinEntry)) {
            wrong = 0
            finger?.state = "success"
            face?.state = "success"
            statusTv?.text = t("আনলক হয়েছে ✅", "Unlocked ✅")
            handler.postDelayed({ FakeLockPrefs.markUnlocked(this) }, 450)
        } else {
            pinEntry = ""; wrong++
            finger?.state = "fail"
            face?.state = "fail"
            heartbeat()
            if (wrong >= 5) {
                cooldownUntil = System.currentTimeMillis() + 30_000
                statusTv?.text = t("৫ বার ভুল — ৩০ সেকেন্ড অপেক্ষা করো",
                    "5 wrong tries — wait 30 seconds")
            } else {
                statusTv?.text = t("ভুল PIN ($wrong/৫)", "Wrong PIN ($wrong/5)")
            }
            handler.postDelayed({ finger?.state = "idle"; face?.state = "idle" }, 900)
        }
    }

    fun hideOverlay() {
        handler.removeCallbacks(clockTick)
        overlay?.let { try { wm.removeView(it) } catch (e: Exception) { } }
        overlay = null; clockTv = null; statusTv = null; finger = null; face = null
    }

    private fun heartbeat() {
        if (!FakeLockPrefs.heartbeat(this) || Ui.reducedMotion(this)) return
        try {
            val v = getSystemService(Vibrator::class.java) ?: return
            val pattern = longArrayOf(0, 90, 140, 60, 420, 90, 140, 60)
            if (Build.VERSION.SDK_INT >= 26)
                v.vibrate(VibrationEffect.createWaveform(pattern, -1))
            else @Suppress("DEPRECATION") v.vibrate(pattern, -1)
        } catch (e: Exception) { }
    }
    private fun scaryTone() {
        // Low, short generated tone — original, no copyrighted audio. Off by default.
        try {
            val tg = android.media.ToneGenerator(android.media.AudioManager.STREAM_NOTIFICATION, 45)
            tg.startTone(android.media.ToneGenerator.TONE_SUP_ERROR, 700)
            handler.postDelayed({ try { tg.release() } catch (e: Exception) { } }, 900)
        } catch (e: Exception) { }
    }
}
