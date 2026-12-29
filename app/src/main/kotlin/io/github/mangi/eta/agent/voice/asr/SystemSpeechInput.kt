package io.github.mangi.eta.agent.voice.asr

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.voice.audio.SpeechErrorCode
import io.github.mangi.eta.agent.voice.audio.SpeechFailure
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.data.model.SpeechSettings
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal interface SystemRecognitionSession {
    fun finish()
    fun cancel()
}

private class RetryableRecognitionFailure(val errorCode: Int) : Exception("error=$errorCode")

internal suspend fun recognizeSystemSpeech(
    context: Context,
    settings: SpeechSettings,
    endpointSilenceMs: Int,
    onReady: () -> Unit,
    onLevel: (Float) -> Unit,
    onPreview: (String) -> Unit,
    onRegisterSession: (SystemRecognitionSession?) -> Unit,
): String = withTimeout(SYSTEM_ASR_TIMEOUT_MS) {
    val appContext = context.applicationContext
    val explicitService = settings.systemAsrService.trim()
    val candidates = SystemSpeechRecognizer.candidateComponents(appContext, explicitService)
    val attempts = buildList {
        candidates.forEach { component ->
            val primaryLang = normalizeRecognitionLanguage(settings.language)
            add(component to primaryLang)
            // Google 语音识别服务常要求 cmn-Hans-CN 而非 zh-CN；显式指定或默认尝试时额外兼容一次。
            if (
                component.packageName == GOOGLE_TTS_PACKAGE &&
                primaryLang.startsWith("zh", ignoreCase = true) &&
                !primaryLang.equals("cmn-Hans-CN", ignoreCase = true)
            ) {
                add(component to "cmn-Hans-CN")
            }
        }
        if (explicitService.isEmpty() && SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)) {
            add(null to normalizeRecognitionLanguage(settings.language))
        }
    }
    if (attempts.isEmpty()) {
        throw SpeechFailure(
            SpeechErrorCode.CONFIGURATION,
            AppStrings.get(
                R.string.voice_i18n_system_asr_unavailable,
                "当前设备未找到可用的系统语音识别服务",
            ),
        )
    }

    val hasAppRecordAudio = appContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED
    var lastRetryableError: Int? = null
    var lastFailedComponent: ComponentName? = null
    var permissionMissingComponent: ComponentName? = null
    for ((index, attempt) in attempts.withIndex()) {
        val (component, language) = attempt
        val hasFallback = index < attempts.lastIndex
        try {
            return@withTimeout runSingleSystemRecognition(
                context = appContext,
                component = component,
                language = language,
                endpointSilenceMs = endpointSilenceMs,
                allowFallbackOnError = hasFallback,
                hasAppRecordAudioPermission = hasAppRecordAudio,
                onReady = onReady,
                onLevel = onLevel,
                onPreview = onPreview,
                onRegisterSession = onRegisterSession,
            )
        } catch (retryable: RetryableRecognitionFailure) {
            lastRetryableError = retryable.errorCode
            lastFailedComponent = component
            if (
                retryable.errorCode == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS &&
                hasAppRecordAudio &&
                component != null &&
                permissionMissingComponent == null
            ) {
                permissionMissingComponent = component
            }
            AndroidAgentLogger.warn(
                "System ASR attempt failed: component=${component?.flattenToShortString() ?: "on_device"} " +
                    "lang=$language error=${retryable.errorCode}, trying next fallback",
            )
        }
    }
    if (permissionMissingComponent != null && hasAppRecordAudio) {
        throw mapSystemRecognitionError(
            error = SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
            hasAppRecordAudioPermission = true,
            engineLabel = SystemSpeechRecognizer.resolveEngineLabel(appContext, permissionMissingComponent),
        )
    }
    throw mapSystemRecognitionError(
        error = lastRetryableError ?: SpeechRecognizer.ERROR_CLIENT,
        hasAppRecordAudioPermission = hasAppRecordAudio,
        engineLabel = SystemSpeechRecognizer.resolveEngineLabel(appContext, lastFailedComponent),
    )
}

