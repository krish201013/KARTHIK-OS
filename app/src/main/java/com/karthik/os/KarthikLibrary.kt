package com.karthik.os

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

private class KarthikLibRow(val header: String?, val app: KarthikAppInfo?)

@Composable
fun KarthikLibraryPage(
    vm: KarthikHomeViewModel,
    badges: Map<String, Int>,
    onLaunch: (String, Rect) -> Unit,
    onMenu: (KarthikAppInfo, Rect) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var openCat by remember { mutableStateOf<KarthikCategory?>(null) }
    val visible = remember(vm.allApps, vm.prefs.hidden) { vm.allApps.filter { it.cmp !in vm.prefs.hidden } }
    BackHandler(enabled = openCat != null || query.isNotEmpty()) {
        if (openCat != null) openCat = null else query = ""
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(6.dp))
            KarthikSearchField(query, { query = it }, "App Library")
            Spacer(Modifier.height(14.dp))
            if (query.isBlank()) {
                KarthikLibraryCards(visible, badges, onLaunch, onMenu) { openCat = it }
            } else {
                val low = query.trim().lowercase()
                val hits = visible.filter { it.label.lowercase().contains(low) }
                val rows = ArrayList<KarthikLibRow>()
                var last = ""
                for (a in hits) {
                    val first = a.label.trim().take(1).uppercase()
                    val h = if (first.isNotEmpty() && first[0].isLetter()) first else "#"
                    if (h != last) {
                        rows.add(KarthikLibRow(h, null))
                        last = h
                    }
                    rows.add(KarthikLibRow(null, a))
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .karthikGlass(RoundedCornerShape(26.dp), elevation = 8.dp, frost = 0.18f)
                ) {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(rows, key = { it.app?.cmp ?: ("h_" + it.header) }) { r ->
                            val app = r.app
                            if (app == null) {
                                BasicText(
                                    r.header ?: "",
                                    modifier = Modifier.padding(start = 18.dp, top = 10.dp, bottom = 4.dp),
                                    style = karthikStyle(13, Color.White.copy(alpha = 0.7f), FontWeight.Bold)
                                )
                            } else {
                                KarthikLibListRow(app, badges[app.pkg] ?: 0, onLaunch, onMenu)
                            }
                        }
                    }
                }
            }
        }
        val cat = openCat
        if (cat != null) {
            val catApps = visible.filter { it.category == cat }
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.35f))
                        .pointerInput(Unit) { detectTapGestures { openCat = null } }
                )
                Column(
                    Modifier
                        .align(Alignment.Center)
                        .padding(18.dp)
                        .fillMaxWidth()
                        .karthikGlass(RoundedCornerShape(34.dp), elevation = 20.dp, frost = 0.28f)
                        .padding(16.dp)
                ) {
                    BasicText(
                        cat.title,
                        modifier = Modifier.fillMaxWidth(),
                        style = karthikStyle(22, vmEnvText(), FontWeight.SemiBold).copy(textAlign = TextAlign.Center)
                    )
                    Spacer(Modifier.height(12.dp))
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier.height(300.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(catApps, key = { it.cmp }) { app ->
                            KarthikLibIcon(app, 56.dp, true, badges[app.pkg] ?: 0, onLaunch, onMenu)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun vmEnvText(): Color = LocalKarthikEnv.current.panelText

@Composable
private fun KarthikLibraryCards(
    visible: List<KarthikAppInfo>,
    badges: Map<String, Int>,
    onLaunch: (String, Rect) -> Unit,
    onMenu: (KarthikAppInfo, Rect) -> Unit,
    onOpenCategory: (KarthikCategory) -> Unit
) {
    val groups = KarthikCategory.values().map { c -> c to visible.filter { it.category == c } }
        .filter { it.second.isNotEmpty() }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cardW = (maxWidth - 14.dp) / 2
        val icon = (cardW - 24.dp - 12.dp) / 2
        Column(
            Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            for (pair in groups.chunked(2)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    for ((cat, apps) in pair) {
                        Column(Modifier.width(cardW)) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .karthikGlass(RoundedCornerShape(28.dp), elevation = 8.dp)
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val slots: List<KarthikAppInfo?> = (0 until 4).map { apps.getOrNull(it) }
                                for (r in 0 until 2) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        for (c in 0 until 2) {
                                            val idx = r * 2 + c
                                            val a = slots[idx]
                                            if (idx == 3 && apps.size > 4) {
                                                KarthikCluster(apps.drop(3), icon) { onOpenCategory(cat) }
                                            } else if (a != null) {
                                                KarthikLibIcon(a, icon, false, badges[a.pkg] ?: 0, onLaunch, onMenu)
                                            } else {
                                                Spacer(Modifier.size(icon))
                                            }
                                        }
                                    }
                                }
                            }
                            BasicText(
                                cat.title,
                                modifier = Modifier.padding(start = 8.dp, top = 6.dp),
                                style = karthikStyle(12, Color.White, FontWeight.Medium, shadow = true)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun KarthikCluster(apps: List<KarthikAppInfo>, size: Dp, onTap: () -> Unit) {
    val touch = rememberKarthikTouch()
    val mini = size * 0.44f
    Column(
        Modifier
            .size(size)
            .squishy(touch, onTap = onTap),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        for (r in 0 until 2) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                for (c in 0 until 2) {
                    val a = apps.getOrNull(r * 2 + c)
                    if (a != null) KarthikAppIcon(a.cmp, mini, shadowDp = 0.dp) else Spacer(Modifier.size(mini))
                }
            }
        }
    }
}

@Composable
private fun KarthikLibIcon(
    app: KarthikAppInfo,
    size: Dp,
    showLabel: Boolean,
    badge: Int,
    onLaunch: (String, Rect) -> Unit,
    onMenu: (KarthikAppInfo, Rect) -> Unit
) {
    val touch = rememberKarthikTouch()
    val holder = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val env = LocalKarthikEnv.current
    Column(
        Modifier.squishy(
            touch,
            onLongPress = { onMenu(app, holder[0]?.boundsInRoot() ?: Rect.Zero) },
            onTap = { onLaunch(app.cmp, holder[0]?.boundsInRoot() ?: Rect.Zero) }
        ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.onGloballyPositioned { holder[0] = it }) {
            KarthikAppIcon(app.cmp, size)
            if (badge > 0) {
                KarthikBadge(badge, Modifier.align(Alignment.TopEnd))
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(4.dp))
            BasicText(
                app.label,
                modifier = Modifier.width(size + 10.dp),
                style = karthikStyle(11, env.panelText, FontWeight.Medium).copy(textAlign = TextAlign.Center),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun KarthikLibListRow(
    app: KarthikAppInfo,
    badge: Int,
    onLaunch: (String, Rect) -> Unit,
    onMenu: (KarthikAppInfo, Rect) -> Unit
) {
    val touch = rememberKarthikTouch()
    val holder = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Row(
        Modifier
            .fillMaxWidth()
            .squishy(
                touch, pressedScale = 0.97f,
                onLongPress = { onMenu(app, holder[0]?.boundsInRoot() ?: Rect.Zero) },
                onTap = { onLaunch(app.cmp, holder[0]?.boundsInRoot() ?: Rect.Zero) }
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.onGloballyPositioned { holder[0] = it }) { KarthikAppIcon(app.cmp, 40.dp) }
        Spacer(Modifier.width(14.dp))
        BasicText(
            app.label,
            modifier = Modifier.weight(1f),
            style = karthikStyle(17, Color.White),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (badge > 0) KarthikBadge(badge)
    }
}

// ------------------------------------------------------------------ Settings

@Composable
fun KarthikSettingsScreen(
    vm: KarthikHomeViewModel,
    lifecycle: Lifecycle,
    onClose: () -> Unit,
    onRequestWallpaperAccess: () -> Unit
) {
    val env = LocalKarthikEnv.current
    val ctx = LocalContext.current
    val prefs = vm.prefs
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
    val txt = env.panelText
    val sub = env.panelSub

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(if (env.dark) Color.Black.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.55f))
                .pointerInput(Unit) { detectTapGestures { } }
        )
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BasicText("Settings", modifier = Modifier.weight(1f), style = karthikStyle(32, txt, FontWeight.Bold))
                KarthikPill("Done", onClose)
            }

            KarthikCard {
                BasicText("Icon size", style = karthikStyle(16, txt, FontWeight.Medium))
                Slider(
                    value = prefs.iconScale,
                    onValueChange = { prefs.changeIconScale(it) },
                    valueRange = 0.8f..1.15f,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color(0xFF0A84FF))
                )
                BasicText("Grid", style = karthikStyle(16, txt, FontWeight.Medium))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KarthikChip("4 columns", prefs.columns == 4) { prefs.changeGrid(4, prefs.rows) }
                    KarthikChip("5 columns", prefs.columns == 5) { prefs.changeGrid(5, prefs.rows) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KarthikChip("5 rows", prefs.rows == 5) { prefs.changeGrid(prefs.columns, 5) }
                    KarthikChip("6 rows", prefs.rows == 6) { prefs.changeGrid(prefs.columns, 6) }
                }
            }

            KarthikCard {
                BasicText("Appearance", style = karthikStyle(16, txt, FontWeight.Medium))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KarthikChip("Auto", prefs.themeMode == 0) { prefs.changeThemeMode(0) }
                    KarthikChip("Light", prefs.themeMode == 1) { prefs.changeThemeMode(1) }
                    KarthikChip("Dark", prefs.themeMode == 2) { prefs.changeThemeMode(2) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        "Wallpaper parallax",
                        modifier = Modifier.weight(1f),
                        style = karthikStyle(16, txt, FontWeight.Medium)
                    )
                    Switch(
                        checked = prefs.parallax,
                        onCheckedChange = { prefs.changeParallax(it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF30D158))
                    )
                }
            }

            KarthikCard {
                KarthikActionRow(
                    "Notification badges",
                    if (listenerOn) "Access granted" else "Tap to grant access", txt, sub
                ) {
                    try {
                        ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (e: Exception) {
                        // settings page unavailable
                    }
                }
                KarthikActionRow(
                    "Wallpaper access",
                    if (vm.wallpaper != null) "Blurred glass uses your wallpaper" else "Allow for real backdrop blur",
                    txt, sub, onRequestWallpaperAccess
                )
                KarthikActionRow("Set as default launcher", "Open Home settings", txt, sub) {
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

            KarthikCard {
                KarthikActionRow(
                    "Hide or show apps",
                    "${prefs.hidden.size} hidden", txt, sub
                ) { showApps = !showApps }
                if (showApps) {
                    for (app in vm.allApps) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            KarthikAppIcon(app.cmp, 34.dp, shadowDp = 0.dp)
                            Spacer(Modifier.width(12.dp))
                            BasicText(
                                app.label,
                                modifier = Modifier.weight(1f),
                                style = karthikStyle(16, txt),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Switch(
                                checked = app.cmp !in prefs.hidden,
                                onCheckedChange = { vm.toggleHiddenApp(app.cmp) },
                                colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF30D158))
                            )
                        }
                    }
                }
            }

            KarthikCard {
                KarthikActionRow(
                    if (confirmReset) "Tap again to confirm" else "Reset Home Screen layout",
                    "Rebuilds pages, folders and dock", Color(0xFFFF453A), sub
                ) {
                    if (confirmReset) {
                        vm.resetLayout()
                        confirmReset = false
                        onClose()
                    } else {
                        confirmReset = true
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun KarthikCard(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .karthikGlass(RoundedCornerShape(26.dp), elevation = 6.dp, frost = 0.30f)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        content()
    }
}

@Composable
private fun KarthikPill(label: String, onTap: () -> Unit) {
    val touch = rememberKarthikTouch()
    Box(
        Modifier
            .karthikGlass(RoundedCornerShape(50), touch, elevation = 4.dp, frost = 0.3f)
            .squishy(touch, onTap = onTap)
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        BasicText(label, style = karthikStyle(16, LocalKarthikEnv.current.panelText, FontWeight.SemiBold))
    }
}

@Composable
private fun KarthikChip(label: String, selected: Boolean, onTap: () -> Unit) {
    val touch = rememberKarthikTouch()
    val env = LocalKarthikEnv.current
    Box(
        Modifier
            .squishy(touch, onTap = onTap)
            .background(
                if (selected) Color(0xFF0A84FF) else env.panelText.copy(alpha = 0.12f),
                RoundedCornerShape(50)
            )
            .padding(horizontal = 16.dp, vertical = 9.dp)
    ) {
        BasicText(
            label,
            style = karthikStyle(15, if (selected) Color.White else env.panelText, FontWeight.Medium)
        )
    }
}

@Composable
private fun KarthikActionRow(title: String, subtitle: String, titleColor: Color, subColor: Color, onTap: () -> Unit) {
    val touch = rememberKarthikTouch()
    Column(
        Modifier
            .fillMaxWidth()
            .squishy(touch, pressedScale = 0.98f, onTap = onTap)
            .padding(vertical = 4.dp)
    ) {
        BasicText(title, style = karthikStyle(16, titleColor, FontWeight.Medium))
        BasicText(subtitle, style = karthikStyle(13, subColor))
    }
}
