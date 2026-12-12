package com.karthik.os

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

class KarthikMenuItem(
    val label: String,
    val glyph: String,
    val destructive: Boolean,
    val action: () -> Unit
)

class KarthikMenuState(
    val anchor: Rect,
    val entries: List<KarthikMenuItem>,
    val preview: KarthikEntry?
)

/** Dimmed backdrop that also swallows every touch so nothing underneath reacts. */
@Composable
fun KarthikScrim(alpha: Float, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = alpha))
            .pointerInput(Unit) { detectTapGestures { onClick() } }
    )
}

@Composable
fun KarthikContextMenuOverlay(menu: KarthikMenuState, onDismiss: () -> Unit) {
    val env = LocalKarthikEnv.current
    val density = LocalDensity.current
    val view = LocalView.current
    val progress = remember(menu) { Animatable(0f) }
    LaunchedEffect(menu) {
        KarthikHaptics.light(view)
        progress.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium))
    }
    val menuW = with(density) { 232.dp.toPx() }
    val rowH = with(density) { 46.dp.toPx() }
    val menuH = rowH * menu.entries.size
    val gap = with(density) { 10.dp.toPx() }
    val margin = with(density) { 12.dp.toPx() }
    val a = menu.anchor
    val x = (a.center.x - menuW / 2f).coerceIn(margin, maxOf(margin, env.screenW - menuW - margin))
    val below = a.bottom + gap + menuH < env.screenH - margin * 2
    val y = if (below) a.bottom + gap else maxOf(margin * 2, a.top - gap - menuH)
    val originX = ((a.center.x - x) / menuW).coerceIn(0f, 1f)
    val origin = TransformOrigin(originX, if (below) 0f else 1f)

    Box(Modifier.fillMaxSize()) {
        KarthikScrim(0.3f, onDismiss)
        val prev = menu.preview
        if (prev != null && a.width > 0f) {
            val w = with(density) { a.width.toDp() }
            Box(
                Modifier
                    .offset { IntOffset(a.left.roundToInt(), a.top.roundToInt()) }
                    .graphicsLayer {
                        val s = 1f + 0.08f * progress.value
                        scaleX = s
                        scaleY = s
                    }
            ) {
                KarthikTile(prev, w)
            }
        }
        Column(
            Modifier
                .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .width(232.dp)
                .graphicsLayer {
                    val p = progress.value
                    scaleX = 0.4f + 0.6f * p
                    scaleY = 0.4f + 0.6f * p
                    alpha = p.coerceIn(0f, 1f)
                    transformOrigin = origin
                }
                .karthikGlass(RoundedCornerShape(22.dp), elevation = 18.dp, frost = 0.38f)
        ) {
            menu.entries.forEachIndexed { i, item ->
                KarthikMenuRow(item) {
                    onDismiss()
                    item.action()
                }
                if (i < menu.entries.size - 1) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(0.5.dp)
                            .background(env.panelText.copy(alpha = 0.14f))
                    )
                }
            }
        }
    }
}

@Composable
private fun KarthikMenuRow(item: KarthikMenuItem, onTap: () -> Unit) {
    val env = LocalKarthikEnv.current
    val touch = rememberKarthikTouch()
    val color = if (item.destructive) Color(0xFFFF453A) else env.panelText
    Row(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .squishy(touch, pressedScale = 0.97f, onTap = onTap)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        BasicText(item.label, style = karthikStyle(17, color))
        BasicText(item.glyph, style = karthikStyle(17, color))
    }
}

