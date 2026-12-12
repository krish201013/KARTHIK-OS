package com.karthik.os

import android.app.Notification
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.max
import kotlin.math.min

/** Per-package unread notification counts, fed by [KarthikNotificationService]. */
object KarthikBadges {
    val counts = MutableStateFlow<Map<String, Int>>(emptyMap())
}

class KarthikNotificationService : NotificationListenerService() {

    override fun onListenerConnected() {
        recompute()
    }

    override fun onListenerDisconnected() {
        KarthikBadges.counts.value = emptyMap()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        recompute()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        recompute()
    }

    private fun recompute() {
        try {
            val active = activeNotifications ?: return
            val map = HashMap<String, Int>()
            for (n in active) {
                if (n.isOngoing) continue
                if ((n.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) continue
                map[n.packageName] = (map[n.packageName] ?: 0) + 1
            }
            KarthikBadges.counts.value = map
        } catch (e: Exception) {
            // the listener can be torn down at any time; ignore
        }
    }
}

/**
 * Smoothed gyroscope parallax. [offset] is normalised to -1..1 on both axes and decays back
 * to centre, so the wallpaper drifts with the phone and settles when it is still.
 */
class KarthikParallax(context: Context) : SensorEventListener {
    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gyro: Sensor? = manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    var offset by mutableStateOf(Offset.Zero)
        private set

    private var enabled = false
    private var lastNanos = 0L
    private var ox = 0f
    private var oy = 0f

    fun changeEnabled(on: Boolean) {
        enabled = on
        if (on) start() else stop()
    }

    fun start() {
        val g = gyro ?: return
        if (!enabled) return
        lastNanos = 0L
        manager.registerListener(this, g, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        manager.unregisterListener(this)
        ox = 0f
        oy = 0f
        offset = Offset.Zero
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!enabled) return
        val t = event.timestamp
        if (lastNanos == 0L) {
            lastNanos = t
            return
        }
        val dt = (t - lastNanos) / 1_000_000_000f
        lastNanos = t
        if (dt <= 0f || dt > 0.1f) return
        // Rotation about Y moves content horizontally, rotation about X vertically.
        ox += event.values[1] * dt * 1.6f
        oy += event.values[0] * dt * 1.6f
        val decay = 1f - min(1f, dt * 2.4f)
        ox *= decay
        oy *= decay
        ox = max(-1f, min(1f, ox))
        oy = max(-1f, min(1f, oy))
        val target = Offset(ox, oy)
        // light low-pass so the motion never looks jittery
        val nx = offset.x + (target.x - offset.x) * 0.35f
        val ny = offset.y + (target.y - offset.y) * 0.35f
        if (kotlin.math.abs(nx - offset.x) > 0.002f || kotlin.math.abs(ny - offset.y) > 0.002f) {
            offset = Offset(nx, ny)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}

/** Pulls the notification shade down (works for normal apps holding EXPAND_STATUS_BAR). */
fun karthikExpandNotifications(ctx: Context) {
    try {
        val sb = ctx.getSystemService("statusbar")
        val cls = Class.forName("android.app.StatusBarManager")
        cls.getMethod("expandNotificationsPanel").invoke(sb)
    } catch (e: Throwable) {
        // not allowed on this ROM
    }
}
