package com.karthik.os

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min

/** Cache of rendered app icons (full-bleed squares; the squircle mask is applied when drawing). */
object KarthikIcons {
    private val cache = ConcurrentHashMap<String, ImageBitmap>()

    var version by mutableIntStateOf(0)
        private set

    fun find(cmp: String): ImageBitmap? = cache[cmp]

    fun store(cmp: String, bmp: ImageBitmap) {
        cache[cmp] = bmp
    }

    fun dropPackage(pkg: String) {
        val prefix = "$pkg/"
        val doomed = cache.keys.filter { it.startsWith(prefix) }
        for (k in doomed) cache.remove(k)
    }

    fun bump() {
        version += 1
    }
}

object KarthikAppLoader {

    /** Runs off the main thread. Returns launchable apps sorted by label and fills the icon cache. */
    fun load(ctx: Context): List<KarthikAppInfo> {
        val pm = ctx.packageManager
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            pm.queryIntentActivities(query, 0)
        } catch (e: Exception) {
            emptyList()
        }
        val out = ArrayList<KarthikAppInfo>()
        val seen = HashSet<String>()
        for (ri in resolved) {
            val ai = ri.activityInfo ?: continue
            if (ai.packageName == ctx.packageName) continue
            val cmp = ComponentName(ai.packageName, ai.name).flattenToString()
            if (!seen.add(cmp)) continue
            val label = try {
                ri.loadLabel(pm).toString()
            } catch (e: Exception) {
                ai.packageName
            }
            val appInfo = ai.applicationInfo
            val isSystem = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val category = categorize(ai.packageName, appInfo)
            out.add(KarthikAppInfo(cmp, ai.packageName, label, category, isSystem))
            if (KarthikIcons.find(cmp) == null) {
                try {
                    KarthikIcons.store(cmp, renderIcon(ri.loadIcon(pm)))
                } catch (e: Exception) {
                    // leave without icon; the tile shows a neutral placeholder
                }
            }
        }
        out.sortBy { it.label.lowercase() }
        return out
    }

    private fun renderIcon(d: Drawable, size: Int = 144): ImageBitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (Build.VERSION.SDK_INT >= 26 && d is AdaptiveIconDrawable) {
            val pad = (size * 0.25f).toInt()
            val bg = d.background
            if (bg != null) {
                bg.setBounds(-pad, -pad, size + pad, size + pad)
                bg.draw(c)
            }
            val fg = d.foreground
            if (fg != null) {
                fg.setBounds(-pad, -pad, size + pad, size + pad)
                fg.draw(c)
            }
        } else {
            c.drawColor(android.graphics.Color.WHITE)
            val inset = (size * 0.10f).toInt()
            d.setBounds(inset, inset, size - inset, size - inset)
            d.draw(c)
        }
        return bmp.asImageBitmap()
    }

    @Suppress("DEPRECATION")
    private fun categorize(pkg: String, ai: ApplicationInfo?): KarthikCategory {
        val cat = if (ai != null && Build.VERSION.SDK_INT >= 26) ai.category else -1
        val isGame = ai != null && (ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0
        val isSystem = ai != null && (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val p = pkg.lowercase()
        return when {
            isGame || cat == ApplicationInfo.CATEGORY_GAME -> KarthikCategory.Games
            cat == ApplicationInfo.CATEGORY_SOCIAL -> KarthikCategory.Social
            cat == ApplicationInfo.CATEGORY_PRODUCTIVITY || cat == ApplicationInfo.CATEGORY_NEWS -> KarthikCategory.Productivity
            hasAny(p, SOCIAL_WORDS) -> KarthikCategory.Social
            hasAny(p, PRODUCTIVITY_WORDS) -> KarthikCategory.Productivity
            hasAny(p, UTILITY_WORDS) -> KarthikCategory.Utilities
            cat == ApplicationInfo.CATEGORY_AUDIO || cat == ApplicationInfo.CATEGORY_VIDEO ||
                cat == ApplicationInfo.CATEGORY_IMAGE || cat == ApplicationInfo.CATEGORY_MAPS -> KarthikCategory.Utilities
            isSystem -> KarthikCategory.Utilities
            else -> KarthikCategory.Other
        }
    }

    private fun hasAny(text: String, words: List<String>): Boolean {
        for (w in words) if (text.contains(w)) return true
        return false
    }

    private val SOCIAL_WORDS = listOf(
        "whatsapp", "facebook", "instagram", "telegram", "twitter", "snapchat", "messenger",
        "discord", "tiktok", "linkedin", "reddit", "signal", "mms", "messaging", "threads"
    )
    private val PRODUCTIVITY_WORDS = listOf(
        "docs", "office", "gm", "mail", "calendar", "notes", "keep", "drive", "slack",
        "teams", "zoom", "sheets", "slides", "outlook", "notion", "todo"
    )
    private val UTILITY_WORDS = listOf(
        "calculator", "clock", "camera", "settings", "files", "gallery", "contacts",
        "dialer", "weather", "recorder", "flashlight", "documentsui", "photos"
    )
}

class KarthikWallpaperData(
    val sharp: ImageBitmap,
    val blurred: ImageBitmap,
    val luma: Float
)

object KarthikWallpaperLoader {

    fun currentId(ctx: Context): Int {
        return try {
            WallpaperManager.getInstance(ctx).getWallpaperId(WallpaperManager.FLAG_SYSTEM)
        } catch (e: Throwable) {
            -1
        }
    }

    /** Returns null when the system refuses access (no permission) or it is a live wallpaper. */
    fun load(ctx: Context): KarthikWallpaperData? {
        return try {
            val wm = WallpaperManager.getInstance(ctx)
            val d = wm.drawable ?: return null
            val iw = max(1, d.intrinsicWidth)
            val ih = max(1, d.intrinsicHeight)
            val s = min(1f, 1280f / max(iw, ih).toFloat())
            val tw = max(1, (iw * s).toInt())
            val th = max(1, (ih * s).toInt())
            val sharp = d.toBitmap(tw, th, Bitmap.Config.ARGB_8888)

            val bw = 96
            val bh = max(1, (96f * th / tw).toInt())
            val small = Bitmap.createScaledBitmap(sharp, bw, bh, true)
            val px = IntArray(bw * bh)
            small.getPixels(px, 0, bw, 0, 0, bw, bh)
            for (i in 0 until 3) boxBlur(px, bw, bh, 3)
            var sum = 0.0
            for (c in px) {
                sum += 0.299 * ((c shr 16) and 255) + 0.587 * ((c shr 8) and 255) + 0.114 * (c and 255)
            }
            val luma = (sum / px.size / 255.0).toFloat()
            val blurred = Bitmap.createBitmap(px, bw, bh, Bitmap.Config.ARGB_8888)
            KarthikWallpaperData(sharp.asImageBitmap(), blurred.asImageBitmap(), luma)
        } catch (e: Throwable) {
            null
        }
    }

    private fun boxBlur(px: IntArray, w: Int, h: Int, r: Int) {
        val tmp = IntArray(px.size)
        blurPass(px, tmp, w, h, r, true)
        blurPass(tmp, px, w, h, r, false)
    }

    private fun blurPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        for (l in 0 until lines) {
            for (i in 0 until len) {
                var rr = 0
                var g = 0
                var b = 0
                var n = 0
                val from = max(0, i - r)
                val to = min(len - 1, i + r)
                for (k in from..to) {
                    val idx = if (horizontal) l * w + k else k * w + l
                    val c = src[idx]
                    rr += (c shr 16) and 255
                    g += (c shr 8) and 255
                    b += c and 255
                    n++
                }
                val di = if (horizontal) l * w + i else i * w + l
                dst[di] = (255 shl 24) or ((rr / n) shl 16) or ((g / n) shl 8) or (b / n)
            }
        }
    }
}
