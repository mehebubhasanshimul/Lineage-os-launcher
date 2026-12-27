package com.cyberteamhelp.oslauncher

import android.app.Activity
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.ToneGenerator
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Futuristic in-app lock screen with an original animated 3D-style fingerprint.
 *
 * Honest limit: Android does not let any app replace the secure system lock
 * screen. This screen is shown by the launcher on wake / double-tap / manual
 * lock, and the phone's own PIN/fingerprint still protects the device.
 * Real authentication uses the system BiometricPrompt (fingerprint/face where
 * the device supports it) with device-credential fallback; the optional
 * in-app PIN is stored only as a salted SHA-256 hash, never plaintext.
 * Nothing here bypasses the system lock or captures credentials.
 */
object LockPrefs {
    fun enabled(c: Context) = Store.prefs(c).getBoolean("lock_enabled", true)
    fun onWake(c: Context) = enabled(c) && Store.prefs(c).getBoolean("lock_on_wake", true)
    fun style(c: Context) = Store.prefs(c).getString("lock_style", "rings") ?: "rings"
    fun color(c: Context) = if (FakeLockPrefs.horror(c)) Color.parseColor("#EF4444")
        else Store.prefs(c).getInt("lock_color", Color.parseColor("#22D3EE"))
    fun hideNotif(c: Context) = Store.prefs(c).getBoolean("lock_hide_notif", true)
    fun aod(c: Context) = Store.prefs(c).getBoolean("lock_aod", false)
    fun sound(c: Context) = Store.prefs(c).getBoolean("lock_sound", true)
    fun hasPin(c: Context) = (Store.prefs(c).getString("lock_pin_hash", "") ?: "").isNotEmpty()

