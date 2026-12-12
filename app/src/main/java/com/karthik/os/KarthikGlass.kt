package com.karthik.os

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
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

/** Global physics knobs, driven by the Settings app. Plain fields: read when an animation is created. */
object KarthikPhysics {
    var speed = 1f
    var bounce = 1f
    var squish = 1f
    var tilt = 1f
    var jiggle = 1f
    var haptics = true
    var launchAnim = true

    fun apply(p: KarthikPrefs) {
        speed = p.num("animSpeed")
        bounce = p.num("bounce")
        squish = p.num("squish")
        tilt = p.num("tilt")
        jiggle = p.num("jiggle")
        haptics = p.on("haptics")
        launchAnim = p.on("launchAnim")
    }
}

/** Spring whose stiffness and bounciness follow the user's animation settings. */
fun <T> kSpring(dampingRatio: Float = 0.8f, stiffness: Float = Spring.StiffnessMedium): SpringSpec<T> {
    return spring<T>(
        dampingRatio = (dampingRatio / KarthikPhysics.bounce).coerceIn(0.15f, 1.5f),
        stiffness = (stiffness * KarthikPhysics.speed).coerceAtLeast(30f)
    )
}

val KarthikAccents: List<Color> = listOf(
    Color(0xFF0A84FF), Color(0xFF30D158), Color(0xFFFF9F0A),
    Color(0xFFFF375F), Color(0xFFBF5AF2), Color(0xFF64D2FF)
)

/** Shared look-and-feel state: theme, glass parameters, wallpaper backdrop, screen size, parallax. */
@Stable
class KarthikEnv {
    var dark by mutableStateOf(true)
    var wallpaper by mutableStateOf<KarthikWallpaperData?>(null)
    var backdrop by mutableStateOf<ImageBitmap?>(null)
    var screenW by mutableFloatStateOf(1080f)
    var screenH by mutableFloatStateOf(2400f)
    var parallaxMax by mutableFloatStateOf(0f)
    var glassHighlight by mutableFloatStateOf(1f)
    var glassBorder by mutableFloatStateOf(1f)
    var glassRefract by mutableFloatStateOf(0.6f)
    var glassShadow by mutableFloatStateOf(1f)
    var glassRadius by mutableFloatStateOf(1f)
    var wallDim by mutableFloatStateOf(0.12f)
    var accent by mutableStateOf(KarthikAccents[0])
    var badgeDot by mutableStateOf(false)
    var parallaxOffset: () -> Offset = { Offset.Zero }

    val panelText: Color
        get() = if (dark) Color.White else Color(0xFF1C1C1E)
    val panelSub: Color
        get() = panelText.copy(alpha = 0.58f)
}

fun karthikApplyEnv(env: KarthikEnv, prefs: KarthikPrefs, dark: Boolean, wp: KarthikWallpaperData?, density: Density) {
    env.dark = dark
    env.wallpaper = wp
    env.glassHighlight = prefs.num("glassHighlight")
    env.glassBorder = prefs.num("glassBorder")
    env.glassRefract = prefs.num("glassRefract")
    env.glassShadow = prefs.num("glassShadow")
    env.glassRadius = prefs.num("glassRadius")
    env.wallDim = prefs.num("wallDim")
    env.accent = KarthikAccents[prefs.num("accent").toInt().coerceIn(0, KarthikAccents.size - 1)]
    env.badgeDot = prefs.num("badgeStyle") >= 0.5f
    env.parallaxMax = if (prefs.parallax && wp != null) with(density) { 22.dp.toPx() } * prefs.num("parallaxStrength") else 0f
}

/** Builds the cached glass backdrop on a background thread. */
fun karthikBuildBackdrop(wp: KarthikWallpaperData?, prefs: KarthikPrefs, dark: Boolean): ImageBitmap? {
    if (wp == null) return null
    return KarthikBackdrop.build(
        wp, prefs.num("glassBlur").toInt(), prefs.num("glassSat"),
        prefs.num("glassTint"), prefs.num("glassFrost"), dark
    )
}

val LocalKarthikEnv = staticCompositionLocalOf { KarthikEnv() }

@Composable
fun kRound(r: Dp): Shape {
    val env = LocalKarthikEnv.current
    return RoundedCornerShape(r * env.glassRadius)
}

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

