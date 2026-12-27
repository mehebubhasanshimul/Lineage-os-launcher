package com.cyberteamhelp.oslauncher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Process
import org.json.JSONArray
import org.json.JSONObject

data class AppItem(
    val label: String,
    val pkg: String,
    val cls: String,
    val icon: Drawable?,
    val category: Int = ApplicationInfo.CATEGORY_UNDEFINED,
    val system: Boolean = false
) {
    val key get() = "$pkg/$cls"
}

object Store {
    fun prefs(c: Context): SharedPreferences = c.getSharedPreferences("cth_os", Context.MODE_PRIVATE)
    fun lang(c: Context): String {
        val p = prefs(c)
        if (!p.getBoolean("v3_english_futuristic", false)) {
            p.edit().putString("lang", "en").putString("theme", "futuristic")
                .putBoolean("v3_english_futuristic", true).apply()
        }
        return p.getString("lang", "en") ?: "en"
    }
    fun t(c: Context, bn: String, en: String) = if (lang(c) == "bn") bn else en

    fun getList(c: Context, key: String): MutableList<String> {
        val s = prefs(c).getString(key, null) ?: return mutableListOf()
        return try {
            val a = JSONArray(s); MutableList(a.length()) { a.getString(it) }
        } catch (e: Exception) { mutableListOf() }
    }
    fun putList(c: Context, key: String, list: List<String>) {
        prefs(c).edit().putString(key, JSONArray(list).toString()).apply()
    }
    fun getSet(c: Context, key: String): MutableSet<String> = getList(c, key).toMutableSet()
    fun putSet(c: Context, key: String, set: Set<String>) = putList(c, key, set.toList())

    fun folders(c: Context): MutableMap<String, MutableList<String>> {
        val s = prefs(c).getString("folders", null) ?: return mutableMapOf()
        val map = mutableMapOf<String, MutableList<String>>()
        try {
            val o = JSONObject(s)
            for (k in o.keys()) {
                val a = o.getJSONArray(k)
                map[k] = MutableList(a.length()) { a.getString(it) }
            }
        } catch (e: Exception) { }
        return map
    }
    fun putFolders(c: Context, map: Map<String, List<String>>) {
        val o = JSONObject()
        for ((k, v) in map) o.put(k, JSONArray(v))
        prefs(c).edit().putString("folders", o.toString()).apply()
    }

    fun counts(c: Context, key: String): MutableMap<String, Long> {
        val s = prefs(c).getString(key, null) ?: return mutableMapOf()
        val map = mutableMapOf<String, Long>()
        try {
            val o = JSONObject(s)
            for (k in o.keys()) map[k] = o.getLong(k)
        } catch (e: Exception) { }
        return map
    }
    fun bump(c: Context, key: String, appKey: String, byTime: Boolean) {
        val m = counts(c, key)
        m[appKey] = if (byTime) System.currentTimeMillis() else (m[appKey] ?: 0) + 1
        val o = JSONObject()
        for ((k, v) in m) o.put(k, v)
        prefs(c).edit().putString(key, o.toString()).apply()
    }

