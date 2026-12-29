package io.github.mangi.eta.agent.voice.asr

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal interface SystemRecognitionSession {
    fun finish()
    fun cancel()
}

internal interface SystemRecognizerHandle {
    fun setRecognitionListener(listener: RecognitionListener)
    fun startListening(intent: Intent)
    fun stopListening()
    fun cancel()
    fun destroy()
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
            return@withTimeout runContinuousSystemRecognition(
                context = appContext,
                component = component,
                language = language,
                endpointSilenceMs = endpointSilenceMs,
                allowFallbackOnError = hasFallback,
                hasAppRecordAudioPermission = hasAppRecordAudio,
                engineLabel = SystemSpeechRecognizer.resolveEngineLabel(appContext, component),
                recognizerFactory = { createPlatformRecognizer(appContext, component) },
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

private fun createPlatformRecognizer(
    context: Context,
    component: ComponentName?,
): SystemRecognizerHandle {
    val delegate = if (component != null) {
        SpeechRecognizer.createSpeechRecognizer(context, component)
    } else {
        SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
    }
    return object : SystemRecognizerHandle {
        override fun setRecognitionListener(listener: RecognitionListener) {
            delegate.setRecognitionListener(listener)
        }

        override fun startListening(intent: Intent) {
            delegate.startListening(intent)
        }

        override fun stopListening() {
            delegate.stopListening()
        }

        override fun cancel() {
            delegate.cancel()
        }

        override fun destroy() {
            delegate.destroy()
        }
    }
}

/**
 * 经典两阶段语音识别状态机（对齐小爱 / ChatGPT Voice / 微信语音输入）：
 * 1. 开口前等待阶段：自动断句模式（数字助理浮窗）给足 15 秒开口等待；手动点击/按住说话/测试识别给足 60 秒等待。
 *    底层 Android SpeechRecognizer 若因内置 2~4 秒短超时提前报 NO_MATCH / SPEECH_TIMEOUT，后台静默无缝续听。
 * 2. 开口后阶段：
 *    - 手动听写 / 按住说话（[endpointSilenceMs] == 0）：跨停顿连续拼接多句，绝不中途切断，直到用户点完成或松手。
 *    - 浮窗自动发送（[endpointSilenceMs] > 0）：仅在已识别出有效文本且静默达到设定停顿时长后才自动收尾发送。
 */
internal suspend fun runContinuousSystemRecognition(
    context: Context,
    component: ComponentName?,
    language: String,
    endpointSilenceMs: Int,
    allowFallbackOnError: Boolean,
    hasAppRecordAudioPermission: Boolean,
    engineLabel: String,
    recognizerFactory: () -> SystemRecognizerHandle,
    nowMs: () -> Long = SystemClock::elapsedRealtime,
    onReady: () -> Unit,
    onLevel: (Float) -> Unit,
    onPreview: (String) -> Unit,
    onRegisterSession: (SystemRecognitionSession?) -> Unit,
): String = withContext(Dispatchers.Main.immediate) {
    coroutineScope {
        val automaticEndpoint = endpointSilenceMs > 0
        val initialWaitMs = if (automaticEndpoint) INITIAL_AUTO_ENDPOINT_WAIT_MS else INITIAL_MANUAL_WAIT_MS
        val postSpeechSilenceMs = if (automaticEndpoint) {
            endpointSilenceMs.toLong().coerceAtLeast(MIN_POST_SPEECH_SILENCE_MS) + POST_SPEECH_LATENCY_BUFFER_MS
        } else {
            0L
        }

        val deferred = CompletableDeferred<String>()
        val destroyed = AtomicBoolean(false)
        val sessionStartedAtMs = nowMs()

        var activeHandle: SystemRecognizerHandle? = null
        var roundIndex = 0
        var activeGeneration = 0
        var roundListening = false
        var readyNotified = false
        var finishRequested = false
        var busyRecoveryCount = 0

        var accumulatedText = ""
        var currentPartial = ""
        var lastPreviewedText = ""
        var lastComparableContent = ""
        var currentRoundHasSpeech = false
        var lastTranscriptChangeAtMs = sessionStartedAtMs
        var lastSpeechActivityAtMs = sessionStartedAtMs
        var lastPreSpeechVoiceAtMs = sessionStartedAtMs

        var initialWaitJob: Job? = null
        var postSpeechEndpointJob: Job? = null
        var finishTimeoutJob: Job? = null
        var restartJob: Job? = null

        fun hasAnyTranscript(): Boolean = accumulatedText.isNotBlank() || currentPartial.isNotBlank()

        fun combinedTranscript(): String = joinTranscriptSegments(accumulatedText, currentPartial)

        fun destroyActiveHandle() {
            val handle = activeHandle
            activeHandle = null
            roundListening = false
            if (handle != null) {
                try {
                    handle.cancel()
                } catch (_: Throwable) {
                }
                try {
                    handle.destroy()
                } catch (_: Throwable) {
                }
            }
        }

        fun shutdownSession() {
            if (!destroyed.compareAndSet(false, true)) return
            initialWaitJob?.cancel()
            postSpeechEndpointJob?.cancel()
            finishTimeoutJob?.cancel()
            restartJob?.cancel()
            destroyActiveHandle()
        }

        fun completeWithTranscriptOrNoSpeech() {
            val finalTranscript = combinedTranscript().trim()
            shutdownSession()
            if (finalTranscript.isNotEmpty()) {
                deferred.complete(finalTranscript)
            } else {
                deferred.completeExceptionally(
                    mapSystemRecognitionError(
                        error = SpeechRecognizer.ERROR_NO_MATCH,
                        hasAppRecordAudioPermission = hasAppRecordAudioPermission,
                        engineLabel = engineLabel,
                    ),
                )
            }
        }

        fun failSession(throwable: Throwable) {
            shutdownSession()
            deferred.completeExceptionally(throwable)
        }

        fun requestFinish() {
            if (destroyed.get() || deferred.isCompleted || finishRequested) return
            finishRequested = true
            initialWaitJob?.cancel()
            postSpeechEndpointJob?.cancel()
            restartJob?.cancel()

            val handle = activeHandle
            val needFinalFlush = roundListening && handle != null &&
                (currentRoundHasSpeech || currentPartial.isNotBlank() || accumulatedText.isBlank())
            if (!needFinalFlush) {
                completeWithTranscriptOrNoSpeech()
                return
            }
            try {
                handle.stopListening()
            } catch (_: Throwable) {
                completeWithTranscriptOrNoSpeech()
                return
            }
            finishTimeoutJob?.cancel()
            finishTimeoutJob = launch {
                delay(FINISH_STOP_FLUSH_TIMEOUT_MS)
                if (!destroyed.get() && !deferred.isCompleted) {
                    completeWithTranscriptOrNoSpeech()
                }
            }
        }

        fun ensurePostSpeechEndpointWatcher() {
            if (!automaticEndpoint || !hasAnyTranscript() || finishRequested) return
            if (postSpeechEndpointJob?.isActive == true) return
            postSpeechEndpointJob = launch {
                while (!destroyed.get() && !finishRequested && !deferred.isCompleted) {
                    val remaining = (lastSpeechActivityAtMs + postSpeechSilenceMs) - nowMs()
                    if (remaining <= 0L) break
                    delay(remaining)
                }
                if (!destroyed.get() && !finishRequested && !deferred.isCompleted) {
                    onLevel(0f)
                    requestFinish()
                }
            }
        }

        fun recordTranscriptProgress(combined: String) {
            if (combined.isBlank()) return
            initialWaitJob?.cancel()
            if (combined != lastPreviewedText) {
                lastPreviewedText = combined
                onPreview(combined)
            }
            val comparable = comparableContent(combined)
            if (comparable != lastComparableContent) {
                lastComparableContent = comparable
                val now = nowMs()
                lastTranscriptChangeAtMs = now
                lastSpeechActivityAtMs = now
            }
            ensurePostSpeechEndpointWatcher()
        }

        val recognitionIntent = buildSystemRecognitionIntent(
            callingPackage = context.packageName,
            language = language,
            endpointSilenceMs = endpointSilenceMs,
        )

        fun startRound(recreateHandle: Boolean, delayMs: Long = 0L) {
            if (destroyed.get() || finishRequested || deferred.isCompleted) return
            restartJob?.cancel()
            val startAction: () -> Unit = action@{
                if (destroyed.get() || finishRequested || deferred.isCompleted) return@action
                if (recreateHandle || activeHandle == null) {
                    destroyActiveHandle()
                }
                val generation = ++activeGeneration
                currentPartial = ""
                currentRoundHasSpeech = false
                val handle = activeHandle ?: try {
                    recognizerFactory().also { activeHandle = it }
                } catch (err: Throwable) {
                    if (!hasAnyTranscript() && roundIndex == 0 && allowFallbackOnError) {
                        failSession(RetryableRecognitionFailure(SpeechRecognizer.ERROR_CLIENT))
                    } else if (hasAnyTranscript()) {
                        completeWithTranscriptOrNoSpeech()
                    } else {
                        failSession(
                            mapSystemRecognitionError(
                                error = SpeechRecognizer.ERROR_CLIENT,
                                hasAppRecordAudioPermission = hasAppRecordAudioPermission,
                                engineLabel = engineLabel,
                            ),
                        )
                    }
                    return@action
                }

                handle.setRecognitionListener(
                    object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            if (destroyed.get() || generation != activeGeneration) return
                            busyRecoveryCount = 0
                            if (!readyNotified) {
                                readyNotified = true
                                onReady()
                            }
                        }

                        override fun onBeginningOfSpeech() {
                            if (destroyed.get() || generation != activeGeneration) return
                            currentRoundHasSpeech = true
                            val now = nowMs()
                            if (!hasAnyTranscript()) {
                                lastPreSpeechVoiceAtMs = now
                            } else {
                                val cap = lastTranscriptChangeAtMs + MAX_RMS_SILENCE_EXTENSION_MS
                                lastSpeechActivityAtMs = maxOf(lastSpeechActivityAtMs, minOf(now, cap))
                            }
                        }

                        override fun onRmsChanged(rmsdB: Float) {
                            if (destroyed.get() || generation != activeGeneration) return
                            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                            onLevel(normalized)
                            if (normalized >= ACTIVE_VOICE_LEVEL_THRESHOLD) {
                                currentRoundHasSpeech = true
                                val now = nowMs()
                                if (!hasAnyTranscript()) {
                                    val preCap = sessionStartedAtMs + initialWaitMs
                                    lastPreSpeechVoiceAtMs = maxOf(lastPreSpeechVoiceAtMs, minOf(now, preCap))
                                } else {
                                    val postCap = lastTranscriptChangeAtMs + MAX_RMS_SILENCE_EXTENSION_MS
                                    lastSpeechActivityAtMs = maxOf(lastSpeechActivityAtMs, minOf(now, postCap))
                                }
                            }
                        }

                        override fun onBufferReceived(buffer: ByteArray?) = Unit

                        override fun onEndOfSpeech() {
                            if (destroyed.get() || generation != activeGeneration) return
                            onLevel(0f)
                        }

                        override fun onPartialResults(partialResults: Bundle?) {
                            if (destroyed.get() || generation != activeGeneration) return
                            val text = partialResults
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()
                                ?.trim()
                                .orEmpty()
                            if (text.isNotEmpty()) {
                                busyRecoveryCount = 0
                                currentRoundHasSpeech = true
                                currentPartial = text
                                recordTranscriptProgress(combinedTranscript())
                            }
                        }

                        override fun onResults(results: Bundle?) {
                            if (destroyed.get() || generation != activeGeneration) return
                            roundListening = false
                            busyRecoveryCount = 0
                            val segment = results
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()
                                ?.trim()
                                .orEmpty()
                                .ifEmpty { currentPartial }
                            currentPartial = ""
                            currentRoundHasSpeech = false
                            if (segment.isNotBlank()) {
                                accumulatedText = joinTranscriptSegments(accumulatedText, segment)
                                recordTranscriptProgress(accumulatedText)
                            }

                            if (finishRequested) {
                                completeWithTranscriptOrNoSpeech()
                                return
                            }

                            if (automaticEndpoint && accumulatedText.isNotBlank()) {
                                val remainingSilence = (lastSpeechActivityAtMs + postSpeechSilenceMs) - nowMs()
                                if (remainingSilence <= AUTO_ENDPOINT_COMPLETION_MARGIN_MS) {
                                    completeWithTranscriptOrNoSpeech()
                                } else {
                                    ensurePostSpeechEndpointWatcher()
                                    roundIndex++
                                    startRound(recreateHandle = false, delayMs = ROUND_RESTART_DELAY_MS)
                                }
                                return
                            }

                            // 尚未识别到文字或处于手动连续听写模式：只要在等待窗口内就静默续听。
                            if (!hasAnyTranscript() && nowMs() - sessionStartedAtMs >= initialWaitMs) {
                                completeWithTranscriptOrNoSpeech()
                                return
                            }
                            roundIndex++
                            startRound(recreateHandle = false, delayMs = ROUND_RESTART_DELAY_MS)
                        }

                        override fun onError(error: Int) {
                            if (destroyed.get() || generation != activeGeneration) return
                            roundListening = false
                            if (
                                currentPartial.isNotBlank() &&
                                (finishRequested ||
                                    error == SpeechRecognizer.ERROR_NO_MATCH ||
                                    error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                                    error == SpeechRecognizer.ERROR_CLIENT)
                            ) {
                                accumulatedText = joinTranscriptSegments(accumulatedText, currentPartial)
                                currentPartial = ""
                                recordTranscriptProgress(accumulatedText)
                            } else {
                                currentPartial = ""
                            }
                            currentRoundHasSpeech = false

                            // 首轮且尚未开口时若遇到引擎不支持语言/无权限/无网络，立即切换回退引擎。
                            if (
                                allowFallbackOnError &&
                                roundIndex == 0 &&
                                !hasAnyTranscript() &&
                                isFallbackEligibleError(error, hasAppRecordAudioPermission)
                            ) {
                                failSession(RetryableRecognitionFailure(error))
                                return
                            }

                            if (finishRequested) {
                                if (accumulatedText.isNotBlank()) {
                                    completeWithTranscriptOrNoSpeech()
                                } else {
                                    failSession(
                                        mapSystemRecognitionError(
                                            error = error,
                                            hasAppRecordAudioPermission = hasAppRecordAudioPermission,
                                            engineLabel = engineLabel,
                                        ),
                                    )
                                }
                                return
                            }

                            if (
                                error == SpeechRecognizer.ERROR_NO_MATCH ||
                                error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                            ) {
                                if (accumulatedText.isNotBlank()) {
                                    if (automaticEndpoint) {
                                        val remainingSilence = (lastSpeechActivityAtMs + postSpeechSilenceMs) - nowMs()
                                        if (remainingSilence <= AUTO_ENDPOINT_COMPLETION_MARGIN_MS) {
                                            completeWithTranscriptOrNoSpeech()
                                        } else {
                                            ensurePostSpeechEndpointWatcher()
                                            roundIndex++
                                            startRound(recreateHandle = false, delayMs = ROUND_RESTART_DELAY_MS)
                                        }
                                    } else {
                                        roundIndex++
                                        startRound(recreateHandle = false, delayMs = ROUND_RESTART_DELAY_MS)
                                    }
                                    return
                                }
                                if (nowMs() - sessionStartedAtMs + ROUND_RESTART_DELAY_MS < initialWaitMs) {
                                    roundIndex++
                                    startRound(recreateHandle = false, delayMs = ROUND_RESTART_DELAY_MS)
                                    return
                                }
                                failSession(
                                    mapSystemRecognitionError(
                                        error = error,
                                        hasAppRecordAudioPermission = hasAppRecordAudioPermission,
                                        engineLabel = engineLabel,
                                    ),
                                )
                                return
                            }

                            // 续听轮次偶发引擎忙或服务解绑时，重建一次实例平滑恢复。
                            if (
                                roundIndex > 0 &&
                                busyRecoveryCount < MAX_BUSY_RECOVERIES &&
                                (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                                    error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED ||
                                    error == SpeechRecognizer.ERROR_CLIENT)
                            ) {
                                busyRecoveryCount++
                                roundIndex++
                                startRound(recreateHandle = true, delayMs = BUSY_RECOVERY_DELAY_MS)
                                return
                            }

                            if (accumulatedText.isNotBlank()) {
                                completeWithTranscriptOrNoSpeech()
                                return
                            }

                            failSession(
                                mapSystemRecognitionError(
                                    error = error,
                                    hasAppRecordAudioPermission = hasAppRecordAudioPermission,
                                    engineLabel = engineLabel,
                                ),
                            )
                        }

                        override fun onEvent(eventType: Int, params: Bundle?) = Unit
                    },
                )

                try {
                    roundListening = true
                    handle.startListening(recognitionIntent)
                } catch (_: Throwable) {
                    roundListening = false
                    if (accumulatedText.isNotBlank()) {
                        completeWithTranscriptOrNoSpeech()
                    } else {
                        failSession(
                            mapSystemRecognitionError(
                                error = SpeechRecognizer.ERROR_CLIENT,
                                hasAppRecordAudioPermission = hasAppRecordAudioPermission,
                                engineLabel = engineLabel,
                            ),
                        )
                    }
                }
            }

            if (delayMs <= 0L) {
                startAction()
            } else {
                restartJob = launch {
                    delay(delayMs)
                    startAction()
                }
            }
        }

        onRegisterSession(
            object : SystemRecognitionSession {
                override fun finish() {
                    requestFinish()
                }

                override fun cancel() {
                    shutdownSession()
                    deferred.cancel()
                }
            },
        )

        initialWaitJob = launch {
            val waitInitial = (sessionStartedAtMs + initialWaitMs - nowMs()).coerceAtLeast(0L)
            delay(waitInitial)
            if (!hasAnyTranscript() && currentRoundHasSpeech) {
                val grace = (lastPreSpeechVoiceAtMs + PRE_SPEECH_ACTIVE_GRACE_MS - nowMs())
                    .coerceIn(0L, PRE_SPEECH_ACTIVE_GRACE_MS)
                if (grace > 0L) delay(grace)
            }
            if (!destroyed.get() && !hasAnyTranscript() && !finishRequested && !deferred.isCompleted) {
                onLevel(0f)
                failSession(
                    mapSystemRecognitionError(
                        error = SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                        hasAppRecordAudioPermission = hasAppRecordAudioPermission,
                        engineLabel = engineLabel,
                    ),
                )
            }
        }

        try {
            startRound(recreateHandle = false, delayMs = 0L)
            deferred.await()
        } catch (cancel: CancellationException) {
            throw cancel
        } finally {
            onRegisterSession(null)
            shutdownSession()
        }
    }
}

