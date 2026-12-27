package com.cyberteamhelp.oslauncher

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.*

/**
 * Original vector-style app icons drawn with Canvas shapes (no emoji,
 * no copied assets). Futuristic neon / horror-red themed by Ui.accent.
 */
class IconView(c: Context, val kind: String) : View(c) {
 private val p = Paint(Paint.ANTI_ALIAS_FLAG)
 override fun onDraw(canvas: Canvas) {
 val w = width.toFloat(); val h = height.toFloat()
 if (w == 0f || h == 0f) return
 val s = min(w, h); val cx = w / 2f; val cy = h / 2f
 val accent = Ui.accent(context)
 val horror = Ui.isHorror(context)
 // glass tile
 val r = s * 0.24f
 p.style = Paint.Style.FILL
 p.shader = LinearGradient(0f, 0f, w, h,
 intArrayOf(if (horror) Color.rgb(46, 6, 12) else Color.rgb(14, 30, 66),
 if (horror) Color.rgb(16, 2, 5) else Color.rgb(6, 14, 38)),
 null, Shader.TileMode.CLAMP)
 canvas.drawRoundRect(RectF(s*0.04f, s*0.04f, w-s*0.04f, h-s*0.04f), r, r, p)
 p.shader = null
 p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.035f; p.color = accent
 canvas.drawRoundRect(RectF(s*0.04f, s*0.04f, w-s*0.04f, h-s*0.04f), r, r, p)
 // glyph
 p.color = Color.WHITE; p.strokeWidth = s * 0.07f
 p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
 val u = s / 100f
 fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
 canvas.drawLine(cx + (x1-50)*u, cy + (y1-50)*u, cx + (x2-50)*u, cy + (y2-50)*u, p)
 fun circ(x: Float, y: Float, rad: Float, fill: Boolean = false) {
 p.style = if (fill) Paint.Style.FILL else Paint.Style.STROKE
 canvas.drawCircle(cx + (x-50)*u, cy + (y-50)*u, rad*u, p); p.style = Paint.Style.STROKE
 }
 fun rect(x1: Float, y1: Float, x2: Float, y2: Float, fill: Boolean = false, rad: Float = 6f) {
 p.style = if (fill) Paint.Style.FILL else Paint.Style.STROKE
 canvas.drawRoundRect(RectF(cx+(x1-50)*u, cy+(y1-50)*u, cx+(x2-50)*u, cy+(y2-50)*u), rad*u, rad*u, p)
 p.style = Paint.Style.STROKE
 }
 fun path(pts: List<Pair<Float,Float>>, close: Boolean = false, fill: Boolean = false) {
 val pa = Path()
 pts.forEachIndexed { i, pt ->
 val x = cx + (pt.first-50)*u; val y = cy + (pt.second-50)*u
 if (i == 0) pa.moveTo(x, y) else pa.lineTo(x, y)
 }
 if (close) pa.close()
 p.style = if (fill) Paint.Style.FILL else Paint.Style.STROKE
 canvas.drawPath(pa, p); p.style = Paint.Style.STROKE
 }
 p.color = accent
 when (kind) {
 "about", "info" -> { circ(50f, 50f, 26f); circ(50f, 36f, 4f, true); line(50f, 46f, 50f, 66f) }
 "dialer", "phone", "call" -> {
 path(listOf(32f to 26f, 44f to 26f, 48f to 40f, 40f to 48f, 52f to 60f,
 60f to 52f, 74f to 56f, 74f to 68f, 64f to 74f, 46f to 68f, 32f to 54f, 26f to 36f), true)
 }
 "messages", "sms", "chat" -> {
 rect(24f, 28f, 76f, 62f, false, 12f); path(listOf(38f to 62f, 38f to 76f, 54f to 62f))
 circ(38f, 45f, 3.5f, true); circ(50f, 45f, 3.5f, true); circ(62f, 45f, 3.5f, true)
 }
 "contacts", "people" -> {
 circ(40f, 38f, 11f); path(listOf(22f to 74f, 26f to 60f, 40f to 54f, 54f to 60f, 58f to 74f))
 circ(64f, 40f, 9f); path(listOf(62f to 56f, 74f to 60f, 78f to 74f))
 }
 "clock" -> { circ(50f, 52f, 27f); line(50f, 52f, 50f, 36f); line(50f, 52f, 62f, 58f); line(38f, 24f, 32f, 30f); line(62f, 24f, 68f, 30f) }
 "calculator", "calc" -> {
 rect(30f, 22f, 70f, 78f, false, 8f); rect(37f, 30f, 63f, 42f)
 for (yy in listOf(52f, 63f, 72f)) for (xx in listOf(40f, 50f, 60f)) circ(xx, yy, 2.6f, true)
 }
 "gallery", "image", "photos" -> {
 rect(24f, 26f, 76f, 74f, false, 8f); circ(40f, 42f, 6f)
 path(listOf(26f to 70f, 44f to 52f, 56f to 64f, 64f to 56f, 74f to 70f))
 }
 "files", "folder" -> {
 path(listOf(24f to 34f, 42f to 34f, 48f to 42f, 76f to 42f, 76f to 72f, 24f to 72f), true)
 line(24f, 50f, 76f, 50f)
 }
 "linux", "terminal" -> {
 rect(22f, 26f, 78f, 74f, false, 8f)
 path(listOf(32f to 40f, 44f to 50f, 32f to 60f)); line(50f, 62f, 68f, 62f)
 }
 "settings", "gear" -> {
 for (i in 0 until 8) {
 val a = i * PI / 4
 line(50f + 20f*cos(a).toFloat(), 50f + 20f*sin(a).toFloat(),
 50f + 28f*cos(a).toFloat(), 50f + 28f*sin(a).toFloat())
 }
 circ(50f, 50f, 17f); circ(50f, 50f, 7f)
 }
 "facelock", "face", "user" -> {
 circ(50f, 40f, 13f); path(listOf(28f to 78f, 34f to 62f, 50f to 56f, 66f to 62f, 72f to 78f))
 path(listOf(24f to 34f, 24f to 24f, 34f to 24f)); path(listOf(66f to 24f, 76f to 24f, 76f to 34f))
 path(listOf(76f to 66f, 76f to 76f, 66f to 76f)); path(listOf(34f to 76f, 24f to 76f, 24f to 66f))
 }
 "home" -> { path(listOf(24f to 52f, 50f to 28f, 76f to 52f)); rect(34f, 50f, 66f, 76f); rect(45f, 62f, 55f, 76f) }
 "eye", "start" -> {
 val pa = Path()
 pa.moveTo(cx-30*u, cy); pa.quadTo(cx, cy-30*u, cx+30*u, cy); pa.quadTo(cx, cy+30*u, cx-30*u, cy); pa.close()
 p.style = Paint.Style.STROKE; canvas.drawPath(pa, p)
 circ(50f, 50f, 11f); circ(50f, 50f, 4.5f, true)
 }
 "search" -> { circ(44f, 44f, 18f); line(58f, 58f, 76f, 76f) }
 "camera" -> { rect(22f, 34f, 78f, 72f, false, 8f); circ(50f, 53f, 12f); path(listOf(38f to 34f, 44f to 26f, 58f to 26f, 64f to 34f)) }
 "torch", "flash" -> { path(listOf(42f to 24f, 58f to 24f, 56f to 40f, 44f to 40f), true); rect(44f, 40f, 56f, 76f); line(36f, 28f, 30f, 20f); line(64f, 28f, 70f, 20f) }
 "wifi" -> {
 for (rad in listOf(12f, 22f, 32f)) {
 val pa = Path(); pa.addArc(RectF(cx-rad*u, cy+(18-rad)*u, cx+rad*u, cy+(18+rad)*u), 215f, 110f)
 canvas.drawPath(pa, p)
 }
 circ(50f, 68f, 4f, true)
 }
 "internet", "globe", "web" -> { circ(50f, 50f, 27f); line(23f, 50f, 77f, 50f)
 val pa = Path(); pa.addOval(RectF(cx-13*u, cy-27*u, cx+13*u, cy+27*u), Path.Direction.CW); canvas.drawPath(pa, p) }
 "bluetooth" -> { path(listOf(42f to 26f, 62f to 42f, 42f to 58f, 62f to 74f, 42f to 90f)); line(42f, 26f, 42f, 90f) }
 "airplane" -> { path(listOf(50f to 22f, 56f to 44f, 78f to 58f, 78f to 66f, 56f to 58f, 56f to 72f, 64f to 78f, 64f to 84f, 50f to 80f, 36f to 84f, 36f to 78f, 44f to 72f, 44f to 58f, 22f to 66f, 22f to 58f, 44f to 44f), true) }
 "bell", "notifications" -> { path(listOf(34f to 66f, 38f to 44f, 50f to 30f, 62f to 44f, 66f to 66f), true); line(28f, 66f, 72f, 66f); circ(50f, 76f, 5f) }
 "lock" -> { rect(30f, 46f, 70f, 76f, false, 8f); val pa = Path(); pa.addArc(RectF(cx-14*u, cy-26*u, cx+14*u, cy+2*u), 180f, 180f); canvas.drawPath(pa, p); circ(50f, 60f, 5f, true) }
 "widget", "widgets" -> { rect(26f, 26f, 48f, 48f); rect(52f, 26f, 74f, 48f); rect(26f, 52f, 48f, 74f); rect(52f, 52f, 74f, 74f) }
 "wallpaper" -> { rect(28f, 22f, 72f, 78f, false, 8f); circ(62f, 38f, 6f); path(listOf(30f to 72f, 46f to 54f, 58f to 66f, 70f to 56f)) }
 "apps", "drawer" -> { for (yy in listOf(34f, 50f, 66f)) for (xx in listOf(34f, 50f, 66f)) circ(xx, yy, 4.5f, true) }
 "recent" -> { rect(34f, 30f, 74f, 70f); rect(24f, 40f, 64f, 80f) }
 "music" -> { line(58f, 28f, 58f, 64f); line(58f, 28f, 76f, 34f); line(76f, 34f, 76f, 68f); circ(50f, 66f, 8f); circ(68f, 70f, 8f) }
 "battery" -> { rect(24f, 38f, 72f, 64f); line(76f, 46f, 76f, 56f); rect(30f, 44f, 56f, 58f, true, 3f) }
 "desktop" -> { rect(22f, 28f, 78f, 62f, false, 6f); line(50f, 62f, 50f, 74f); line(36f, 76f, 64f, 76f) }
 "mouse" -> { rect(36f, 24f, 64f, 78f, false, 14f); line(50f, 24f, 50f, 42f) }
 "check" -> path(listOf(28f to 52f, 44f to 68f, 74f to 32f))
 "star" -> path(listOf(50f to 24f, 58f to 42f, 77f to 43f, 62f to 56f, 67f to 75f, 50f to 64f, 33f to 75f, 38f to 56f, 23f to 43f, 42f to 42f), true)
 else -> { circ(50f, 50f, 24f); circ(50f, 50f, 6f, true) }
 }
 }
}