    fun loadApps(c: Context): List<AppItem> {
        val pm = c.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try { pm.queryIntentActivities(intent, 0) } catch (e: Exception) { emptyList() }
        val pack = prefs(c).getString("icon_pack", "") ?: ""
        val packMap = if (pack.isNotEmpty()) iconPackMap(c, pack) else emptyMap()
        val seen = HashSet<String>()
        val apps = ArrayList<AppItem>()
        for (ri in resolved) {
            val ai = ri.activityInfo ?: continue
            val key = "${ai.packageName}/${ai.name}"
            if (!seen.add(key)) continue
            var icon: Drawable? = null
            val packDrawableName = packMap["ComponentInfo{${ai.packageName}/${ai.name}}"]
                ?: packMap["ComponentInfo{${ai.packageName}/${ai.name.substringAfterLast('.').let { ai.packageName + "." + it }}}"]
            if (packDrawableName != null && pack.isNotEmpty()) {
                try {
                    val res = pm.getResourcesForApplication(pack)
                    val id = res.getIdentifier(packDrawableName, "drawable", pack)
                    if (id != 0) icon = res.getDrawable(id, null)
                } catch (e: Exception) { }
            }
            if (icon == null) icon = try { ri.loadIcon(pm) } catch (e: Exception) { null }
            apps.add(
                AppItem(
                    label = try { ri.loadLabel(pm).toString() } catch (e: Exception) { ai.packageName },
                    pkg = ai.packageName, cls = ai.name, icon = icon,
                    category = ai.applicationInfo?.category ?: ApplicationInfo.CATEGORY_UNDEFINED,
                    system = (ai.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM != 0
                )
            )
        }
        // Also include LauncherApps entries (work profile etc.) not already present
        try {
            val la = c.getSystemService(LauncherApps::class.java)
            for (info in la.getActivityList(null, Process.myUserHandle())) {
                val cn = info.componentName
                val key = "${cn.packageName}/${cn.className}"
                if (seen.add(key)) {
                    apps.add(AppItem(info.label.toString(), cn.packageName, cn.className,
                        try { info.getIcon(0) } catch (e: Exception) { null }))
                }
            }
        } catch (e: Exception) { }
        return apps.sortedBy { it.label.lowercase() }
    }

    private fun iconPackMap(c: Context, pack: String): Map<String, String> {
        val map = HashMap<String, String>()
        try {
            val pm = c.packageManager
            val res = pm.getResourcesForApplication(pack)
            val id = res.getIdentifier("appfilter", "xml", pack)
            if (id == 0) return map
            val parser = res.getXml(id)
            var event = parser.eventType
            while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (event == org.xmlpull.v1.XmlPullParser.START_TAG && parser.name == "item") {
                    val comp = parser.getAttributeValue(null, "component")
                    val drawable = parser.getAttributeValue(null, "drawable")
                    if (comp != null && drawable != null) map[comp] = drawable
                }
                event = parser.next()
            }
        } catch (e: Exception) { }
        return map
    }

    fun iconPacks(c: Context): List<Pair<String, String>> {
        val pm = c.packageManager
        val out = LinkedHashMap<String, String>()
        for (action in listOf("org.adw.launcher.THEMES", "com.gau.go.launcherex.theme")) {
            try {
                for (ri in pm.queryIntentActivities(Intent(action), 0)) {
                    out[ri.activityInfo.packageName] = ri.loadLabel(pm).toString()
                }
            } catch (e: Exception) { }
        }
        return out.entries.map { it.key to it.value }
    }

    fun shapedIcon(c: Context, drawable: Drawable?, sizePx: Int): Drawable? {
        if (drawable == null) return null
        val shape = prefs(c).getString("icon_shape", "squircle") ?: "squircle"
        if (shape == "original") return drawable
        return try {
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val path = Path()
            val r = sizePx.toFloat()
            when (shape) {
                "circle" -> path.addCircle(r / 2, r / 2, r / 2, Path.Direction.CW)
                "square" -> path.addRect(0f, 0f, r, r, Path.Direction.CW)
                "rounded" -> path.addRoundRect(RectF(0f, 0f, r, r), r * 0.22f, r * 0.22f, Path.Direction.CW)
                else -> path.addRoundRect(RectF(0f, 0f, r, r), r * 0.34f, r * 0.34f, Path.Direction.CW)
            }
            canvas.clipPath(path)
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
            BitmapDrawable(c.resources, bmp)
        } catch (e: Exception) { drawable }
    }

    fun launch(c: Context, app: AppItem): Boolean {
        bump(c, "freq", app.key, false)
        bump(c, "recent", app.key, true)
        return try {
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(ComponentName(app.pkg, app.cls))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            c.startActivity(i); true
        } catch (e: Exception) {
            try {
                val i = c.packageManager.getLaunchIntentForPackage(app.pkg)
                if (i != null) { c.startActivity(i); true } else false
            } catch (e2: Exception) { false }
        }
    }
}
