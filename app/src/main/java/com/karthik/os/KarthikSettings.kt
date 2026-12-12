package com.karthik.os

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.util.Locale

private val KarthikTabs = listOf("Glass", "Motion", "Layout", "Look", "Gestures", "System")

/**
 * The whole settings surface. Used by the standalone "Karthik Settings" app and by the in-launcher
 * overlay, so both control exactly the same preferences.
 */
@Composable
fun KarthikSettingsContent(
    prefs: KarthikPrefs,
    apps: List<KarthikAppInfo>,
    lifecycle: Lifecycle,
    wallpaperOk: Boolean,
    onBack: (() -> Unit)?,
    onRequestWallpaperAccess: () -> Unit,
    onResetLayout: () -> Unit,
    onToggleHidden: (String) -> Unit
) {
    var tab by remember { mutableStateOf(0) }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicText(
                    "Settings",
                    modifier = Modifier.weight(1f),
                    style = karthikStyle(32, Color.White, FontWeight.Bold, shadow = true)
                )
                if (onBack != null) KarthikPill("Done", onBack)
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KarthikTabs.forEachIndexed { i, name ->
                    KarthikChip(name, tab == i) { tab = i }
                }
            }
            Spacer(Modifier.height(12.dp))
            KarthikPreviewCard(apps)
            Spacer(Modifier.height(12.dp))
            Crossfade(targetState = tab, label = "tab", modifier = Modifier.weight(1f)) { t ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    when (t) {
                        0 -> KarthikGlassTab(prefs)
                        1 -> KarthikMotionTab(prefs)
                        2 -> KarthikLayoutTab(prefs)
                        3 -> KarthikLookTab(prefs)
                        4 -> KarthikGestureTab(prefs)
                        else -> KarthikSystemTab(prefs, apps, lifecycle, wallpaperOk, onRequestWallpaperAccess, onResetLayout, onToggleHidden)
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

/** Live sample so every slider's effect is visible right where you change it. */
@Composable
private fun KarthikPreviewCard(apps: List<KarthikAppInfo>) {
    val touch = rememberKarthikTouch()
    Row(
        Modifier
            .fillMaxWidth()
            .karthikGlass(kRound(28.dp), touch, elevation = 10.dp)
            .squishy(touch)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        for (i in 0 until 4) {
            val a = apps.getOrNull(i)
            if (a != null) {
                KarthikAppIcon(a.cmp, 52.dp)
            } else {
                Box(Modifier.size(52.dp).background(KarthikAccents[i], KarthikSquircle))
            }
        }
        BasicText("Touch me", style = karthikStyle(15, Color.White, FontWeight.SemiBold))
    }
}

@Composable
private fun KarthikGlassTab(p: KarthikPrefs) {
    KarthikCard("Glass material") {
        SliderRow(p, "Blur strength", "glassBlur", 1f, 8f) { "%.0f".format(it) }
        SliderRow(p, "Tint darkness", "glassTint", 0f, 1f)
        SliderRow(p, "Frost / whiteness", "glassFrost", 0f, 1f)
        SliderRow(p, "Colour saturation", "glassSat", 1f, 2.4f)
    }
    KarthikCard("Light and edges") {
        SliderRow(p, "Specular highlight", "glassHighlight", 0f, 2f)
        SliderRow(p, "Rim light", "glassBorder", 0f, 2f)
        SliderRow(p, "Edge refraction (lens)", "glassRefract", 0f, 2f)
        SliderRow(p, "Drop shadow", "glassShadow", 0f, 2f)
        SliderRow(p, "Corner roundness", "glassRadius", 0.4f, 1.6f)
    }
}

@Composable
private fun KarthikMotionTab(p: KarthikPrefs) {
    KarthikCard("Spring physics") {
        SliderRow(p, "Animation speed", "animSpeed", 0.4f, 2.2f)
        SliderRow(p, "Bounciness", "bounce", 0.5f, 2f)
        SliderRow(p, "Squish when pressed", "squish", 0f, 2.5f)
        SliderRow(p, "Drag tilt and stretch", "tilt", 0f, 2.5f)
    }
    KarthikCard("Pages") {
        SliderRow(p, "Page tilt (3D)", "pageTilt", 0f, 2f)
        SliderRow(p, "Icon wave while swiping", "wave", 0f, 2f)
        ToggleRow(p, "Icons pop in", "appear")
        ToggleRow(p, "Zoom-open app animation", "launchAnim")
    }
    KarthikCard("Feel") {
        SliderRow(p, "Jiggle intensity", "jiggle", 0f, 2f)
        ToggleRow(p, "Haptic feedback", "haptics")
        ToggleRow(p, "Gyro parallax", "parallax")
        SliderRow(p, "Wallpaper parallax", "parallaxStrength", 0f, 2f)
        SliderRow(p, "Icon depth parallax", "depth", 0f, 2f)
    }
}

@Composable
private fun KarthikLayoutTab(p: KarthikPrefs) {
    KarthikCard("Grid") {
        ChipRow(p, "Columns", "columns", listOf("4" to 4f, "5" to 5f, "6" to 6f))
        ChipRow(p, "Rows", "rows", listOf("5" to 5f, "6" to 6f, "7" to 7f))
        SliderRow(p, "Icon size", "iconScale", 0.7f, 1.2f)
        ChipRow(p, "Icon shape", "iconShape", listOf("Circle" to 0f, "Squircle" to 1f, "Rounded" to 2f))
    }
    KarthikCard("Labels and chrome") {
        ToggleRow(p, "Show app names", "labels")
        SliderRow(p, "Name size", "labelSize", 9f, 14f) { "%.0f".format(it) }
        ToggleRow(p, "Show dock", "showDock")
        ToggleRow(p, "Show page dots", "showDots")
        ChipRow(p, "Notification badge", "badgeStyle", listOf("Count" to 0f, "Dot" to 1f))
        ToggleRow(p, "Lock layout", "lockLayout")
    }
}

@Composable
private fun KarthikLookTab(p: KarthikPrefs) {
    KarthikCard("Theme") {
        ChipRow(p, "Appearance", "themeMode", listOf("Auto" to 0f, "Light" to 1f, "Dark" to 2f))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText("Accent", style = karthikStyle(16, Color.White, FontWeight.Medium))
            KarthikAccents.forEachIndexed { i, c ->
                val sel = p.num("accent").toInt() == i
                Box(
                    Modifier
                        .size(if (sel) 34.dp else 28.dp)
                        .background(c, CircleShape)
                        .pointerInput(i) { detectTapGestures { p.put("accent", i.toFloat()) } }
                )
            }
        }
    }
    KarthikCard("Wallpaper") {
        SliderRow(p, "Wallpaper dim", "wallDim", 0f, 0.6f)
        ToggleRow(p, "Blur home when menus open", "overlayBlur")
    }
}

@Composable
private fun KarthikGestureTab(p: KarthikPrefs) {
    KarthikCard("Gestures") {
        ChipRow(p, "Swipe down on home", "swipeDown", listOf("Search" to 0f, "Notifications" to 1f, "Nothing" to 2f))
        ToggleRow(p, "Swipe up on dock opens App Library", "swipeUpDock")
    }
}

@Composable
private fun KarthikSystemTab(
    p: KarthikPrefs,
    apps: List<KarthikAppInfo>,
    lifecycle: Lifecycle,
    wallpaperOk: Boolean,
    onRequestWallpaperAccess: () -> Unit,
    onResetLayout: () -> Unit,
    onToggleHidden: (String) -> Unit
) {
    val ctx = LocalContext.current
    var listenerOn by remember { mutableStateOf(false) }
    var showApps by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                listenerOn = try {
                    NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
                } catch (e: Exception) {
                    false
                }
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    KarthikCard("Access") {
        ActionRow("Notification badges", if (listenerOn) "Access granted" else "Tap to grant access", Color.White) {
            try {
                ctx.startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e: Exception) {
                // settings page unavailable
            }
        }
        ActionRow(
            "Wallpaper access",
            if (wallpaperOk) "Granted: glass blurs your wallpaper" else "Allow for real backdrop blur",
            Color.White, onRequestWallpaperAccess
        )
        ActionRow("Set as default launcher", "Open Home settings", Color.White) {
            try {
                ctx.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                try {
                    ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e2: Exception) {
                    // nothing to open
                }
            }
        }
    }
    KarthikCard("Apps") {
        ActionRow("Hide or show apps", "${p.hidden.size} hidden", Color.White) { showApps = !showApps }
        if (showApps) {
            for (app in apps) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    KarthikAppIcon(app.cmp, 34.dp)
                    Spacer(Modifier.width(12.dp))
                    BasicText(
                        app.label,
                        modifier = Modifier.weight(1f),
                        style = karthikStyle(16, Color.White),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Switch(
                        checked = app.cmp !in p.hidden,
                        onCheckedChange = { onToggleHidden(app.cmp) },
                        colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF30D158))
                    )
                }
            }
        }
    }
    KarthikCard("Reset") {
        ActionRow(
            if (confirmReset) "Tap again to confirm" else "Reset Home Screen layout",
            "Rebuilds pages, folders and dock", Color(0xFFFF453A)
        ) {
            if (confirmReset) {
                onResetLayout()
                confirmReset = false
            } else {
                confirmReset = true
            }
        }
        ActionRow("Reset all settings", "Back to factory glass and physics", Color(0xFFFF453A)) {
            p.resetSettings()
        }
    }
    KarthikCard("About") {
        BasicText("Karthik OS 2.0", style = karthikStyle(16, Color.White, FontWeight.SemiBold))
        BasicText(
            "Made by Karthik. Cached glass backdrop, spring physics, 100% local.",
            style = karthikStyle(13, Color.White.copy(alpha = 0.7f))
        )
    }
}

