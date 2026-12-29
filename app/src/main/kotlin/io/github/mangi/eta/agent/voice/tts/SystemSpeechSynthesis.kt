package io.github.mangi.eta.agent.voice.tts

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.voice.audio.SpeechErrorCode
import io.github.mangi.eta.agent.voice.audio.SpeechFailure
import io.github.mangi.eta.core.AppStrings
import io.github.mangi.eta.data.model.SystemTtsConfig
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal data class SystemTtsEngineOption(
    val packageName: String,
    val label: String,
)

internal data class SystemTtsVoiceOption(
    val name: String,
    val label: String,
)

internal object SystemTtsEngines {
    fun queryInstalled(context: Context): List<SystemTtsEngineOption> {
        val pm = context.packageManager
        val services = runCatching {
            pm.queryIntentServices(
                Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE),
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()),
            )
        }.getOrDefault(emptyList())
        val seen = LinkedHashSet<String>()
        return services.mapNotNull { info ->
            val serviceInfo = info.serviceInfo ?: return@mapNotNull null
            val pkg = serviceInfo.packageName?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            if (!seen.add(pkg)) return@mapNotNull null
            val label = runCatching {
                info.loadLabel(pm).toString().trim()
            }.getOrDefault("").ifBlank {
                runCatching {
                    pm.getApplicationLabel(serviceInfo.applicationInfo).toString().trim()
                }.getOrDefault(pkg)
            }
            SystemTtsEngineOption(packageName = pkg, label = label)
        }
    }

    suspend fun queryVoices(context: Context, enginePackage: String): List<SystemTtsVoiceOption> {
        val appContext = context.applicationContext
        val preferred = enginePackage.trim().ifBlank { null }
        val tts = initSystemTts(appContext, preferred) ?: return emptyList()
        return try {
            val rawVoices: Set<Voice> = runCatching { tts.voices.orEmpty() }.getOrDefault(emptySet())
            val defaultLang = Locale.getDefault().language
            rawVoices
                .asSequence()
                .filter { !it.isNetworkConnectionRequired || it.locale.language == defaultLang || it.locale.language == "zh" }
                .filter { it.locale.language == defaultLang || it.locale.language == "zh" || it.locale.language == "en" }
                .sortedWith(
                    compareByDescending<Voice> { it.locale.language == defaultLang }
                        .thenByDescending { it.locale.language == "zh" }
                        .thenBy { it.isNetworkConnectionRequired }
                        .thenByDescending { it.quality }
                        .thenBy { it.name },
                )
                .take(40)
                .map { voice ->
                    val localeDisplay = voice.locale.getDisplayName(Locale.getDefault())
                        .ifBlank { voice.locale.toLanguageTag() }
                    val modeTag = if (voice.isNetworkConnectionRequired) "在线" else "本地"
                    SystemTtsVoiceOption(
                        name = voice.name,
                        label = "$localeDisplay · ${voice.name} ($modeTag)",
                    )
                }
                .toList()
        } finally {
            runCatching { tts.shutdown() }
        }
    }
}