/** Visible PC-style mouse cursor drawn over the desktop. */
class MouseCursorView(c: Context) : View(c) {
 var cx = -100f; var cy = -100f
 var isDown = false
 var style = 0 // 0 arrow, 1 horror red, 2 neon ring
 private val p = Paint(Paint.ANTI_ALIAS_FLAG)
 init { isClickable = false; isFocusable = false }
 fun moveTo(x: Float, y: Float) { cx = x; cy = y; invalidate() }
 override fun onDraw(canvas: Canvas) {
 if (cx < 0) return
 val d = resources.displayMetrics.density
 val accent = when (style) { 1 -> Color.rgb(239, 68, 68); 2 -> Color.rgb(34, 211, 238); else -> Color.WHITE }
 if (isDown) {
 p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = accent
 canvas.drawCircle(cx, cy, 16f * d, p)
 }
 if (style == 2) {
 p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * d; p.color = accent
 canvas.drawCircle(cx, cy, 10f * d, p)
 p.style = Paint.Style.FILL; canvas.drawCircle(cx, cy, 2.5f * d, p)
 return
 }
 val s = 22f * d
 val path = Path().apply {
 moveTo(cx, cy); lineTo(cx, cy + s); lineTo(cx + s * 0.32f, cy + s * 0.74f)
 lineTo(cx + s * 0.52f, cy + s * 1.05f); lineTo(cx + s * 0.70f, cy + s * 0.95f)
 lineTo(cx + s * 0.50f, cy + s * 0.64f); lineTo(cx + s * 0.82f, cy + s * 0.64f); close()
 }
 p.style = Paint.Style.FILL; p.color = accent; canvas.drawPath(path, p)
 p.style = Paint.Style.STROKE; p.strokeWidth = 1.6f * d; p.color = Color.BLACK
 canvas.drawPath(path, p)
 }
}

/** Drag selection rectangle (rubber band) over the desktop. */
class SelectionBoxView(c: Context) : View(c) {
 var rect: RectF? = null
 private val p = Paint(Paint.ANTI_ALIAS_FLAG)
 init { isClickable = false; isFocusable = false }
 override fun onDraw(canvas: Canvas) {
 val r = rect ?: return
 val accent = Ui.accent(context)
 p.style = Paint.Style.FILL; p.color = Color.argb(52, Color.red(accent), Color.green(accent), Color.blue(accent))
 canvas.drawRect(r, p)
 p.style = Paint.Style.STROKE; p.strokeWidth = 2f * resources.displayMetrics.density; p.color = accent
 canvas.drawRect(r, p)
 }
}
