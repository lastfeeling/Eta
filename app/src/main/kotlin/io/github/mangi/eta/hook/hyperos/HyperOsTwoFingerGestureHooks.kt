package io.github.mangi.eta.hook.hyperos

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import io.github.libxposed.api.XposedModule
import io.github.mangi.eta.core.ModuleLogger
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.hook.support.HookInstallation
import io.github.mangi.eta.hook.support.HookRegistrar
import io.github.mangi.eta.hook.support.HookSupport
import io.github.mangi.eta.hook.system.SystemServerContextResolver

/**
 * 在 HyperOS 的 system_server 内直接观察主屏触摸流，提供不依赖系统 `xiaoai_recognize_gesture_type`
 * 开关的双指长按一圈即搜触发能力；仅在检测到 HyperOS 快捷动作分发器时安装，不影响 ColorOS 或其他 ROM。
 */
internal object HyperOsTwoFingerGestureHooks {
    private const val POINTER_EVENT_DISPATCHER_CLASS = "com.android.server.wm.PointerEventDispatcher"
    private const val HYPEROS_SHORTCUT_UTILS_CLASS = "com.miui.server.input.util.ShortCutActionsUtils"
    private const val FALLBACK_MOVE_SLOP_PX = 64f

    @Volatile
    private var cachedContext: Context? = null

    @Volatile
    private var cachedMoveSlopPx: Float? = null

    @Volatile
    private var gestureHandler: Handler? = null

    @Volatile
    private var detector: HyperOsTwoFingerLongPressDetector? = null

    private val getDisplayIdMethod by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        HookSupport.findMethod(InputEvent::class.java, "getDisplayId")
    }

    fun install(module: XposedModule, logger: ModuleLogger, loader: ClassLoader): HookInstallation {
        val hooks = HookRegistrar(module, logger, "HyperOsTwoFinger")
        return hooks.install {
            if (HookSupport.findClassOrNull(loader, HYPEROS_SHORTCUT_UTILS_CLASS) == null) {
                skipped(
                    "hyperos.two-finger-pointer",
                    "PointerEventDispatcher.onInputEvent",
                    "当前系统未提供 HyperOS 快捷动作分发器",
                )
                return@install
            }
            val dispatcherClass = HookSupport.findClassOrNull(loader, POINTER_EVENT_DISPATCHER_CLASS)
            val method = dispatcherClass?.let {
                HookSupport.findMethod(it, "onInputEvent", InputEvent::class.java)
            }
            if (dispatcherClass == null || method == null ||
                method.declaringClass != dispatcherClass || method.returnType != Void.TYPE
            ) {
                missing(
                    "hyperos.two-finger-pointer",
                    "PointerEventDispatcher.onInputEvent",
                    "HyperOS: 未找到匹配签名的主屏触摸分发入口",
                )
                return@install
            }

            intercept(
                "hyperos.two-finger-pointer",
                method,
                "PointerEventDispatcher.onInputEvent",
            ) { chain ->
                val event = chain.getArg(0) as? MotionEvent
                if (event != null) {
                    try {
                        handleMotionEvent(event, loader, hooks.logger)
                    } catch (exception: Exception) {
                        hooks.logger.warnThrottled("hyperos_two_finger_pointer_failed") {
                            "HyperOS: 双指长按触摸监听异常，type=${exception.safeLogType()}"
                        }
                    }
                }
                // 必须在原方法回收 InputEvent 之前读取，且始终原样放行系统事件流。
                chain.proceed()
            }
        }
    }

    private fun handleMotionEvent(
        event: MotionEvent,
        loader: ClassLoader,
        logger: ModuleLogger,
    ) {
        if (!event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) return
        val activeDetector = detector
        if (!HyperOsSearchTrigger.isDoubleFingerEnabled()) {
            activeDetector?.cancel()
            return
        }
        val actionMasked = event.actionMasked
        if (activeDetector?.isActive != true &&
            actionMasked != MotionEvent.ACTION_DOWN &&
            actionMasked != MotionEvent.ACTION_POINTER_DOWN
        ) {
            return
        }
        if (resolveDisplayId(event) != Display.DEFAULT_DISPLAY) return
        ensureDetector(loader, logger).onMotionEvent(event)
    }

    private fun ensureDetector(
        loader: ClassLoader,
        logger: ModuleLogger,
    ): HyperOsTwoFingerLongPressDetector {
        detector?.let { return it }
        return synchronized(this) {
            detector?.let { return it }
            val handler = gestureHandler ?: Handler(Looper.myLooper() ?: Looper.getMainLooper()).also {
                gestureHandler = it
            }
            HyperOsTwoFingerLongPressDetector(
                enabled = HyperOsSearchTrigger::isDoubleFingerEnabled,
                moveSlopPx = ::resolveMoveSlopPx,
                scheduleDelayed = { runnable, delayMs -> handler.postDelayed(runnable, delayMs) },
                cancelScheduled = { runnable -> handler.removeCallbacks(runnable) },
                onLongPress = {
                    val context = resolveSystemContext()
                    if (context == null) {
                        logger.warnThrottled("hyperos_two_finger_system_context_missing") {
                            "HyperOS: 双指长按触发时缺少 system context"
                        }
                    } else {
                        HyperOsTwoFingerSearchCoordinator.dispatchFromTouch(context, loader, logger)
                    }
                },
            ).also { detector = it }
        }
    }

    private fun resolveSystemContext(): Context? {
        cachedContext?.let { return it }
        return SystemServerContextResolver.resolve(null)?.also { cachedContext = it }
    }

    private fun resolveMoveSlopPx(): Float {
        cachedMoveSlopPx?.let { return it }
        val density = resolveSystemContext()?.resources?.displayMetrics?.density
        if (density != null && density > 0f) {
            return (HyperOsTwoFingerLongPressDetector.DEFAULT_MOVE_SLOP_DP * density)
                .also { cachedMoveSlopPx = it }
        }
        return FALLBACK_MOVE_SLOP_PX
    }

    private fun resolveDisplayId(event: InputEvent): Int =
        runCatching { getDisplayIdMethod?.invoke(event) as? Int }.getOrNull() ?: Display.DEFAULT_DISPLAY
}