// ------------------------------------------------------------------ building blocks

@Composable
private fun KarthikCard(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().karthikGlass(kRound(26.dp), elevation = 6.dp, frost = 0.10f).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        BasicText(
            title.uppercase(Locale.getDefault()),
            style = karthikStyle(12, Color.White.copy(alpha = 0.65f), FontWeight.Bold)
        )
        content()
    }
}

@Composable
private fun SliderRow(
    p: KarthikPrefs,
    label: String,
    key: String,
    min: Float,
    max: Float,
    fmt: (Float) -> String = { "%.2f".format(it) }
) {
    val v = p.num(key).coerceIn(min, max)
    Column {
        Row(Modifier.fillMaxWidth()) {
            BasicText(label, modifier = Modifier.weight(1f), style = karthikStyle(16, Color.White, FontWeight.Medium))
            BasicText(fmt(v), style = karthikStyle(15, Color.White.copy(alpha = 0.7f)))
        }
        Slider(
            value = v,
            onValueChange = { p.put(key, it) },
            valueRange = min..max,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = LocalKarthikEnv.current.accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.25f)
            )
        )
    }
}

@Composable
private fun ToggleRow(p: KarthikPrefs, label: String, key: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BasicText(label, modifier = Modifier.weight(1f), style = karthikStyle(16, Color.White, FontWeight.Medium))
        Switch(
            checked = p.on(key),
            onCheckedChange = { p.putBool(key, it) },
            colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF30D158))
        )
    }
}

