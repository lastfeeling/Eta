package io.github.mangi.eta.agent.voice.asr

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.voice.audio.SpeechErrorCode
import io.github.mangi.eta.agent.voice.audio.SpeechFailure
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.data.model.SpeechSettings
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal interface SystemRecognitionSession {
    fun finish()
    fun cancel()
}

internal suspend fun recognizeSystemSpeech(
    context: Context,
    settings: SpeechSettings,
    endpointSilenceMs: Int,
    onReady: () -> Unit,
    onLevel: (Float) -> Unit,
    onPreview: (String) -> Unit,
    onRegisterSession: (SystemRecognitionSession?) -> Unit,
): String = withTimeout(SYSTEM_ASR_TIMEOUT_MS) {
    val deferred = CompletableDeferred<String>()
    var recognizer: SpeechRecognizer? = null
    val destroyed = AtomicBoolean(false)
    var latestPartial = ""

    fun destroyRecognizer() {
        if (!destroyed.compareAndSet(false, true)) return
        val active = recognizer
        recognizer = null
        if (active != null) {
            runCatching { active.cancel() }.getOrNull()
            runCatching { active.destroy() }.getOrNull()
        }
    }

    try {
        withContext(Dispatchers.Main.immediate) {
            val created = SystemSpeechRecognizer.create(context)
                ?: throw SpeechFailure(
                    SpeechErrorCode.CONFIGURATION,
                    AppStrings.get(
                        R.string.voice_i18n_system_asr_unavailable,
                        "当前设备未找到可用的系统语音识别服务",
                    ),
                )
            recognizer = created
            onRegisterSession(
                object : SystemRecognitionSession {
                    override fun finish() {
                        if (!destroyed.get()) {
                            runCatching { created.stopListening() }.getOrNull()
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

                    override fun onBeginningOfSpeech() = Unit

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
                        deferred.completeExceptionally(mapSystemRecognitionError(error))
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
                val language = settings.language.trim().ifEmpty { Locale.getDefault().toLanguageTag() }
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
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
    } finally {
        onRegisterSession(null)
        withContext(Dispatchers.Main.immediate) {
            destroyRecognizer()
        }
    }
}

internal fun mapSystemRecognitionError(error: Int): SpeechFailure = when (error) {
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechFailure(
        SpeechErrorCode.PERMISSION,
        AppStrings.get(R.string.voice_i18n_mic_permission_required, "请允许 Eta 使用麦克风"),
    )
    SpeechRecognizer.ERROR_NO_MATCH,
    SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
    -> SpeechFailure(
        SpeechErrorCode.NO_SPEECH,
        AppStrings.get(R.string.voice_i18n_no_speech_recognized, "没有识别到语音，请重试"),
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

private const val SYSTEM_ASR_TIMEOUT_MS = 90_000L
