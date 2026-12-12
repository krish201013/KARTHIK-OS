package com.karthik.os

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The standalone "Karthik Settings" app: same preferences as the launcher, with a live glass preview. */
class KarthikSettingsActivity : ComponentActivity() {

    private lateinit var prefs: KarthikPrefs
    private var wallpaperTick by mutableStateOf(0)

    private val wallpaperPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            wallpaperTick += 1
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        prefs = KarthikPrefs(this)
        KarthikIcons.shape = prefs.num("iconShape").toInt()

        setContent {
            val env = remember { KarthikEnv() }
            val dark = when (prefs.themeMode) {
                1 -> false
                2 -> true
                else -> isSystemInDarkTheme()
            }
            val density = LocalDensity.current
            var apps by remember { mutableStateOf<List<KarthikAppInfo>>(emptyList()) }
            var wp by remember { mutableStateOf<KarthikWallpaperData?>(null) }
            var wallpaperOk by remember { mutableStateOf(false) }

            LaunchedEffect(Unit) {
                apps = withContext(Dispatchers.IO) { KarthikAppLoader.load(this@KarthikSettingsActivity) }
                KarthikIcons.bump()
            }
            LaunchedEffect(wallpaperTick) {
                val real = withContext(Dispatchers.IO) { KarthikWallpaperLoader.load(this@KarthikSettingsActivity) }
                wallpaperOk = real != null
                wp = real ?: withContext(Dispatchers.IO) { KarthikWallpaperLoader.generated() }
            }
            LaunchedEffect(prefs.num("iconShape")) {
                withContext(Dispatchers.IO) { KarthikIcons.rebake(prefs.num("iconShape").toInt()) }
                KarthikIcons.bump()
            }
            val drift = rememberInfiniteTransition(label = "drift")
            val tState = drift.animateFloat(
                0f, 1f, infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Reverse), label = "t"
            )
            SideEffect {
                karthikApplyEnv(env, prefs, dark, wp, density)
                env.parallaxMax = 26f
                env.parallaxOffset = { Offset((tState.value - 0.5f) * 2f, 0f) }
                KarthikPhysics.apply(prefs)
            }
            LaunchedEffect(
                wp, dark, prefs.num("glassBlur"), prefs.num("glassSat"),
                prefs.num("glassTint"), prefs.num("glassFrost")
            ) {
                env.backdrop = withContext(Dispatchers.Default) { karthikBuildBackdrop(wp, prefs, dark) }
            }

            CompositionLocalProvider(LocalKarthikEnv provides env) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .onSizeChanged {
                            env.screenW = it.width.toFloat()
                            env.screenH = it.height.toFloat()
                        }
                        .drawBehind {
                            val w = wp
                            if (w != null) {
                                // slow drifting wallpaper so the glass visibly refracts moving colour
                                drawKarthikWallpaper(w.sharp, size.width, size.height, env.parallaxOffset(), env.parallaxMax)
                            }
                        }
                ) {
                    KarthikSettingsContent(
                        prefs = prefs,
                        apps = apps,
                        lifecycle = lifecycle,
                        wallpaperOk = wallpaperOk,
                        onBack = { finish() },
                        onRequestWallpaperAccess = {
                            val perm = if (Build.VERSION.SDK_INT >= 33) {
                                Manifest.permission.READ_MEDIA_IMAGES
                            } else {
                                Manifest.permission.READ_EXTERNAL_STORAGE
                            }
                            wallpaperPermission.launch(perm)
                        },
                        onResetLayout = { prefs.put("resetRequested", 1f); prefs.flush() },
                        onToggleHidden = { prefs.toggleHidden(it) }
                    )
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        prefs.flush()
    }
}
