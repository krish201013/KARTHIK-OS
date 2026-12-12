package com.karthik.os

import android.app.ActivityOptions
import android.app.Application
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.View
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Live state of an icon being dragged in jiggle mode. */
@Stable
class KarthikDragState {
    var id by mutableStateOf<Long?>(null)
    var finger by mutableStateOf(Offset.Zero)
    var grab by mutableStateOf(Offset.Zero)
    var folderTarget by mutableStateOf<Long?>(null)
}

class KarthikHomeViewModel(app: Application) : AndroidViewModel(app) {

    val prefs = KarthikPrefs(app)
    val drag = KarthikDragState()

    private val db = KarthikDatabase.obtain(app)
    private val dao = db.dao()

    var allApps by mutableStateOf<List<KarthikAppInfo>>(emptyList())
        private set
    var appMap by mutableStateOf<Map<String, KarthikAppInfo>>(emptyMap())
        private set
    val home = mutableStateListOf<KarthikEntry>()
    val dock = mutableStateListOf<KarthikEntry>()
    val widgetIds = mutableStateListOf<Int>()

    var ready by mutableStateOf(false)
        private set
    var jiggle by mutableStateOf(false)
    var openFolderId by mutableStateOf<Long?>(null)
    var folderOrigin by mutableStateOf(Rect.Zero)
    var showSpotlight by mutableStateOf(false)
    var showSettings by mutableStateOf(false)
    var showWidgetPicker by mutableStateOf(false)
    var launching by mutableStateOf(false)
    var launchCenter by mutableStateOf(Offset.Zero)
    var homeSignal by mutableIntStateOf(0)
    var wallpaper by mutableStateOf<KarthikWallpaperData?>(null)
        private set

