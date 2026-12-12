package com.karthik.os

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Screen geometry shared between layout and the drag gesture (plain fields, no recomposition). */
@Stable
class KarthikGeo {
    var grid: Rect = Rect.Zero
    var dock: Rect = Rect.Zero
    var cols = 4
    var rows = 6
    var homePages = 1
    var iconDp: Dp = 60.dp
}

class KarthikDropLoc(val inDock: Boolean, val index: Int, val center: Boolean)

private fun KarthikGeo.locate(p: Offset, page: Int, cap: Int): KarthikDropLoc? {
    if (dock.width > 0f && dock.contains(p)) {
        val sw = dock.width / 4f
        val slot = ((p.x - dock.left) / sw).toInt().coerceIn(0, 3)
        val cx = dock.left + sw * (slot + 0.5f)
        return KarthikDropLoc(true, slot, abs(p.x - cx) < sw * 0.28f)
    }
    if (page < 1 || page > homePages) return null
    if (grid.width > 0f && grid.contains(p)) {
        val cw = grid.width / cols
        val ch = grid.height / rows
        val col = ((p.x - grid.left) / cw).toInt().coerceIn(0, cols - 1)
        val row = ((p.y - grid.top) / ch).toInt().coerceIn(0, rows - 1)
        val cx = grid.left + cw * (col + 0.5f)
        val cy = grid.top + ch * (row + 0.5f)
        val idx = (page - 1) * cap + row * cols + col
        return KarthikDropLoc(false, idx, abs(p.x - cx) < cw * 0.3f && abs(p.y - cy) < ch * 0.3f)
    }
    return null
}

/** Finds the entry under [p] and returns it with its cell centre, for starting a drag. */
private fun KarthikGeo.hitEntry(
    p: Offset,
    page: Int,
    cap: Int,
    home: List<KarthikEntry>,
    dockList: List<KarthikEntry>
): Pair<KarthikEntry, Offset>? {
    if (dock.width > 0f && dock.contains(p)) {
        val sw = dock.width / 4f
        val slot = ((p.x - dock.left) / sw).toInt().coerceIn(0, 3)
        val e = dockList.getOrNull(slot) ?: return null
        return Pair(e, Offset(dock.left + sw * (slot + 0.5f), dock.center.y))
    }
    if (page < 1 || page > homePages) return null
    if (grid.width > 0f && grid.contains(p)) {
        val cw = grid.width / cols
        val ch = grid.height / rows
        val col = ((p.x - grid.left) / cw).toInt().coerceIn(0, cols - 1)
        val row = ((p.y - grid.top) / ch).toInt().coerceIn(0, rows - 1)
        val e = home.getOrNull((page - 1) * cap + row * cols + col) ?: return null
        return Pair(e, Offset(grid.left + cw * (col + 0.5f), grid.top + ch * (row + 0.5f)))
    }
    return null
}

