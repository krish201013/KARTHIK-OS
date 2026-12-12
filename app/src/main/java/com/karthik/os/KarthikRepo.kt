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

/**
 * Icon cache. Raw full-bleed squares are kept once; "baked" copies have the shape mask and a soft
 * shadow already applied, so drawing an icon is a single bitmap blit (no clip, no platform shadow).
 */
object KarthikIcons {
    const val SIZE = 144
    const val PAD = 16
    const val TOTAL = SIZE + PAD * 2

    private val raw = ConcurrentHashMap<String, Bitmap>()
    private val baked = ConcurrentHashMap<String, ImageBitmap>()

    @Volatile
    var shape = 1

    var version by mutableIntStateOf(0)
        private set

    fun find(cmp: String): ImageBitmap? = baked[cmp]

    fun hasRaw(cmp: String): Boolean = raw.containsKey(cmp)

    fun storeRaw(cmp: String, bmp: Bitmap) {
        raw[cmp] = bmp
        baked[cmp] = bake(bmp, shape)
    }

    fun dropPackage(pkg: String) {
        val prefix = "$pkg/"
        for (k in raw.keys.filter { it.startsWith(prefix) }) {
            raw.remove(k)
            baked.remove(k)
        }
    }

    /** Re-applies the mask for a new icon shape (call off the main thread). */
    fun rebake(newShape: Int) {
        shape = newShape
        for ((k, v) in raw) baked[k] = bake(v, newShape)
    }

    fun bump() {
        version += 1
    }

    private fun exponent(shape: Int): Double = when (shape) {
        0 -> 2.0
        2 -> 9.0
        else -> 5.0
    }

    private fun maskPath(size: Float, n: Double): android.graphics.Path {
        val path = android.graphics.Path()
        val a = size / 2f
        val steps = 96
        for (i in 0..steps) {
            val t = 2.0 * Math.PI * i / steps
            val c = Math.cos(t)
            val s = Math.sin(t)
            val x = a + a * Math.signum(c) * Math.pow(Math.abs(c), 2.0 / n)
            val y = a + a * Math.signum(s) * Math.pow(Math.abs(s), 2.0 / n)
            if (i == 0) path.moveTo(x.toFloat(), y.toFloat()) else path.lineTo(x.toFloat(), y.toFloat())
        }
        path.close()
        return path
    }

    private fun bake(src: Bitmap, shape: Int): ImageBitmap {
        val n = exponent(shape)
        val out = Bitmap.createBitmap(TOTAL, TOTAL, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val shadowPath = maskPath(SIZE.toFloat(), n)
        shadowPath.offset(PAD.toFloat(), PAD.toFloat())
        val shadow = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        shadow.color = android.graphics.Color.BLACK
        shadow.setShadowLayer(7f, 0f, 3f, 0x66000000)
        c.drawPath(shadowPath, shadow)

        val tmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val tc = Canvas(tmp)
        tc.drawBitmap(src, 0f, 0f, null)
        val mask = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        mask.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
        tc.drawPath(maskPath(SIZE.toFloat(), n), mask)
        // punch the shadow's footprint clean so translucent icon edges do not pick up black
        val clear = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        clear.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
        val inner = maskPath(SIZE.toFloat() - 2f, n)
        inner.offset(PAD.toFloat() + 1f, PAD.toFloat() + 1f)
        c.drawPath(inner, clear)
        c.drawBitmap(tmp, PAD.toFloat(), PAD.toFloat(), null)
        return out.asImageBitmap()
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
            if (!KarthikIcons.hasRaw(cmp)) {
                try {
                    KarthikIcons.storeRaw(cmp, renderIcon(ri.loadIcon(pm)))
                } catch (e: Exception) {
                    // leave without icon; the tile shows a neutral placeholder
                }
            }
        }
        out.sortBy { it.label.lowercase() }
        return out
    }