    private var nextId = 1L
    private var persistJob: Job? = null
    private var refreshJob: Job? = null
    private var wallpaperId = -2

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val pkg = intent?.data?.schemeSpecificPart
            refreshApps(pkg)
        }
    }

    init {
        KarthikIcons.shape = prefs.num("iconShape").toInt()
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) { KarthikAppLoader.load(app) }
            applyApps(apps)
            val rows = withContext(Dispatchers.IO) {
                try {
                    dao.allRows()
                } catch (e: Exception) {
                    emptyList()
                }
            }
            if (rows.isEmpty()) buildDefault() else buildFromRows(rows)
            reconcile()
            ready = true
            commit()
            KarthikIcons.bump()
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(app, packageReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        reloadWallpaperIfNeeded(false)
    }

    override fun onCleared() {
        try {
            getApplication<Application>().unregisterReceiver(packageReceiver)
        } catch (e: Exception) {
            // already unregistered
        }
        super.onCleared()
    }

    // ---------------------------------------------------------------- apps

    private fun applyApps(apps: List<KarthikAppInfo>) {
        allApps = apps
        appMap = apps.associateBy { it.cmp }
    }

    fun refreshApps(pkg: String?) {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            delay(400)
            val app = getApplication<Application>()
            val apps = withContext(Dispatchers.IO) {
                if (pkg != null) KarthikIcons.dropPackage(pkg)
                KarthikAppLoader.load(app)
            }
            applyApps(apps)
            reconcile()
            KarthikIcons.bump()
            commit()
        }
    }

    private fun newId(): Long {
        val v = nextId
        nextId += 1
        return v
    }

    private fun appEntry(info: KarthikAppInfo): KarthikEntry =
        KarthikEntry(newId(), KarthikKind.APP, info.cmp, info.label)

    private fun filterEntry(e: KarthikEntry): KarthikEntry? {
        if (e.kind == KarthikKind.APP) {
            return if (e.cmp in appMap && e.cmp !in prefs.hidden) e else null
        }
        val kids = e.children.filter { it.cmp in appMap && it.cmp !in prefs.hidden }
        return when {
            kids.isEmpty() -> null
            kids.size == 1 -> kids[0]
            else -> e.copy(children = kids)
        }
    }

    /** Drops uninstalled/hidden apps and appends newly installed ones. */
    private fun reconcile() {
        val newHome = home.mapNotNull { filterEntry(it) }.toMutableList()
        val newDock = dock.mapNotNull { filterEntry(it) }.toMutableList()
        val present = HashSet<String>()
        for (e in newHome + newDock) {
            if (e.kind == KarthikKind.APP) {
                present.add(e.cmp)
            } else {
                for (c in e.children) present.add(c.cmp)
            }
        }
        for (info in allApps) {
            if (info.cmp in prefs.hidden) continue
            if (info.cmp in prefs.removed) continue
            if (info.cmp in present) continue
            newHome.add(appEntry(info))
            present.add(info.cmp)
        }
        if (home.toList() != newHome) {
            home.clear()
            home.addAll(newHome)
        }
        if (dock.toList() != newDock) {
            dock.clear()
            dock.addAll(newDock)
        }
        val of = openFolderId
        if (of != null && (home + dock).none { it.id == of }) openFolderId = null
    }

    private fun defaultDock(apps: List<KarthikAppInfo>): List<String> {
        val pm = getApplication<Application>().packageManager
        val probes = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com")),
            Intent("android.media.action.IMAGE_CAPTURE")
        )
        val out = ArrayList<String>()
        for (p in probes) {
            var ri: android.content.pm.ResolveInfo? = null
            try {
                ri = pm.resolveActivity(p, PackageManager.MATCH_DEFAULT_ONLY)
            } catch (e: Exception) {
                ri = null
            }
            if (ri == null) continue
            val pkg = ri.activityInfo?.packageName ?: continue
            val match = apps.firstOrNull { it.pkg == pkg && it.cmp !in out } ?: continue
            out.add(match.cmp)
        }
        return out
    }

    private fun buildDefault() {
        home.clear()
        dock.clear()
        val used = HashSet<String>()
        for (cmp in defaultDock(allApps)) {
            val info = appMap[cmp] ?: continue
            dock.add(appEntry(info))
            used.add(cmp)
        }
        for (info in allApps) {
            if (info.cmp in used || info.cmp in prefs.hidden || info.cmp in prefs.removed) continue
            home.add(appEntry(info))
        }
    }

    private fun buildFromRows(rows: List<KarthikRow>) {
        nextId = (rows.maxOfOrNull { it.id } ?: 0L) + 1L
        if (nextId < 1L) nextId = 1L
        val kids = rows.filter { it.container == "FOLDER" }.groupBy { it.parentId }
        fun toEntry(r: KarthikRow): KarthikEntry {
            val isFolder = r.kind == "FOLDER"
            val children = if (isFolder) {
                kids[r.id].orEmpty().sortedBy { it.sortIndex }
                    .map { c -> KarthikEntry(c.id, KarthikKind.APP, c.cmp, c.title) }
            } else {
                emptyList()
            }
            return KarthikEntry(r.id, if (isFolder) KarthikKind.FOLDER else KarthikKind.APP, r.cmp, r.title, children)
        }
        home.clear()
        dock.clear()
        widgetIds.clear()
        home.addAll(rows.filter { it.container == "HOME" }.sortedBy { it.sortIndex }.map { toEntry(it) })
        dock.addAll(rows.filter { it.container == "DOCK" }.sortedBy { it.sortIndex }.map { toEntry(it) })
        for (r in rows.filter { it.container == "TODAY" }.sortedBy { it.sortIndex }) {
            val wid = r.cmp.toIntOrNull()
            if (wid != null) widgetIds.add(wid)
        }
    }

    // ---------------------------------------------------------------- persistence

    private fun snapshotRows(): List<KarthikRow> {
        val rows = ArrayList<KarthikRow>()
        fun add(e: KarthikEntry, container: String, idx: Int) {
            rows.add(KarthikRow(e.id, e.kind.name, e.cmp, e.title, container, -1L, idx))
            if (e.kind == KarthikKind.FOLDER) {
                e.children.forEachIndexed { j, c ->
                    rows.add(KarthikRow(c.id, "APP", c.cmp, c.title, "FOLDER", e.id, j))
                }
            }
        }
        home.forEachIndexed { i, e -> add(e, "HOME", i) }
        dock.forEachIndexed { i, e -> add(e, "DOCK", i) }
        widgetIds.forEachIndexed { i, w ->
            rows.add(KarthikRow(-(w.toLong() + 1L), "WIDGET", w.toString(), "", "TODAY", -1L, i))
        }
        return rows
    }

    /** Saves the layout off the main thread; rapid edits collapse into one write. */
    fun commit() {
        val rows = snapshotRows()
        persistJob?.cancel()
        persistJob = viewModelScope.launch(Dispatchers.IO) {
            delay(250)
            try {
                db.withTransaction {
                    dao.clearRows()
                    dao.insertRows(rows)
                }
            } catch (e: Exception) {
                // never crash because of storage
            }
        }
    }

    // ---------------------------------------------------------------- lookup helpers

    fun findEntry(id: Long): KarthikEntry? {
        for (e in home) if (e.id == id) return e
        for (e in dock) if (e.id == id) return e
        for (e in home + dock) {
            val c = e.children.firstOrNull { it.id == id }
            if (c != null) return c
        }
        return null
    }

    fun entryAt(inDock: Boolean, index: Int): KarthikEntry? =
        (if (inDock) dock else home).getOrNull(index)

    private fun takeEntry(id: Long): KarthikEntry? {
        val hi = home.indexOfFirst { it.id == id }
        if (hi >= 0) return home.removeAt(hi)
        val di = dock.indexOfFirst { it.id == id }
        if (di >= 0) return dock.removeAt(di)
        return null
    }

    private fun cleanList(list: MutableList<KarthikEntry>) {
        var i = list.size - 1
        while (i >= 0) {
            val e = list[i]
            if (e.kind == KarthikKind.FOLDER) {
                if (e.children.isEmpty()) {
                    list.removeAt(i)
                } else if (e.children.size == 1) {
                    list[i] = e.children[0]
                }
            }
            i--
        }
    }

    private fun cleanFolders() {
        cleanList(home)
        cleanList(dock)
        val of = openFolderId
        if (of != null && (home + dock).none { it.id == of }) openFolderId = null
    }

    // ---------------------------------------------------------------- editing

    fun enterJiggle() {
        showSpotlight = false
        openFolderId = null
        jiggle = true
    }

    fun exitJiggle() {
        jiggle = false
        commit()
    }

    fun closeOverlays() {
        openFolderId = null
        showSpotlight = false
        showSettings = false
        showWidgetPicker = false
        if (jiggle) exitJiggle()
    }

    fun handleHomePress() {
        closeOverlays()
        homeSignal += 1
    }

    /** Live reorder while dragging: moves [id] to [index] of the dock or the home list. */
    fun dragReorder(id: Long, toDock: Boolean, index: Int) {
        val alreadyInDock = dock.any { it.id == id }
        if (toDock && !alreadyInDock && dock.size >= 4) return
        val e = takeEntry(id) ?: return
        if (toDock) {
            dock.add(index.coerceIn(0, dock.size), e)
        } else {
            home.add(index.coerceIn(0, home.size), e)
        }
    }

    /** Dropping an app on another app makes a folder; dropping on a folder adds to it. */
    fun dropOnTarget(id: Long, targetId: Long) {
        val dragged = takeEntry(id) ?: return
        val ti = home.indexOfFirst { it.id == targetId }
        if (ti < 0 || dragged.kind != KarthikKind.APP) {
            home.add(dragged)
            return
        }
        val t = home[ti]
        if (t.kind == KarthikKind.FOLDER) {
            home[ti] = t.copy(children = t.children + dragged)
        } else {
            val cat = appMap[t.cmp]?.category
            val name = if (cat != null && cat != KarthikCategory.Other) cat.title else "Folder"
            home[ti] = KarthikEntry(newId(), KarthikKind.FOLDER, "", name, listOf(t, dragged))
        }
    }

    fun renameFolder(id: Long, title: String) {
        val hi = home.indexOfFirst { it.id == id }
        if (hi >= 0) {
            home[hi] = home[hi].copy(title = title)
            return
        }
        val di = dock.indexOfFirst { it.id == id }
        if (di >= 0) dock[di] = dock[di].copy(title = title)
    }

    fun moveOutOfFolder(folderId: Long, childId: Long) {
        val inHome = home.indexOfFirst { it.id == folderId }
        val list: MutableList<KarthikEntry> = if (inHome >= 0) home else dock
        val idx = list.indexOfFirst { it.id == folderId }
        if (idx < 0) return
        val f = list[idx]
        val child = f.children.firstOrNull { it.id == childId } ?: return
        list[idx] = f.copy(children = f.children.filter { it.id != childId })
        val at = if (inHome >= 0) minOf(home.size, idx + 1) else home.size
        home.add(at, child)
        cleanFolders()
        commit()
    }

    fun removeFromHome(id: Long) {
        val e = takeEntry(id) ?: return
        if (e.kind == KarthikKind.APP) {
            prefs.markRemoved(e.cmp, true)
        } else {
            // ungroup: children go back to the end of the home list
            home.addAll(e.children)
        }
        commit()
    }

    fun addToHome(cmp: String) {
        val info = appMap[cmp] ?: return
        prefs.markRemoved(cmp, false)
        val exists = (home + dock).any { it.cmp == cmp || it.children.any { c -> c.cmp == cmp } }
        if (!exists) home.add(appEntry(info))
        commit()
    }

    fun toggleHiddenApp(cmp: String) {
        prefs.toggleHidden(cmp)
        reconcile()
        commit()
    }

    fun resetLayout() {
        prefs.clearRemoved()
        openFolderId = null
        jiggle = false
        buildDefault()
        commit()
    }

    fun addWidgetId(id: Int) {
        if (id !in widgetIds) widgetIds.add(id)
        commit()
    }

    fun removeWidgetId(id: Int) {
        widgetIds.remove(id)
        commit()
    }

    // ---------------------------------------------------------------- launching

    fun launchApp(view: View, cmp: String, bounds: Rect?) {
        val ctx = getApplication<Application>()
        val cn = ComponentName.unflattenFromString(cmp) ?: return
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(cn)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            val b = bounds
            val opts = if (b != null && b.width > 0f) {
                ActivityOptions.makeScaleUpAnimation(
                    view, b.left.toInt(), b.top.toInt(), b.width.toInt(), b.height.toInt()
                )
            } else {
                ActivityOptions.makeBasic()
            }
            ctx.startActivity(intent, opts.toBundle())
            if (b != null) launchCenter = b.center
            launching = KarthikPhysics.launchAnim
        } catch (e: Exception) {
            launching = false
        }
    }

    private fun startSafe(i: Intent) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            getApplication<Application>().startActivity(i)
        } catch (e: Exception) {
            // no handler or blocked; ignore
        }
    }

    fun openAppInfo(pkg: String) {
        startSafe(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
    }

    fun uninstall(pkg: String) {
        startSafe(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
    }

    fun webSearch(query: String) {
        startSafe(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query))))
    }

    // ---------------------------------------------------------------- settings sync

    /** Called when returning from the Settings app: pick up new prefs, hidden apps, reset requests. */
    fun onPrefsChangedExternally() {
        prefs.reload()
        if (prefs.on("resetRequested")) {
            prefs.put("resetRequested", 0f)
            prefs.flush()
            resetLayout()
        }
        if (ready) {
            reconcile()
            commit()
        }
    }

    fun rebakeIcons(shape: Int) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { KarthikIcons.rebake(shape) }
            KarthikIcons.bump()
        }
    }

    // ---------------------------------------------------------------- wallpaper

    fun reloadWallpaperIfNeeded(force: Boolean) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val data = withContext(Dispatchers.IO) {
                val id = KarthikWallpaperLoader.currentId(app)
                if (!force && id == wallpaperId && wallpaper != null) {
                    null
                } else {
                    wallpaperId = id
                    KarthikWallpaperLoader.load(app)
                }
            }
            if (data != null) wallpaper = data
        }
    }
}
