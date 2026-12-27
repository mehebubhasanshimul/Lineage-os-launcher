package com.cyberteamhelp.oslauncher

import android.app.*
import android.content.*
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.camera2.CameraManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.*

/** Shared state between the notification listener and the island overlay.
 *  Everything stays on the phone; nothing is sent anywhere. */
object IslandState {
    data class NotifEvent(
        val pkg: String, val appLabel: String, val title: String, val body: String,
        val category: String?, val pendingIntent: PendingIntent?,
        val progress: Int, val progressMax: Int, val indeterminate: Boolean,
        val chronometerBase: Long, val whenMs: Long, val postedAt: Long = System.currentTimeMillis()
    )
    @Volatile var latest: NotifEvent? = null
    @Volatile var media: MediaController? = null
    @Volatile var listener: (() -> Unit)? = null
    fun publish(e: NotifEvent) { latest = e; listener?.invoke() }
    fun poke() { listener?.invoke() }
}

class IslandService : Service() {
    companion object {
        @Volatile var running = false
        fun startIfEnabled(c: Context) {
            try {
                if (!Store.prefs(c).getBoolean("island_enabled", true)) return
                if (!Settings.canDrawOverlays(c)) return
                val i = Intent(c, IslandService::class.java)
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
            } catch (e: Exception) { }
        }
        fun stop(c: Context) { try { c.stopService(Intent(c, IslandService::class.java)) } catch (e: Exception) { } }
    }