private suspend fun runSingleSystemRecognition(
    context: Context,
    component: ComponentName?,
    language: String,
    endpointSilenceMs: Int,
    allowFallbackOnError: Boolean,
    hasAppRecordAudioPermission: Boolean,
    onReady: () -> Unit,
    onLevel: (Float) -> Unit,
    onPreview: (String) -> Unit,
    onRegisterSession: (SystemRecognitionSession?) -> Unit,
): String {
    val deferred = CompletableDeferred<String>()
    var recognizer: SpeechRecognizer? = null
    val destroyed = AtomicBoolean(false)
    var latestPartial = ""
    var receivedSpeech = false

    fun destroyRecognizer() {
        if (!destroyed.compareAndSet(false, true)) return
        val active = recognizer
        recognizer = null
        if (active != null) {
            runCatching { active.cancel() }
            runCatching { active.destroy() }
        }
    }

    return try {
        withContext(Dispatchers.Main.immediate) {
            val created = if (component != null) {
                SpeechRecognizer.createSpeechRecognizer(context, component)
            } else {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            }
            recognizer = created
            onRegisterSession(
                object : SystemRecognitionSession {
                    override fun finish() {
                        if (!destroyed.get()) {
                            runCatching { created.stopListening() }
                        }
                    }

                    override fun cancel() {
                        destroyRecognizer()
                        deferred.cancel()
                    }
                },
            )
            created.setRecognitionListener(
                object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        onReady()
                    }

                    override fun onBeginningOfSpeech() {
                        receivedSpeech = true
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                        onLevel(normalized)
                    }

                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() {
                        onLevel(0f)
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val text = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (text.isNotEmpty()) {
                            receivedSpeech = true
                            latestPartial = text
                            onPreview(text)
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        val finalText = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                            .ifEmpty { latestPartial }
                        deferred.complete(finalText)
                    }

                    override fun onError(error: Int) {
                        if (destroyed.get()) return
                        if (
                            (error == SpeechRecognizer.ERROR_NO_MATCH ||
                                error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) &&
                            latestPartial.isNotBlank()
                        ) {
                            deferred.complete(latestPartial)
                            return
                        }
                        if (
                            allowFallbackOnError &&
                            !receivedSpeech &&
                            isFallbackEligibleError(error, hasAppRecordAudioPermission)
                        ) {
                            deferred.completeExceptionally(RetryableRecognitionFailure(error))
                            return
                        }
                        deferred.completeExceptionally(
                            mapSystemRecognitionError(
                                error = error,
                                hasAppRecordAudioPermission = hasAppRecordAudioPermission,
                                engineLabel = SystemSpeechRecognizer.resolveEngineLabel(context, component),
                            ),
                        )
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                },
            )

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                )
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                if (language.isNotBlank()) {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language)
                }
                if (endpointSilenceMs > 0) {
                    putExtra(
                        RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                        endpointSilenceMs.toLong(),
                    )
                    putExtra(
                        RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                        endpointSilenceMs.toLong(),
                    )
                }
            }
            created.startListening(intent)
        }
        deferred.await()
    } catch (cancel: CancellationException) {
        throw cancel
    } finally {
        onRegisterSession(null)
        withContext(Dispatchers.Main.immediate) {
            destroyRecognizer()
        }
    }
}

internal fun normalizeRecognitionLanguage(
    raw: String,
    defaultLocale: Locale = Locale.getDefault(),
): String {
    val trimmed = raw.trim().replace('_', '-')
    val candidate = if (trimmed.isNotEmpty()) {
        trimmed
    } else {
        val lang = defaultLocale.language.ifBlank { "zh" }
        val country = defaultLocale.country
        if (country.isNotBlank()) "$lang-$country" else lang
    }
    return when (candidate.lowercase(Locale.ROOT)) {
        "zh-hans-cn", "zh-hans", "zh" -> "zh-CN"
        "zh-hant-tw", "zh-hant" -> "zh-TW"
        "zh-hant-hk" -> "zh-HK"
        else -> candidate
    }
}

internal fun isFallbackEligibleError(
    error: Int,
    hasAppRecordAudioPermission: Boolean = false,
): Boolean = when (error) {
    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
    SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT,
    SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
    SpeechRecognizer.ERROR_CLIENT,
    -> true
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> hasAppRecordAudioPermission
    else -> false
}

internal fun mapSystemRecognitionError(
    error: Int,
    hasAppRecordAudioPermission: Boolean = false,
    engineLabel: String = "",
): SpeechFailure = when (error) {
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> if (hasAppRecordAudioPermission) {
        val displayEngine = engineLabel.ifBlank {
            AppStrings.get(R.string.speech_system_asr_engine, "系统语音识别引擎")
        }
        SpeechFailure(
            SpeechErrorCode.CONFIGURATION,
            AppStrings.get(
                R.string.voice_i18n_system_asr_engine_mic_permission,
                "系统识别引擎「%1\$s」未开启麦克风权限，请在语音识别设置中点击前往引擎权限页开启",
                displayEngine,
            ),
        )
    } else {
        SpeechFailure(
            SpeechErrorCode.PERMISSION,
            AppStrings.get(R.string.voice_i18n_mic_permission_required, "请允许 Eta 使用麦克风"),
        )
    }
    SpeechRecognizer.ERROR_NO_MATCH,
    SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
    -> SpeechFailure(
        SpeechErrorCode.NO_SPEECH,
        AppStrings.get(R.string.voice_i18n_no_speech_recognized, "没有识别到语音，请重试"),
    )
    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
    -> SpeechFailure(
        SpeechErrorCode.CONFIGURATION,
        AppStrings.get(
            R.string.voice_i18n_system_asr_language_unsupported,
            "当前系统语音识别引擎不支持所选语言，请在语音识别设置中切换其他系统识别引擎（如小爱语音引擎）",
        ),
    )
    SpeechRecognizer.ERROR_NETWORK,
    SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
    -> SpeechFailure(
        SpeechErrorCode.NETWORK,
        AppStrings.get(R.string.voice_i18n_network_unavailable, "无法连接语音服务，请检查网络"),
    )
    SpeechRecognizer.ERROR_AUDIO,
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
    -> SpeechFailure(
        SpeechErrorCode.AUDIO,
        AppStrings.get(R.string.voice_i18n_system_asr_busy, "系统语音识别正忙或音频初始化失败，请重试"),
    )
    else -> SpeechFailure(
        SpeechErrorCode.PROTOCOL,
        AppStrings.get(R.string.voice_i18n_system_asr_failed, "系统语音识别失败（错误码 %1\$d），请重试", error),
    )
}

private const val GOOGLE_TTS_PACKAGE = "com.google.android.tts"
private const val SYSTEM_ASR_TIMEOUT_MS = 90_000L
