package io.github.mangi.eta.agent.accessibility

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.terminal.shellQuote
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.hook.system.appendAccessibilityServiceIfMissing
import io.github.mangi.eta.hook.system.containsAccessibilityService
import io.github.mangi.eta.hook.system.removeAccessibilityServiceIfPresent
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 应用侧无障碍状态判定与多后端自愈器。
 *
 * 解决两类清后台掉无障碍问题：
 * 1. 部分 ROM 在 Settings.Secure 中写入短组件名（`pkg/.agent.accessibility.AgentAccessibilityService`），
 *    进程重启后服务重绑窗口期内仅比较完整类名会误判为“未授权”；
 * 2. 国产 ROM 划掉最近任务卡片会触发 force-stop 并从 ENABLED_ACCESSIBILITY_SERVICES 移除服务；
 *    只要用户曾授权过无障碍（且未手动关闭“强制保持无障碍”），在拥有 WRITE_SECURE_SETTINGS、Root
 *    或 LSPosed system_server 后端时自动无感恢复，且保留其他已启用无障碍服务。
 */
internal object AccessibilitySelfHealer {
    internal const val PREFERENCES_NAME = "accessibility_protection"
    internal const val KEY_ENABLED = "enabled"
    internal const val KEY_USER_AUTHORIZED_ONCE = "user_authorized_once"
    internal const val KEY_USER_EXPLICITLY_DISABLED = "user_explicitly_disabled"

    private const val ZOMBIE_REBIND_CHECK_DELAY_MS = 1_500L
    private const val ZOMBIE_REBIND_TOGGLE_OFF_MS = 350L
    private const val ZOMBIE_REBIND_COOLDOWN_MS = 15_000L

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val restoreLock = Any()
    private val zombieRebindScheduled = AtomicBoolean(false)

    @Volatile
    private var lastZombieRebindAtElapsedMs: Long = 0L

    fun serviceComponentName(context: Context): String =
        ComponentName(context.packageName, AgentAccessibilityService::class.java.name)
            .flattenToString()