internal fun buildSystemRecognitionIntent(
    callingPackage: String,
    language: String,
    endpointSilenceMs: Int,
): Intent {
    val automaticEndpoint = endpointSilenceMs > 0
    // 绝不能把 1~2 秒的自动发送静音时长直接传给底层 SpeechRecognizer，否则 Google / 系统引擎会把开口前等待也掐成 2 秒。
    // 底层统一申请宽裕单轮静音窗口以减少重启与提示音，真正的开口后自动发送断句由应用层精确计时。
    val recognizerMinLengthMs = if (automaticEndpoint) 20_000L else 45_000L
    val recognizerCompleteSilenceMs = if (automaticEndpoint) {
        maxOf(endpointSilenceMs.toLong() + 8_000L, 10_000L)
    } else {
        15_000L
    }
    val recognizerPossiblyCompleteSilenceMs = if (automaticEndpoint) {
        maxOf(endpointSilenceMs.toLong() + 6_000L, 8_000L)
    } else {
        10_000L
    }
    return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(
            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
        )
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, callingPackage)
        if (language.isNotBlank()) {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language)
        }
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, recognizerMinLengthMs)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, recognizerCompleteSilenceMs)
        putExtra(
            RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
            recognizerPossiblyCompleteSilenceMs,
        )
    }
}