    fun setPin(c: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val saltHex = salt.joinToString("") { "%02x".format(it) }
        Store.prefs(c).edit()
            .putString("lock_pin_salt", saltHex)
            .putString("lock_pin_hash", hash(saltHex, pin))
            .apply()
    }
    fun clearPin(c: Context) {
        Store.prefs(c).edit().remove("lock_pin_salt").remove("lock_pin_hash").apply()
    }
    fun checkPin(c: Context, pin: String): Boolean {
        val salt = Store.prefs(c).getString("lock_pin_salt", "") ?: ""
        val expected = Store.prefs(c).getString("lock_pin_hash", "") ?: ""
        if (salt.isEmpty() || expected.isEmpty()) return false
        return MessageDigest.isEqual(hash(salt, pin).toByteArray(), expected.toByteArray())
    }
    private fun hash(saltHex: String, pin: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest("$saltHex:$pin".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    fun show(c: Context) {
        try {
            c.startActivity(Intent(c, LockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        } catch (e: Exception) { }
    }
    /** SCREEN_ON receiver: show the lock screen when the phone wakes. */
    fun wakeReceiver(): BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (ctx != null && intent?.action == Intent.ACTION_SCREEN_ON && onWake(ctx)) show(ctx)
        }
    }
}

/** Animated glow orbs + drifting particles behind the lock UI. */
class LockBackgroundView(c: Context) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handler = Handler(Looper.getMainLooper())
    private var phase = 0f
    private val reduced = Ui.reducedMotion(c)
    private val particles = (0 until 46).map {
        floatArrayOf(Math.random().toFloat(), Math.random().toFloat(),
            0.4f + Math.random().toFloat(), Math.random().toFloat() * 6.28f)
    }
    private val tick = object : Runnable {
        override fun run() { phase += 0.016f; invalidate(); handler.postDelayed(this, 33) }
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!reduced) { handler.removeCallbacks(tick); handler.post(tick) }
    }
    override fun onDetachedFromWindow() { handler.removeCallbacks(tick); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w == 0f || h == 0f) return
        if (FakeLockPrefs.horror(context)) { drawHorror(canvas, w, h); return }
        paint.style = Paint.Style.FILL
        // deep space base + moving neon orbs (3D glow depth)
        paint.color = Color.parseColor("#020617"); canvas.drawRect(0f, 0f, w, h, paint)
        val orbs = listOf(
            Triple(0.22f, 0.20f, Color.argb(70, 34, 211, 238)),
            Triple(0.82f, 0.34f, Color.argb(60, 168, 85, 247)),
            Triple(0.55f, 0.86f, Color.argb(55, 0, 230, 118)))
        for ((i, o) in orbs.withIndex()) {
            val cx = (o.first + 0.05f * sin(phase * 0.6f + i * 2.1f)) * w
            val cy = (o.second + 0.04f * cos(phase * 0.5f + i * 1.7f)) * h
            val r = w * (0.42f + 0.05f * sin(phase * 0.8f + i))
            for (layer in 5 downTo 1) {
                paint.color = Color.argb(o.third.let { Color.alpha(it) } * layer / 9,
                    Color.red(o.third), Color.green(o.third), Color.blue(o.third))
                canvas.drawCircle(cx, cy, r * layer / 5f, paint)
            }
        }
        // particles
        for (p in particles) {
            val x = ((p[0] + phase * 0.008f * p[2]) % 1f) * w
            val y = ((p[1] - phase * 0.012f * p[2]) % 1f + 1f) % 1f * h
            val tw = 0.5f + 0.5f * sin(phase * 2f + p[3])
            paint.color = Color.argb((40 + 120 * tw).toInt(), 180, 240, 255)
            canvas.drawCircle(x, y, 1.6f * p[2] * resources.displayMetrics.density, paint)
        }
    }

    /** Original horror scene: blood-red fog, cracked glass, glowing eyes,
     *  ember particles and dripping top edge. No copied assets. */
    private fun drawHorror(canvas: Canvas, w: Float, h: Float) {
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#070001"); canvas.drawRect(0f, 0f, w, h, paint)
        // blood moon glow
        val mx = w * 0.78f; val my = h * 0.16f
        for (layer in 6 downTo 1) {
            paint.color = Color.argb(16 + layer * 10, 185, 28, 28)
            canvas.drawCircle(mx, my, w * 0.10f * layer / 2.2f, paint)
        }
        paint.color = Color.argb(235, 220, 38, 38)
        canvas.drawCircle(mx, my, w * 0.085f, paint)
        paint.color = Color.argb(120, 90, 8, 12)
        canvas.drawCircle(mx - w * 0.03f, my + h * 0.012f, w * 0.02f, paint)
        canvas.drawCircle(mx + w * 0.035f, my - h * 0.02f, w * 0.014f, paint)
        // drifting fog bands
        for (i in 0 until 5) {
            val fy = h * (0.55f + i * 0.10f) + sin(phase * 0.35f + i * 1.8f) * h * 0.012f
            for (layer in 3 downTo 1) {
                paint.color = Color.argb(10 + layer * 7, 160, 160, 175)
                canvas.drawOval(RectF(-w * 0.2f, fy - h * 0.035f * layer,
                    w * 1.2f, fy + h * 0.035f * layer), paint)
            }
        }
        // glowing eyes in the dark (blink slowly)
        val blink = if (reduced) 1f else {
            val t = (phase * 0.45f) % 6.28f
            if (t > 5.9f) 0.12f else 1f
        }
        val ex = w * 0.30f; val ey = h * 0.34f; val gap = w * 0.085f
        for (side in listOf(-1f, 1f)) {
            val cx = ex + side * gap
            for (layer in 4 downTo 1) {
                paint.color = Color.argb(22 * layer, 239, 68, 68)
                canvas.drawOval(RectF(cx - w * 0.030f * layer / 2f, ey - h * 0.012f * layer / 2f * blink,
                    cx + w * 0.030f * layer / 2f, ey + h * 0.012f * layer / 2f * blink), paint)
            }
            paint.color = Color.argb(255, 255, 90, 60)
            canvas.drawOval(RectF(cx - w * 0.020f, ey - h * 0.0075f * blink,
                cx + w * 0.020f, ey + h * 0.0075f * blink), paint)
            paint.color = Color.BLACK
            canvas.drawCircle(cx, ey, w * 0.006f * blink, paint)
        }
        // cracked glass lines from top-left impact point
        paint.style = Paint.Style.STROKE
        val ix = w * 0.16f; val iy = h * 0.10f
        val cracks = listOf(0.5f to 0.30f, 0.34f to 0.42f, 0.05f to 0.36f,
            0.62f to 0.16f, 0.28f to 0.06f, 0.44f to 0.52f)
        for ((i, c) in cracks.withIndex()) {
            paint.strokeWidth = 1.6f
            paint.color = Color.argb(120, 255, 200, 200)
            val midX = (ix + w * c.first) / 2f + (if (i % 2 == 0) w * 0.03f else -w * 0.025f)
            val midY = (iy + h * c.second) / 2f
            canvas.drawLine(ix, iy, midX, midY, paint)
            canvas.drawLine(midX, midY, w * c.first, h * c.second, paint)
            paint.color = Color.argb(60, 239, 68, 68)
            canvas.drawLine(midX, midY, midX + w * 0.07f, midY + h * 0.06f, paint)
        }
        for (ring in 1..3) {
            paint.color = Color.argb(70 - ring * 14, 255, 210, 210)
            paint.strokeWidth = 1.2f
            canvas.drawCircle(ix, iy, w * 0.045f * ring, paint)
        }
        // blood drips from top edge
        paint.style = Paint.Style.FILL
        val drips = listOf(0.08f to 0.16f, 0.36f to 0.09f, 0.58f to 0.20f, 0.90f to 0.12f)
        for ((dx, len) in drips) {
            val x = w * dx
            val dripLen = h * len * (if (reduced) 1f else 0.92f + 0.08f * sin(phase * 0.8f + dx * 9f))
            paint.color = Color.argb(215, 153, 27, 27)
            canvas.drawRect(x - w * 0.006f, 0f, x + w * 0.006f, dripLen, paint)
            canvas.drawCircle(x, dripLen, w * 0.011f, paint)
        }
        // rising embers
        for (p in particles) {
            val x = ((p[0] + phase * 0.010f * p[2]) % 1f) * w
            val y = ((p[1] - phase * 0.020f * p[2]) % 1f + 1f) % 1f * h
            val tw = 0.5f + 0.5f * sin(phase * 3f + p[3])
            paint.color = Color.argb((50 + 160 * tw).toInt(), 255, 110, 60)
            canvas.drawCircle(x, y, 1.8f * p[2] * resources.displayMetrics.density, paint)
        }
        // vignette
        for (layer in 5 downTo 1) {
            paint.color = Color.argb(26, 0, 0, 0)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = w * 0.06f
            canvas.drawRect(w * 0.03f * (5 - layer), h * 0.02f * (5 - layer),
                w - w * 0.03f * (5 - layer), h - h * 0.02f * (5 - layer), paint)
        }
        paint.style = Paint.Style.FILL
    }
}