    fun hasWriteSecureSettings(context: Context): Boolean =
        runCatching {
            context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
                PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

    fun canDirectEnable(context: Context): Boolean =
        hasWriteSecureSettings(context) || RootAccess.isGranted

    fun canSelfHeal(context: Context): Boolean =
        hasWriteSecureSettings(context) ||
            RootAccess.isGranted ||
            EtaApp.serviceInstance != null

    fun isServiceActiveOrConfigured(context: Context): Boolean =
        AgentAccessibilityService.isAvailable() || isServiceConfigured(context)

    fun isServiceConfigured(context: Context): Boolean =
        isServiceConfiguredInSecureSettings(context) ||
            isServiceEnabledInAccessibilityManager(context)

    fun isServiceConfiguredInSecureSettings(context: Context): Boolean {
        val resolver = context.contentResolver
        val masterEnabled = runCatching {
            Settings.Secure.getInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1
        }.getOrDefault(false)
        if (!masterEnabled) return false
        val raw = runCatching {
            Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.getOrNull()
        return containsAccessibilityServiceFlexible(raw, serviceComponentName(context))
    }

    private fun isServiceEnabledInAccessibilityManager(context: Context): Boolean =
        runCatching {
            val manager = context.getSystemService(AccessibilityManager::class.java)
                ?: return@runCatching false
            val targetPackage = context.packageName
            val targetClass = AgentAccessibilityService::class.java.name
            manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .any { info ->
                    val serviceInfo = info.resolveInfo?.serviceInfo ?: return@any false
                    serviceInfo.packageName == targetPackage && serviceInfo.name == targetClass
                }
        }.getOrDefault(false)

    fun isKeepAliveEnabled(context: Context): Boolean {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val explicitlyDisabled = prefs.getBoolean(KEY_USER_EXPLICITLY_DISABLED, false)
        val localEnabled = prefs.getBoolean(
            KEY_ENABLED,
            AccessibilityProtectionProtocol.DEFAULT_ENABLED,
        )
        val authorizedOnce = prefs.getBoolean(KEY_USER_AUTHORIZED_ONCE, false)
        return resolveKeepAliveEnabled(
            explicitlyDisabled = explicitlyDisabled,
            globalSettingEnabled = isGlobalProtectionSettingEnabled(appContext),
            localEnabled = localEnabled,
            authorizedOnce = authorizedOnce,
        )
    }

    fun setKeepAlivePreference(
        context: Context,
        enabled: Boolean,
        userAuthorized: Boolean = enabled,
    ) {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putBoolean(KEY_USER_EXPLICITLY_DISABLED, !enabled)
        if (userAuthorized) {
            editor.putBoolean(KEY_USER_AUTHORIZED_ONCE, true)
        }
        runCatching { editor.commit() }.getOrDefault(false)
    }

    /**
     * 当观察到无障碍已处于开启或已连接状态时记录用户授权意图，并在后台预置自愈权限。
     */
    fun onAccessibilityObservedEnabled(context: Context) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val explicitlyDisabled = prefs.getBoolean(KEY_USER_EXPLICITLY_DISABLED, false)
        val alreadyAuthorized = prefs.getBoolean(KEY_USER_AUTHORIZED_ONCE, false)
        val alreadyEnabled = prefs.getBoolean(KEY_ENABLED, false)
        if (!alreadyAuthorized || (!explicitlyDisabled && !alreadyEnabled)) {
            runCatching {
                prefs.edit().apply {
                    putBoolean(KEY_USER_AUTHORIZED_ONCE, true)
                    if (!explicitlyDisabled) {
                        putBoolean(KEY_ENABLED, true)
                    }
                }.commit()
            }.getOrDefault(false)
        }
        backgroundScope.launch {
            if (RootAccess.isGranted && !hasWriteSecureSettings(appContext)) {
                ensureWriteSecureSettingsViaRoot(appContext)
            }
            if (!explicitlyDisabled) {
                syncGlobalSettingBestEffort(appContext, enabled = true)
            }
        }
    }

    /**
     * 进程冷启动同步快速路径：仅在已持有 WRITE_SECURE_SETTINGS 时进程内直写（< 2ms），绝不执行 su 或阻塞主线程。
     */
    fun tryImmediateInProcessRestore(context: Context, reason: String): Boolean {
        val appContext = context.applicationContext
        if (isServiceActiveOrConfigured(appContext)) {
            onAccessibilityObservedEnabled(appContext)
            return true
        }
        if (!isKeepAliveEnabled(appContext) || !hasWriteSecureSettings(appContext)) {
            return false
        }
        val restored = synchronized(restoreLock) {
            writeSecureAccessibilityEnabledInProcess(appContext)
        }
        if (restored) {
            AndroidAgentLogger.info(
                "AccessibilitySelfHealer action=immediate_restore reason=$reason outcome=restored",
            )
        }
        return restored
    }

    /**
     * 后台完整自愈路径：优先进程内 WRITE_SECURE_SETTINGS，其次 Root 授权 + 恢复，最后 LSPosed system_server。
     */
    fun ensureRestoredBlocking(
        context: Context,
        reason: String,
        forceEnable: Boolean = false,
    ): Boolean {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return tryImmediateInProcessRestore(context, reason)
        }
        val appContext = context.applicationContext
        if (RootAccess.isGranted && !hasWriteSecureSettings(appContext)) {
            ensureWriteSecureSettingsViaRoot(appContext)
        }

        val alreadyConfigured = isServiceConfigured(appContext)
        val alreadyConnected = AgentAccessibilityService.isAvailable()
        if (alreadyConfigured || alreadyConnected) {
            onAccessibilityObservedEnabled(appContext)
            if (alreadyConfigured && !alreadyConnected && isKeepAliveEnabled(appContext)) {
                scheduleZombieRebindIfNeeded(appContext, reason)
            }
            return true
        }

        if (forceEnable) {
            setKeepAlivePreference(appContext, enabled = true, userAuthorized = true)
        } else if (!isKeepAliveEnabled(appContext)) {
            return false
        }

        return synchronized(restoreLock) {
            if (isServiceActiveOrConfigured(appContext)) return@synchronized true

            // 1. 已持有 WRITE_SECURE_SETTINGS：直接进程内合并写入
            if (hasWriteSecureSettings(appContext) && writeSecureAccessibilityEnabledInProcess(appContext)) {
                syncGlobalSettingBestEffort(appContext, enabled = true)
                AndroidAgentLogger.info(
                    "AccessibilitySelfHealer action=restore via=write_secure_settings reason=$reason",
                )
                return@synchronized true
            }

            // 2. Root 路径：若此前授过 Root，等待探测完成后自动 pm grant WRITE_SECURE_SETTINGS 并恢复
            if (!RootAccess.isGranted) {
                RootAccess.awaitOrRetryIfPreviouslyGranted(appContext, maxWaitMs = 2_000L)
            }
            if (RootAccess.isGranted) {
                val granted = ensureWriteSecureSettingsViaRoot(appContext)
                if (granted && writeSecureAccessibilityEnabledInProcess(appContext)) {
                    syncGlobalSettingBestEffort(appContext, enabled = true)
                    AndroidAgentLogger.info(
                        "AccessibilitySelfHealer action=restore via=root_pm_grant reason=$reason",
                    )
                    return@synchronized true
                }
                if (restoreViaRootSettingsCommand(appContext)) {
                    AndroidAgentLogger.info(
                        "AccessibilitySelfHealer action=restore via=root_settings_cmd reason=$reason",
                    )
                    return@synchronized true
                }
            }

            // 3. LSPosed system_server 保护后端
            val systemRecovered =
                AccessibilityProtectionClient.requestSystemBackendEnableOrRecoverBlocking(appContext)
            if (systemRecovered) {
                AndroidAgentLogger.info(
                    "AccessibilitySelfHealer action=restore via=system_backend reason=$reason",
                )
                return@synchronized true
            }

            isServiceActiveOrConfigured(appContext)
        }
    }