    private fun renderIcon(d: Drawable, size: Int = KarthikIcons.SIZE): Bitmap {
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
        return bmp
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

/** Wallpaper in two forms: the sharp bitmap for the background and a tiny copy used to build glass. */
class KarthikWallpaperData(
    val sharp: ImageBitmap,
    val small: IntArray,
    val sw: Int,
    val sh: Int,
    val luma: Float
)

fun karthikBoxBlur(px: IntArray, w: Int, h: Int, r: Int) {
    val tmp = IntArray(px.size)
    karthikBlurPass(px, tmp, w, h, r, true)
    karthikBlurPass(tmp, px, w, h, r, false)
}

private fun karthikBlurPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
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

/**
 * Builds the cached glass backdrop: blur + saturation + tint + frost baked into ONE small bitmap.
 * Panels then only draw that bitmap (one GPU blit) instead of stacking layers every frame.
 */
object KarthikBackdrop {
    fun build(
        d: KarthikWallpaperData,
        radius: Int,
        saturation: Float,
        tint: Float,
        frost: Float,
        dark: Boolean
    ): ImageBitmap {
        val px = d.small.copyOf()
        val r = radius.coerceIn(1, 10)
        for (i in 0 until 3) karthikBoxBlur(px, d.sw, d.sh, r)
        val baseA = ((0.05f + 0.22f * d.luma) * (if (dark) 1.35f else 1f) * tint * 2f).coerceIn(0f, 0.75f)
        val frostA = ((if (dark) 0.06f else 0.17f) * frost * 2f).coerceIn(0f, 0.6f)
        for (i in px.indices) {
            val c = px[i]
            var rr = ((c shr 16) and 255).toFloat()
            var g = ((c shr 8) and 255).toFloat()
            var b = (c and 255).toFloat()
            val gray = 0.299f * rr + 0.587f * g + 0.114f * b
            rr = gray + (rr - gray) * saturation
            g = gray + (g - gray) * saturation
            b = gray + (b - gray) * saturation
            val keep = 1f - baseA
            rr = (rr * keep).coerceIn(0f, 255f)
            g = (g * keep).coerceIn(0f, 255f)
            b = (b * keep).coerceIn(0f, 255f)
            rr = rr * (1f - frostA) + 255f * frostA
            g = g * (1f - frostA) + 255f * frostA
            b = b * (1f - frostA) + 255f * frostA
            px[i] = (255 shl 24) or (rr.toInt() shl 16) or (g.toInt() shl 8) or b.toInt()
        }
        val out = Bitmap.createBitmap(px, d.sw, d.sh, Bitmap.Config.ARGB_8888)
        return out.asImageBitmap()
    }
}

object KarthikWallpaperLoader {

    fun currentId(ctx: Context): Int {
        return try {
            WallpaperManager.getInstance(ctx).getWallpaperId(WallpaperManager.FLAG_SYSTEM)
        } catch (e: Throwable) {
            -1
        }
    }

    fun fromBitmap(sharp: Bitmap): KarthikWallpaperData {
        val bw = 96
        val bh = max(1, (96f * sharp.height / max(1, sharp.width)).toInt())
        val small = Bitmap.createScaledBitmap(sharp, bw, bh, true)
        val px = IntArray(bw * bh)
        small.getPixels(px, 0, bw, 0, 0, bw, bh)
        var sum = 0.0
        for (c in px) {
            sum += 0.299 * ((c shr 16) and 255) + 0.587 * ((c shr 8) and 255) + 0.114 * (c and 255)
        }
        val luma = (sum / px.size / 255.0).toFloat()
        return KarthikWallpaperData(sharp.asImageBitmap(), px, bw, bh, luma)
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
            fromBitmap(d.toBitmap(tw, th, Bitmap.Config.ARGB_8888))
        } catch (e: Throwable) {
            null
        }
    }

    /** A vivid built-in backdrop, used by the Settings app when the real wallpaper is unreadable. */
    fun generated(): KarthikWallpaperData {
        val w = 540
        val h = 1170
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val bg = android.graphics.Paint()
        bg.shader = android.graphics.LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(0xFF1B1464.toInt(), 0xFF5B2A86.toInt(), 0xFFEE5A6F.toInt()),
            null, android.graphics.Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)
        val blobs = listOf(
            floatArrayOf(110f, 260f, 300f), floatArrayOf(430f, 520f, 340f), floatArrayOf(200f, 900f, 360f)
        )
        val cols = intArrayOf(0xFF00D2FF.toInt(), 0xFFFFA14A.toInt(), 0xFF7CFFB2.toInt())
        for (i in blobs.indices) {
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            p.shader = android.graphics.RadialGradient(
                blobs[i][0], blobs[i][1], blobs[i][2], cols[i], 0x00000000,
                android.graphics.Shader.TileMode.CLAMP
            )
            c.drawCircle(blobs[i][0], blobs[i][1], blobs[i][2], p)
        }
        return fromBitmap(b)
    }
}