/**
 * Original animated fingerprint with 3D depth: layered ridge arcs, glowing
 * rings, a sweeping scan line and orbiting particles.
 * States: idle / scanning / success / fail.
 */
class FingerprintView(c: Context) : View(c) {
    var state: String = "idle"
        set(v) { field = v; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handler = Handler(Looper.getMainLooper())
    private var phase = 0f
    private val reduced = Ui.reducedMotion(c)
    private val tick = object : Runnable {
        override fun run() { phase += 0.045f; invalidate(); handler.postDelayed(this, 30) }
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!reduced) { handler.removeCallbacks(tick); handler.post(tick) }
    }
    override fun onDetachedFromWindow() { handler.removeCallbacks(tick); super.onDetachedFromWindow() }

    private fun baseColor(): Int = when (state) {
        "success" -> Color.parseColor("#00E676")
        "fail" -> Color.parseColor("#EF4444")
        else -> LockPrefs.color(context)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val r = minOf(width, height) / 2f * 0.92f
        if (r <= 0f) return
        val col = baseColor()
        val style = LockPrefs.style(context)
        val pulse = if (reduced) 0.5f else 0.5f + 0.5f * sin(phase * 2.2f)
        val shake = if (state == "fail" && !reduced) sin(phase * 22f) * r * 0.03f else 0f
        canvas.save(); canvas.translate(shake, 0f)

        // outer glow disc (glass)
        paint.style = Paint.Style.FILL
        for (layer in 4 downTo 1) {
            paint.color = Color.argb(10 + layer * 6, Color.red(col), Color.green(col), Color.blue(col))
            canvas.drawCircle(cx, cy, r * (0.72f + layer * 0.07f), paint)
        }
        paint.color = Color.argb(120, 4, 12, 30)
        canvas.drawCircle(cx, cy, r * 0.74f, paint)

        // rings / wave / particles by style
        paint.style = Paint.Style.STROKE
        when (style) {
            "wave" -> {
                for (i in 0 until 4) {
                    val t = ((phase * 0.55f + i * 0.25f) % 1f)
                    paint.strokeWidth = r * 0.02f
                    paint.color = Color.argb(((1f - t) * 170).toInt(),
                        Color.red(col), Color.green(col), Color.blue(col))
                    canvas.drawCircle(cx, cy, r * (0.45f + t * 0.55f), paint)
                }
            }
            "particle" -> {
                paint.style = Paint.Style.FILL
                for (i in 0 until 30) {
                    val a = phase * (0.7f + (i % 5) * 0.12f) + i * 2.4f
                    val rr = r * (0.80f + 0.13f * sin(phase * 1.6f + i))
                    paint.color = Color.argb(90 + (i * 37) % 140,
                        Color.red(col), Color.green(col), Color.blue(col))
                    canvas.drawCircle(cx + cos(a) * rr, cy + sin(a) * rr,
                        r * 0.016f * (1 + i % 3), paint)
                }
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = r * 0.018f
                paint.color = Color.argb(120, Color.red(col), Color.green(col), Color.blue(col))
                canvas.drawCircle(cx, cy, r * 0.78f, paint)
            }
            else -> { // neon rings
                for (i in 0 until 3) {
                    paint.strokeWidth = r * (0.028f - i * 0.006f)
                    paint.color = Color.argb(200 - i * 55,
                        Color.red(col), Color.green(col), Color.blue(col))
                    val rr = r * (0.80f + i * 0.085f + pulse * 0.015f)
                    val start = (phase * (if (i % 2 == 0) 46f else -34f) + i * 70f) % 360f
                    canvas.drawArc(RectF(cx - rr, cy - rr, cx + rr, cy + rr),
                        start, 250f, false, paint)
                }
            }
        }

        // fingerprint ridges with 3D depth (offset shadow layer + bright layer)
        val scanY = cy - r * 0.62f + ((phase * 0.9f) % 1.24f) / 1.24f * r * 1.24f
        for (depth in 1 downTo 0) {
            val off = depth * r * 0.022f
            for (i in 0 until 7) {
                val rr = r * (0.13f + i * 0.085f)
                val bright = state == "scanning" && kotlin.math.abs((cy - rr) - scanY) < r * 0.16f
                paint.strokeWidth = r * 0.045f
                paint.strokeCap = Paint.Cap.ROUND
                paint.color = when {
                    depth == 1 -> Color.argb(70, 0, 0, 0)
                    bright -> Color.WHITE
                    else -> Color.argb(150 + (pulse * 90).toInt(),
                        Color.red(col), Color.green(col), Color.blue(col))
                }
                val gap = 34f + i * 13f
                val rect = RectF(cx - rr * 0.82f + off, cy - rr + off,
                    cx + rr * 0.82f + off, cy + rr * 1.12f + off)
                canvas.drawArc(rect, 90f + gap / 2f, 360f - gap, false, paint)
            }
            // core whorl
            paint.strokeWidth = r * 0.05f
            paint.color = if (depth == 1) Color.argb(70, 0, 0, 0)
                else Color.argb(230, Color.red(col), Color.green(col), Color.blue(col))
            canvas.drawArc(RectF(cx - r * 0.07f + off, cy - r * 0.10f + off,
                cx + r * 0.07f + off, cy + r * 0.10f + off), 40f, 300f, false, paint)
        }

        // scan line
        if (state == "scanning") {
            paint.strokeWidth = r * 0.02f
            paint.color = Color.argb(220, 255, 255, 255)
            val half = r * 0.55f
            canvas.drawLine(cx - half, scanY, cx + half, scanY, paint)
            paint.color = Color.argb(50, Color.red(col), Color.green(col), Color.blue(col))
            paint.style = Paint.Style.FILL
            canvas.drawRect(cx - half, scanY, cx + half, scanY + r * 0.10f, paint)
        }
        if (state == "success") {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = r * 0.07f
            paint.strokeCap = Paint.Cap.ROUND; paint.color = Color.WHITE
            canvas.drawLine(cx - r * 0.22f, cy + r * 0.02f, cx - r * 0.06f, cy + r * 0.20f, paint)
            canvas.drawLine(cx - r * 0.06f, cy + r * 0.20f, cx + r * 0.26f, cy - r * 0.20f, paint)
        }
        canvas.restore()
    }
}