@Composable
fun KarthikFolderOverlay(
    folder: KarthikEntry,
    origin: Rect,
    vm: KarthikHomeViewModel,
    badges: Map<String, Int>,
    onClose: () -> Unit,
    onLaunch: (String, Rect) -> Unit
) {
    val env = LocalKarthikEnv.current
    val density = LocalDensity.current
    val progress = remember(folder.id) { Animatable(0f) }
    LaunchedEffect(folder.id) {
        progress.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow))
    }
    val panelBounds = remember { arrayOf(Rect.Zero) }
    val iconSize = 58.dp
    val dx = origin.center.x - env.screenW / 2f
    val dy = origin.center.y - env.screenH / 2f
    val many = folder.children.size > 12

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        KarthikScrim(0.35f, onClose)
        Column(
            Modifier
                .padding(horizontal = 22.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    val p = progress.value
                    val s = 0.2f + 0.8f * p
                    scaleX = s
                    scaleY = s
                    translationX = dx * (1f - p)
                    translationY = dy * (1f - p)
                    alpha = p.coerceIn(0f, 1f)
                }
                .onGloballyPositioned { panelBounds[0] = it.boundsInRoot() }
                .karthikGlass(RoundedCornerShape(36.dp), elevation = 20.dp, frost = 0.30f)
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BasicTextField(
                value = folder.title,
                onValueChange = { vm.renameFolder(folder.id, it) },
                singleLine = true,
                textStyle = karthikStyle(22, env.panelText, FontWeight.SemiBold).copy(textAlign = TextAlign.Center),
                cursorBrush = SolidColor(env.panelText),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(14.dp))
            val body = Modifier.fillMaxWidth().then(
                if (many) Modifier.height(340.dp).verticalScroll(rememberScrollState()) else Modifier
            )
            Column(body, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val rowsList = folder.children.chunked(3)
                for (row in rowsList) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        for (child in row) {
                            KarthikFolderItem(
                                child = child,
                                label = vm.appMap[child.cmp]?.label ?: child.title,
                                iconSize = iconSize,
                                badge = badges[vm.appMap[child.cmp]?.pkg ?: ""] ?: 0,
                                panelBounds = panelBounds,
                                onTap = { rect -> onLaunch(child.cmp, rect) },
                                onDraggedOut = {
                                    vm.moveOutOfFolder(folder.id, child.id)
                                    onClose()
                                }
                            )
                        }
                        for (k in row.size until 3) Spacer(Modifier.width(76.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun KarthikFolderItem(
    child: KarthikEntry,
    label: String,
    iconSize: androidx.compose.ui.unit.Dp,
    badge: Int,
    panelBounds: Array<Rect>,
    onTap: (Rect) -> Unit,
    onDraggedOut: () -> Unit
) {
    val env = LocalKarthikEnv.current
    val view = LocalView.current
    val touch = rememberKarthikTouch()
    val holder = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var dragging by remember { mutableStateOf(false) }
    var drag by remember { mutableStateOf(Offset.Zero) }
    Column(
        Modifier
            .width(76.dp)
            .zIndex(if (dragging) 10f else 0f)
            .graphicsLayer {
                translationX = drag.x
                translationY = drag.y
                val s = if (dragging) 1.15f else 1f
                scaleX = s
                scaleY = s
            }
            .squishy(touch, onTap = { onTap(holder[0]?.boundsInRoot() ?: Rect.Zero) })
            .pointerInput(child.id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        dragging = true
                        KarthikHaptics.heavy(view)
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        drag += amount
                    },
                    onDragEnd = {
                        val b = holder[0]?.boundsInRoot()
                        val outside = b != null && !panelBounds[0].contains(b.center + drag)
                        dragging = false
                        if (outside) {
                            KarthikHaptics.snap(view)
                            onDraggedOut()
                        }
                        drag = Offset.Zero
                    },
                    onDragCancel = {
                        dragging = false
                        drag = Offset.Zero
                    }
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.onGloballyPositioned { holder[0] = it }) {
            KarthikAppIcon(child.cmp, iconSize)
            if (badge > 0) {
                KarthikBadge(badge, Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-6).dp))
            }
        }
        Spacer(Modifier.height(5.dp))
        BasicText(
            label,
            modifier = Modifier.width(72.dp),
            style = karthikStyle(11, env.panelText, FontWeight.Medium).copy(textAlign = TextAlign.Center),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun KarthikSpotlightOverlay(
    vm: KarthikHomeViewModel,
    badges: Map<String, Int>,
    onClose: () -> Unit,
    onLaunch: (String, Rect) -> Unit
) {
    val env = LocalKarthikEnv.current
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium))
        try {
            focus.requestFocus()
        } catch (e: Exception) {
            // focus target not attached yet
        }
    }
    val visible = vm.allApps.filter { it.cmp !in vm.prefs.hidden }
    val q = query.trim()
    val matches = if (q.isEmpty()) {
        val used = (vm.dock + vm.home).filter { it.kind == KarthikKind.APP }.mapNotNull { vm.appMap[it.cmp] }
        used.take(8)
    } else {
        val low = q.lowercase()
        visible.filter { it.label.lowercase().startsWith(low) } +
            visible.filter { !it.label.lowercase().startsWith(low) && it.label.lowercase().contains(low) }
    }
    Box(Modifier.fillMaxSize()) {
        KarthikScrim(0.4f, onClose)
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
                .navigationBarsPadding()
                .padding(16.dp)
                .graphicsLayer {
                    alpha = progress.value.coerceIn(0f, 1f)
                    translationY = -40f * (1f - progress.value)
                }
        ) {
            KarthikSearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Search",
                focusRequester = focus,
                onSubmit = {
                    if (q.isNotEmpty()) {
                        if (matches.isNotEmpty()) onLaunch(matches[0].cmp, Rect.Zero) else vm.webSearch(q)
                        onClose()
                    }
                }
            )
            Spacer(Modifier.height(12.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .karthikGlass(RoundedCornerShape(26.dp), elevation = 12.dp, frost = 0.30f)
                    .padding(vertical = 6.dp)
            ) {
                BasicText(
                    if (q.isEmpty()) "Suggestions" else "Apps",
                    modifier = Modifier.padding(start = 18.dp, top = 10.dp, bottom = 6.dp),
                    style = karthikStyle(13, env.panelSub, FontWeight.SemiBold)
                )
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    items(matches, key = { it.cmp }) { app ->
                        KarthikResultRow(app, badges[app.pkg] ?: 0) { rect ->
                            onClose()
                            onLaunch(app.cmp, rect)
                        }
                    }
                    if (q.isNotEmpty()) {
                        item {
                            KarthikWebRow(q) {
                                onClose()
                                vm.webSearch(q)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KarthikResultRow(app: KarthikAppInfo, badge: Int, onTap: (Rect) -> Unit) {
    val env = LocalKarthikEnv.current
    val touch = rememberKarthikTouch()
    val holder = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Row(
        Modifier
            .fillMaxWidth()
            .squishy(touch, pressedScale = 0.97f, onTap = { onTap(holder[0]?.boundsInRoot() ?: Rect.Zero) })
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.onGloballyPositioned { holder[0] = it }) {
            KarthikAppIcon(app.cmp, 40.dp)
        }
        Spacer(Modifier.width(14.dp))
        BasicText(app.label, modifier = Modifier.weight(1f), style = karthikStyle(17, env.panelText), maxLines = 1,
            overflow = TextOverflow.Ellipsis)
        if (badge > 0) KarthikBadge(badge)
    }
}

@Composable
private fun KarthikWebRow(query: String, onTap: () -> Unit) {
    val env = LocalKarthikEnv.current
    val touch = rememberKarthikTouch()
    Row(
        Modifier
            .fillMaxWidth()
            .squishy(touch, pressedScale = 0.97f, onTap = onTap)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(40.dp).background(Color(0xFF0A84FF), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            BasicText("G", style = karthikStyle(20, Color.White, FontWeight.Bold))
        }
        Spacer(Modifier.width(14.dp))
        BasicText(
            "Search web for \u201C$query\u201D",
            modifier = Modifier.weight(1f),
            style = karthikStyle(17, env.panelText),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun KarthikWidgetPickerOverlay(widgets: KarthikWidgetController, onClose: () -> Unit) {
    val env = LocalKarthikEnv.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val providers = remember { widgets.providers().sortedBy { it.loadLabel(ctx.packageManager).lowercase() } }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow))
    }
    Box(Modifier.fillMaxSize()) {
        KarthikScrim(0.45f, onClose)
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.7f)
                .graphicsLayer { translationY = size.height * (1f - progress.value) }
                .karthikGlass(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp), elevation = 20.dp, frost = 0.34f)
                .navigationBarsPadding()
                .padding(top = 16.dp)
        ) {
            BasicText(
                "Add Widget",
                modifier = Modifier.padding(start = 22.dp, bottom = 10.dp),
                style = karthikStyle(22, env.panelText, FontWeight.Bold)
            )
            if (providers.isEmpty()) {
                BasicText(
                    "No widgets available.",
                    modifier = Modifier.padding(22.dp),
                    style = karthikStyle(16, env.panelSub)
                )
            }
            LazyColumn(Modifier.fillMaxWidth()) {
                items(providers, key = { it.provider.flattenToString() }) { info ->
                    val touch = rememberKarthikTouch()
                    val title = remember(info) { info.loadLabel(ctx.packageManager) }
                    val sub = remember(info) {
                        try {
                            ctx.packageManager.getApplicationLabel(
                                ctx.packageManager.getApplicationInfo(info.provider.packageName, 0)
                            ).toString()
                        } catch (e: Exception) {
                            info.provider.packageName
                        }
                    }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .squishy(touch, pressedScale = 0.97f, onTap = {
                                onClose()
                                widgets.begin(info)
                            })
                            .padding(horizontal = 22.dp, vertical = 12.dp)
                    ) {
                        BasicText(title, style = karthikStyle(17, env.panelText, FontWeight.Medium))
                        BasicText(sub, style = karthikStyle(13, env.panelSub))
                    }
                }
            }
        }
    }
}