/** Draws [img] like "ContentScale.Crop" with a little overscan so parallax never shows edges. */
fun DrawScope.drawKarthikWallpaper(
    img: ImageBitmap,
    screenW: Float,
    screenH: Float,
    par: Offset,
    maxShift: Float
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
        filterQuality = FilterQuality.Low
    )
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
            val sc = touch.scale.value
            scaleX = sc
            scaleY = 1f - (1f - sc) * 0.78f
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
                    val target = 1f - (1f - pressedScale) * KarthikPhysics.squish
                    touch.pos = offset
                    scope.launch {
                        touch.press.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium))
                    }
                    scope.launch {
                        touch.scale.animateTo(target, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium))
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
 * Liquid-glass surface. The expensive part (blur, saturation, tint, frost) is pre-baked into one small
 * backdrop bitmap, so each panel costs: one clipped bitmap blit, an edge-lens pass, a specular
 * highlight that follows finger and phone tilt, and a gradient rim.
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
    val shadowDp = elevation * env.glassShadow
    return this
        .shadow(
            elevation = shadowDp,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = 0.22f),
            spotColor = Color.Black.copy(alpha = 0.28f)
        )
        .onGloballyPositioned { c ->
            val p = c.positionInRoot()
            pos[0] = p.x
            pos[1] = p.y
        }
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val path = outline.toKarthikPath()
            val inset = 9.dp.toPx()
            var ring: Path? = null
            if (size.width > inset * 4f && size.height > inset * 4f) {
                val innerSize = Size(size.width - 2f * inset, size.height - 2f * inset)
                val inner = shape.createOutline(innerSize, layoutDirection, this).toKarthikPath()
                val shifted = Path()
                shifted.addPath(inner, Offset(inset, inset))
                ring = Path.combine(PathOperation.Difference, path, shifted)
            }
            val ringPath = ring
            val hi = env.glassHighlight
            val bo = env.glassBorder
            val sheen = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = (0.17f * hi).coerceIn(0f, 0.6f)),
                    Color.Transparent,
                    Color.Black.copy(alpha = 0.06f)
                ),
                startY = 0f,
                endY = size.height
            )
            val rim = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = (0.85f * bo).coerceIn(0f, 1f)),
                    Color.White.copy(alpha = (0.18f * bo).coerceIn(0f, 1f)),
                    Color.White.copy(alpha = (0.04f * bo).coerceIn(0f, 1f)),
                    Color.White.copy(alpha = (0.30f * bo).coerceIn(0f, 1f))
                ),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            )
            val rimStroke = Stroke(width = 1.2.dp.toPx())
            onDrawBehind {
                val w = size.width
                val h = size.height
                val dark = env.dark
                val bd = env.backdrop
                val press = touch?.press?.value ?: 0f
                val par = env.parallaxOffset()
                clipPath(path) {
                    if (bd != null) {
                        translate(left = -pos[0], top = -pos[1]) {
                            drawKarthikWallpaper(bd, env.screenW, env.screenH, par, env.parallaxMax)
                        }
                        val rf = env.glassRefract
                        if (ringPath != null && rf > 0.01f) {
                            clipPath(ringPath) {
                                val k = 1f + 0.12f * rf
                                withTransform({ scale(k, k, Offset(w / 2f, h / 2f)) }) {
                                    translate(left = -pos[0], top = -pos[1]) {
                                        drawKarthikWallpaper(bd, env.screenW, env.screenH, par, env.parallaxMax)
                                    }
                                }
                            }
                        }
                    } else {
                        drawRect(Color.Black.copy(alpha = if (dark) 0.26f else 0.14f))
                        drawRect(Color.White.copy(alpha = if (dark) 0.10f else 0.22f))
                    }
                    if (press > 0.01f) drawRect(Color.White.copy(alpha = 0.10f * press))
                    if (frost > 0f) {
                        val panel = if (dark) Color(0xFF1C1C1E) else Color(0xFFF5F5F7)
                        drawRect(panel.copy(alpha = frost.coerceIn(0f, 0.95f)))
                    }
                    drawRect(sheen)
                    val tp = touch?.pos ?: Offset.Unspecified
                    val following = press > 0.02f && tp != Offset.Unspecified
                    val center = if (following) tp else Offset(w * (0.18f + 0.25f * par.x), h * 0.02f * (1f + par.y))
                    val a = ((0.24f + 0.36f * press) * hi).coerceIn(0f, 0.8f)
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(Color.White.copy(alpha = a), Color.Transparent),
                            center = center,
                            radius = maxOf(w, h) * 0.75f
                        )
                    )
                }
                drawPath(path, rim, style = rimStroke)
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
