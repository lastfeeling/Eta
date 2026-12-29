package io.github.mangi.eta.ui.screens.voice

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.voice.tts.SystemTtsEngines
import io.github.mangi.eta.agent.voice.tts.SystemTtsVoiceOption
import io.github.mangi.eta.data.model.TtsProvider
import io.github.mangi.eta.data.provider.SpeechModelCatalog
import io.github.mangi.eta.data.provider.SpeechVoiceCatalog
import io.github.mangi.eta.ui.components.GlassSpinnerPreference
import io.github.mangi.eta.ui.components.SettingsTextField
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference

@Composable
internal fun SpeechVoiceSection(store: SpeechSettingsStore) {
    val settings = store.settings
    if (settings.tts == TtsProvider.NONE) return
    if (settings.tts == TtsProvider.SYSTEM) {
        SystemTtsVoiceSection(store)
        return
    }
    val resolved = SpeechModelCatalog.resolveTts(settings)
    val voice = SpeechModelCatalog.voiceFor(settings, settings.tts)
    val presets = SpeechVoiceCatalog.presetsForGroup(resolved.voiceGroup)
    val presetIndex = presets.indexOfFirst { it.id == voice }
    var editingCustom by rememberSaveable(settings.tts, resolved.voiceGroup) { mutableStateOf(false) }
    LaunchedEffect(store.accountVoicePickCount) {
        if (store.accountVoicePickCount > 0 && presetIndex >= 0) {
            editingCustom = false
        }
    }
    val custom = presets.isEmpty() || editingCustom || presetIndex < 0
    val change: (String) -> Unit = { next ->
        store.edit(SpeechModelCatalog.withVoice(settings, settings.tts, next))
    }
    val onSelectIndex: (Int) -> Unit = { index ->
        val preset = presets.getOrNull(index)
        editingCustom = preset == null
        if (preset != null) change(preset.id) else if (!custom) change("")
    }
    val customLabel = stringResource(
        if (settings.tts == TtsProvider.MIMO) R.string.speech_voice_manual else R.string.speech_voice_custom,
    )

    Column {
        SpeechGroupCard(title = stringResource(R.string.speech_group_voice)) {
            if (presets.isNotEmpty()) {
                GlassSpinnerPreference(
                    title = stringResource(R.string.speech_voice),
                    items = presets.map { preset ->
                        DropdownItem(
                            text = stringResource(preset.name),
                            summary = preset.summary?.let { stringResource(it) },
                        )
                    } + DropdownItem(text = customLabel),
                    selectedIndex = if (custom) presets.size else presetIndex,
                    onSelectedIndexChange = onSelectIndex,
                )
            }
            AnimatedVisibility(visible = custom) {
                SpeechFieldColumn {
                    SettingsTextField(
                        label = stringResource(R.string.speech_voice_id),
                        value = voice,
                        onChange = { change(it.trim()) },
                    )
                }
            }
            if (resolved.capabilities.supportsAccountVoices) {
                ArrowPreference(
                    title = stringResource(R.string.speech_account_voices_action),
                    summary = stringResource(R.string.speech_account_voices_summary),
                    onClick = { store.openAccountVoices() },
                )
            }
            SpeechDeliveryFields(store, resolved)
        }
        SpeechNote(voiceNoteText(settings.tts, resolved.modelId, resolved.voiceGroup))
    }
}

