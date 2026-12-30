package io.github.mangi.eta.hook.hyperos

import android.app.KeyguardManager
import android.content.Context
import android.os.Binder
import android.os.Handler
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.MotionEvent
import io.github.mangi.eta.core.ModuleLogger
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.hook.support.HookSupport

/**
 * 仅在双指近乎同时按下且保持静止达到阈值时触发，自动让位给单指滑动、双指缩放及三指手势。
 */
internal class HyperOsTwoFingerLongPressDetector(
    private val enabled: () -> Boolean,
    private val moveSlopPx: () -> Float,
    private val scheduleDelayed: (Runnable, Long) -> Boolean,
    private val cancelScheduled: (Runnable) -> Unit,
    private val onLongPress: () -> Unit,
    private val holdDurationMs: Long = DEFAULT_HOLD_DURATION_MS,
    private val maxSecondFingerDelayMs: Long = DEFAULT_MAX_SECOND_FINGER_DELAY_MS,
) {
    private enum class State {
        IDLE,
        WAITING_SECOND_FINGER,
        TRACKING_TWO_FINGERS,
        TRIGGERED,
        CANCELLED,
    }

    private val lock = Any()
    private var state = State.IDLE
    private var firstPointerId = MotionEvent.INVALID_POINTER_ID
    private var firstStartX = 0f
    private var firstStartY = 0f
    private var firstDownTimeMs = 0L

    private var pointerId0 = MotionEvent.INVALID_POINTER_ID
    private var startX0 = 0f
    private var startY0 = 0f
    private var pointerId1 = MotionEvent.INVALID_POINTER_ID
    private var startX1 = 0f
    private var startY1 = 0f

    private val holdRunnable = Runnable {
        val shouldTrigger = synchronized(lock) {
            if (state == State.TRACKING_TWO_FINGERS && enabled()) {
                state = State.TRIGGERED
                true
            } else {
                if (state == State.TRACKING_TWO_FINGERS) {
                    state = State.CANCELLED
                }
                false
            }
        }
        if (shouldTrigger) {
            onLongPress()
        }
    }

    val isActive: Boolean
        get() = synchronized(lock) {
            state == State.WAITING_SECOND_FINGER || state == State.TRACKING_TWO_FINGERS
        }

    fun onMotionEvent(event: MotionEvent) {
        val actionMasked = event.actionMasked
        synchronized(lock) {
            when (actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    cancelPendingLocked()
                    if (event.pointerCount == 1 && enabled()) {
                        firstPointerId = event.getPointerId(0)
                        firstStartX = event.getX(0)
                        firstStartY = event.getY(0)
                        firstDownTimeMs = event.eventTime
                        state = State.WAITING_SECOND_FINGER
                    } else {
                        resetToIdleLocked()
                    }
                }

                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (event.pointerCount == 2 &&
                        state == State.WAITING_SECOND_FINGER &&
                        enabled() &&
                        (event.eventTime - firstDownTimeMs) in 0L..maxSecondFingerDelayMs
                    ) {
                        val firstIndex = event.findPointerIndex(firstPointerId)
                        if (firstIndex < 0) {
                            cancelToLocked(State.CANCELLED)
                            return
                        }
                        val slop = moveSlopPx().coerceAtLeast(1f)
                        val slopSq = slop * slop
                        val firstNowX = event.getX(firstIndex)
                        val firstNowY = event.getY(firstIndex)
                        if (distanceSquared(firstNowX, firstNowY, firstStartX, firstStartY) > slopSq) {
                            cancelToLocked(State.CANCELLED)
                            return
                        }
                        pointerId0 = event.getPointerId(0)
                        startX0 = event.getX(0)
                        startY0 = event.getY(0)
                        pointerId1 = event.getPointerId(1)
                        startX1 = event.getX(1)
                        startY1 = event.getY(1)
                        state = State.TRACKING_TWO_FINGERS
                        if (!scheduleDelayed(holdRunnable, holdDurationMs)) {
                            cancelToLocked(State.CANCELLED)
                        }
                    } else {
                        // 三指截屏/三指上滑记忆、慢速补指或开关关闭时立即放弃。
                        cancelToLocked(State.CANCELLED)
                    }
                }

                MotionEvent.ACTION_MOVE -> {
                    when (state) {
                        State.WAITING_SECOND_FINGER -> {
                            if (event.pointerCount != 1 || !enabled()) {
                                cancelToLocked(State.CANCELLED)
                                return
                            }
                            val firstIndex = event.findPointerIndex(firstPointerId)
                            if (firstIndex < 0) {
                                cancelToLocked(State.CANCELLED)
                                return
                            }
                            val slop = moveSlopPx().coerceAtLeast(1f)
                            if (distanceSquared(
                                    event.getX(firstIndex),
                                    event.getY(firstIndex),
                                    firstStartX,
                                    firstStartY,
                                ) > slop * slop
                            ) {
                                cancelToLocked(State.CANCELLED)
                            }
                        }

                        State.TRACKING_TWO_FINGERS -> {
                            if (event.pointerCount != 2 || !enabled()) {
                                cancelToLocked(State.CANCELLED)
                                return
                            }
                            val index0 = event.findPointerIndex(pointerId0)
                            val index1 = event.findPointerIndex(pointerId1)
                            if (index0 < 0 || index1 < 0) {
                                cancelToLocked(State.CANCELLED)
                                return
                            }
                            val slop = moveSlopPx().coerceAtLeast(1f)
                            val slopSq = slop * slop
                            if (distanceSquared(event.getX(index0), event.getY(index0), startX0, startY0) > slopSq ||
                                distanceSquared(event.getX(index1), event.getY(index1), startX1, startY1) > slopSq
                            ) {
                                cancelToLocked(State.CANCELLED)
                            }
                        }

                        State.IDLE, State.TRIGGERED, State.CANCELLED -> Unit
                    }
                }

                MotionEvent.ACTION_POINTER_UP -> {
                    cancelToLocked(State.CANCELLED)
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    resetToIdleLocked()
                }
            }
        }
    }

    fun cancel() {
        synchronized(lock) {
            resetToIdleLocked()
        }
    }

    private fun cancelToLocked(nextState: State) {
        cancelPendingLocked()
        state = nextState
    }

    private fun resetToIdleLocked() {
        cancelPendingLocked()
        state = State.IDLE
        firstPointerId = MotionEvent.INVALID_POINTER_ID
        pointerId0 = MotionEvent.INVALID_POINTER_ID
        pointerId1 = MotionEvent.INVALID_POINTER_ID
    }

    private fun cancelPendingLocked() {
        cancelScheduled(holdRunnable)
    }

    private fun distanceSquared(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x1 - x2
        val dy = y1 - y2
        return dx * dx + dy * dy
    }

    companion object {
        const val DEFAULT_HOLD_DURATION_MS = 500L
        const val DEFAULT_MAX_SECOND_FINGER_DELAY_MS = 300L
        const val DEFAULT_MOVE_SLOP_DP = 24f
    }
}

