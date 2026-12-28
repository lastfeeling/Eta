package io.github.mangi.eta.agent.accessibility

import android.app.BroadcastOptions
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.agent.device.RootAccess
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 无障碍保持与恢复客户端：同时协同应用侧（WRITE_SECURE_SETTINGS / Root）与 system_server 后端（LSPosed）。
 */
internal object AccessibilityProtectionClient {
    private const val CONTROL_TIMEOUT_MS = 2_000L
    private const val ROOT_REQUEST_TIMEOUT_MS = 15_000L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun isEnabled(context: Context): Boolean =
        AccessibilitySelfHealer.isKeepAliveEnabled(context)

    fun setEnabled(
        context: Context,
        enabled: Boolean,
        onResult: (ControlResult) -> Unit,
    ) {
        val appContext = context.applicationContext
        ioScope.launch {
            val result = applySetEnabledBlocking(appContext, enabled)
            mainHandler.post { onResult(result) }
        }
    }

    private suspend fun applySetEnabledBlocking(
        appContext: Context,
        enabled: Boolean,
    ): ControlResult {
        if (!enabled) {
            AccessibilitySelfHealer.setKeepAlivePreference(
                context = appContext,
                enabled = false,
                userAuthorized = false,
            )
            AccessibilitySelfHealer.syncGlobalSettingBestEffort(appContext, enabled = false)
            return ControlResult(status = ControlStatus.APPLIED, enabled = false)
        }

        // 若设备存在 su 且尚未授权，用户主动开启“强制保持无障碍”时触发一次显式 Root 授权
        if (
            !AccessibilitySelfHealer.hasWriteSecureSettings(appContext) &&
            !RootAccess.isGranted &&
            RootAccess.state.value.suPresent
        ) {
            withTimeoutOrNull(ROOT_REQUEST_TIMEOUT_MS) {
                RootAccess.request(appContext).join()
            }
        }

        if (RootAccess.isGranted && !AccessibilitySelfHealer.hasWriteSecureSettings(appContext)) {
            AccessibilitySelfHealer.ensureWriteSecureSettingsViaRoot(appContext)
        }

        // 1. 优先使用 WRITE_SECURE_SETTINGS 或 Root 直接写入并持久保护
        if (AccessibilitySelfHealer.canDirectEnable(appContext)) {
            AccessibilitySelfHealer.setKeepAlivePreference(
                context = appContext,
                enabled = true,
                userAuthorized = true,
            )
            AccessibilitySelfHealer.ensureRestoredBlocking(
                context = appContext,
                reason = "user_toggle_on",
                forceEnable = true,
            )
            AccessibilitySelfHealer.syncGlobalSettingBestEffort(appContext, enabled = true)
            return ControlResult(status = ControlStatus.APPLIED, enabled = true)
        }

        // 2. 回退到 LSPosed system_server 控制通道
        val systemResult = sendSystemRequestBlocking(
            context = appContext,
            action = AccessibilityProtectionProtocol.ACTION_SET,
            enabled = true,
        )
        if (systemResult.status == ControlStatus.APPLIED) {
            AccessibilitySelfHealer.setKeepAlivePreference(
                context = appContext,
                enabled = systemResult.enabled,
                userAuthorized = systemResult.enabled,
            )
        }
        return systemResult
    }

