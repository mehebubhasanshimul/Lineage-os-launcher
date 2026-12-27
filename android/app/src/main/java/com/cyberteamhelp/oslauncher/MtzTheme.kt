package com.cyberteamhelp.oslauncher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipInputStream

/**
 * MIUI .mtz theme import (user-supplied file only, e.g. "new_oxy_era_miu.mtz").
 * A .mtz is a zip: description.xml, wallpaper/, preview/, lockscreen/,
 * icons (inner zip of <package>.png), fonts/, etc.
 * Safety: zip-slip protection, entry/size limits, assets stay in app-private
 * storage and are never redistributed in the repo/APK.
 */
object MtzTheme {
    data class Info(val id: String, val title: String, val author: String,
        val version: String, val iconCount: Int, val hasWallpaper: Boolean,
        val hasLock: Boolean, val accent: Int)

    private const val MAX_TOTAL = 120L * 1024 * 1024
    private const val MAX_ENTRY = 40L * 1024 * 1024
    private const val MAX_ENTRIES = 4000

    fun dir(c: Context, id: String) = File(File(c.filesDir, "mtz"), id)
    fun activeId(c: Context) = Store.prefs(c).getString("mtz_active", "") ?: ""

    fun list(c: Context): List<Info> {
        val base = File(c.filesDir, "mtz")
        if (!base.exists()) return emptyList()
        return base.listFiles()?.filter { it.isDirectory }?.mapNotNull { readInfo(it) }
            ?.sortedBy { it.title.lowercase() } ?: emptyList()
    }
    private fun readInfo(d: File): Info? {
        val meta = File(d, "meta.json")
        if (!meta.exists()) return null
        return try {
            val o = JSONObject(meta.readText())
            Info(d.name, o.optString("title", d.name), o.optString("author", ""),
                o.optString("version", ""), o.optInt("icons", 0),
                o.optBoolean("wallpaper", false), o.optBoolean("lock", false),
                o.optInt("accent", Color.parseColor("#22D3EE")))
        } catch (e: Exception) { null }
    }

    /** Import from SAF uri. Returns Info or throws with a readable message. */
    fun import(c: Context, uri: Uri, displayName: String): Info {
        val id = "mtz_" + System.currentTimeMillis().toString(36)
        val dest = dir(c, id); dest.mkdirs()
        try {
            val input = c.contentResolver.openInputStream(uri)
                ?: throw Exception("Could not open file")
            unzipSafely(input, dest)
            // icons may be an inner zip file named "icons" (no extension)
            val iconsFile = File(dest, "icons")
            val iconsDir = File(dest, "icons_png"); iconsDir.mkdirs()
            var iconCount = 0
            if (iconsFile.isFile) {
                try { iconCount = unzipSafely(FileInputStream(iconsFile), iconsDir, pngOnly = true) }
                catch (e: Exception) { /* not a zip: ignore */ }
            } else if (iconsFile.isDirectory) {
                iconsFile.walkTopDown().filter { it.isFile && it.extension.equals("png", true) }
                    .take(2000).forEach { f ->
                        f.copyTo(File(iconsDir, f.name), overwrite = true); iconCount++
                    }
            }
            // description.xml
            var title = displayName.removeSuffix(".mtz").removeSuffix(".zip")
            var author = ""; var version = ""
            val desc = File(dest, "description.xml")
            if (desc.exists() && desc.length() < 512 * 1024) {
                val xml = desc.readText()
                fun tag(name: String): String =
                    Regex("<$name[^>]*>([^<]*)</$name>", RegexOption.IGNORE_CASE)
                        .find(xml)?.groupValues?.get(1)?.trim() ?: ""
                if (tag("title").isNotEmpty()) title = tag("title")
                author = tag("author").ifEmpty { tag("designer") }
                version = tag("version")
            }
            val wallpaper = findFile(dest, listOf(
                "wallpaper/default_wallpaper.jpg", "wallpaper/default_wallpaper.png",
                "wallpaper/wallpaper.jpg", "preview/preview_launcher_0.jpg",
                "preview/preview_launcher.jpg"))
            val lock = findFile(dest, listOf(
                "lockscreen/advance/preview/preview_lockscreen_0.jpg",
                "preview/preview_lockscreen_0.jpg", "preview/preview_lockscreen.jpg",
                "wallpaper/default_lock_wallpaper.jpg"))
            if (wallpaper != null) wallpaper.copyTo(File(dest, "wallpaper.jpg"), overwrite = true)
            if (lock != null) lock.copyTo(File(dest, "lock.jpg"), overwrite = true)
            val preview = findFile(dest, listOf(
                "preview/preview_launcher_0.jpg", "preview/preview_launcher.jpg",
                "preview/preview_0.jpg")) ?: wallpaper
            if (preview != null) preview.copyTo(File(dest, "preview.jpg"), overwrite = true)
            val accent = dominantColor(File(dest, "wallpaper.jpg"))
            val info = Info(id, title, author, version, iconCount,
                wallpaper != null, lock != null, accent)
            File(dest, "meta.json").writeText(JSONObject().apply {
                put("title", title); put("author", author); put("version", version)
                put("icons", iconCount); put("wallpaper", wallpaper != null)
                put("lock", lock != null); put("accent", accent)
            }.toString())
            return info
        } catch (e: Exception) {
            dest.deleteRecursively()
            throw e
        }
    }

