package com.karthik.os

import android.app.Application
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

class KarthikApp : Application()

object KarthikHaptics {
    fun light(v: View) {
        if (!KarthikPhysics.haptics) return
        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    fun heavy(v: View) {
        if (!KarthikPhysics.haptics) return
        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    fun snap(v: View) {
        if (!KarthikPhysics.haptics) return
        if (Build.VERSION.SDK_INT >= 30) {
            v.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        } else {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }
}
