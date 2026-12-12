package com.karthik.os

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JTextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Hosts real Android app widgets: allocate, bind (with the system consent dialog), configure. */
class KarthikWidgetController(
    private val activity: Activity,
    private val onAdded: (Int) -> Unit
) {
    val manager: AppWidgetManager = AppWidgetManager.getInstance(activity)
    val host = AppWidgetHost(activity, 4242)
    private var pendingId = -1
    private var pendingInfo: AppWidgetProviderInfo? = null

    fun providers(): List<AppWidgetProviderInfo> {
        return try {
            manager.installedProviders.filter {
                (it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) != 0
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun begin(info: AppWidgetProviderInfo) {
        try {
            val id = host.allocateAppWidgetId()
            pendingId = id
            pendingInfo = info
            if (manager.bindAppWidgetIdIfAllowed(id, info.provider)) {
                afterBind()
            } else {
                val i = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                activity.startActivityForResult(i, REQ_BIND)
            }
        } catch (e: Exception) {
            cancelPending()
        }
    }

    private fun afterBind() {
        val info = pendingInfo
        val id = pendingId
        if (info == null || id < 0) return
        if (info.configure != null) {
            try {
                host.startAppWidgetConfigureActivityForResult(activity, id, 0, REQ_CONFIG, null)
            } catch (e: Exception) {
                complete()
            }
        } else {
            complete()
        }
    }

    private fun complete() {
        val id = pendingId
        pendingId = -1
        pendingInfo = null
        if (id >= 0) onAdded(id)
    }

    private fun cancelPending() {
        val id = pendingId
        if (id >= 0) {
            try {
                host.deleteAppWidgetId(id)
            } catch (e: Exception) {
                // ignore
            }
        }
        pendingId = -1
        pendingInfo = null
    }

    fun onResult(req: Int, res: Int) {
        if (req == REQ_BIND) {
            if (res == Activity.RESULT_OK) afterBind() else cancelPending()
        } else if (req == REQ_CONFIG) {
            if (res == Activity.RESULT_OK) complete() else cancelPending()
        }
    }

    fun delete(id: Int) {
        try {
            host.deleteAppWidgetId(id)
        } catch (e: Exception) {
            // ignore
        }
    }

    fun start() {
        try {
            host.startListening()
        } catch (e: Exception) {
            // some OEMs throw if the widget service is unavailable
        }
    }

    fun stop() {
        try {
            host.stopListening()
        } catch (e: Exception) {
            // ignore
        }
    }

    companion object {
        const val REQ_BIND = 7101
        const val REQ_CONFIG = 7102
    }
}

@Composable
fun KarthikTodayPage(vm: KarthikHomeViewModel, widgets: KarthikWidgetController) {
    val now by produceState(initialValue = LocalDateTime.now()) {
        while (true) {
            value = LocalDateTime.now()
            delay(60_000L - (System.currentTimeMillis() % 60_000L) + 30L)
        }
    }
    val dateText = now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()))
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(6.dp))
        BasicText("Today", style = karthikStyle(34, Color.White, FontWeight.Bold, shadow = true))
        BasicText(dateText, style = karthikStyle(15, Color.White.copy(alpha = 0.8f), shadow = true))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            KarthikClockCard(now, Modifier.weight(1f).aspectRatio(1f))
            KarthikBatteryCard(Modifier.weight(1f).aspectRatio(1f))
        }
        KarthikCalendarCard(now.toLocalDate())
        for (id in vm.widgetIds.toList()) {
            Box(Modifier.fillMaxWidth()) {
                KarthikSystemWidgetView(widgets, id)
                if (vm.jiggle) {
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .offset(x = 6.dp, y = 6.dp)
                            .size(26.dp)
                            .background(Color(0xE68E8E93), CircleShape)
                            .pointerInput(id) {
                                detectTapGestures {
                                    widgets.delete(id)
                                    vm.removeWidgetId(id)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText("\u2212", style = karthikStyle(18, Color.White, FontWeight.Bold))
                    }
                }
            }
        }
        val touch = rememberKarthikTouch()
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .karthikGlass(RoundedCornerShape(50), touch, elevation = 6.dp)
                .squishy(touch, onTap = { vm.showWidgetPicker = true })
                .padding(horizontal = 22.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            BasicText("Add Widget", style = karthikStyle(15, Color.White, FontWeight.SemiBold))
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun KarthikSystemWidgetView(widgets: KarthikWidgetController, id: Int) {
    val info = remember(id) { widgets.manager.getAppWidgetInfo(id) }
    if (info == null) return
    val density = LocalDensity.current
    val hDp = with(density) { info.minHeight.toDp() }.coerceAtLeast(110.dp)
    val holder = remember { arrayOfNulls<AppWidgetHostView>(1) }
    AndroidView(
        factory = { c ->
            val v = widgets.host.createView(c, id, info)
            holder[0] = v
            v
        },
        modifier = Modifier
            .fillMaxWidth()
            .height(hDp)
            .clip(RoundedCornerShape(24.dp))
            .onSizeChanged { s ->
                val w = (s.width / density.density).toInt()
                val h = (s.height / density.density).toInt()
                holder[0]?.updateAppWidgetSize(null, w, h, w, h)
            }
    )
}

@Composable
private fun KarthikClockCard(now: LocalDateTime, modifier: Modifier) {
    val ctx = LocalContext.current
    val pattern = if (DateFormat.is24HourFormat(ctx)) "HH:mm" else "h:mm"
    val time = now.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
    Column(
        modifier.karthikGlass(RoundedCornerShape(26.dp)).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Canvas(Modifier.weight(1f).aspectRatio(1f)) {
            val r = size.minDimension / 2f
            val c = Offset(size.width / 2f, size.height / 2f)
            for (i in 0 until 12) {
                val a = i * PI / 6.0
                val inner = if (i % 3 == 0) r * 0.82f else r * 0.9f
                drawLine(
                    Color.White.copy(alpha = if (i % 3 == 0) 0.95f else 0.5f),
                    Offset(c.x + (sin(a) * inner).toFloat(), c.y - (cos(a) * inner).toFloat()),
                    Offset(c.x + (sin(a) * r).toFloat(), c.y - (cos(a) * r).toFloat()),
                    strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round
                )
            }
            val h = (now.hour % 12 + now.minute / 60.0) * PI / 6.0
            val m = now.minute * PI / 30.0
            drawLine(
                Color.White, c,
                Offset(c.x + (sin(h) * r * 0.5f).toFloat(), c.y - (cos(h) * r * 0.5f).toFloat()),
                strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round
            )
            drawLine(
                Color.White, c,
                Offset(c.x + (sin(m) * r * 0.75f).toFloat(), c.y - (cos(m) * r * 0.75f).toFloat()),
                strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round
            )
            drawCircle(Color(0xFFFF9F0A), radius = 3.5.dp.toPx(), center = c)
        }
        BasicText(time, style = karthikStyle(20, Color.White, FontWeight.SemiBold))
    }
}

@Composable
private fun KarthikBatteryCard(modifier: Modifier) {
    val ctx = LocalContext.current
    var pct by remember { mutableIntStateOf(100) }
    var charging by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val rec = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                if (i == null) return
                val lv = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                if (lv >= 0) pct = lv * 100 / maxOf(sc, 1)
                val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
            }
        }
        val sticky = ContextCompat.registerReceiver(
            ctx, rec, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED
        )
        if (sticky != null) rec.onReceive(ctx, sticky)
        onDispose {
            try {
                ctx.unregisterReceiver(rec)
            } catch (e: Exception) {
                // already gone
            }
        }
    }
    Column(
        modifier.karthikGlass(RoundedCornerShape(26.dp)).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                val sw = 9.dp.toPx()
                val inset = sw / 2f
                val arcSize = Size(size.width - sw, size.height - sw)
                drawArc(Color.White.copy(alpha = 0.2f), 0f, 360f, false, Offset(inset, inset), arcSize,
                    style = Stroke(sw, cap = StrokeCap.Round))
                val col = if (pct <= 20 && !charging) Color(0xFFFF453A) else Color(0xFF30D158)
                drawArc(col, -90f, 360f * pct / 100f, false, Offset(inset, inset), arcSize,
                    style = Stroke(sw, cap = StrokeCap.Round))
            }
            BasicText("$pct%", style = karthikStyle(22, Color.White, FontWeight.Bold))
        }
        BasicText(
            if (charging) "Charging" else "Battery",
            style = karthikStyle(14, Color.White.copy(alpha = 0.85f), FontWeight.Medium)
        )
    }
}