    private fun findFile(base: File, paths: List<String>): File? {
        for (p in paths) { val f = File(base, p); if (f.isFile) return f }
        return null
    }

    private fun unzipSafely(input: java.io.InputStream, dest: File, pngOnly: Boolean = false): Int {
        var total = 0L; var count = 0; var kept = 0
        val destCanon = dest.canonicalPath
        ZipInputStream(input.buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                count++
                if (count > MAX_ENTRIES) throw Exception("Too many files in theme")
                val name = entry.name.replace('\\', '/')
                if (!entry.isDirectory && !name.contains("..")) {
                    val out = File(dest, name)
                    // zip-slip protection
                    if (out.canonicalPath.startsWith(destCanon + File.separator)) {
                        val keep = !pngOnly || name.endsWith(".png", true)
                        if (keep) {
                            out.parentFile?.mkdirs()
                            var entryBytes = 0L
                            out.outputStream().use { os ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    val n = zip.read(buf); if (n <= 0) break
                                    entryBytes += n; total += n
                                    if (entryBytes > MAX_ENTRY) throw Exception("Theme file too large")
                                    if (total > MAX_TOTAL) throw Exception("Theme too large")
                                    os.write(buf, 0, n)
                                }
                            }
                            kept++
                        } else {
                            val buf = ByteArray(64 * 1024)
                            while (zip.read(buf) > 0) { }
                        }
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        if (count == 0) throw Exception("Not a valid .mtz / zip theme")
        return kept
    }

    private fun dominantColor(f: File): Int {
        if (!f.exists()) return Color.parseColor("#22D3EE")
        return try {
            val opts = BitmapFactory.Options().apply { inSampleSize = 16 }
            val bmp = BitmapFactory.decodeFile(f.path, opts) ?: return Color.parseColor("#22D3EE")
            var r = 0L; var g = 0L; var b = 0L; var n = 0L
            var y = 0
            while (y < bmp.height) {
                var x = 0
                while (x < bmp.width) {
                    val px = bmp.getPixel(x, y)
                    r += Color.red(px); g += Color.green(px); b += Color.blue(px); n++
                    x += 4
                }
                y += 4
            }
            bmp.recycle()
            if (n == 0L) Color.parseColor("#22D3EE")
            else Color.rgb((r / n).toInt().coerceIn(40, 255),
                (g / n).toInt().coerceIn(40, 255), (b / n).toInt().coerceIn(40, 255))
        } catch (e: Exception) { Color.parseColor("#22D3EE") }
    }

    /** Apply icons + accent + wallpaper + lock wallpaper to the launcher. */
    fun apply(c: Context, info: Info): String {
        val d = dir(c, info.id)
        Store.prefs(c).edit()
            .putString("mtz_active", info.id)
            .putInt("accent", info.accent)
            .putString("mtz_lock_wallpaper",
                if (File(d, "lock.jpg").exists()) File(d, "lock.jpg").path else "")
            .apply()
        var msg = "Icons + accent applied"
        val wall = File(d, "wallpaper.jpg")
        if (wall.exists()) {
            try {
                val bmp = BitmapFactory.decodeFile(wall.path)
                if (bmp != null) {
                    WallpaperManager.getInstance(c).setBitmap(bmp)
                    msg += ", wallpaper set"
                }
            } catch (e: Exception) { msg += ", wallpaper failed" }
        }
        return msg
    }

    fun restoreDefault(c: Context) {
        Store.prefs(c).edit().remove("mtz_active").remove("mtz_lock_wallpaper").apply()
    }
    fun delete(c: Context, id: String) {
        if (activeId(c) == id) restoreDefault(c)
        dir(c, id).deleteRecursively()
    }

    /** Icon override for an app package from the active MTZ theme, if present. */
    fun iconFor(c: Context, pkg: String): Drawable? {
        val id = activeId(c); if (id.isEmpty()) return null
        val f = File(File(dir(c, id), "icons_png"), "$pkg.png")
        if (!f.isFile) return null
        return try {
            val bmp = BitmapFactory.decodeFile(f.path) ?: return null
            BitmapDrawable(c.resources, bmp)
        } catch (e: Exception) { null }
    }
    fun previewFile(c: Context, id: String): File? =
        File(dir(c, id), "preview.jpg").takeIf { it.isFile }
}
