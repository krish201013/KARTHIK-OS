package com.karthik.os

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

/** Shared look-and-feel state: theme, wallpaper backdrop, screen size and parallax. */
@Stable
class KarthikEnv {
    var dark by mutableStateOf(true)
    var wallpaper by mutableStateOf<KarthikWallpaperData?>(null)
    var screenW by mutableFloatStateOf(1080f)
    var screenH by mutableFloatStateOf(2400f)
    var parallaxMax by mutableFloatStateOf(0f)
    var parallaxOffset: () -> Offset = { Offset.Zero }

    val panelText: Color
        get() = if (dark) Color.White else Color(0xFF1C1C1E)
    val panelSub: Color
        get() = panelText.copy(alpha = 0.58f)
}

val LocalKarthikEnv = staticCompositionLocalOf { KarthikEnv() }

/** iOS-style continuous-corner rounded square (superellipse). */
object KarthikSquircle : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        val a = size.width / 2f
        val b = size.height / 2f
        val n = 5.0
        val steps = 96
        for (i in 0..steps) {
            val t = 2.0 * PI * i / steps
            val c = cos(t)
            val s = sin(t)
            val x = a + a * sign(c) * abs(c).pow(2.0 / n)
            val y = b + b * sign(s) * abs(s).pow(2.0 / n)
            if (i == 0) path.moveTo(x.toFloat(), y.toFloat()) else path.lineTo(x.toFloat(), y.toFloat())
        }
        path.close()
        return Outline.Generic(path)
    }
}

fun Outline.toKarthikPath(): Path {
    return when (this) {
        is Outline.Rectangle -> Path().apply { addRect(rect) }
        is Outline.Rounded -> Path().apply { addRoundRect(roundRect) }
        is Outline.Generic -> path
    }
}

private val karthikSatFilter: ColorFilter =
    ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.45f) })

/** Draws [img] like "ContentScale.Crop" with a little overscan so parallax never shows edges. */
fun DrawScope.drawKarthikWallpaper(
    img: ImageBitmap,
    screenW: Float,
    screenH: Float,
    par: Offset,
    maxShift: Float,
    saturate: Boolean
) {
    val scale = maxOf(screenW / img.width, screenH / img.height) * 1.12f
    val dw = img.width * scale
    val dh = img.height * scale
    val left = (screenW - dw) / 2f + par.x * maxShift
    val top = (screenH - dh) / 2f + par.y * maxShift
    drawImage(
        image = img,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(img.width, img.height),
        dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
        dstSize = IntSize(dw.roundToInt(), dh.roundToInt()),
        filterQuality = FilterQuality.Medium,
        colorFilter = if (saturate) karthikSatFilter else null
    )
}

private val karthikNoiseBrush: Brush by lazy {
    val s = 64
    val px = IntArray(s * s)
    val rnd = java.util.Random(7L)
    for (i in px.indices) {
        val v = rnd.nextInt(256)
        val a = 10 + rnd.nextInt(14)
        px[i] = (a shl 24) or (v shl 16) or (v shl 8) or v
    }
    val bmp = android.graphics.Bitmap.createBitmap(px, s, s, android.graphics.Bitmap.Config.ARGB_8888)
    ShaderBrush(ImageShader(bmp.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}

/** Holds the animated press state of one tappable surface. */
@Stable
class KarthikTouch {
    val press = Animatable(0f)
    val scale = Animatable(1f)
    var pos by mutableStateOf(Offset.Unspecified)
}

@Composable
fun rememberKarthikTouch(): KarthikTouch = remember { KarthikTouch() }

/**
 * Squishy press: compresses and rebounds on a spring, never a linear tween.
 * Animations are interruptible because each new press cancels the previous spring.
 */
@Composable
fun Modifier.squishy(
    touch: KarthikTouch,
    enabled: Boolean = true,
    pressedScale: Float = 0.94f,
    onLongPress: (() -> Unit)? = null,
    onTap: (() -> Unit)? = null
): Modifier {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val tap = rememberUpdatedState(onTap)
    val long = rememberUpdatedState(onLongPress)
    val hasLong = onLongPress != null
    return this
        .graphicsLayer {
            scaleX = touch.scale.value
            scaleY = touch.scale.value
        }
        .pointerInput(enabled, pressedScale, hasLong) {
            if (!enabled) return@pointerInput
            val longHandler: ((Offset) -> Unit)? = if (hasLong) {
                ({ _: Offset ->
                    val l = long.value
                    if (l != null) {
                        KarthikHaptics.heavy(view)
                        l()
                    }
                })
            } else {
                null
            }
            detectTapGestures(
                onPress = { offset ->
                    touch.pos = offset
                    scope.launch {
                        touch.press.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium))
                    }
                    scope.launch {
                        touch.scale.animateTo(pressedScale, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium))
                    }
                    tryAwaitRelease()
                    scope.launch {
                        touch.press.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium))
                    }
                    scope.launch {
                        touch.scale.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium))
                    }
                },
                onLongPress = longHandler,
                onTap = { _ -> tap.value?.invoke() }
            )
        }
}

