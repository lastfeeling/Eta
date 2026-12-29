package io.github.mangi.eta.agent.voice.asr

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.provider.Settings
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import java.util.Locale

internal data class SystemRecognitionEngineOption(
    val componentName: String,
    val packageName: String,
    val label: String,
    val hasRecordAudioPermission: Boolean = true,
    val isPreferred: Boolean = true,
)

internal object SystemSpeechRecognizer {
    fun create(context: Context): SpeechRecognizer? {
        val appContext = context.applicationContext
        resolveExternalService(appContext)?.let { component ->
            return SpeechRecognizer.createSpeechRecognizer(appContext, component)
        }
        return if (SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
        } else {
            null
        }
    }

    internal fun hasRecordAudioPermission(context: Context, packageName: String): Boolean =
        runCatching {
            context.packageManager.checkPermission(
                Manifest.permission.RECORD_AUDIO,
                packageName,
            ) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

    internal fun isPreferredSpeechPackage(packageName: String, isSystemApp: Boolean): Boolean {
        if (isSystemApp) return true
        val lower = packageName.lowercase(Locale.ROOT)
        return lower == XIAOMI_SPEECH_PACKAGE ||
            lower == GOOGLE_SPEECH_PACKAGE ||
            lower == "com.google.android.googlequicksearchbox" ||
            lower == "com.google.android.as" ||
            lower.contains("speech") ||
            lower.contains("tts") ||
            lower.contains("voice") ||
            lower.contains("whisper") ||
            lower.contains("sherpa") ||
            lower.contains("futo") ||
            lower.contains("vosk") ||
            lower.contains("sayboard")
    }

    internal fun queryInstalledEngines(context: Context): List<SystemRecognitionEngineOption> {
        val appContext = context.applicationContext
        val pm = appContext.packageManager
        val configured = configuredService(appContext)
        val services = runCatching {
            pm.queryIntentServices(
                Intent(RecognitionService.SERVICE_INTERFACE),
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()),
            )
        }.getOrDefault(emptyList())
        val seen = LinkedHashSet<String>()
        return services
            .asSequence()
            .mapNotNull { info ->
                val serviceInfo = info.serviceInfo ?: return@mapNotNull null
                if (
                    serviceInfo.packageName == appContext.packageName ||
                    !serviceInfo.exported ||
                    !serviceInfo.enabled ||
                    serviceInfo.applicationInfo?.enabled == false
                ) {
                    return@mapNotNull null
                }
                val isSystem = (serviceInfo.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM != 0
                val isConfigured = ComponentName(serviceInfo.packageName, serviceInfo.name) == configured
                val isPreferred = isConfigured || isPreferredSpeechPackage(serviceInfo.packageName, isSystem)
                val hasMic = hasRecordAudioPermission(appContext, serviceInfo.packageName)
                EngineEntry(
                    info = info,
                    serviceInfo = serviceInfo,
                    isConfigured = isConfigured,
                    isSystem = isSystem,
                    isPreferred = isPreferred,
                    hasMic = hasMic,
                )
            }
            .sortedWith(
                compareByDescending<EngineEntry> { it.isConfigured && it.hasMic }
                    .thenByDescending { it.isPreferred && it.hasMic }
                    .thenByDescending { it.isConfigured }
                    .thenByDescending {
                        it.serviceInfo.packageName == XIAOMI_SPEECH_PACKAGE ||
                            it.serviceInfo.packageName.contains("speech", ignoreCase = true)
                    }
                    .thenByDescending { it.isSystem }
                    .thenByDescending { it.hasMic },
            )
            .mapNotNull { entry ->
                val si = entry.serviceInfo
                val component = ComponentName(si.packageName, si.name).flattenToString()
                if (!seen.add(component)) return@mapNotNull null
                val label = runCatching {
                    entry.info.loadLabel(pm).toString().trim()
                }.getOrDefault("").ifBlank {
                    runCatching {
                        pm.getApplicationLabel(si.applicationInfo).toString().trim()
                    }.getOrDefault(si.packageName)
                }
                SystemRecognitionEngineOption(
                    componentName = component,
                    packageName = si.packageName,
                    label = label,
                    hasRecordAudioPermission = entry.hasMic,
                    isPreferred = entry.isPreferred,
                )
            }
            .toList()
    }

    internal fun candidateComponents(
        context: Context,
        preferredComponent: String,
    ): List<ComponentName> {
        val trimmed = preferredComponent.trim()
        if (trimmed.isNotEmpty()) {
            ComponentName.unflattenFromString(trimmed)?.let { return listOf(it) }
        }
        val appContext = context.applicationContext
        val installed = queryInstalledEngines(appContext)
        val preferred = installed.filter { it.isPreferred }
        val pool = preferred.ifEmpty { installed }
        val ordered = LinkedHashSet<ComponentName>()
        pool.forEach { option ->
            ComponentName.unflattenFromString(option.componentName)?.let(ordered::add)
        }
        resolveExternalService(appContext)?.let(ordered::add)
        return ordered.toList()
    }

    internal fun resolveEngineLabel(context: Context, component: ComponentName?): String {
        if (component == null) return ""
        val appContext = context.applicationContext
        val flattened = component.flattenToString()
        queryInstalledEngines(appContext).firstOrNull {
            it.componentName == flattened || it.packageName == component.packageName
        }?.let { return it.label }
        val pm = appContext.packageManager
        return runCatching {
            val appInfo = pm.getApplicationInfo(component.packageName, 0)
            pm.getApplicationLabel(appInfo).toString().trim()
        }.getOrDefault("").ifBlank { component.packageName }
    }

    internal fun engineMissingMicPermission(
        installed: List<SystemRecognitionEngineOption>,
        selectedComponent: String,
    ): SystemRecognitionEngineOption? {
        val trimmed = selectedComponent.trim()
        if (trimmed.isNotEmpty()) {
            return installed.firstOrNull { it.componentName == trimmed }
                ?.takeUnless { it.hasRecordAudioPermission }
        }
        val preferred = installed.filter { it.isPreferred }.ifEmpty { installed }
        if (preferred.any { it.hasRecordAudioPermission }) return null
        return preferred.firstOrNull { it.packageName == XIAOMI_SPEECH_PACKAGE }
            ?: preferred.firstOrNull()
    }

    private data class EngineEntry(
        val info: ResolveInfo,
        val serviceInfo: android.content.pm.ServiceInfo,
        val isConfigured: Boolean,
        val isSystem: Boolean,
        val isPreferred: Boolean,
        val hasMic: Boolean,
    )

    internal fun resolveExternalService(context: Context): ComponentName? {
        val configured = configuredService(context)
        val services = context.packageManager.queryIntentServices(
            Intent(RecognitionService.SERVICE_INTERFACE),
            PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()),
        )
        return selectExternalService(services, context.packageName, configured)
    }

