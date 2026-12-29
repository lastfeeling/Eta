package io.github.mangi.eta.agent.voice.asr

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.provider.Settings
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

internal data class SystemRecognitionEngineOption(
    val componentName: String,
    val packageName: String,
    val label: String,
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
                info to serviceInfo
            }
            .sortedWith(
                compareByDescending<Pair<ResolveInfo, android.content.pm.ServiceInfo>> { (_, si) ->
                    ComponentName(si.packageName, si.name) == configured
                }.thenByDescending { (_, si) ->
                    si.packageName == "com.xiaomi.mibrain.speech" ||
                        si.packageName.contains("speech", ignoreCase = true)
                }.thenByDescending { (_, si) ->
                    (si.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM != 0
                },
            )
            .mapNotNull { (info, si) ->
                val component = ComponentName(si.packageName, si.name).flattenToString()
                if (!seen.add(component)) return@mapNotNull null
                val label = runCatching {
                    info.loadLabel(pm).toString().trim()
                }.getOrDefault("").ifBlank {
                    runCatching {
                        pm.getApplicationLabel(si.applicationInfo).toString().trim()
                    }.getOrDefault(si.packageName)
                }
                SystemRecognitionEngineOption(
                    componentName = component,
                    packageName = si.packageName,
                    label = label,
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
        val ordered = LinkedHashSet<ComponentName>()
        resolveExternalService(appContext)?.let(ordered::add)
        queryInstalledEngines(appContext).forEach { option ->
            ComponentName.unflattenFromString(option.componentName)?.let(ordered::add)
        }
        return ordered.toList()
    }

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
}
