package io.github.mangi.eta.agent.voice

import android.app.Application
import android.os.Looper
import android.speech.SpeechRecognizer
import io.github.mangi.eta.agent.voice.asr.SpeechInputController
import io.github.mangi.eta.agent.voice.asr.SystemRecognitionEngineOption
import io.github.mangi.eta.agent.voice.asr.SystemRecognitionSession
import io.github.mangi.eta.agent.voice.asr.SystemSpeechRecognizer
import io.github.mangi.eta.agent.voice.asr.isFallbackEligibleError
import io.github.mangi.eta.agent.voice.asr.mapSystemRecognitionError
import io.github.mangi.eta.agent.voice.asr.normalizeRecognitionLanguage
import io.github.mangi.eta.agent.voice.audio.SpeechAudioLease
import io.github.mangi.eta.agent.voice.audio.SpeechErrorCode
import io.github.mangi.eta.agent.voice.tts.SpeechPlaybackController
import io.github.mangi.eta.agent.voice.tts.splitForSystemTts
import io.github.mangi.eta.data.model.AsrProvider
import io.github.mangi.eta.data.model.SpeechCredentials
import io.github.mangi.eta.data.model.SpeechSettings
import io.github.mangi.eta.data.model.SystemTtsConfig
import io.github.mangi.eta.data.model.TtsProvider
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SystemSpeechSupportTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun systemTtsSpeaksReadableTextWithoutApiKeyAndStopsOnInterrupt() {
        val spokenChunks = mutableListOf<String>()
        val stopCalls = AtomicInteger(0)
        val started = CompletableDeferred<Unit>()
        val controller = SpeechPlaybackController(
            context = context,
            scope = scope,
            synthesize = { _, _, _, _ -> fail("System TTS must not invoke cloud HTTP synthesizer") },
            streamSynthesize = { _, _, _, _ -> fail("System TTS must not invoke cloud stream synthesizer") },
            speakSystemTts = { _, config, chunks, onFirstAudio, onRegisterStop ->
                assertEquals("com.xiaomi.mibrain.speech", config.engine)
                assertEquals(1.25f, config.speed, 0.001f)
                spokenChunks.addAll(chunks)
                onRegisterStop { stopCalls.incrementAndGet() }
                onFirstAudio()
                started.complete(Unit)
                awaitCancellation()
            },
        )
        try {
            controller.speak(
                messageId = "msg-1",
                text = "# 标题\n\n你好，[链接](https://example.invalid) 世界。",
                settings = SpeechSettings(
                    tts = TtsProvider.SYSTEM,
                    systemTts = SystemTtsConfig(engine = "com.xiaomi.mibrain.speech", speed = 1.25f),
                ),
                credentials = SpeechCredentials(),
            )
            val deadline = System.nanoTime() + 3_000_000_000L
            while ((!started.isCompleted || controller.state.value.loading) && System.nanoTime() < deadline) {
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(1)
            }
            assertNull(controller.state.value.error)
            assertFalse(controller.state.value.loading)
            assertEquals("msg-1", controller.state.value.messageId)
            val joined = spokenChunks.joinToString("\n")
            assertTrue(joined.contains("标题"))
            assertTrue(joined.contains("你好"))
            assertFalse(joined.contains("https://"))

            val micLease = SpeechAudioLease(context) {}
            try {
                micLease.acquire(playback = false)
                shadowOf(Looper.getMainLooper()).idle()
                assertEquals(1, stopCalls.get())
                assertNull(controller.state.value.messageId)
            } finally {
                micLease.close()
            }
        } finally {
            controller.stop()
        }
    }

    @Test
    fun systemAsrStreamsPreviewAndDeliversFinalTranscriptWithoutApiKey() {
        val results = mutableListOf<String>()
        val finishCalls = AtomicInteger(0)
        val completion = CompletableDeferred<String>()
        val controller = SpeechInputController(
            context = context,
            scope = scope,
            recognizeStream = { _, _, _, _, _, _, _ -> error("System ASR must not invoke cloud stream ASR") },
            recognizeFile = { _, _, _, _, _ -> error("System ASR must not invoke cloud file ASR") },
            recognizeSystem = { _, settings, _, onReady, onLevel, onPreview, onRegister ->
                assertEquals(AsrProvider.SYSTEM, settings.asr)
                onRegister(
                    object : SystemRecognitionSession {
                        override fun finish() {
                            finishCalls.incrementAndGet()
                            completion.complete("今天天气怎么样")
                        }

                        override fun cancel() {
                            completion.cancel()
                        }
                    },
                )
                onReady()
                onLevel(0.6f)
                onPreview("今天天气")
                completion.await()
            },
            onResult = results::add,
        )
        try {
            controller.start(
                settings = SpeechSettings(asr = AsrProvider.SYSTEM),
                credentials = SpeechCredentials(),
            )
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("今天天气", controller.state.value.preview)
            assertTrue(controller.state.value.active)

            controller.finish()
            val deadline = System.nanoTime() + 3_000_000_000L
            while (results.isEmpty() && System.nanoTime() < deadline) {
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(1)
            }
            assertEquals(1, finishCalls.get())
            assertEquals(listOf("今天天气怎么样"), results)
            assertNull(controller.state.value.error)
        } finally {
            controller.cancel()
        }
    }

    @Test
    fun splitForSystemTtsCapsOverlongSegments() {
        val segments = splitForSystemTts(listOf("甲".repeat(250), "  ", "乙".repeat(50)), maxChars = 100)
        assertEquals(4, segments.size)
        assertEquals(100, segments[0].length)
        assertEquals(100, segments[1].length)
        assertEquals(50, segments[2].length)
        assertEquals(50, segments[3].length)
    }

    @Test
    fun recognitionLanguageNormalizationStripsScriptSubtagAndMarksLanguageErrorsForFallback() {
        assertEquals("zh-CN", normalizeRecognitionLanguage("zh-Hans-CN"))
        assertEquals("zh-CN", normalizeRecognitionLanguage("zh_CN"))
        assertEquals("zh-CN", normalizeRecognitionLanguage("", Locale.SIMPLIFIED_CHINESE))
        assertEquals("zh-TW", normalizeRecognitionLanguage("zh-Hant-TW"))
        assertEquals("en-US", normalizeRecognitionLanguage("en-US"))

        assertTrue(isFallbackEligibleError(SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED))
        assertTrue(isFallbackEligibleError(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE))
        assertFalse(isFallbackEligibleError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS))
        assertTrue(
            isFallbackEligibleError(
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
                hasAppRecordAudioPermission = true,
            ),
        )
        assertFalse(isFallbackEligibleError(SpeechRecognizer.ERROR_NO_MATCH))
    }

    @Test
    fun insufficientPermissionsDistinguishesAppVsSystemEnginePermission() {
        val appDenied = mapSystemRecognitionError(
            error = SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
            hasAppRecordAudioPermission = false,
            engineLabel = "小爱语音引擎",
        )
        assertEquals(SpeechErrorCode.PERMISSION, appDenied.code)

        val engineDenied = mapSystemRecognitionError(
            error = SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
            hasAppRecordAudioPermission = true,
            engineLabel = "小爱语音引擎",
        )
        assertEquals(SpeechErrorCode.CONFIGURATION, engineDenied.code)
        assertTrue(engineDenied.userMessage.contains("小爱语音引擎"))

        val installed = listOf(
            SystemRecognitionEngineOption(
                componentName = "com.google.android.tts/.GoogleTTSRecognitionService",
                packageName = "com.google.android.tts",
                label = "Google 语音服务",
                hasRecordAudioPermission = false,
                isPreferred = true,
            ),
            SystemRecognitionEngineOption(
                componentName = "com.xiaomi.mibrain.speech/.asr.AsrService",
                packageName = "com.xiaomi.mibrain.speech",
                label = "小爱语音引擎",
                hasRecordAudioPermission = false,
                isPreferred = true,
            ),
        )
        assertEquals(
            "com.xiaomi.mibrain.speech",
            SystemSpeechRecognizer.engineMissingMicPermission(installed, "")?.packageName,
        )
        val grantedList = installed.map {
            if (it.packageName == "com.xiaomi.mibrain.speech") it.copy(hasRecordAudioPermission = true) else it
        }
        assertNull(SystemSpeechRecognizer.engineMissingMicPermission(grantedList, ""))
        assertEquals(
            "com.google.android.tts",
            SystemSpeechRecognizer.engineMissingMicPermission(
                grantedList,
                "com.google.android.tts/.GoogleTTSRecognitionService",
            )?.packageName,
        )
    }
}