@Composable
private fun SystemTtsVoiceSection(store: SpeechSettingsStore) {
    val context = LocalContext.current
    val settings = store.settings
    val config = settings.systemTts
    val installedEngines = remember(context.applicationContext) {
        SystemTtsEngines.queryInstalled(context)
    }
    val defaultEngineLabel = stringResource(R.string.speech_system_tts_engine_default)
    val enginePackages = remember(installedEngines, config.engine) {
        buildList {
            add("")
            installedEngines.forEach { add(it.packageName) }
            val current = config.engine.trim()
            if (current.isNotEmpty() && current !in this) add(current)
        }
    }
    val engineLabels = remember(installedEngines, enginePackages, defaultEngineLabel) {
        val labelByPkg = installedEngines.associate { it.packageName to it.label }
        enginePackages.map { pkg ->
            if (pkg.isEmpty()) defaultEngineLabel else labelByPkg[pkg] ?: pkg
        }
    }
    val selectedEngineIndex = enginePackages.indexOf(config.engine.trim()).coerceAtLeast(0)

    var engineVoices by remember(config.engine) { mutableStateOf<List<SystemTtsVoiceOption>>(emptyList()) }
    LaunchedEffect(context.applicationContext, config.engine) {
        engineVoices = SystemTtsEngines.queryVoices(context, config.engine)
    }
    val defaultVoiceLabel = stringResource(R.string.speech_system_tts_voice_default)
    val voiceNames = remember(engineVoices, config.voiceName) {
        buildList {
            add("")
            engineVoices.forEach { add(it.name) }
            val current = config.voiceName.trim()
            if (current.isNotEmpty() && current !in this) add(current)
        }
    }
    val voiceLabels = remember(engineVoices, voiceNames, defaultVoiceLabel) {
        val byName = engineVoices.associate { it.name to it.label }
        voiceNames.map { name ->
            if (name.isEmpty()) defaultVoiceLabel else byName[name] ?: name
        }
    }
    val selectedVoiceIndex = voiceNames.indexOf(config.voiceName.trim()).coerceAtLeast(0)

    val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
        .plus(config.speed).distinct().sorted()
    val speedLabels = speeds.map { "${it.toString().removeSuffix(".0")}×" }

    val pitches = listOf(0.75f, 0.9f, 1f, 1.1f, 1.25f, 1.5f)
        .plus(config.pitch).distinct().sorted()
    val pitchLabels = pitches.map { "${it.toString().removeSuffix(".0")}×" }

    Column {
        SpeechGroupCard(title = stringResource(R.string.speech_group_voice)) {
            GlassDropdownPreference(
                title = stringResource(R.string.speech_system_tts_engine),
                items = engineLabels,
                selectedIndex = selectedEngineIndex,
                backdrop = currentGlassOverlayBackdrop(),
                onSelectedIndexChange = { index ->
                    enginePackages.getOrNull(index)?.let { pkg ->
                        store.edit(
                            settings.copy(
                                systemTts = config.copy(
                                    engine = pkg,
                                    voiceName = if (pkg == config.engine) config.voiceName else "",
                                ),
                            ),
                        )
                    }
                },
            )
            if (engineVoices.isNotEmpty() || config.voiceName.isNotBlank()) {
                GlassDropdownPreference(
                    title = stringResource(R.string.speech_voice),
                    items = voiceLabels,
                    selectedIndex = selectedVoiceIndex,
                    backdrop = currentGlassOverlayBackdrop(),
                    onSelectedIndexChange = { index ->
                        voiceNames.getOrNull(index)?.let { name ->
                            store.edit(settings.copy(systemTts = config.copy(voiceName = name)))
                        }
                    },
                )
            }
            GlassDropdownPreference(
                title = stringResource(R.string.speech_speed),
                items = speedLabels,
                selectedIndex = speeds.indexOf(config.speed).coerceAtLeast(0),
                backdrop = currentGlassOverlayBackdrop(),
                onSelectedIndexChange = { index ->
                    speeds.getOrNull(index)?.let { speed ->
                        store.edit(settings.copy(systemTts = config.copy(speed = speed)))
                    }
                },
            )
            GlassDropdownPreference(
                title = stringResource(R.string.speech_system_tts_pitch),
                items = pitchLabels,
                selectedIndex = pitches.indexOf(config.pitch).coerceAtLeast(0),
                backdrop = currentGlassOverlayBackdrop(),
                onSelectedIndexChange = { index ->
                    pitches.getOrNull(index)?.let { pitch ->
                        store.edit(settings.copy(systemTts = config.copy(pitch = pitch)))
                    }
                },
            )
            ArrowPreference(
                title = stringResource(R.string.speech_system_tts_open_settings),
                summary = stringResource(R.string.speech_system_tts_open_settings_summary),
                onClick = {
                    val opened = runCatching {
                        context.startActivity(Intent("com.android.settings.TTS_SETTINGS"))
                        true
                    }.getOrDefault(false)
                    if (!opened) {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }.getOrNull()
                    }
                },
            )
        }
        SpeechNote(stringResource(R.string.speech_system_tts_note))
    }
}

@Composable
private fun voiceNoteText(provider: TtsProvider, modelId: String, voiceGroup: String): String = when (provider) {
    TtsProvider.QWEN -> stringResource(
        R.string.speech_qwen_voice_note_dynamic,
        modelId.ifBlank { SpeechModelCatalog.DEFAULT_QWEN_TTS_MODEL },
    )
    TtsProvider.DOUBAO -> when (voiceGroup) {
        SpeechVoiceCatalog.GROUP_DOUBAO_V3 -> stringResource(
            R.string.speech_doubao_v3_voice_note,
            modelId.ifBlank { SpeechModelCatalog.DOUBAO_TTS_3_MODEL_ID },
        )
        SpeechVoiceCatalog.GROUP_DOUBAO_ICL -> stringResource(
            R.string.speech_doubao_icl_voice_note,
            modelId.ifBlank { SpeechModelCatalog.DOUBAO_TTS_ICL_2_RESOURCE_ID },
        )
        else -> stringResource(
            R.string.speech_doubao_voice_note_dynamic,
            modelId.ifBlank { SpeechModelCatalog.DEFAULT_DOUBAO_TTS_RESOURCE_ID },
        )
    }
    TtsProvider.GEMINI -> stringResource(R.string.speech_gemini_voice_note)
    TtsProvider.MINIMAX -> stringResource(R.string.speech_minimax_voice_note)
    TtsProvider.MIMO -> stringResource(R.string.speech_mimo_voice_note)
    TtsProvider.DEEPSEEK -> stringResource(R.string.speech_deepseek_voice_note)
    TtsProvider.OPENAI_COMPATIBLE -> stringResource(R.string.speech_openai_voice_note)
    TtsProvider.SYSTEM -> stringResource(R.string.speech_system_tts_note)
    TtsProvider.NONE -> ""
}