    private lateinit var wm: WindowManager
    private var pill: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var expanded = false
    private var hiddenUntil = 0L
    private var charging = false
    private var batteryLevel = -1
    private var chargingFlashUntil = 0L
    private var torchOn = false
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() { render(); handler.postDelayed(this, 1000) }
    }
    private var downY = 0f

    private fun t(bn: String, en: String) = Store.t(this, bn, en)
    private fun pref(key: String, def: Boolean = true) = Store.prefs(this).getBoolean(key, def)

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            if (level >= 0 && scale > 0) batteryLevel = level * 100 / scale
            val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val nowCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            if (nowCharging && !charging) chargingFlashUntil = System.currentTimeMillis() + 6000
            charging = nowCharging
            render()
        }
    }

    private var torchCallback: CameraManager.TorchCallback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        wm = getSystemService(WindowManager::class.java)
        startForegroundWithNotification()
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        try { registerReceiver(LockPrefs.wakeReceiver(), IntentFilter(Intent.ACTION_SCREEN_ON)) } catch (e: Exception) { }
        try {
            val cm = getSystemService(CameraManager::class.java)
            torchCallback = object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    torchOn = enabled; render()
                }
            }
            cm.registerTorchCallback(torchCallback!!, handler)
        } catch (e: Exception) { }
        IslandState.listener = { handler.post { render() } }
        showPill()
        handler.post(ticker)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "test") {
            IslandState.publish(IslandState.NotifEvent(
                packageName, "Lineage OS Launcher",
                t("ডায়নামিক আইল্যান্ড টেস্ট", "Dynamic Island test"),
                t("গান, মেসেজ, চার্জিং এখানে দেখা যাবে", "Music, messages and charging show here"),
                null, null, 0, 0, false, 0, System.currentTimeMillis()))
            expanded = true
        }
        render()
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(ticker)
        IslandState.listener = null
        try { unregisterReceiver(batteryReceiver) } catch (e: Exception) { }
        try {
            torchCallback?.let { getSystemService(CameraManager::class.java).unregisterTorchCallback(it) }
        } catch (e: Exception) { }
        pill?.let { try { wm.removeView(it) } catch (e: Exception) { } }
        pill = null
        super.onDestroy()
    }

    private fun startForegroundWithNotification() {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel(
                    "island", t("ডায়নামিক আইল্যান্ড", "Dynamic Island"),
                    NotificationManager.IMPORTANCE_MIN))
            }
            val open = PendingIntent.getActivity(this, 7,
                Intent(this, SettingsActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notif = Notification.Builder(this, "island")
                .setContentTitle(t("ডায়নামিক আইল্যান্ড চালু", "Dynamic Island is on"))
                .setContentText(t("বন্ধ করতে ট্যাপ করে সেটিংসে যাও", "Tap to open settings and turn it off"))
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(open)
                .setOngoing(true)
                .build()
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(77, notif,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else startForeground(77, notif)
        } catch (e: Exception) { }
    }

    private fun screenWidthDp(): Int =
        resources.configuration.screenWidthDp.takeIf { it > 0 }
            ?: (resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt()

    private fun showPill() {
        if (pill != null) return
        val view = LinearLayout(this)
        view.orientation = LinearLayout.HORIZONTAL
        view.gravity = Gravity.CENTER_VERTICAL
        view.background = if (Ui.isHorror(this) || FakeLockPrefs.horror(this))
            Ui.rounded(Color.argb(248, 16, 1, 3), 999, this, Color.argb(220, 220, 38, 38))
        else Ui.rounded(Color.argb(245, 5, 5, 8), 999, this,
            Color.argb(90, 255, 255, 255))
        view.elevation = Ui.dp(this, 10).toFloat()
        view.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8))
        val type = if (Build.VERSION.SDK_INT >= 26)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            Ui.dp(this, 170), WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        lp.y = Ui.dp(this, 10)
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        // Notch / punch-hole camera aware positioning
        view.setOnApplyWindowInsetsListener { v, insets ->
            try {
                val cutout = if (Build.VERSION.SDK_INT >= 28) insets.displayCutout else null
                val rects = cutout?.boundingRects ?: emptyList()
                val topRect = rects.minByOrNull { it.top }
                val newY = if (topRect != null && topRect.top < Ui.dp(this, 80)) {
                    // centre the pill on the camera cutout
                    (topRect.centerY() - Ui.dp(this, 20)).coerceAtLeast(Ui.dp(this, 4))
                } else Ui.dp(this, 10)
                if (lp.y != newY) { lp.y = newY; try { wm.updateViewLayout(v, lp) } catch (e: Exception) { } }
            } catch (e: Exception) { }
            insets
        }
        view.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> downY = ev.rawY
                MotionEvent.ACTION_UP -> {
                    if (downY - ev.rawY > Ui.dp(this, 40)) {
                        hiddenUntil = System.currentTimeMillis() + 30000
                        Toast.makeText(this, t("৩০ সেকেন্ড লুকানো", "Hidden for 30 seconds"),
                            Toast.LENGTH_SHORT).show()
                        render(); return@setOnTouchListener true
                    }
                }
            }
            false
        }
        view.setOnClickListener {
            expanded = !expanded
            render()
        }
        view.setOnLongClickListener {
            try {
                startActivity(Intent(this, SettingsActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) { }
            true
        }
        pill = view; params = lp
        try { wm.addView(view, lp) } catch (e: Exception) { pill = null }
        render()
    }

    private data class IslandUi(
        val icon: String, val title: String, val body: String,
        val kind: String, val progress: Int = -1
    )

    private fun currentUi(): IslandUi? {
        val now = System.currentTimeMillis()
        val latest = IslandState.latest
        // 1) Call
        if (pref("island_call") && latest != null && latest.category == Notification.CATEGORY_CALL &&
            now - latest.postedAt < 120000) {
            return IslandUi("📞", latest.title.ifEmpty { t("কল", "Call") },
                latest.body, "call")
        }
        // 2) Music
        val media = IslandState.media
        if (pref("island_music") && media != null) {
            val state = media.playbackState?.state
            val playing = state == PlaybackState.STATE_PLAYING ||
                state == PlaybackState.STATE_BUFFERING
            val md = media.metadata
            val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            if (title != null && (playing || expanded)) {
                val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
                val dur = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
                val pos = media.playbackState?.position ?: 0
                val prog = if (dur > 0) (pos * 100 / dur).toInt().coerceIn(0, 100) else -1
                return IslandUi(if (playing) "🎵" else "⏸️", title, artist, "music", prog)
            }
        }
        // 3) Fresh notification / message / download / timer
        if (latest != null && now - latest.postedAt < 12000) {
            val isDownload = latest.progressMax > 0 || latest.indeterminate
            val isTimer = latest.chronometerBase > 0 ||
                latest.category == Notification.CATEGORY_ALARM
            val allowed = when {
                isDownload -> pref("island_download")
                isTimer -> pref("island_timer")
                else -> pref("island_message")
            }
            if (allowed) {
                val hide = pref("island_hide_sensitive", false)
                val body = if (hide) latest.appLabel else latest.body
                val icon = when {
                    isDownload -> "⬇️"
                    isTimer -> "⏱️"
                    latest.category == Notification.CATEGORY_MESSAGE -> "💬"
                    else -> "🔔"
                }
                val prog = if (latest.progressMax > 0)
                    (latest.progress * 100 / latest.progressMax).coerceIn(0, 100) else -1
                val extra = if (isTimer && latest.chronometerBase > 0) {
                    val remain = (latest.chronometerBase - SystemClock.elapsedRealtime()) / 1000
                    if (remain > 0) " • ${remain / 60}:${String.format("%02d", remain % 60)}" else ""
                } else ""
                return IslandUi(icon,
                    latest.title.ifEmpty { latest.appLabel }, body + extra, "notif", prog)
            }
        }
        // 4) Charging flash
        if (pref("island_charging") && charging && now < chargingFlashUntil) {
            return IslandUi("⚡", t("চার্জ হচ্ছে", "Charging"),
                if (batteryLevel >= 0) "$batteryLevel%" else "", "charging", batteryLevel)
        }
        // 5) Torch
        if (pref("island_torch") && torchOn) {
            return IslandUi("🔦", t("টর্চ চালু", "Torch on"), "", "torch")
        }
        // 6) Next alarm
        if (pref("island_timer")) {
            try {
                val am = getSystemService(AlarmManager::class.java)
                val next = am?.nextAlarmClock
                if (next != null && next.triggerTime - now in 1..3600000) {
                    val time = SimpleDateFormat("h:mm a", Locale.getDefault())
                        .format(Date(next.triggerTime))
                    return IslandUi("⏰", t("অ্যালার্ম", "Alarm"), time, "alarm")
                }
            } catch (e: Exception) { }
        }
        // 7) Idle
        if (!pref("island_always_show")) return null
        val time = SimpleDateFormat("h:mm", Locale.getDefault()).format(Date())
        val batt = if (batteryLevel >= 0) " • 🔋$batteryLevel%" else ""
        return IslandUi("●", time + batt, "", "idle")
    }

    private fun render() {
        val view = pill ?: return
        val lp = params ?: return
        if (!pref("island_enabled")) { stopSelf(); return }
        if (System.currentTimeMillis() < hiddenUntil) {
            view.visibility = View.GONE; return
        }
        val ui = currentUi()
        if (ui == null) { view.visibility = View.GONE; return }
        view.visibility = View.VISIBLE
        val maxW = minOf(screenWidthDp() - 20, 400)
        val targetDp = when {
            expanded -> maxW
            ui.kind == "idle" -> 150
            ui.kind == "music" -> 230
            else -> 260
        }.coerceAtMost(maxW)
        animateWidth(lp, view, Ui.dp(this, targetDp))

        view.removeAllViews()
        val icon = TextView(this)
        icon.text = ui.icon
        icon.textSize = if (expanded) 24f else 17f
        icon.setTextColor(Ui.accent(this))
        view.addView(icon)

        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        val lpTexts = LinearLayout.LayoutParams(0, -2, 1f)
        lpTexts.setMargins(Ui.dp(this, 10), 0, Ui.dp(this, 6), 0)
        texts.layoutParams = lpTexts
        val title = TextView(this)
        title.text = ui.title
        title.textSize = if (expanded) 16f else 14f
        title.setTextColor(Color.WHITE)
        title.typeface = android.graphics.Typeface.DEFAULT_BOLD
        title.maxLines = 1
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        texts.addView(title)
        if (ui.body.isNotEmpty() && (expanded || ui.kind != "idle")) {
            val body = TextView(this)
            body.text = ui.body
            body.textSize = 13f
            body.setTextColor(Color.parseColor("#D1D5DB"))
            body.maxLines = if (expanded) 3 else 1
            body.ellipsize = android.text.TextUtils.TruncateAt.END
            texts.addView(body)
        }
        if (ui.progress >= 0 && (expanded || ui.kind == "charging" || ui.kind == "notif")) {
            val barWrap = LinearLayout(this)
            barWrap.orientation = LinearLayout.HORIZONTAL
            barWrap.background = Ui.rounded(Color.argb(70, 255, 255, 255), 999, this)
            val fill = View(this)
            fill.background = Ui.rounded(Ui.accent(this), 999, this)
            fill.layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this, 5),
                ui.progress.coerceIn(1, 100).toFloat())
            val rest = View(this)
            rest.layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this, 5),
                (100 - ui.progress).coerceIn(0, 99).toFloat())
            barWrap.addView(fill); barWrap.addView(rest)
            val blp = LinearLayout.LayoutParams(-1, -2)
            blp.setMargins(0, Ui.dp(this, 6), 0, Ui.dp(this, 2))
            barWrap.layoutParams = blp
            texts.addView(barWrap)
        }
        view.addView(texts)

        // Controls
        when (ui.kind) {
            "music" -> {
                val media = IslandState.media
                val playing = media?.playbackState?.state == PlaybackState.STATE_PLAYING
                view.addView(controlBtn("⏮") { media?.transportControls?.skipToPrevious() })
                view.addView(controlBtn(if (playing) "⏸" else "▶") {
                    if (playing) media?.transportControls?.pause()
                    else media?.transportControls?.play()
                    handler.postDelayed({ render() }, 350)
                })
                view.addView(controlBtn("⏭") { media?.transportControls?.skipToNext() })
            }
            "notif", "call" -> {
                if (expanded) {
                    view.addView(controlBtn(t("খোলো", "Open")) {
                        try { IslandState.latest?.pendingIntent?.send() } catch (e: Exception) { }
                        expanded = false
                    })
                }
            }
            "torch" -> view.addView(controlBtn(t("বন্ধ", "Off")) {
                try {
                    val cm = getSystemService(CameraManager::class.java)
                    for (id in cm.cameraIdList) {
                        try { cm.setTorchMode(id, false) } catch (e: Exception) { }
                    }
                } catch (e: Exception) { }
            })
        }
    }

    private fun controlBtn(text: String, action: () -> Unit): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 16f
        tv.setTextColor(Color.BLACK)
        tv.typeface = android.graphics.Typeface.DEFAULT_BOLD
        tv.gravity = Gravity.CENTER
        tv.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8))
        tv.background = Ui.rounded(Ui.accent(this), 999, this)
        val lp = LinearLayout.LayoutParams(-2, -2)
        lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0)
        tv.layoutParams = lp
        tv.setOnClickListener { action() }
        return tv
    }

    private var widthAnimator: android.animation.ValueAnimator? = null
    private fun animateWidth(lp: WindowManager.LayoutParams, view: View, target: Int) {
        if (lp.width == target) return
        widthAnimator?.cancel()
        val start = if (lp.width > 0) lp.width else target
        widthAnimator = android.animation.ValueAnimator.ofInt(start, target).apply {
            duration = 280
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener {
                lp.width = it.animatedValue as Int
                try { wm.updateViewLayout(view, lp) } catch (e: Exception) { }
            }
            start()
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context?, i: Intent?) {
        if (c != null && i?.action == Intent.ACTION_BOOT_COMPLETED) { IslandService.startIfEnabled(c); FakeLockPrefs.startIfEnabled(c) }
    }
}