/**
 * Face-lock scan animation (original design): corner brackets, a 3D-style
 * face mesh of dots/lines, eyes/nose/mouth guides and a sweeping scan line.
 * States: idle / scanning / success (brackets open, mesh turns green) / fail.
 * The animation is tied to the real BiometricPrompt result: fingerprint (or
 * enrolled face, where the device supports it) success opens the face lock.
 */
class FaceScanView(c: Context) : View(c) {
    var state: String = "idle"
        set(v) { field = v; openT = 0f; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handler = Handler(Looper.getMainLooper())
    private var phase = 0f
    private var openT = 0f
    private val reduced = Ui.reducedMotion(c)
    private val tick = object : Runnable {
        override fun run() {
            phase += 0.045f
            if (state == "success" && openT < 1f) openT = (openT + 0.06f).coerceAtMost(1f)
            invalidate(); handler.postDelayed(this, 30)
        }
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!reduced) { handler.removeCallbacks(tick); handler.post(tick) }
    }
    override fun onDetachedFromWindow() { handler.removeCallbacks(tick); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val r = minOf(width, height) / 2f * 0.94f
        if (r <= 0f) return
        val col = when (state) {
            "success" -> Color.parseColor("#00E676")
            "fail" -> Color.parseColor("#EF4444")
            else -> LockPrefs.color(context)
        }
        val pulse = if (reduced) 0.5f else 0.5f + 0.5f * sin(phase * 2.4f)
        val shake = if (state == "fail" && !reduced) sin(phase * 22f) * r * 0.03f else 0f
        val open = if (reduced && state == "success") 1f else openT
        canvas.save(); canvas.translate(shake, 0f)

        // glow disc
        paint.style = Paint.Style.FILL
        for (layer in 4 downTo 1) {
            paint.color = Color.argb(8 + layer * 7, Color.red(col), Color.green(col), Color.blue(col))
            canvas.drawCircle(cx, cy, r * (0.70f + layer * 0.07f), paint)
        }
        paint.color = Color.argb(110, 6, 2, 8)
        canvas.drawCircle(cx, cy, r * 0.72f, paint)

        // corner brackets (expand apart when the face lock opens)
        val bw = r * (0.78f + open * 0.20f); val bh = r * (0.88f + open * 0.20f)
        val arm = r * 0.30f
        paint.style = Paint.Style.STROKE; paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = r * 0.045f
        paint.color = Color.argb(200 + (pulse * 55).toInt(),
            Color.red(col), Color.green(col), Color.blue(col))
        for ((sx, sy) in listOf(-1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f)) {
            val x = cx + sx * bw; val y = cy + sy * bh
            canvas.drawLine(x, y, x - sx * arm, y, paint)
            canvas.drawLine(x, y, x, y - sy * arm, paint)
        }

        // face outline (oval, slightly narrower at chin) — splits open on success
        val fw = r * 0.52f; val fh = r * 0.68f
        val split = open * r * 0.16f
        paint.strokeWidth = r * 0.028f
        paint.color = Color.argb(190, Color.red(col), Color.green(col), Color.blue(col))
        canvas.drawArc(RectF(cx - fw - split, cy - fh, cx + fw - split, cy + fh),
            90f, 180f, false, paint)
        canvas.drawArc(RectF(cx - fw + split, cy - fh, cx + fw + split, cy + fh),
            270f, 180f, false, paint)

        // 3D face mesh: latitude/longitude dots + connecting lines
        val scanY = cy - fh + ((phase * 0.85f) % 2f) / 2f * fh * 2f
        val rows = 7; val cols = 7
        val pts = Array(rows) { row ->
            Array(cols) { colI ->
                val v = row / (rows - 1f)          // 0 top .. 1 chin
                val u = colI / (cols - 1f) * 2f - 1f
                val widthAt = fw * kotlin.math.sqrt((1f - (v * 2f - 1f) * (v * 2f - 1f)).coerceAtLeast(0.05f))
                val depth = (1f - u * u) * r * 0.05f * sin(phase * 1.8f + v * 3f)
                floatArrayOf(cx + u * widthAt + (if (u < 0) -split else split),
                    cy - fh + v * fh * 2f + depth * 0.3f)
            }
        }
        paint.strokeWidth = r * 0.010f
        for (row in 0 until rows) for (colI in 0 until cols) {
            val pt = pts[row][colI]
            val nearScan = state == "scanning" && kotlin.math.abs(pt[1] - scanY) < r * 0.14f
            paint.color = Color.argb(if (nearScan) 190 else 80,
                Color.red(col), Color.green(col), Color.blue(col))
            if (colI < cols - 1) canvas.drawLine(pt[0], pt[1], pts[row][colI + 1][0], pts[row][colI + 1][1], paint)
            if (row < rows - 1) canvas.drawLine(pt[0], pt[1], pts[row + 1][colI][0], pts[row + 1][colI][1], paint)
        }
        paint.style = Paint.Style.FILL
        for (row in 0 until rows) for (colI in 0 until cols) {
            val pt = pts[row][colI]
            val nearScan = state == "scanning" && kotlin.math.abs(pt[1] - scanY) < r * 0.14f
            paint.color = if (nearScan) Color.WHITE else
                Color.argb(200, Color.red(col), Color.green(col), Color.blue(col))
            canvas.drawCircle(pt[0], pt[1], r * (if (nearScan) 0.020f else 0.013f), paint)
        }

        // eyes / nose / mouth guides
        val eyeY = cy - fh * 0.28f; val eyeDx = fw * 0.42f
        paint.style = Paint.Style.STROKE; paint.strokeWidth = r * 0.030f
        paint.color = Color.argb(230, Color.red(col), Color.green(col), Color.blue(col))
        for (side in listOf(-1f, 1f)) {
            val exx = cx + side * eyeDx + (if (side < 0) -split else split)
            canvas.drawArc(RectF(exx - r * 0.11f, eyeY - r * 0.055f, exx + r * 0.11f, eyeY + r * 0.055f),
                0f, 360f, false, paint)
            paint.style = Paint.Style.FILL
            canvas.drawCircle(exx, eyeY, r * 0.028f, paint)
            paint.style = Paint.Style.STROKE
        }
        canvas.drawLine(cx, cy - fh * 0.12f, cx - r * 0.05f, cy + fh * 0.22f, paint)
        canvas.drawLine(cx - r * 0.05f, cy + fh * 0.22f, cx + r * 0.05f, cy + fh * 0.22f, paint)
        val mouthY = cy + fh * 0.52f
        canvas.drawArc(RectF(cx - fw * 0.42f, mouthY - r * 0.10f, cx + fw * 0.42f, mouthY + r * 0.13f),
            15f, 150f, false, paint)

        // scan line + trailing glow
        if (state == "scanning") {
            paint.style = Paint.Style.FILL
            paint.color = Color.argb(46, Color.red(col), Color.green(col), Color.blue(col))
            canvas.drawRect(cx - fw, scanY - r * 0.16f, cx + fw, scanY, paint)
            paint.strokeWidth = r * 0.022f; paint.style = Paint.Style.STROKE
            paint.color = Color.argb(235, 255, 255, 255)
            canvas.drawLine(cx - fw, scanY, cx + fw, scanY, paint)
        }
        if (state == "success") {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = r * 0.065f
            paint.strokeCap = Paint.Cap.ROUND; paint.color = Color.WHITE
            val a = 120 + (open * 135).toInt()
            paint.color = Color.argb(a.coerceAtMost(255), 255, 255, 255)
            canvas.drawLine(cx - r * 0.20f, cy + fh * 0.55f, cx - r * 0.05f, cy + fh * 0.72f, paint)
            canvas.drawLine(cx - r * 0.05f, cy + fh * 0.72f, cx + r * 0.24f, cy + fh * 0.34f, paint)
        }
        canvas.restore()
    }
}