internal fun joinTranscriptSegments(accumulated: String, next: String): String {
    val left = accumulated.trim()
    val right = next.trim()
    if (left.isEmpty()) return right
    if (right.isEmpty()) return left
    val leftLast = left.last()
    val rightFirst = right.first()
    if (isSentencePunctuation(leftLast) || isSentencePunctuation(rightFirst)) {
        return "$left$right"
    }
    if (leftLast.isAsciiWordChar() && rightFirst.isAsciiWordChar()) {
        return "$left $right"
    }
    return if (left.length >= 2 && isCjkChar(leftLast) && isCjkChar(rightFirst)) {
        "$left，$right"
    } else {
        "$left$right"
    }
}

private fun comparableContent(text: String): String =
    text.filter { it.isLetterOrDigit() }

private fun Char.isAsciiWordChar(): Boolean =
    (this in 'a'..'z') || (this in 'A'..'Z') || (this in '0'..'9')

private fun isCjkChar(ch: Char): Boolean =
    Character.UnicodeScript.of(ch.code) == Character.UnicodeScript.HAN

private fun isSentencePunctuation(ch: Char): Boolean =
    ch in "，。！？、；：,.!?;:…—"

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
    SpeechRecognizer.ERROR_NETWORK,
    SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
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
internal const val SYSTEM_ASR_TIMEOUT_MS = 120_000L
internal const val INITIAL_AUTO_ENDPOINT_WAIT_MS = 15_000L
internal const val INITIAL_MANUAL_WAIT_MS = 60_000L
private const val MIN_POST_SPEECH_SILENCE_MS = 1_200L
private const val POST_SPEECH_LATENCY_BUFFER_MS = 450L
private const val AUTO_ENDPOINT_COMPLETION_MARGIN_MS = 150L
private const val PRE_SPEECH_ACTIVE_GRACE_MS = 2_500L
private const val MAX_RMS_SILENCE_EXTENSION_MS = 2_500L
private const val ACTIVE_VOICE_LEVEL_THRESHOLD = 0.55f
private const val ROUND_RESTART_DELAY_MS = 100L
private const val BUSY_RECOVERY_DELAY_MS = 240L
private const val FINISH_STOP_FLUSH_TIMEOUT_MS = 1_500L
private const val MAX_BUSY_RECOVERIES = 2