@Composable
private fun ChipRow(p: KarthikPrefs, label: String, key: String, options: List<Pair<String, Float>>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(label, style = karthikStyle(16, Color.White, FontWeight.Medium))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((name, value) in options) {
                KarthikChip(name, p.num(key) == value) { p.put(key, value) }
            }
        }
    }
}

@Composable
private fun ActionRow(title: String, subtitle: String, titleColor: Color, onTap: () -> Unit) {
    val touch = rememberKarthikTouch()
    Column(
        Modifier
            .fillMaxWidth()
            .squishy(touch, pressedScale = 0.98f, onTap = onTap)
            .padding(vertical = 4.dp)
    ) {
        BasicText(title, style = karthikStyle(16, titleColor, FontWeight.Medium))
        BasicText(subtitle, style = karthikStyle(13, Color.White.copy(alpha = 0.65f)))
    }
}

@Composable
internal fun KarthikPill(label: String, onTap: () -> Unit) {
    val touch = rememberKarthikTouch()
    Box(
        Modifier
            .karthikGlass(RoundedCornerShape(50), touch, elevation = 4.dp)
            .squishy(touch, onTap = onTap)
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        BasicText(label, style = karthikStyle(16, Color.White, FontWeight.SemiBold))
    }
}

@Composable
internal fun KarthikChip(label: String, selected: Boolean, onTap: () -> Unit) {
    val touch = rememberKarthikTouch()
    val env = LocalKarthikEnv.current
    Box(
        Modifier
            .squishy(touch, onTap = onTap)
            .background(if (selected) env.accent else Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
            .padding(horizontal = 16.dp, vertical = 9.dp)
    ) {
        BasicText(label, style = karthikStyle(15, Color.White, FontWeight.Medium))
    }
}