    fun ensureWriteSecureSettingsViaRoot(context: Context): Boolean {
        val appContext = context.applicationContext
        if (hasWriteSecureSettings(appContext)) return true
        if (!RootAccess.isGranted || Looper.myLooper() == Looper.getMainLooper()) return false
        val pkg = shellQuote(appContext.packageName)
        runCatching {
            BoundedRootCommandExecutor(AndroidAgentLogger).use { executor ->
                executor.execute(
                    command = "pm grant $pkg android.permission.WRITE_SECURE_SETTINGS",
                    timeoutMillis = 5_000L,
                    maxOutputBytes = 1024,
                )
            }
        }.getOrNull()
        return hasWriteSecureSettings(appContext)
    }

    internal fun syncGlobalSettingBestEffort(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext
        val desired = if (enabled) 1 else 0
        if (hasWriteSecureSettings(appContext)) {
            val current = runCatching {
                Settings.Global.getInt(
                    appContext.contentResolver,
                    AccessibilityProtectionProtocol.SETTING_NAME,
                    -1,
                )
            }.getOrDefault(-1)
            if (current != desired) {
                runCatching {
                    Settings.Global.putInt(
                        appContext.contentResolver,
                        AccessibilityProtectionProtocol.SETTING_NAME,
                        desired,
                    )
                }.getOrDefault(false)
            }
        } else if (RootAccess.isGranted && Looper.myLooper() != Looper.getMainLooper()) {
            runCatching {
                BoundedRootCommandExecutor(AndroidAgentLogger).use { executor ->
                    executor.execute(
                        command = "settings put global ${AccessibilityProtectionProtocol.SETTING_NAME} $desired",
                        timeoutMillis = 4_000L,
                        maxOutputBytes = 512,
                    )
                }
            }.getOrNull()
        }
        if (EtaApp.serviceInstance != null && isGlobalProtectionSettingEnabled(appContext) != enabled) {
            AccessibilityProtectionClient.sendSystemSetAsyncBestEffort(appContext, enabled)
        }
    }