    private fun configuredService(context: Context): ComponentName? =
        runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                VOICE_RECOGNITION_SERVICE,
            )?.let(ComponentName::unflattenFromString)
        }.getOrNull()

    internal fun selectExternalService(
        services: List<ResolveInfo>,
        ownPackage: String,
        configured: ComponentName?,
    ): ComponentName? = services
        .asSequence()
        .mapNotNull { it.serviceInfo }
        .filter {
            it.packageName != ownPackage && it.exported && it.enabled &&
                it.applicationInfo?.enabled != false
        }
        .filter {
            val component = ComponentName(it.packageName, it.name)
            component == configured ||
                it.permission == "android.permission.BIND_SPEECH_RECOGNITION_SERVICE"
        }
        .sortedWith(
            compareByDescending<android.content.pm.ServiceInfo> {
                ComponentName(it.packageName, it.name) == configured
            }.thenByDescending {
                (it.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM != 0
            },
        )
        .map { ComponentName(it.packageName, it.name) }
        .firstOrNull()

    private const val VOICE_RECOGNITION_SERVICE = "voice_recognition_service"
    private const val XIAOMI_SPEECH_PACKAGE = "com.xiaomi.mibrain.speech"
    private const val GOOGLE_SPEECH_PACKAGE = "com.google.android.tts"
}