internal suspend fun speakWithSystemTts(
    context: Context,
    config: SystemTtsConfig,
    chunks: List<String>,
    onFirstAudio: () -> Unit,
    onRegisterStop: ((() -> Unit)?) -> Unit,
) {
    val segments = splitForSystemTts(chunks)
    if (segments.isEmpty()) {
        throw SpeechFailure(
            SpeechErrorCode.NO_SPEECH,
            AppStrings.get(R.string.voice_i18n_playback_no_readable_text, "这条消息没有可朗读的正文"),
        )
    }
    val appContext = context.applicationContext
    val preferredEngine = config.engine.trim().ifBlank { null }
    val tts: TextToSpeech = initSystemTts(appContext, preferredEngine)
        ?: (if (preferredEngine != null) initSystemTts(appContext, engine = null) else null)
        ?: throw SpeechFailure(
            SpeechErrorCode.AUDIO,
            AppStrings.get(
                R.string.voice_i18n_system_tts_init_failed,
                "无法初始化系统语音引擎，请检查系统文字转语音设置",
            ),
        )

    val released = AtomicBoolean(false)
    val started = AtomicBoolean(false)
    val finished = CompletableDeferred<Unit>()

    fun releaseTts() {
        if (!released.compareAndSet(false, true)) return
        runCatching { tts.setOnUtteranceProgressListener(null) }
        runCatching { tts.stop() }
        runCatching { tts.shutdown() }
        finished.complete(Unit)
    }

    try {
        onRegisterStop(::releaseTts)
        withContext(Dispatchers.Main.immediate) {
            if (released.get()) throw CancellationException("System TTS stopped")
            tts.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            tts.setSpeechRate(config.speed.coerceIn(0.5f, 2f))
            tts.setPitch(config.pitch.coerceIn(0.75f, 1.5f))

            val preferredVoiceName = config.voiceName.trim()
            if (preferredVoiceName.isNotEmpty()) {
                val matched = runCatching {
                    tts.voices?.firstOrNull { it.name == preferredVoiceName }
                }.getOrNull()
                if (matched != null) {
                    runCatching { tts.voice = matched }
                }
            } else {
                // 仅在引擎未绑定有效默认声音时回退到系统语言，避免覆盖用户在系统设置中自选的音色。
                val currentVoice = runCatching { tts.voice ?: tts.defaultVoice }.getOrNull()
                if (currentVoice == null) {
                    runCatching { tts.language = Locale.getDefault() }
                }
            }

            val prefix = "eta-sys-tts-${UUID.randomUUID()}"
            val lastUtteranceId = "$prefix-${segments.lastIndex}"
            tts.setOnUtteranceProgressListener(
                object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        if (started.compareAndSet(false, true)) {
                            onFirstAudio()
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        if (utteranceId == lastUtteranceId) {
                            finished.complete(Unit)
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (!released.get()) {
                            finished.completeExceptionally(
                                SpeechFailure(
                                    SpeechErrorCode.AUDIO,
                                    AppStrings.get(
                                        R.string.voice_i18n_system_tts_speak_failed,
                                        "系统语音播报失败，请检查系统文字转语音引擎",
                                    ),
                                ),
                            )
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        if (!released.get()) {
                            finished.completeExceptionally(
                                SpeechFailure(
                                    SpeechErrorCode.AUDIO,
                                    AppStrings.get(
                                        R.string.voice_i18n_system_tts_speak_failed,
                                        "系统语音播报失败，请检查系统文字转语音引擎",
                                    ),
                                ),
                            )
                        }
                    }

                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        finished.complete(Unit)
                    }
                },
            )

            segments.forEachIndexed { index, segment ->
                val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                val utteranceId = "$prefix-$index"
                val code = tts.speak(segment, queueMode, Bundle(), utteranceId)
                if (code == TextToSpeech.ERROR) {
                    throw SpeechFailure(
                        SpeechErrorCode.AUDIO,
                        AppStrings.get(
                            R.string.voice_i18n_system_tts_speak_failed,
                            "系统语音播报失败，请检查系统文字转语音引擎",
                        ),
                    )
                }
            }
        }
        withTimeout(SYSTEM_TTS_PLAYBACK_TIMEOUT_MS) {
            finished.await()
        }
    } finally {
        onRegisterStop(null)
        releaseTts()
    }
}

private suspend fun initSystemTts(context: Context, engine: String?): TextToSpeech? {
    val initStatus = CompletableDeferred<Int>()
    var instance: TextToSpeech? = null
    return try {
        val created = withContext(Dispatchers.Main.immediate) {
            val listener = TextToSpeech.OnInitListener { status ->
                initStatus.complete(status)
            }
            if (engine != null) {
                TextToSpeech(context, listener, engine)
            } else {
                TextToSpeech(context, listener)
            }
        }
        instance = created
        val status = withTimeout(SYSTEM_TTS_INIT_TIMEOUT_MS) { initStatus.await() }
        if (status == TextToSpeech.SUCCESS) {
            created
        } else {
            runCatching { created.shutdown() }
            null
        }
    } catch (error: Exception) {
        runCatching { instance?.shutdown() }
        if (error is CancellationException && error !is kotlinx.coroutines.TimeoutCancellationException) {
            throw error
        }
        null
    }
}

internal fun splitForSystemTts(chunks: List<String>, maxChars: Int = MAX_SYSTEM_TTS_CHUNK_CHARS): List<String> {
    val limit = maxChars.coerceAtLeast(100)
    val result = mutableListOf<String>()
    chunks.forEach { raw ->
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return@forEach
        if (trimmed.length <= limit) {
            result += trimmed
        } else {
            var start = 0
            while (start < trimmed.length) {
                val end = (start + limit).coerceAtMost(trimmed.length)
                result += trimmed.substring(start, end)
                start = end
            }
        }
    }
    return result
}

private const val SYSTEM_TTS_INIT_TIMEOUT_MS = 10_000L
private const val SYSTEM_TTS_PLAYBACK_TIMEOUT_MS = 20 * 60_000L
private const val MAX_SYSTEM_TTS_CHUNK_CHARS = 3_500