    private fun writeSecureAccessibilityEnabledInProcess(context: Context): Boolean {
        val resolver = context.contentResolver
        val component = serviceComponentName(context)
        return runCatching {
            val merged = mergeAccessibilityServiceSnapshot(resolver, component)
            val listOk = if (merged != null) {
                Settings.Secure.putString(
                    resolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    merged,
                )
            } else {
                true
            }
            if (!listOk) return@runCatching false
            val masterOk = if (
                Settings.Secure.getInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) != 1
            ) {
                Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            } else {
                true
            }
            listOk && masterOk
        }.getOrDefault(false)
    }

    private fun mergeAccessibilityServiceSnapshot(
        resolver: ContentResolver,
        component: String,
    ): String? {
        val first = Settings.Secure.getString(
            resolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        )
        if (!containsAccessibilityServiceFlexible(first, component)) {
            val latest = Settings.Secure.getString(
                resolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            )
            if (!containsAccessibilityServiceFlexible(latest, component)) {
                return appendAccessibilityServiceIfMissing(latest, component)
            }
        }
        return null
    }

    private fun restoreViaRootSettingsCommand(context: Context): Boolean {
        if (!RootAccess.isGranted || Looper.myLooper() == Looper.getMainLooper()) return false
        val resolver = context.contentResolver
        val component = serviceComponentName(context)
        val current = runCatching {
            Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.getOrNull()
        val targetList = if (containsAccessibilityServiceFlexible(current, component)) {
            current.orEmpty()
        } else {
            appendAccessibilityServiceIfMissing(current, component) ?: component
        }
        val quotedList = shellQuote(targetList)
        val result = runCatching {
            BoundedRootCommandExecutor(AndroidAgentLogger).use { executor ->
                executor.execute(
                    command = "settings put secure enabled_accessibility_services $quotedList; " +
                        "settings put secure accessibility_enabled 1; " +
                        "settings put global ${AccessibilityProtectionProtocol.SETTING_NAME} 1",
                    timeoutMillis = 5_000L,
                    maxOutputBytes = 1024,
                )
            }
        }.getOrNull()
        return result?.ok == true && isServiceConfigured(context)
    }

    /**
     * 部分 ROM 强杀进程后保留了 ENABLED_ACCESSIBILITY_SERVICES 条目但未重绑服务；
     * 若短暂等待后仍未连接，仅对 Eta 自身条目做一次快速重绑（带 15s 冷却，不影响其他无障碍服务）。
     */
    private fun scheduleZombieRebindIfNeeded(context: Context, reason: String) {
        val now = SystemClock.elapsedRealtime()
        if (lastZombieRebindAtElapsedMs != 0L && now - lastZombieRebindAtElapsedMs < ZOMBIE_REBIND_COOLDOWN_MS) {
            return
        }
        if (!canSelfHeal(context)) return
        if (!zombieRebindScheduled.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        backgroundScope.launch {
            try {
                delay(ZOMBIE_REBIND_CHECK_DELAY_MS)
                if (
                    AgentAccessibilityService.isAvailable() ||
                    !isKeepAliveEnabled(appContext) ||
                    !isServiceConfigured(appContext)
                ) {
                    return@launch
                }
                val checkTime = SystemClock.elapsedRealtime()
                if (
                    lastZombieRebindAtElapsedMs != 0L &&
                    checkTime - lastZombieRebindAtElapsedMs < ZOMBIE_REBIND_COOLDOWN_MS
                ) {
                    return@launch
                }
                lastZombieRebindAtElapsedMs = checkTime
                rebindZombieService(appContext, reason)
            } finally {
                zombieRebindScheduled.set(false)
            }
        }
    }

    private suspend fun rebindZombieService(context: Context, reason: String) {
        val component = serviceComponentName(context)
        if (!hasWriteSecureSettings(context) && RootAccess.isGranted) {
            ensureWriteSecureSettingsViaRoot(context)
        }
        if (hasWriteSecureSettings(context)) {
            val resolver = context.contentResolver
            val withoutEta = synchronized(restoreLock) {
                val current = runCatching {
                    Settings.Secure.getString(
                        resolver,
                        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    )
                }.getOrNull()
                val stripped = removeAccessibilityServiceFlexible(current, component)
                    ?: return@synchronized false
                runCatching {
                    Settings.Secure.putString(
                        resolver,
                        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                        stripped,
                    )
                }.getOrDefault(false)
            }
            if (withoutEta) {
                delay(ZOMBIE_REBIND_TOGGLE_OFF_MS)
                synchronized(restoreLock) {
                    writeSecureAccessibilityEnabledInProcess(context)
                }
                AndroidAgentLogger.info(
                    "AccessibilitySelfHealer action=zombie_rebind via=write_secure_settings reason=$reason",
                )
            }
            return
        }
        if (EtaApp.serviceInstance != null) {
            AccessibilityProtectionClient.requestSystemBackendEnableOrRecoverBlocking(context)
        }
    }

    private fun isGlobalProtectionSettingEnabled(context: Context): Boolean =
        runCatching {
            Settings.Global.getInt(
                context.contentResolver,
                AccessibilityProtectionProtocol.SETTING_NAME,
                0,
            ) == 1
        }.getOrDefault(false)
}

internal fun resolveKeepAliveEnabled(
    explicitlyDisabled: Boolean,
    globalSettingEnabled: Boolean,
    localEnabled: Boolean,
    authorizedOnce: Boolean,
): Boolean {
    if (explicitlyDisabled) return false
    return globalSettingEnabled || localEnabled || authorizedOnce
}

internal fun containsAccessibilityServiceFlexible(
    currentValue: String?,
    componentName: String,
): Boolean {
    if (containsAccessibilityService(currentValue, componentName)) return true
    if (currentValue.isNullOrBlank()) return false
    return containsAccessibilityService(currentValue.lowercase(), componentName.lowercase())
}

internal fun removeAccessibilityServiceFlexible(
    currentValue: String?,
    componentName: String,
): String? {
    removeAccessibilityServiceIfPresent(currentValue, componentName)?.let { return it }
    if (currentValue.isNullOrBlank()) return null
    val entries = currentValue.split(':').map(String::trim).filter(String::isNotEmpty)
    val lowerTarget = componentName.lowercase()
    var removed = false
    val kept = entries.filter { entry ->
        val matches = containsAccessibilityService(entry.lowercase(), lowerTarget)
        if (matches) removed = true
        !matches
    }
    return if (removed) kept.joinToString(":") else null
}