private fun finishDrag(vm: KarthikHomeViewModel) {
    val d = vm.drag
    val id = d.id
    val ft = d.folderTarget
    d.id = null
    d.folderTarget = null
    if (id != null) {
        if (ft != null) vm.dropOnTarget(id, ft)
        vm.commit()
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun KarthikHomeScreen(
    vm: KarthikHomeViewModel,
    widgets: KarthikWidgetController,
    parallax: KarthikParallax,
    lifecycle: Lifecycle,
    onRequestWallpaperAccess: () -> Unit
) {
    val prefs = vm.prefs
    val env = remember { KarthikEnv().also { e -> e.parallaxOffset = { parallax.offset } } }
    val dark = when (prefs.themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val density = LocalDensity.current
    SideEffect {
        karthikApplyEnv(env, prefs, dark, vm.wallpaper, density)
        KarthikPhysics.apply(prefs)
    }
    LaunchedEffect(
        vm.wallpaper, dark, prefs.num("glassBlur"), prefs.num("glassSat"),
        prefs.num("glassTint"), prefs.num("glassFrost")
    ) {
        env.backdrop = withContext(Dispatchers.Default) { karthikBuildBackdrop(vm.wallpaper, prefs, dark) }
    }
    LaunchedEffect(prefs.num("iconShape")) { vm.rebakeIcons(prefs.num("iconShape").toInt()) }
    val ctx = LocalContext.current
    val view = LocalView.current
    SideEffect {
        val act = ctx.findActivity()
        if (act != null) {
            val c = WindowCompat.getInsetsController(act.window, view)
            val lightBars = !dark && (vm.wallpaper?.luma ?: 0f) > 0.62f
            c.isAppearanceLightStatusBars = lightBars
            c.isAppearanceLightNavigationBars = lightBars
        }
    }
    LaunchedEffect(prefs.parallax) { parallax.changeEnabled(prefs.parallax) }

    CompositionLocalProvider(LocalKarthikEnv provides env) {
        KarthikHomeBody(vm, widgets, lifecycle, onRequestWallpaperAccess)
    }
}

@Composable
internal fun KarthikWallpaperLayer() {
    val env = LocalKarthikEnv.current
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val wp = env.wallpaper
                if (wp != null) {
                    drawKarthikWallpaper(wp.sharp, size.width, size.height, env.parallaxOffset(), env.parallaxMax)
                }
                drawRect(Color.Black.copy(alpha = (env.wallDim + (if (env.dark) 0.08f else 0f)).coerceIn(0f, 0.8f)))
            }
    )
}

@Composable
private fun KarthikHomeBody(
    vm: KarthikHomeViewModel,
    widgets: KarthikWidgetController,
    lifecycle: Lifecycle,
    onRequestWallpaperAccess: () -> Unit
) {
    val env = LocalKarthikEnv.current
    val prefs = vm.prefs
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val cols = prefs.columns
    val rows = prefs.rows
    val cap = cols * rows
    val homePages = maxOf(1, (vm.home.size + cap - 1) / cap) + (if (vm.jiggle) 1 else 0)
    val pageCount = homePages + 2
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { pageCount })
    val geo = remember { KarthikGeo() }
    geo.cols = cols
    geo.rows = rows
    geo.homePages = homePages
    var menu by remember { mutableStateOf<KarthikMenuState?>(null) }
    val badges by KarthikBadges.counts.collectAsState()
    val drag = vm.drag

    val jiggleValue: State<Float> = if (vm.jiggle) {
        rememberInfiniteTransition(label = "jiggle").animateFloat(
            initialValue = -1.7f,
            targetValue = 1.7f,
            animationSpec = infiniteRepeatable(tween(115, easing = LinearEasing), RepeatMode.Reverse),
            label = "jig"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }
    val jiggleAngle: () -> Float = { jiggleValue.value }

    val homeSignal = vm.homeSignal
    LaunchedEffect(homeSignal) {
        if (homeSignal > 0) {
            menu = null
            pagerState.animateScrollToPage(1)
        }
    }

    val overlayOpen = vm.openFolderId != null || menu != null || vm.showSpotlight ||
        vm.showSettings || vm.showWidgetPicker
    BackHandler(enabled = true) {
        when {
            menu != null -> menu = null
            vm.showWidgetPicker -> vm.showWidgetPicker = false
            vm.showSettings -> vm.showSettings = false
            vm.showSpotlight -> vm.showSpotlight = false
            vm.openFolderId != null -> vm.openFolderId = null
            vm.jiggle -> vm.exitJiggle()
            pagerState.currentPage != 1 -> scope.launch { pagerState.animateScrollToPage(1) }
            else -> Unit
        }
    }

    val launchState = animateFloatAsState(
        if (vm.launching) 1f else 0f,
        kSpring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
        label = "launch"
    )
    LaunchedEffect(vm.launching) {
        if (vm.launching) {
            delay(1500)
            if (lifecycle.currentState == Lifecycle.State.RESUMED) vm.launching = false
        }
    }
    val blurDp by animateDpAsState(
        if (overlayOpen && prefs.on("overlayBlur")) 18.dp else 0.dp,
        kSpring(stiffness = Spring.StiffnessMediumLow),
        label = "blur"
    )

    // ---- drag evaluation loop (runs only while an icon is being dragged)
    LaunchedEffect(drag.id) {
        if (drag.id == null) return@LaunchedEffect
        var lastKey = Int.MIN_VALUE
        var since = 0L
        var edgeSince = 0L
        val edge = with(density) { 44.dp.toPx() }
        while (drag.id != null) {
            delay(30)
            val id = drag.id ?: break
            val now = System.currentTimeMillis()
            val f = drag.finger
            val dir = if (f.x < edge) -1 else if (f.x > env.screenW - edge) 1 else 0
            if (dir != 0) {
                if (edgeSince == 0L) edgeSince = now
                if (now - edgeSince > 550L) {
                    val target = pagerState.currentPage + dir
                    if (target in 1..geo.homePages) {
                        pagerState.animateScrollToPage(target)
                        lastKey = Int.MIN_VALUE
                    }
                    edgeSince = System.currentTimeMillis() + 500L
                }
            } else {
                edgeSince = 0L
            }
            val loc = geo.locate(f, pagerState.currentPage, cap)
            if (loc == null) {
                drag.folderTarget = null
                lastKey = Int.MIN_VALUE
                continue
            }
            val key = (if (loc.inDock) 100000 else 0) + loc.index
            if (key != lastKey) {
                lastKey = key
                since = now
                drag.folderTarget = null
            }
            val held = now - since
            val occupant = vm.entryAt(loc.inDock, loc.index)
            val dragged = vm.findEntry(id)
            if (occupant == null || occupant.id == id) {
                if (occupant == null && held > 90L) {
                    vm.dragReorder(id, loc.inDock, loc.index)
                    lastKey = Int.MIN_VALUE
                } else if (occupant != null) {
                    drag.folderTarget = null
                }
            } else {
                val canFolder = !loc.inDock && dragged?.kind == KarthikKind.APP
                if (loc.center && canFolder) {
                    if (held > 550L) {
                        if (drag.folderTarget != occupant.id) KarthikHaptics.snap(view)
                        drag.folderTarget = occupant.id
                    }
                } else {
                    drag.folderTarget = null
                    if (held > 130L) {
                        vm.dragReorder(id, loc.inDock, loc.index)
                        lastKey = Int.MIN_VALUE
                    }
                }
            }
        }
    }

    // ---- menus
    fun showEntryMenu(entry: KarthikEntry, rect: Rect) {
        val app = vm.appMap[entry.cmp]
        val list = ArrayList<KarthikMenuItem>()
        val locked = prefs.on("lockLayout")
        if (entry.kind == KarthikKind.APP && app != null) {
            list.add(KarthikMenuItem("App Info", "\u24D8", false) { vm.openAppInfo(app.pkg) })
            if (!locked) list.add(KarthikMenuItem("Edit Home Screen", "\u270E", false) { vm.enterJiggle() })
            if (!locked) list.add(KarthikMenuItem("Remove from Home", "\u2212", false) { vm.removeFromHome(entry.id) })
            if (!app.isSystem) {
                list.add(KarthikMenuItem("Uninstall", "\u2715", true) { vm.uninstall(app.pkg) })
            }
        } else if (!locked) {
            list.add(KarthikMenuItem("Edit Home Screen", "\u270E", false) { vm.enterJiggle() })
            list.add(KarthikMenuItem("Remove Folder", "\u2212", true) { vm.removeFromHome(entry.id) })
        } else {
            list.add(KarthikMenuItem("Open Folder", "\u203A", false) { vm.openFolderId = entry.id })
        }
        menu = KarthikMenuState(rect, list, entry)
    }

    fun showEmptyMenu(at: Offset) {
        val list = ArrayList<KarthikMenuItem>()
        if (!prefs.on("lockLayout")) list.add(KarthikMenuItem("Edit Home Screen", "\u270E", false) { vm.enterJiggle() })
        list.add(KarthikMenuItem("Add Widget", "\uFF0B", false) {
            scope.launch { pagerState.animateScrollToPage(0) }
            vm.showWidgetPicker = true
        })
        list.add(KarthikMenuItem("Settings", "\u203A", false) { vm.showSettings = true })
        menu = KarthikMenuState(Rect(at.x - 30f, at.y - 30f, at.x + 30f, at.y + 30f), list, null)
    }

    fun showLibraryMenu(app: KarthikAppInfo, rect: Rect) {
        val list = ArrayList<KarthikMenuItem>()
        list.add(KarthikMenuItem("Add to Home Screen", "\uFF0B", false) { vm.addToHome(app.cmp) })
        list.add(KarthikMenuItem("App Info", "\u24D8", false) { vm.openAppInfo(app.pkg) })
        if (!app.isSystem) list.add(KarthikMenuItem("Uninstall", "\u2715", true) { vm.uninstall(app.pkg) })
        menu = KarthikMenuState(rect, list, KarthikEntry(-1L, KarthikKind.APP, app.cmp, app.label))
    }

    fun launchFrom(cmp: String, rect: Rect) {
        vm.openFolderId = null
        vm.showSpotlight = false
        vm.launchApp(view, cmp, if (rect.width > 0f) rect else null)
    }

    fun tapEntry(entry: KarthikEntry, rect: Rect) {
        if (entry.kind == KarthikKind.APP) {
            vm.launchApp(view, entry.cmp, rect)
        } else {
            vm.folderOrigin = rect
            vm.openFolderId = entry.id
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged {
                env.screenW = it.width.toFloat()
                env.screenH = it.height.toFloat()
            }
            .pointerInput(vm.jiggle) {
                if (!vm.jiggle) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val hit = geo.hitEntry(down.position, pagerState.currentPage, cap, vm.home, vm.dock)
                        ?: return@awaitEachGesture
                    val slop = viewConfiguration.touchSlop
                    var started = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val ch = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) {
                            if (started) ch.consume()
                            break
                        }
                        if (!started && (ch.position - down.position).getDistance() > slop) {
                            started = true
                            drag.grab = hit.second - down.position
                            drag.finger = ch.position
                            drag.id = hit.first.id
                            KarthikHaptics.heavy(view)
                        }
                        if (started) {
                            drag.finger = ch.position
                            ch.consume()
                        }
                    }
                    if (started) finishDrag(vm)
                }
            }
    ) {
        KarthikWallpaperLayer()

        Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val l = launchState.value
                    val s = 1f + 0.35f * l
                    scaleX = s
                    scaleY = s
                    alpha = 1f - l
                    transformOrigin = TransformOrigin(
                        (vm.launchCenter.x / env.screenW).coerceIn(0f, 1f),
                        (vm.launchCenter.y / env.screenH).coerceIn(0f, 1f)
                    )
                }
                .then(if (blurDp > 0.dp) Modifier.blur(blurDp) else Modifier)
        ) {
            Spacer(Modifier.statusBarsPadding().height(6.dp))
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(vm.jiggle) {
                        if (vm.jiggle) return@pointerInput
                        var acc = 0f
                        detectVerticalDragGestures(
                            onDragStart = { acc = 0f },
                            onDragEnd = {
                                if (acc > 90.dp.toPx() && pagerState.currentPage < pageCount - 1) {
                                    when (prefs.num("swipeDown").toInt()) {
                                        0 -> vm.showSpotlight = true
                                        1 -> karthikExpandNotifications(view.context)
                                        else -> Unit
                                    }
                                }
                            },
                            onVerticalDrag = { _, dy -> acc += dy }
                        )
                    }
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { geo.grid = it.boundsInRoot() },
                    userScrollEnabled = drag.id == null,
                    beyondViewportPageCount = 1,
                    flingBehavior = PagerDefaults.flingBehavior(
                        state = pagerState,
                        snapAnimationSpec = kSpring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)
                    )
                ) { page ->
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val rel = (page - pagerState.currentPage) - pagerState.currentPageOffsetFraction
                                val k = prefs.num("pageTilt")
                                rotationY = rel * -22f * k
                                cameraDistance = 14f * density.density
                                transformOrigin = TransformOrigin(if (rel > 0f) 0f else 1f, 0.5f)
                                val sc = 1f - 0.07f * minOf(1f, abs(rel)) * k
                                scaleX = sc
                                scaleY = sc
                                alpha = 1f - 0.35f * minOf(1f, abs(rel)) * minOf(1f, k)
                            }
                    ) {
                    when {
                        page == 0 -> KarthikTodayPage(vm, widgets)
                        page == pageCount - 1 -> KarthikLibraryPage(
                            vm, badges,
                            onLaunch = { cmp, rect -> launchFrom(cmp, rect) },
                            onMenu = { app, rect -> showLibraryMenu(app, rect) }
                        )
                        else -> KarthikHomePage(
                            pageIndex = page - 1,
                            vm = vm,
                            pagerState = pagerState,
                            geo = geo,
                            cols = cols,
                            rows = rows,
                            cap = cap,
                            badges = badges,
                            jiggleAngle = jiggleAngle,
                            onTap = { e, r -> tapEntry(e, r) },
                            onLong = { e, r -> showEntryMenu(e, r) },
                            onEmptyLong = { off -> showEmptyMenu(geo.grid.topLeft + off) }
                        )
                    }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(34.dp), contentAlignment = Alignment.Center) {
                if (prefs.on("showDots")) KarthikPageDots(pageCount, pagerState.currentPage)
            }
            if (prefs.on("showDock")) KarthikDock(
                vm = vm,
                geo = geo,
                badges = badges,
                jiggleAngle = jiggleAngle,
                onSwipeUp = { if (prefs.on("swipeUpDock")) scope.launch { pagerState.animateScrollToPage(pageCount - 1) } },
                onTap = { e, r -> tapEntry(e, r) },
                onLong = { e, r -> showEntryMenu(e, r) }
            )
            Box(
                Modifier.fillMaxWidth().navigationBarsPadding().height(22.dp)
                    .pointerInput(Unit) {
                        var acc = 0f
                        detectVerticalDragGestures(
                            onDragStart = { acc = 0f },
                            onDragEnd = {
                                if (acc < -40.dp.toPx()) scope.launch { pagerState.animateScrollToPage(pageCount - 1) }
                            },
                            onVerticalDrag = { _, dy -> acc += dy }
                        )
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { scope.launch { pagerState.animateScrollToPage(1) } }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier.width(134.dp).height(5.dp)
                        .background(Color.White.copy(alpha = 0.8f), RoundedCornerShape(3.dp))
                )
            }
        }

        if (vm.jiggle) {
            val touch = rememberKarthikTouch()
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(12.dp)
                    .karthikGlass(RoundedCornerShape(50), touch, elevation = 4.dp)
                    .squishy(touch, onTap = { vm.exitJiggle() })
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            ) {
                BasicText("Done", style = karthikStyle(16, Color.White, FontWeight.SemiBold))
            }
        }

        KarthikDragGhost(vm, geo)

        val openFolder = vm.openFolderId?.let { vm.findEntry(it) }
        if (openFolder != null && openFolder.kind == KarthikKind.FOLDER) {
            KarthikFolderOverlay(
                folder = openFolder,
                origin = vm.folderOrigin,
                vm = vm,
                badges = badges,
                onClose = { vm.openFolderId = null },
                onLaunch = { cmp, rect -> launchFrom(cmp, rect) }
            )
        }
        val m = menu
        if (m != null) {
            KarthikContextMenuOverlay(m, onDismiss = { menu = null })
        }
        if (vm.showSpotlight) {
            KarthikSpotlightOverlay(
                vm = vm,
                badges = badges,
                onClose = { vm.showSpotlight = false },
                onLaunch = { cmp, rect -> launchFrom(cmp, rect) }
            )
        }
        if (vm.showWidgetPicker) {
            KarthikWidgetPickerOverlay(widgets) { vm.showWidgetPicker = false }
        }
        if (vm.showSettings) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.35f))
                        .pointerInput(Unit) { detectTapGestures { } }
                )
                KarthikSettingsContent(
                    prefs = prefs,
                    apps = vm.allApps,
                    lifecycle = lifecycle,
                    wallpaperOk = vm.wallpaper != null,
                    onBack = { vm.showSettings = false },
                    onRequestWallpaperAccess = onRequestWallpaperAccess,
                    onResetLayout = { vm.resetLayout(); vm.showSettings = false },
                    onToggleHidden = { vm.toggleHiddenApp(it) }
                )
            }
        }
    }
}

