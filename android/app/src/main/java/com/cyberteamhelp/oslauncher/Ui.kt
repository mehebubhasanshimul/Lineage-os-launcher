package com.cyberteamhelp.oslauncher

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.view.animation.DecelerateInterpolator
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

object Ui {
 fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density).toInt()

 fun theme(c: Context): String = Store.prefs(c).getString("theme", "futuristic") ?: "futuristic"
 fun isFuturistic(c: Context) = theme(c) == "futuristic"
 fun isHorror(c: Context) = theme(c) == "horror"
 fun isOxy(c: Context) = theme(c) == "oxy"
 fun reducedMotion(c: Context) = Store.prefs(c).getBoolean("reduced_motion", false)
 fun accent(c: Context): Int = if (isHorror(c)) Color.parseColor("#EF4444") else if (isOxy(c)) Color.parseColor("#0EA5A4") else Store.prefs(c).getInt("accent", Color.parseColor("#22D3EE"))
 fun isLight(c: Context) = theme(c) == "light"
 fun text(c: Context) = if (isLight(c) || isOxy(c)) Color.parseColor("#111827") else Color.WHITE
 fun subText(c: Context) = if (isLight(c) || isOxy(c)) Color.parseColor("#4B5563") else Color.parseColor("#D1D5DB")
 fun panel(c: Context): Int = when (theme(c)) {
 "light" -> Color.argb(235, 255, 255, 255)
 "amoled" -> Color.argb(245, 0, 0, 0)
 "futuristic" -> Color.argb(218, 5, 10, 28)
 "horror" -> Color.argb(232, 12, 2, 4)
 "oxy" -> Color.argb(225, 240, 248, 250)
 else -> Color.argb(225, 10, 18, 32)
 }
 fun card(c: Context): Int = when (theme(c)) {
 "light" -> Color.argb(255, 243, 244, 246)
 "amoled" -> Color.argb(255, 18, 18, 18)
 "futuristic" -> Color.argb(205, 16, 28, 58)
 "horror" -> Color.argb(215, 42, 6, 10)
 "oxy" -> Color.argb(235, 255, 255, 255)
 else -> Color.argb(255, 22, 34, 54)
 }
 /** Original neon-glass gradient used across home, drawer, settings and island. */
 fun futuristicGradient(c: Context, radiusDp: Int = 22): GradientDrawable {
 if (isOxy(c)) {
 // Oxy Era inspired (original): clean glass, soft teal/blue, big rounding
 val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
 Color.argb(235, 255, 255, 255), Color.argb(215, 224, 242, 245),
 Color.argb(205, 204, 234, 240)))
 g.cornerRadius = dp(c, radiusDp + 8).toFloat()
 g.setStroke(dp(c, 1), Color.argb(120, 14, 165, 164))
 return g
 }
 if (isHorror(c)) {
 val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
 Color.argb(232, 24, 2, 6), Color.argb(218, 58, 6, 12),
 Color.argb(210, 10, 0, 4)))
 g.cornerRadius = dp(c, radiusDp).toFloat()
 g.setStroke(dp(c, 1), Color.argb(190, 220, 38, 38))
 return g
 }
 val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
 Color.argb(225, 8, 18, 48), Color.argb(205, 24, 12, 62),
 Color.argb(195, 4, 42, 58)))
 g.cornerRadius = dp(c, radiusDp).toFloat()
 g.setStroke(dp(c, 1), Color.argb(150, 34, 211, 238))
 return g
 }
 fun screenBackground(c: Context): GradientDrawable {
 if (isOxy(c)) return GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
 Color.parseColor("#E8F4F6"), Color.parseColor("#CFE8EE"),
 Color.parseColor("#EAF6F1"), Color.parseColor("#D9EAF5")))
 if (isHorror(c)) return GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
 Color.parseColor("#0A0002"), Color.parseColor("#2A0408"),
 Color.parseColor("#120106"), Color.parseColor("#1F0206")))
 if (!isFuturistic(c)) return rounded(panel(c), 0, c)
 val g = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(
 Color.parseColor("#030712"), Color.parseColor("#11113A"),
 Color.parseColor("#032B3A"), Color.parseColor("#1B0733")))
 return g
 }
 fun glowPulse(c: Context, v: View) {
 if (reducedMotion(c) || !isFuturistic(c)) return
 try {
 val a = ObjectAnimator.ofFloat(v, "alpha", 0.92f, 1f)
 a.duration = 1800; a.repeatMode = ValueAnimator.REVERSE
 a.repeatCount = ValueAnimator.INFINITE
 a.interpolator = DecelerateInterpolator(); a.start()
 } catch (e: Exception) { }
 }

 fun rounded(color: Int, radiusDp: Int, c: Context, stroke: Int = 0): GradientDrawable {
 val g = GradientDrawable()
 g.setColor(color)
 g.cornerRadius = dp(c, radiusDp).toFloat()
 if (stroke != 0) g.setStroke(dp(c, 1), stroke)
 else if (isHorror(c) && radiusDp > 0) g.setStroke(dp(c, 1), Color.argb(150, 220, 38, 38))
 else if (isFuturistic(c) && radiusDp > 0) g.setStroke(dp(c, 1), Color.argb(90, 34, 211, 238))
 return g
 }

 fun label(c: Context, text: String, size: Float = 14f, bold: Boolean = false, color: Int? = null): TextView {
 val tv = TextView(c)
 tv.text = text
 tv.textSize = size
 tv.setTextColor(color ?: text(c))
 if (bold) tv.typeface = Typeface.DEFAULT_BOLD
 return tv
 }

 fun chip(c: Context, text: String, selected: Boolean, onClick: () -> Unit): TextView {
 val tv = label(c, text, 13f, selected, if (selected) Color.BLACK else text(c))
 tv.gravity = Gravity.CENTER
 tv.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8))
 tv.background = rounded(if (selected) accent(c) else card(c), 999, c)
 val lp = LinearLayout.LayoutParams(-2, -2)
 lp.setMargins(dp(c, 4), dp(c, 4), dp(c, 4), dp(c, 4))
 tv.layoutParams = lp
 tv.setOnClickListener { onClick() }
 return tv
 }

 fun button(c: Context, text: String, primary: Boolean = false, onClick: () -> Unit): TextView {
 val tv = label(c, text, 15f, true, if (primary) Color.BLACK else text(c))
 tv.gravity = Gravity.CENTER
 tv.setPadding(dp(c, 16), dp(c, 13), dp(c, 16), dp(c, 13))
 tv.background = rounded(if (primary) accent(c) else card(c), 16, c)
 val lp = LinearLayout.LayoutParams(-1, -2)
 lp.setMargins(0, dp(c, 5), 0, dp(c, 5))
 tv.layoutParams = lp
 tv.setOnClickListener { onClick() }
 return tv
 }

 fun row(c: Context): LinearLayout {
 val l = LinearLayout(c)
 l.orientation = LinearLayout.HORIZONTAL
 l.gravity = Gravity.CENTER_VERTICAL
 return l
 }
 fun col(c: Context): LinearLayout {
 val l = LinearLayout(c)
 l.orientation = LinearLayout.VERTICAL
 return l
 }
 fun spacer(c: Context, h: Int): View {
 val v = View(c)
 v.layoutParams = LinearLayout.LayoutParams(-1, dp(c, h))
 return v
 }
}
