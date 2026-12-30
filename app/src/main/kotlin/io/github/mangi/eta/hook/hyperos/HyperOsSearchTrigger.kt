package io.github.mangi.eta.hook.hyperos

import android.content.Context
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.ModuleConfig
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.core.ModuleLogger
import io.github.mangi.eta.hook.system.CircleToSearchInvoker

internal object HyperOsSearchTrigger {
    fun isEnabled(): Boolean = Prefs.isEnabled(Prefs.Keys.GESTURE_BAR_CIRCLE_TO_SEARCH)

    fun isDoubleFingerEnabled(): Boolean = Prefs.isEnabled(Prefs.Keys.DOUBLE_FINGER_CIRCLE_TO_SEARCH)

    fun isAnyEnabled(): Boolean = isEnabled() || isDoubleFingerEnabled()

    fun isEnabledForKind(kind: HyperOsScreenSearchKind): Boolean = when (kind) {
        HyperOsScreenSearchKind.GESTURE_BAR -> isEnabled()
        HyperOsScreenSearchKind.TWO_FINGER -> isDoubleFingerEnabled()
    }

    fun trigger(context: Context?, logger: ModuleLogger): Boolean {
        if (!isEnabled()) return false
        return invoke(
            context = context,
            logger = logger,
            source = "HyperOS",
            entryPoint = 1,
            missingContextKey = "hyperos_search_context_missing",
            failureKey = "hyperos_search_failed",
        )
    }

    fun isDoubleFingerAvailable(
        context: Context?,
        logger: ModuleLogger,
        source: String = "HyperOS-TwoFinger",
    ): Boolean {
        if (!isDoubleFingerEnabled() || context == null) return false
        return try {
            CircleToSearchInvoker.isAvailable(context, logger, source, "保留系统行为")
        } catch (exception: Exception) {
            logger.warnThrottled("hyperos_two_finger_available_failed") {
                "$source: 双指搜索可用性检查失败，type=${exception.safeLogType()}"
            }
            false
        }
    }

    fun triggerDoubleFinger(
        context: Context?,
        logger: ModuleLogger,
        source: String = "HyperOS-TwoFinger",
    ): Boolean {
        if (!isDoubleFingerEnabled()) return false
        return invoke(
            context = context,
            logger = logger,
            source = source,
            entryPoint = ModuleConfig.CIRCLE_TO_SEARCH_ENTRYPOINT,
            missingContextKey = "hyperos_two_finger_context_missing",
            failureKey = "hyperos_two_finger_search_failed",
        )
    }

    fun triggerForKind(
        kind: HyperOsScreenSearchKind,
        context: Context?,
        logger: ModuleLogger,
    ): Boolean = when (kind) {
        HyperOsScreenSearchKind.GESTURE_BAR -> trigger(context, logger)
        HyperOsScreenSearchKind.TWO_FINGER -> triggerDoubleFinger(context, logger)
    }

    private fun invoke(
        context: Context?,
        logger: ModuleLogger,
        source: String,
        entryPoint: Int,
        missingContextKey: String,
        failureKey: String,
    ): Boolean {
        if (context == null) {
            logger.warnThrottled(missingContextKey) { "$source: 搜索入口缺少 Context，保留系统行为" }
            return false
        }
        return try {
            CircleToSearchInvoker.isAvailable(context, logger, source, "保留系统行为") &&
                CircleToSearchInvoker.trigger(logger, source, entryPoint = entryPoint)
        } catch (exception: Exception) {
            logger.warnThrottled(failureKey) {
                "$source: 搜索触发失败，type=${exception.safeLogType()}"
            }
            false
        }
    }
}