@Composable
private fun KarthikHomePage(
    pageIndex: Int,
    vm: KarthikHomeViewModel,
    pagerState: PagerState,
    geo: KarthikGeo,
    cols: Int,
    rows: Int,
    cap: Int,
    badges: Map<String, Int>,
    jiggleAngle: () -> Float,
    onTap: (KarthikEntry, Rect) -> Unit,
    onLong: (KarthikEntry, Rect) -> Unit,
    onEmptyLong: (Offset) -> Unit
) {
    val density = LocalDensity.current
    val env = LocalKarthikEnv.current
    val prefs = vm.prefs
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cellW = maxWidth / cols
        val cellH = maxHeight / rows
        val iconSize = minOf(60.dp * prefs.iconScale, cellH * 0.62f, cellW * 0.78f)
        val pageWpx = with(density) { maxWidth.toPx() }
        val depthPx = with(density) { 9.dp.toPx() }
        geo.iconDp = iconSize
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(vm.jiggle) {
                    detectTapGestures(onLongPress = { off -> if (!vm.jiggle) onEmptyLong(off) })
                }
        )
        val start = pageIndex * cap
        val pageEntries = vm.home.drop(start).take(cap)
        val dragId = vm.drag.id
        val folderTarget = vm.drag.folderTarget
        val labelsOn = prefs.on("labels")
        val labelSp = prefs.num("labelSize").toInt()
        pageEntries.forEachIndexed { i, e ->
            key(e.id) {
                val col = i % cols
                val row = i / cols
                val target = with(density) { IntOffset((cellW * col).roundToPx(), (cellH * row).roundToPx()) }
                val off by animateIntOffsetAsState(
                    target,
                    kSpring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                    label = "cell"
                )
                val appear = remember { Animatable(if (prefs.on("appear")) 0f else 1f) }
                LaunchedEffect(Unit) {
                    if (appear.value < 1f) {
                        delay(col * 28L + row * 38L)
                        appear.animateTo(1f, kSpring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow))
                    }
                }
                val colF = (col - (cols - 1) / 2f) / (cols / 2f)
                Box(
                    Modifier
                        .offset { off }
                        .graphicsLayer {
                            val a = appear.value
                            val sc = 0.5f + 0.5f * a
                            scaleX = sc
                            scaleY = sc
                            alpha = a.coerceIn(0f, 1f)
                            // icons on the outside columns travel further, so a swipe ripples across the grid
                            val rel = (pageIndex + 1 - pagerState.currentPage) - pagerState.currentPageOffsetFraction
                            val par = env.parallaxOffset()
                            val depth = prefs.num("depth")
                            translationX = rel * pageWpx * 0.10f * colF * prefs.num("wave") - par.x * depthPx * depth
                            translationY = -par.y * depthPx * depth
                        }
                ) {
                    val pkg = vm.appMap[e.cmp]?.pkg ?: ""
                    KarthikHomeCell(
                        entry = e,
                        label = if (e.kind == KarthikKind.FOLDER) e.title else (vm.appMap[e.cmp]?.label ?: e.title),
                        cellW = cellW,
                        cellH = cellH,
                        iconSize = iconSize,
                        showLabel = labelsOn,
                        labelSp = labelSp,
                        badge = if (e.kind == KarthikKind.APP) (badges[pkg] ?: 0) else 0,
                        jiggle = vm.jiggle,
                        jiggleAngle = jiggleAngle,
                        hidden = dragId == e.id,
                        folderTarget = folderTarget == e.id,
                        onTap = { r -> onTap(e, r) },
                        onLongPress = { r -> onLong(e, r) },
                        onRemove = { vm.removeFromHome(e.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun KarthikDock(
    vm: KarthikHomeViewModel,
    geo: KarthikGeo,
    badges: Map<String, Int>,
    jiggleAngle: () -> Float,
    onSwipeUp: () -> Unit,
    onTap: (KarthikEntry, Rect) -> Unit,
    onLong: (KarthikEntry, Rect) -> Unit
) {
    val dragId = vm.drag.id
    BoxWithConstraints(
        Modifier
            .padding(horizontal = 14.dp)
            .fillMaxWidth()
            .height(92.dp)
            .onGloballyPositioned { geo.dock = it.boundsInRoot() }
            .karthikGlass(kRound(36.dp), elevation = 14.dp)
            .pointerInput(Unit) {
                var acc = 0f
                detectVerticalDragGestures(
                    onDragStart = { acc = 0f },
                    onDragEnd = { if (acc < -50.dp.toPx()) onSwipeUp() },
                    onVerticalDrag = { _, dy -> acc += dy }
                )
            }
    ) {
        val slotW = maxWidth / 4
        val icon = minOf(60.dp * vm.prefs.iconScale, slotW * 0.78f, 64.dp)
        Row(Modifier.fillMaxSize()) {
            for (slot in 0 until 4) {
                val e = vm.dock.getOrNull(slot)
                Box(Modifier.width(slotW).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    if (e != null) {
                        val pkg = vm.appMap[e.cmp]?.pkg ?: ""
                        KarthikHomeCell(
                            entry = e,
                            label = "",
                            cellW = slotW,
                            cellH = 92.dp,
                            iconSize = icon,
                            showLabel = false,
                            labelSp = 11,
                            badge = if (e.kind == KarthikKind.APP) (badges[pkg] ?: 0) else 0,
                            jiggle = vm.jiggle,
                            jiggleAngle = jiggleAngle,
                            hidden = dragId == e.id,
                            folderTarget = false,
                            onTap = { r -> onTap(e, r) },
                            onLongPress = { r -> onLong(e, r) },
                            onRemove = { vm.removeFromHome(e.id) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * The dragged icon trails the finger on a spring. The lag between finger and icon acts as velocity:
 * the icon leans into the motion and stretches along it, then settles with a wobble when you stop.
 */
@Composable
private fun KarthikDragGhost(vm: KarthikHomeViewModel, geo: KarthikGeo) {
    val id = vm.drag.id ?: return
    val entry = vm.findEntry(id) ?: return
    val density = LocalDensity.current
    val target = vm.drag.finger + vm.drag.grab
    val pos = animateOffsetAsState(
        target,
        kSpring(dampingRatio = 0.55f, stiffness = 520f),
        label = "ghost"
    )
    val sizePx = with(density) { geo.iconDp.toPx() }
    Box(
        Modifier
            .offset {
                val p = pos.value
                IntOffset((p.x - sizePx / 2f).roundToInt(), (p.y - sizePx / 2f).roundToInt())
            }
            .graphicsLayer {
                val lag = target - pos.value
                val k = KarthikPhysics.tilt
                val dist = lag.getDistance()
                rotationZ = (lag.x / 26f).coerceIn(-14f, 14f) * k
                val stretch = (dist / 700f).coerceIn(0f, 0.16f) * k
                scaleX = 1.15f + stretch * 0.6f
                scaleY = 1.15f - stretch * 0.4f
                alpha = 0.96f
            }
    ) {
        KarthikTile(entry, geo.iconDp)
    }
}