/**
 * Liquid-glass surface: backdrop blur (cached, pre-blurred wallpaper sampled at the panel's
 * position), tint that adapts to wallpaper brightness, frost noise, specular highlight that
 * follows the finger, gradient border and an inner edge glow.
 */
@Composable
fun Modifier.karthikGlass(
    shape: Shape,
    touch: KarthikTouch? = null,
    elevation: Dp = 10.dp,
    frost: Float = 0f
): Modifier {
    val env = LocalKarthikEnv.current
    val pos = remember { FloatArray(2) }
    return this
        .shadow(
            elevation = elevation,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = 0.25f),
            spotColor = Color.Black.copy(alpha = 0.30f)
        )
        .onGloballyPositioned { c ->
            val p = c.positionInRoot()
            pos[0] = p.x
            pos[1] = p.y
        }
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val path = outline.toKarthikPath()
            val borderStroke = Stroke(width = 1.2.dp.toPx())
            val innerStroke = Stroke(width = 7.dp.toPx())
            onDrawBehind {
                val w = size.width
                val h = size.height
                val dark = env.dark
                val wp = env.wallpaper
                val press = touch?.press?.value ?: 0f
                clipPath(path) {
                    if (wp != null) {
                        val par = env.parallaxOffset()
                        translate(left = -pos[0], top = -pos[1]) {
                            drawKarthikWallpaper(wp.blurred, env.screenW, env.screenH, par, env.parallaxMax, true)
                        }
                    }
                    val l = wp?.luma ?: 0.35f
                    val noBackdrop = if (wp == null) 1f else 0f
                    val baseA = (0.05f + 0.22f * l) * (if (dark) 1.35f else 1f) + 0.08f * noBackdrop
                    drawRect(Color.Black.copy(alpha = baseA.coerceIn(0f, 0.6f)))
                    val frostA = (if (dark) 0.06f else 0.17f) + 0.05f * noBackdrop + 0.08f * press
                    drawRect(Color.White.copy(alpha = frostA.coerceIn(0f, 0.6f)))
                    if (frost > 0f) {
                        val panel = if (dark) Color(0xFF1C1C1E) else Color(0xFFF5F5F7)
                        drawRect(panel.copy(alpha = frost.coerceIn(0f, 0.95f)))
                    }
                    drawRect(
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.16f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.06f)
                            )
                        )
                    )
                    drawPath(path, karthikNoiseBrush, alpha = 0.5f)
                    val tp = touch?.pos ?: Offset.Unspecified
                    val center = if (press > 0.02f && tp != Offset.Unspecified) tp else Offset(w * 0.18f, 0f)
                    val radius = maxOf(w, h) * 0.75f
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = (0.26f + 0.34f * press).coerceAtMost(0.7f)),
                                Color.Transparent
                            ),
                            center = center,
                            radius = radius
                        )
                    )
                    drawPath(
                        path,
                        Color.White.copy(alpha = if (dark) 0.05f else 0.10f),
                        style = innerStroke
                    )
                }
                drawPath(
                    path,
                    Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.85f),
                            Color.White.copy(alpha = 0.18f),
                            Color.White.copy(alpha = 0.04f),
                            Color.White.copy(alpha = 0.28f)
                        ),
                        start = Offset.Zero,
                        end = Offset(w, h)
                    ),
                    style = borderStroke
                )
            }
        }
}

/** Text style helper: iOS-like sans-serif with optional soft shadow. */
fun karthikStyle(
    sizeSp: Int,
    color: Color = Color.White,
    weight: FontWeight = FontWeight.Normal,
    shadow: Boolean = false
): TextStyle {
    return TextStyle(
        color = color,
        fontSize = sizeSp.sp,
        fontWeight = weight,
        shadow = if (shadow) Shadow(Color.Black.copy(alpha = 0.5f), Offset(0f, 1.5f), 4f) else null
    )
}