    fun requestRecoveryBlocking(context: Context): ControlStatus {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return ControlStatus.UNAVAILABLE
        }
        val appContext = context.applicationContext
        if (AccessibilitySelfHealer.ensureRestoredBlocking(appContext, "runtime_recovery")) {
            return ControlStatus.APPLIED
        }
        return sendSystemRequestBlocking(
            context = appContext,
            action = AccessibilityProtectionProtocol.ACTION_RECOVER,
            enabled = true,
        ).status
    }

    internal fun requestSystemBackendEnableOrRecoverBlocking(context: Context): Boolean {
        if (Looper.myLooper() == Looper.getMainLooper() || EtaApp.serviceInstance == null) {
            return false
        }
        val appContext = context.applicationContext
        val setResult = sendSystemRequestBlocking(
            context = appContext,
            action = AccessibilityProtectionProtocol.ACTION_SET,
            enabled = true,
        )
        if (setResult.status == ControlStatus.APPLIED) {
            sendSystemRequestBlocking(
                context = appContext,
                action = AccessibilityProtectionProtocol.ACTION_RECOVER,
                enabled = true,
            )
            return true
        }
        val recoverResult = sendSystemRequestBlocking(
            context = appContext,
            action = AccessibilityProtectionProtocol.ACTION_RECOVER,
            enabled = true,
        )
        return recoverResult.status == ControlStatus.APPLIED
    }

    internal fun sendSystemSetAsyncBestEffort(context: Context, enabled: Boolean) {
        sendRequest(
            context = context.applicationContext,
            action = AccessibilityProtectionProtocol.ACTION_SET,
            enabled = enabled,
            scheduler = mainHandler,
        ) { /* best-effort sync */ }
    }

    private fun sendSystemRequestBlocking(
        context: Context,
        action: String,
        enabled: Boolean,
    ): ControlResult {
        val latch = CountDownLatch(1)
        var captured = ControlResult(
            status = ControlStatus.UNAVAILABLE,
            enabled = isEnabled(context),
        )
        sendRequest(
            context = context.applicationContext,
            action = action,
            enabled = enabled,
            scheduler = mainHandler,
        ) { result ->
            captured = result
            latch.countDown()
        }
        val completed = runCatching {
            latch.await(CONTROL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        }.getOrDefault(false)
        return if (completed) {
            captured
        } else {
            ControlResult(status = ControlStatus.UNAVAILABLE, enabled = isEnabled(context))
        }
    }

    private fun sendRequest(
        context: Context,
        action: String,
        enabled: Boolean,
        scheduler: Handler,
        onResult: (ControlResult) -> Unit,
    ) {
        val intent = Intent(action)
            .setPackage(AccessibilityProtectionProtocol.RECEIVER_PACKAGE)
            .putExtra(
                AccessibilityProtectionProtocol.EXTRA_PROTOCOL_VERSION,
                AccessibilityProtectionProtocol.VERSION,
            )
            .putExtra(AccessibilityProtectionProtocol.EXTRA_ENABLED, enabled)
        val resultReceiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context, intent: Intent?) {
                val actualEnabled = getResultExtras(false)?.getBoolean(
                    AccessibilityProtectionProtocol.EXTRA_ENABLED,
                    isEnabled(context),
                ) ?: isEnabled(context)
                onResult(
                    ControlResult(
                        status = resultCode.toControlStatus(),
                        enabled = actualEnabled,
                    ),
                )
            }
        }

        try {
            // Android 14 起广播默认不共享发送者身份；保护后端必须取得真实 UID 才接受请求。
            val options = BroadcastOptions.makeBasic()
                .setShareIdentityEnabled(true)
                .toBundle()
            context.sendOrderedBroadcast(
                intent,
                null,
                options,
                resultReceiver,
                scheduler,
                AccessibilityProtectionProtocol.RESULT_UNAVAILABLE,
                null,
                null,
            )
        } catch (_: RuntimeException) {
            scheduler.post {
                onResult(
                    ControlResult(
                        status = ControlStatus.UNAVAILABLE,
                        enabled = isEnabled(context),
                    ),
                )
            }
        }
    }

    data class ControlResult(
        val status: ControlStatus,
        val enabled: Boolean,
    )

    enum class ControlStatus {
        APPLIED,
        UNAVAILABLE,
        REJECTED,
    }

    private fun Int.toControlStatus(): ControlStatus = when (this) {
        AccessibilityProtectionProtocol.RESULT_APPLIED -> ControlStatus.APPLIED
        AccessibilityProtectionProtocol.RESULT_REJECTED -> ControlStatus.REJECTED
        else -> ControlStatus.UNAVAILABLE
    }
}