/**
 * 协调 system_server 内的双指长按触摸兜底与 ShortCutActionsUtils 快捷动作拦截，
 * 共享去重窗口，既保证系统未开启双指识屏时也能唤起一圈即搜，也避免系统同时触发小爱造成双重唤起。
 */
internal object HyperOsTwoFingerSearchCoordinator {
    private val dispatchGate = HyperOsPowerDispatchGate()

    fun dispatchFromShortcut(
        context: Context,
        logger: ModuleLogger,
        source: String,
    ): Boolean {
        if (!HyperOsSearchTrigger.isDoubleFingerEnabled()) return false
        val now = SystemClock.uptimeMillis()
        if (dispatchGate.shouldSuppressDuplicate(now)) {
            logger.debug { "HyperOsPower: 命中去重窗口，吞掉重复双指识屏触发 ($source)" }
            return true
        }
        val triggered = withClearedCallingIdentity {
            HyperOsSearchTrigger.triggerDoubleFinger(context, logger, "HyperOS-TwoFingerShortcut")
        }
        if (triggered) {
            dispatchGate.markLaunched(SystemClock.uptimeMillis())
            logger.debug { "HyperOsPower: 双指长按快捷动作已转交 contextual_search ($source)" }
        }
        return triggered
    }

    fun dispatchFromTouch(
        context: Context,
        classLoader: ClassLoader,
        logger: ModuleLogger,
    ) {
        if (!HyperOsSearchTrigger.isDoubleFingerEnabled()) return
        if (!isDeviceReadyForSearch(context)) return
        val now = SystemClock.uptimeMillis()
        if (dispatchGate.shouldSuppressDuplicate(now)) {
            logger.debug { "HyperOsTwoFinger: 命中去重窗口，跳过重复触摸触发" }
            return
        }
        // 先占位，防止几毫秒后原生 ShortCutActionsUtils 紧随其后拉起小爱。
        dispatchGate.markLaunched(now)

        val execute = Runnable {
            val triggered = withClearedCallingIdentity {
                val started = HyperOsSearchTrigger.triggerDoubleFinger(context, logger, "HyperOS-TwoFingerTouch")
                if (started) {
                    performTriggerHaptic(context, logger)
                }
                started
            }
            if (triggered) {
                dispatchGate.markLaunched(SystemClock.uptimeMillis())
                logger.debug { "HyperOsTwoFinger: 双指长按触摸已触发 contextual_search" }
            } else {
                dispatchGate.reset()
            }
        }

        val backgroundHandler = resolveBackgroundHandler(classLoader)
        if (backgroundHandler != null && backgroundHandler.post(execute)) {
            return
        }
        execute.run()
    }

    private fun isDeviceReadyForSearch(context: Context): Boolean {
        val powerManager = runCatching { context.getSystemService(PowerManager::class.java) }.getOrNull()
        if (powerManager != null && !powerManager.isInteractive) return false
        val keyguardManager = runCatching { context.getSystemService(KeyguardManager::class.java) }.getOrNull()
        if (keyguardManager != null && keyguardManager.isKeyguardLocked) return false
        return true
    }

    private fun <T> withClearedCallingIdentity(block: () -> T): T {
        val token = Binder.clearCallingIdentity()
        return try {
            block()
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private fun performTriggerHaptic(context: Context, logger: ModuleLogger) {
        runCatching {
            val hapticEnabled = Settings.System.getInt(
                context.contentResolver,
                Settings.System.HAPTIC_FEEDBACK_ENABLED,
                1,
            ) != 0
            if (!hapticEnabled) return
            val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator
                ?: context.getSystemService(Vibrator::class.java)
                ?: return
            if (!vibrator.hasVibrator()) return
            val effect = VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
            val attributes = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
            vibrator.vibrate(effect, attributes)
        }.onFailure { exception ->
            logger.warnThrottled("hyperos_two_finger_haptic_failed") {
                "HyperOS: 双指长按震动反馈失败，type=${exception.safeLogType()}"
            }
        }
    }

    private fun resolveBackgroundHandler(classLoader: ClassLoader): Handler? =
        runCatching {
            val backgroundThreadClass = HookSupport.findClassOrNull(
                classLoader,
                "com.android.internal.os.BackgroundThread",
            ) ?: return@runCatching null
            val getHandler = HookSupport.findMethod(backgroundThreadClass, "getHandler")
                ?: return@runCatching null
            getHandler.invoke(null) as? Handler
        }.getOrNull()
}
