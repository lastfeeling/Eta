package io.github.mangi.eta.hook.hyperos

import android.content.Intent

internal enum class HyperOsScreenSearchKind {
    GESTURE_BAR,
    TWO_FINGER,
}

internal object HyperOsScreenSearchRequest {
    private val gestureBarSources = setOf(
        "long_press_fullscreen_gesture_line",
        "long_press_home_key",
    )
    private val twoFingerSources = setOf(
        "two_gesture_long_press",
        "two_finger_long_press",
    )
    private val twoFingerFunctions = setOf(
        "start_screen_recognition",
        "launch_xiaoai_screen_identification",
    )

    fun matches(intent: Intent?): Boolean = matchKind(intent) != null

    fun matchKind(intent: Intent?): HyperOsScreenSearchKind? {
        if (intent?.action != Intent.ACTION_ASSIST) return null
        val source = intent.getStringExtra("voice_assist_start_from_key") ?: return null
        val function = intent.getStringExtra("voice_assist_function_key") ?: return null
        if (source in gestureBarSources) {
            // 导航横条/Home 来源也可能用于普通助理请求，必须同时确认识屏功能和导航长按类型。
            return if (function == "start_screen_recognition" &&
                intent.getStringExtra("triggerType") == "NavLongPress"
            ) {
                HyperOsScreenSearchKind.GESTURE_BAR
            } else {
                null
            }
        }
        if (source in twoFingerSources) {
            if (function !in twoFingerFunctions) return null
            // 双指长按不是导航栏长按，HyperOS 可能省略 triggerType 或传入双指专属类型；
            // 若字段存在则校验类型且排除明确电源键来源。
            val extras = intent.extras
            if (extras != null && extras.containsKey("triggerType")) {
                val triggerType = intent.getStringExtra("triggerType") ?: return null
                if (triggerType == "PowerLongPress") return null
            }
            return HyperOsScreenSearchKind.TWO_FINGER
        }
        return null
    }
}