class LockActivity : Activity() {
    private fun t(bn: String, en: String) = Store.t(this, bn, en)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var clockTv: TextView
    private lateinit var dateTv: TextView
    private lateinit var statusTv: TextView
    private lateinit var finger: FingerprintView
    private lateinit var face: FaceScanView
    private lateinit var pinBox: LinearLayout
    private lateinit var pinDots: TextView
    private lateinit var content: LinearLayout
    private var pinEntry = ""
    private var wrong = 0
    private var cooldownUntil = 0L
    private var torchOn = false
    private var unlocked = false
    private var cancelSignal: CancellationSignal? = null
    private var downY = 0f
    private var aodShift = 0

    private val clockTick = object : Runnable {
        override fun run() { updateClock(); handler.postDelayed(this, 1000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
            else window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        } catch (e: Exception) { }
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        buildUi()
        handler.post(clockTick)
    }
    override fun onDestroy() {
        handler.removeCallbacks(clockTick)
        try { cancelSignal?.cancel() } catch (e: Exception) { }
        super.onDestroy()
    }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { /* lock screen: stay */ }

    private fun buildUi() {
        val root = FrameLayout(this)
        root.addView(LockBackgroundView(this), FrameLayout.LayoutParams(-1, -1))
        content = Ui.col(this)
        content.gravity = Gravity.CENTER_HORIZONTAL
        content.setPadding(Ui.dp(this, 24), Ui.dp(this, 40), Ui.dp(this, 24), Ui.dp(this, 28))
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
            content.setPadding(Ui.dp(this, 24), top + Ui.dp(this, 26),
                Ui.dp(this, 24), bottom + Ui.dp(this, 20))
            insets
        }

        val aod = LockPrefs.aod(this)
        dateTv = Ui.label(this, "", 16f, true, LockPrefs.color(this))
        dateTv.gravity = Gravity.CENTER
        clockTv = Ui.label(this, "", if (aod) 64f else 76f, true, Color.WHITE)
        clockTv.gravity = Gravity.CENTER
        if (FakeLockPrefs.horror(this)) {
            clockTv.typeface = android.graphics.Typeface.create(
                android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD)
            clockTv.setShadowLayer(30f, 0f, 0f, Color.parseColor("#DC2626"))
            dateTv.setTextColor(Color.parseColor("#FCA5A5"))
        }
        content.addView(dateTv); content.addView(clockTv)
        if (FakeLockPrefs.horror(this)) {
            val warn = Ui.label(this, t("👁️ কেউ তাকিয়ে আছে…", "👁️ Someone is watching…"),
                15f, true, Color.parseColor("#EF4444"))
            warn.gravity = Gravity.CENTER
            content.addView(warn)
        }

        val battery = batteryText()
        if (battery.isNotEmpty()) {
            val b = Ui.label(this, battery, 14f, false, Color.parseColor("#A5F3FC"))
            b.gravity = Gravity.CENTER; content.addView(b)
        }
        content.addView(Ui.spacer(this, 14))

        // notifications preview (content hidden by default)
        val notif = IslandState.latest
        if (notif != null && System.currentTimeMillis() - notif.postedAt < 30 * 60 * 1000) {
            val card = Ui.col(this)
            card.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12))
            card.background = Ui.futuristicGradient(this, 20)
            val title = if (LockPrefs.hideNotif(this)) notif.appLabel
                else "${notif.appLabel} • ${notif.title}"
            card.addView(Ui.label(this, "🔔 $title", 15f, true, Color.WHITE))
            if (!LockPrefs.hideNotif(this) && notif.body.isNotEmpty())
                card.addView(Ui.label(this, notif.body, 13f, false, Color.parseColor("#D1D5DB")))
            else if (LockPrefs.hideNotif(this))
                card.addView(Ui.label(this, t("নতুন নোটিফিকেশন", "New notification"),
                    13f, false, Color.parseColor("#D1D5DB")))
            card.layoutParams = LinearLayout.LayoutParams(-1, -2)
            content.addView(card); content.addView(Ui.spacer(this, 10))
        }

        // music controls
        val media = IslandState.media
        val meta = try { media?.metadata } catch (e: Exception) { null }
        if (media != null && meta != null) {
            val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
            if (title.isNotEmpty()) {
                val card = Ui.col(this)
                card.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12))
                card.background = Ui.futuristicGradient(this, 20)
                card.addView(Ui.label(this, "🎵 $title", 15f, true, Color.WHITE))
                val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
                if (artist.isNotEmpty())
                    card.addView(Ui.label(this, artist, 13f, false, Color.parseColor("#D1D5DB")))
                val row = Ui.row(this); row.gravity = Gravity.CENTER
                val playing = media.playbackState?.state == PlaybackState.STATE_PLAYING
                row.addView(controlBtn("⏮") { try { media.transportControls.skipToPrevious() } catch (e: Exception) { } })
                row.addView(controlBtn(if (playing) "⏸" else "▶") {
                    try {
                        if (playing) media.transportControls.pause() else media.transportControls.play()
                        handler.postDelayed({ buildUi() }, 400)
                    } catch (e: Exception) { }
                })
                row.addView(controlBtn("⏭") { try { media.transportControls.skipToNext() } catch (e: Exception) { } })
                card.addView(row)
                card.layoutParams = LinearLayout.LayoutParams(-1, -2)
                content.addView(card); content.addView(Ui.spacer(this, 10))
            }
        }

        content.addView(View(this), LinearLayout.LayoutParams(-1, 0, 1f))

        // Face-lock scan animation: fingerprint success opens it.
        face = FaceScanView(this)
        val faceSize = Ui.dp(this, if (aod) 150 else 185)
        face.layoutParams = LinearLayout.LayoutParams(faceSize, faceSize)
        face.setOnClickListener { tryUnlock() }
        content.addView(face)
        val faceLabel = Ui.label(this, t("👤 ফেস লক — ফিঙ্গারপ্রিন্টে খুলবে",
            "👤 Face Lock — opens with fingerprint"), 13f, true,
            if (FakeLockPrefs.horror(this)) Color.parseColor("#FCA5A5") else Color.WHITE)
        faceLabel.gravity = Gravity.CENTER
        content.addView(faceLabel)

        finger = FingerprintView(this)
        val fingerSize = Ui.dp(this, if (aod) 120 else 150)
        finger.layoutParams = LinearLayout.LayoutParams(fingerSize, fingerSize)
        finger.setOnClickListener {
            if (FakeLockPrefs.horror(this) && FakeLockPrefs.heartbeat(this) &&
                !Ui.reducedMotion(this)) {
                vibrate(longArrayOf(0, 90, 140, 60, 420, 90, 140, 60))
                finger.animate().scaleX(1.07f).scaleY(1.07f).setDuration(130)
                    .withEndAction {
                        finger.animate().scaleX(1f).scaleY(1f).setDuration(180).start()
                    }.start()
            }
            tryUnlock()
        }
        content.addView(finger)
        statusTv = Ui.label(this, t("ফিঙ্গারপ্রিন্ট ছুঁয়ে আনলক করো", "Touch fingerprint to unlock"),
            15f, true, Color.WHITE)
        statusTv.gravity = Gravity.CENTER
        content.addView(statusTv)
        content.addView(Ui.label(this, t("উপরে সোয়াইপ করলেও আনলক হবে", "Or swipe up to unlock"),
            13f, false, Color.parseColor("#9CA3AF")).apply { gravity = Gravity.CENTER })

        // PIN pad (hidden until needed)
        pinBox = Ui.col(this); pinBox.gravity = Gravity.CENTER_HORIZONTAL
        pinBox.visibility = View.GONE
        pinDots = Ui.label(this, "", 26f, true, LockPrefs.color(this))
        pinDots.gravity = Gravity.CENTER
        pinBox.addView(pinDots)
        val grid = GridLayout(this); grid.columnCount = 3
        for (key in listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "✓")) {
            val b = Ui.label(this, key, 24f, true, Color.WHITE)
            b.gravity = Gravity.CENTER
            b.background = Ui.rounded(Color.argb(90, 16, 28, 58), 999, this)
            val lp = GridLayout.LayoutParams()
            lp.width = Ui.dp(this, 72); lp.height = Ui.dp(this, 72)
            lp.setMargins(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6))
            b.layoutParams = lp
            b.setOnClickListener { pinKey(key) }
            grid.addView(b)
        }
        pinBox.addView(grid)
        content.addView(pinBox)

        // shortcuts: torch / camera
        val shortcuts = Ui.row(this); shortcuts.gravity = Gravity.CENTER
        shortcuts.addView(controlBtn("🔦") { toggleTorch() })
        shortcuts.addView(Ui.spacer(this, 0).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@LockActivity, 60), 1) })
        shortcuts.addView(controlBtn("📷") {
            try { startActivity(Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (e: Exception) { toast(t("ক্যামেরা নেই", "No camera")) }
        })
        content.addView(Ui.spacer(this, 16)); content.addView(shortcuts)
        content.addView(Ui.label(this, "Lineage OS Launcher • CYBER TEAM HELP",
            11f, false, Color.parseColor("#6B7280")).apply { gravity = Gravity.CENTER })

        if (aod) content.alpha = 0.55f
        root.addView(content, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        updateClock()
    }

    private fun controlBtn(text: String, action: () -> Unit): TextView {
        val b = Ui.label(this, text, 22f, true, Color.WHITE)
        b.gravity = Gravity.CENTER
        b.background = Ui.rounded(Color.argb(110, 16, 28, 58), 999, this)
        val lp = LinearLayout.LayoutParams(Ui.dp(this, 58), Ui.dp(this, 58))
        lp.setMargins(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6))
        b.layoutParams = lp
        b.setOnClickListener { action() }
        return b
    }

    private fun batteryText(): String = try {
        val i = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        if (level < 0) "" else {
            val pct = level * 100 / scale
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            if (charging) "⚡ $pct% • " + t("চার্জ হচ্ছে", "Charging") else "🔋 $pct%"
        }
    } catch (e: Exception) { "" }

    private fun updateClock() {
        val now = Date()
        val en = Store.lang(this) != "bn"
        clockTv.text = SimpleDateFormat(if (en) "h:mm" else "h:mm", Locale.ENGLISH).format(now)
        dateTv.text = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(now)
        // AOD burn-in protection: shift content a few px every minute
        if (LockPrefs.aod(this)) {
            val minute = (System.currentTimeMillis() / 60000).toInt()
            if (minute != aodShift) {
                aodShift = minute
                content.translationX = ((minute % 5) - 2) * Ui.dp(this, 3).toFloat()
                content.translationY = (((minute / 5) % 5) - 2) * Ui.dp(this, 3).toFloat()
            }
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> downY = ev.y
            MotionEvent.ACTION_UP -> {
                if (downY - ev.y > Ui.dp(this, 110)) { tryUnlock(); return true }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun tryUnlock() {
        if (unlocked) return
        if (System.currentTimeMillis() < cooldownUntil) {
            val secs = ((cooldownUntil - System.currentTimeMillis()) / 1000) + 1
            statusTv.text = t("অপেক্ষা করো $secs সেকেন্ড", "Wait $secs seconds")
            return
        }
        finger.state = "scanning"
        face.state = "scanning"
        statusTv.text = t("ফেস স্ক্যান হচ্ছে — ফিঙ্গারপ্রিন্ট দাও…",
            "Face scanning — touch fingerprint…")
        if (Build.VERSION.SDK_INT >= 29 && biometricAvailable()) {
            showBiometricPrompt()
        } else if (deviceSecure()) {
            confirmDeviceCredential()
        } else if (LockPrefs.hasPin(this)) {
            showPinPad()
        } else {
            success()
        }
    }

    private fun biometricAvailable(): Boolean = try {
        if (Build.VERSION.SDK_INT >= 30) {
            val bm = getSystemService(BiometricManager::class.java)
            bm?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL) ==
                BiometricManager.BIOMETRIC_SUCCESS
        } else {
            val km = getSystemService(KeyguardManager::class.java)
            km?.isDeviceSecure == true
        }
    } catch (e: Exception) { false }

    private fun deviceSecure(): Boolean = try {
        getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
    } catch (e: Exception) { false }

    private fun showBiometricPrompt() {
        try {
            cancelSignal = CancellationSignal()
            val prompt = BiometricPrompt.Builder(this)
                .setTitle(t("আনলক করো", "Unlock"))
                .setSubtitle(t("ফিঙ্গারপ্রিন্ট বা মুখ দিয়ে আনলক করো",
                    "Use fingerprint or face to unlock"))
                .apply {
                    if (Build.VERSION.SDK_INT >= 30)
                        setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or
                            BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                    else @Suppress("DEPRECATION") setDeviceCredentialAllowed(true)
                }
                .build()
            prompt.authenticate(cancelSignal!!, mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        success()
                    }
                    override fun onAuthenticationFailed() { fail() }
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                            errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED) {
                            finger.state = "idle"
                            statusTv.text = t("ফিঙ্গারপ্রিন্ট ছুঁয়ে আনলক করো",
                                "Touch fingerprint to unlock")
                        } else if (LockPrefs.hasPin(this@LockActivity)) {
                            showPinPad()
                        } else {
                            finger.state = "idle"
                            statusTv.text = errString?.toString()
                                ?: t("আবার চেষ্টা করো", "Try again")
                        }
                    }
                })
        } catch (e: Exception) {
            if (LockPrefs.hasPin(this)) showPinPad() else success()
        }
    }

    private fun confirmDeviceCredential() {
        try {
            val km = getSystemService(KeyguardManager::class.java)
            val intent = km?.createConfirmDeviceCredentialIntent(
                t("আনলক করো", "Unlock"),
                t("ফোনের PIN/প্যাটার্ন/ফিঙ্গারপ্রিন্ট দাও", "Enter phone PIN, pattern or fingerprint"))
            if (intent != null) { startActivityForResult(intent, 91); return }
        } catch (e: Exception) { }
        if (LockPrefs.hasPin(this)) showPinPad() else success()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 91) {
            if (resultCode == RESULT_OK) success()
            else { finger.state = "idle"; if (LockPrefs.hasPin(this)) showPinPad() }
        }
    }

    private fun showPinPad() {
        finger.state = "idle"
        face.state = "idle"
        statusTv.text = t("PIN দাও", "Enter PIN")
        pinEntry = ""; updatePinDots()
        pinBox.visibility = View.VISIBLE
    }
    private fun updatePinDots() {
        pinDots.text = "●".repeat(pinEntry.length) + "○".repeat((4 - pinEntry.length).coerceAtLeast(0))
    }
    private fun pinKey(key: String) {
        if (System.currentTimeMillis() < cooldownUntil) return
        when (key) {
            "⌫" -> if (pinEntry.isNotEmpty()) pinEntry = pinEntry.dropLast(1)
            "✓" -> submitPin()
            else -> {
                if (pinEntry.length < 8) pinEntry += key
                if (pinEntry.length >= 4) submitPin()
            }
        }
        updatePinDots()
    }
    private fun submitPin() {
        if (pinEntry.length < 4) return
        if (LockPrefs.checkPin(this, pinEntry)) {
            wrong = 0; success()
        } else {
            pinEntry = ""; fail()
            wrong++
            if (wrong >= 5) {
                cooldownUntil = System.currentTimeMillis() + 30_000
                statusTv.text = t("৫ বার ভুল — ৩০ সেকেন্ড অপেক্ষা করো",
                    "5 wrong tries — wait 30 seconds")
            } else {
                statusTv.text = t("ভুল PIN ($wrong/৫)", "Wrong PIN ($wrong/5)")
            }
        }
    }

    private fun success() {
        if (unlocked) return
        unlocked = true
        FakeLockPrefs.markUnlocked(this)
        finger.state = "success"
        face.state = "success"
        statusTv.text = t("আনলক হয়েছে ✅", "Unlocked ✅")
        vibrate(longArrayOf(0, 40, 60, 80))
        tone(ToneGenerator.TONE_PROP_ACK)
        handler.postDelayed({
            content.animate().alpha(0f).translationY(-Ui.dp(this, 60).toFloat())
                .setDuration(if (Ui.reducedMotion(this)) 0 else 320)
                .withEndAction { finish() }.start()
        }, if (Ui.reducedMotion(this)) 60 else 950)
    }
    private fun fail() {
        finger.state = "fail"
        face.state = "fail"
        statusTv.text = t("মিললো না — আবার চেষ্টা করো", "Not recognized — try again")
        vibrate(longArrayOf(0, 90, 60, 90))
        tone(ToneGenerator.TONE_PROP_NACK)
        handler.postDelayed({ if (!unlocked) { finger.state = "scanning"; face.state = "scanning" } }, 900)
    }
    private fun vibrate(pattern: LongArray) {
        try {
            val v = getSystemService(Vibrator::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 26)
                v.vibrate(VibrationEffect.createWaveform(pattern, -1))
            else @Suppress("DEPRECATION") v.vibrate(pattern, -1)
        } catch (e: Exception) { }
    }
    private fun tone(toneType: Int) {
        if (!LockPrefs.sound(this)) return
        try {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 60)
            tg.startTone(toneType, 180)
            handler.postDelayed({ try { tg.release() } catch (e: Exception) { } }, 400)
        } catch (e: Exception) { }
    }
    private fun toggleTorch() {
        try {
            val cm = getSystemService(CameraManager::class.java)
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it)
                    .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return
            torchOn = !torchOn
            cm.setTorchMode(id, torchOn)
            toast(if (torchOn) t("টর্চ চালু", "Torch on") else t("টর্চ বন্ধ", "Torch off"))
        } catch (e: Exception) { toast(t("টর্চ হয়নি", "Torch failed")) }
    }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