@Composable
private fun KarthikCalendarCard(today: LocalDate) {
    val ym = YearMonth.from(today)
    val lead = ym.atDay(1).dayOfWeek.value % 7
    val days = ym.lengthOfMonth()
    val monthName = ym.month.getDisplayName(JTextStyle.FULL, Locale.getDefault())
    Column(
        Modifier.fillMaxWidth().karthikGlass(RoundedCornerShape(26.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        BasicText(
            monthName.uppercase() + " " + ym.year,
            style = karthikStyle(13, Color(0xFFFF453A), FontWeight.Bold)
        )
        Row(Modifier.fillMaxWidth()) {
            for (d in listOf("S", "M", "T", "W", "T", "F", "S")) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    BasicText(d, style = karthikStyle(12, Color.White.copy(alpha = 0.6f), FontWeight.SemiBold))
                }
            }
        }
        for (week in 0 until 6) {
            if (week * 7 - lead >= days) break
            Row(Modifier.fillMaxWidth()) {
                for (dow in 0 until 7) {
                    val day = week * 7 + dow - lead + 1
                    Box(Modifier.weight(1f).aspectRatio(1.25f), contentAlignment = Alignment.Center) {
                        if (day in 1..days) {
                            val isToday = day == today.dayOfMonth
                            Box(
                                Modifier
                                    .size(26.dp)
                                    .background(if (isToday) Color(0xFFFF453A) else Color.Transparent, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                BasicText(
                                    day.toString(),
                                    style = karthikStyle(
                                        14, Color.White,
                                        if (isToday) FontWeight.Bold else FontWeight.Normal
                                    ).copy(textAlign = TextAlign.Center)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
