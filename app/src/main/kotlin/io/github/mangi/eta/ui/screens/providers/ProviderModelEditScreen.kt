package io.github.mangi.eta.ui.screens.providers

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.provider.CustomBodyFilter
import io.github.mangi.eta.agent.model.provider.ProviderUrls
import io.github.mangi.eta.data.model.ApiProtocol
import io.github.mangi.eta.data.model.Model
import io.github.mangi.eta.data.model.ModelKind
import io.github.mangi.eta.data.model.ModelReasoningCapabilities
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.provider.GeminiModelCapabilities
import io.github.mangi.eta.data.provider.effectiveProtocol
import io.github.mangi.eta.data.provider.supportsModelProtocolOverride
import io.github.mangi.eta.data.repository.ModelRepository
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.ui.components.ChoiceChip
import io.github.mangi.eta.ui.components.DecimalDigits
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.PageScaffold
import io.github.mangi.eta.ui.components.ScaffoldPage
import io.github.mangi.eta.ui.components.StatusError
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.layout.horizontalCutoutPadding
import io.github.mangi.eta.ui.model.formatCompactTokenCount
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.utils.springAnimateToPage

private const val DEFAULT_NEW_MODEL_CONTEXT_WINDOW = 128_000
private val modelEditContextPresets = listOf(128_000, 200_000, 1_000_000)

private val editableReasoningEfforts = listOf(
    ReasoningEffort.OFF,
    ReasoningEffort.MINIMAL,
    ReasoningEffort.LOW,
    ReasoningEffort.MEDIUM,
    ReasoningEffort.HIGH,
    ReasoningEffort.XHIGH,
    ReasoningEffort.MAX,
)

internal data class ModelModalitiesAndCapabilities(
    val inputModalities: List<String>,
    val outputModalities: List<String>,
    val attachment: Boolean,
    val toolCall: Boolean,
)

/**
 * 将编辑页选中的模型类型、输入/输出模态与工具能力归约为持久化字段：
 * 保证 `inputModalities` / `outputModalities` 非空且与 `Model.modelKind`、`supportsVision`、`toolCall` 一致。
 */
internal fun buildModelModalitiesAndCapabilities(
    modelKind: ModelKind,
    textInput: Boolean,
    imageInput: Boolean,
    textOutput: Boolean,
    imageOutput: Boolean,
    toolsEnabled: Boolean,
): ModelModalitiesAndCapabilities {
    val resolvedInputs = buildList {
        if (textInput) add(Model.TEXT_MODALITY)
        if (imageInput) add(Model.IMAGE_MODALITY)
        if (isEmpty()) add(Model.TEXT_MODALITY)
    }

    if (modelKind == ModelKind.EMBEDDING) {
        return ModelModalitiesAndCapabilities(
            inputModalities = resolvedInputs,
            outputModalities = listOf(Model.EMBEDDING_MODALITY),
            attachment = imageInput,
            toolCall = false,
        )
    }

    val resolvedOutputs = when (modelKind) {
        ModelKind.IMAGE -> listOf(Model.IMAGE_MODALITY)
        ModelKind.CHAT -> buildList {
            if (textOutput) add(Model.TEXT_MODALITY)
            if (imageOutput) add(Model.IMAGE_MODALITY)
            if (Model.TEXT_MODALITY !in this) add(0, Model.TEXT_MODALITY)
        }
        ModelKind.EMBEDDING -> listOf(Model.EMBEDDING_MODALITY)
    }

    return ModelModalitiesAndCapabilities(
        inputModalities = resolvedInputs,
        outputModalities = resolvedOutputs,
        attachment = imageInput,
        toolCall = toolsEnabled,
    )
}

@Composable
internal fun ProviderModelEditScreen(
    providerId: String,
    modelId: String?,
    onBack: () -> Unit,
) {
    val providers by ProviderRepository.providersFlow().collectAsStateWithLifecycle(initialValue = null)
    var deleted by remember(providerId, modelId) { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        RuntimeConfigRepository.ensureDefaults(EtaApp.serviceInstance)
    }

    val isNew = modelId.isNullOrBlank()
    val pageTitle = stringResource(
        if (isNew) R.string.page_add_model_532a64 else R.string.page_edit_model_29e31e,
    )

    val loadedProviders = providers
    if (loadedProviders == null || deleted) {
        ScaffoldPage(title = pageTitle, onBack = onBack) {}
        return
    }

    val provider = remember(loadedProviders, providerId) {
        loadedProviders.firstOrNull { it.id == providerId }
    }
    val existingModel = remember(provider, modelId) {
        modelId?.let { id -> provider?.models?.firstOrNull { it.id == id } }
    }

    if (provider == null || (!isNew && existingModel == null)) {
        val missingText = stringResource(
            if (provider == null) R.string.ui_provider_does_not_exist_83cee6 else R.string.provider_i18n_model_not_found,
        )
        ScaffoldPage(title = pageTitle, onBack = onBack) {
            item(key = "missing_model") {
                Column(
                    modifier = Modifier
                        .fillParentMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = missingText,
                        style = MiuixTheme.textStyles.body1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    TextButton(
                        text = stringResource(R.string.ui_return_11d024),
                        onClick = onBack,
                    )
                }
            }
        }
        return
    }

    val initialModel = remember(provider.id, existingModel?.id, isNew) {
        existingModel ?: Model(
            id = "",
            modelId = "",
            displayName = "",
            contextWindowOverride = DEFAULT_NEW_MODEL_CONTEXT_WINDOW,
            toolCall = true,
        )
    }
    ProviderModelEditContent(
        provider = provider,
        initialModel = initialModel,
        isNew = isNew,
        pageTitle = pageTitle,
        onDeleted = {
            deleted = true
            onBack()
        },
        onBack = onBack,
    )
}

@Composable
private fun ProviderModelEditContent(
    provider: ProviderSetting,
    initialModel: Model,
    isNew: Boolean,
    pageTitle: String,
    onDeleted: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val providerProtocol = provider.effectiveProtocol()
    val allowProtocolOverride = provider.supportsModelProtocolOverride()
    val formKey = "${provider.id}:${initialModel.id}:$isNew"

    var protocolOverrideWire by rememberSaveable(formKey) {
        mutableStateOf(initialModel.effectiveApiProtocolOverride?.wireId)
    }
    val protocolOverride = protocolOverrideWire?.let(ApiProtocol::fromWire)
    val effectiveModelProtocol = if (allowProtocolOverride) (protocolOverride ?: providerProtocol) else providerProtocol
    val vertexGemini = effectiveModelProtocol.isVertexAi
    val nativeGemini = effectiveModelProtocol == ApiProtocol.GEMINI_INTERACTIONS || vertexGemini
    val initialCapabilities = remember(initialModel, nativeGemini, effectiveModelProtocol) {
        when {
            nativeGemini -> GeminiModelCapabilities.resolveReasoning(initialModel)
            effectiveModelProtocol == ApiProtocol.GEMINI_GENERATE_CONTENT ->
                GeminiModelCapabilities.resolveGenerateContentReasoning(initialModel)
            else -> initialModel.effectiveReasoningCapabilities
        }
    }

    val initialContextWindow = initialModel.contextWindowOverride ?: initialModel.contextWindow
    val modelIdState = remember(formKey) { TextFieldState(initialModel.modelId) }
    val displayNameState = remember(formKey) { TextFieldState(initialModel.displayName) }
    val baseUrlOverrideState = remember(formKey) {
        TextFieldState(initialModel.normalizedBaseUrlOverride.orEmpty())
    }
    val contextWindowState = remember(formKey) {
        TextFieldState(initialContextWindow?.toString().orEmpty())
    }
    val maxOutputTokensState = remember(formKey) {
        TextFieldState(initialModel.effectiveMaxOutputTokens?.toString().orEmpty())
    }
    var isCustomContext by rememberSaveable(formKey) {
        mutableStateOf(initialContextWindow == null || initialContextWindow !in modelEditContextPresets)
    }

    var modelKind by rememberSaveable(formKey) { mutableStateOf(initialModel.modelKind) }
    var textInput by rememberSaveable(formKey) { mutableStateOf(initialModel.supportsTextInput) }
    var imageInput by rememberSaveable(formKey) { mutableStateOf(initialModel.supportsVision) }
    var textOutput by rememberSaveable(formKey) {
        mutableStateOf(
            when (initialModel.modelKind) {
                ModelKind.EMBEDDING -> false
                ModelKind.IMAGE -> false
                ModelKind.CHAT -> initialModel.supportsTextOutput || !initialModel.supportsImageOutput
            },
        )
    }
    var imageOutput by rememberSaveable(formKey) {
        mutableStateOf(
            when (initialModel.modelKind) {
                ModelKind.EMBEDDING -> false
                ModelKind.IMAGE -> true
                ModelKind.CHAT -> initialModel.supportsImageOutput
            },
        )
    }
    var toolsEnabled by rememberSaveable(formKey) {
        mutableStateOf(
            when (initialModel.modelKind) {
                ModelKind.EMBEDDING -> false
                ModelKind.IMAGE -> initialModel.toolCall == true
                ModelKind.CHAT -> initialModel.toolCall != false
            },
        )
    }

    var reasoningOverrideActive by rememberSaveable(formKey) {
        mutableStateOf(
            initialModel.reasoningOverride != null || initialModel.reasoningCapabilitiesOverride != null,
        )
    }
    var reasoningEnabled by rememberSaveable(formKey) {
        mutableStateOf(
            if (initialModel.modelKind == ModelKind.EMBEDDING) {
                false
            } else if (nativeGemini) {
                initialModel.reasoningOverride ?: initialCapabilities?.supportedEfforts.orEmpty().isNotEmpty()
            } else {
                initialModel.supportsReasoning
            },
        )
    }
    var selectedEffortWires by rememberSaveable(formKey) {
        mutableStateOf(
            (initialCapabilities?.selectableEfforts?.toSet().orEmpty() + ReasoningEffort.DEFAULT)
                .map { it.wireValue },
        )
    }
    val selectedReasoningEfforts = remember(selectedEffortWires) {
        selectedEffortWires.mapNotNull(ReasoningEffort::fromWireValue).toSet() + ReasoningEffort.DEFAULT
    }

    var customBodyJson by rememberSaveable(formKey) {
        mutableStateOf(CustomBodyFilter.formatJsonObject(initialModel.customBody))
    }
    var customBodyExpanded by rememberSaveable(formKey) {
        mutableStateOf(initialModel.customBody.isNotEmpty())
    }
    var isSaving by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val availableEfforts = when {
        nativeGemini -> GeminiModelCapabilities.configurableEfforts
        else -> editableReasoningEfforts
    }
    val trimmedModelId = modelIdState.text.toString().trim()
    val trimmedDisplayName = displayNameState.text.toString().trim()
    val effectiveDisplayName = trimmedDisplayName.ifEmpty { trimmedModelId }

    val contextText = contextWindowState.text.toString()
    val contextError = contextWindowInputError(contextText)
    val contextValue = contextText.trim().toIntOrNull()
    val maxOutputText = maxOutputTokensState.text.toString()
    val maxOutputValue = maxOutputText.trim().takeIf(String::isNotEmpty)?.toIntOrNull()
    val maxOutputError = if (maxOutputText.isNotBlank() && (maxOutputValue == null || maxOutputValue <= 0)) {
        stringResource(R.string.provider_i18n_max_output_tokens_invalid)
    } else {
        null
    }
    val rawBaseUrlOverride = baseUrlOverrideState.text.toString().trim()
    val showBaseUrlOverride = protocolOverride != null || rawBaseUrlOverride.isNotEmpty()
    val baseUrlOverrideError = if (
        allowProtocolOverride &&
        rawBaseUrlOverride.isNotEmpty() &&
        !ProviderUrls.isValidHttpBaseUrl(rawBaseUrlOverride)
    ) {
        stringResource(R.string.page_base_url_must_be_a_valid_http_s_address_0e7d58)
    } else {
        null
    }
    val overrideEndpointPreview = if (allowProtocolOverride && showBaseUrlOverride) {
        ProviderUrls.previewInferenceUrl(
            protocol = protocolOverride ?: providerProtocol,
            baseUrl = rawBaseUrlOverride.ifEmpty { provider.baseUrl },
            model = trimmedModelId.ifEmpty { "{model}" },
        )
    } else {
        null
    }
    val modelIdError = if (
        vertexGemini &&
        trimmedModelId.isNotEmpty() &&
        !GeminiModelCapabilities.isValidModelId(trimmedModelId)
    ) {
        stringResource(R.string.provider_url_vertex_model_invalid)
    } else {
        null
    }
    val customBodyParsed = remember(customBodyJson) {
        CustomBodyFilter.parseJsonObject(customBodyJson)
    }
    val canSave = !isSaving &&
        trimmedModelId.isNotEmpty() &&
        modelIdError == null &&
        baseUrlOverrideError == null &&
        contextError == null &&
        maxOutputError == null &&
        customBodyParsed is CustomBodyFilter.ParseResult.Valid

    fun onSelectModelKind(next: ModelKind) {
        modelKind = next
        when (next) {
            ModelKind.CHAT -> {
                textOutput = true
            }
            ModelKind.IMAGE -> {
                textOutput = false
                imageOutput = true
            }
            ModelKind.EMBEDDING -> {
                textInput = true
                imageInput = false
                textOutput = false
                imageOutput = false
                toolsEnabled = false
                reasoningOverrideActive = true
                reasoningEnabled = false
            }
        }
    }

    fun onToggleTextInput() {
        val next = !textInput
        if (!next && !imageInput) return
        textInput = next
    }

    fun onToggleImageInput() {
        val next = !imageInput
        if (!next && !textInput) return
        imageInput = next
    }

    fun onToggleTextOutput() {
        if (modelKind == ModelKind.EMBEDDING) {
            modelKind = ModelKind.CHAT
            textOutput = true
            imageOutput = false
            return
        }
        val next = !textOutput
        if (!next && !imageOutput) return
        textOutput = next
        modelKind = if (!textOutput && imageOutput) ModelKind.IMAGE else ModelKind.CHAT
    }

    fun onToggleImageOutput() {
        if (modelKind == ModelKind.EMBEDDING) {
            modelKind = ModelKind.IMAGE
            textOutput = false
            imageOutput = true
            return
        }
        val next = !imageOutput
        if (!next && !textOutput) return
        imageOutput = next
        modelKind = if (!textOutput && imageOutput) ModelKind.IMAGE else ModelKind.CHAT
    }

    fun resetAutomaticReasoning() {
        reasoningOverrideActive = false
        val clearedModel = initialModel.copy(
            modelId = trimmedModelId,
            reasoningOverride = null,
            reasoningCapabilitiesOverride = null,
        )
        val automaticCapabilities = when {
            nativeGemini -> GeminiModelCapabilities.resolveReasoning(clearedModel)
            effectiveModelProtocol == ApiProtocol.GEMINI_GENERATE_CONTENT ->
                GeminiModelCapabilities.resolveGenerateContentReasoning(clearedModel)
            else -> initialModel.reasoningCapabilities
        }
        reasoningEnabled = if (nativeGemini) {
            automaticCapabilities?.supportedEfforts.orEmpty().isNotEmpty()
        } else {
            initialModel.reasoning == true
        }
        selectedEffortWires = (automaticCapabilities?.selectableEfforts?.toSet().orEmpty() + ReasoningEffort.DEFAULT)
            .map { it.wireValue }
    }

    fun buildUpdatedModel(): Model {
        val modalities = buildModelModalitiesAndCapabilities(
            modelKind = modelKind,
            textInput = textInput,
            imageInput = imageInput,
            textOutput = textOutput,
            imageOutput = imageOutput,
            toolsEnabled = toolsEnabled,
        )
        val isEmbedding = modelKind == ModelKind.EMBEDDING
        return initialModel.copy(
            displayName = effectiveDisplayName,
            modelId = trimmedModelId,
            inputModalities = modalities.inputModalities,
            outputModalities = modalities.outputModalities,
            attachment = modalities.attachment,
            toolCall = modalities.toolCall,
            apiProtocolOverride = if (allowProtocolOverride) protocolOverride?.wireId else initialModel.apiProtocolOverride,
            baseUrlOverride = if (allowProtocolOverride) rawBaseUrlOverride.takeIf(String::isNotEmpty) else initialModel.baseUrlOverride,
            contextWindowOverride = contextText.trim().toIntOrNull(),
            maxOutputTokensOverride = maxOutputValue?.takeUnless { it == initialModel.maxOutputTokens },
            reasoningOverride = if (isEmbedding) false else reasoningEnabled.takeIf { reasoningOverrideActive },
            reasoningCapabilitiesOverride = if (!isEmbedding && reasoningOverrideActive && reasoningEnabled) {
                val canDisable = !nativeGemini && ReasoningEffort.OFF in selectedReasoningEfforts
                (initialModel.effectiveReasoningCapabilities ?: ModelReasoningCapabilities()).copy(
                    supportedEfforts = availableEfforts.filter { effort ->
                        effort != ReasoningEffort.OFF && effort in selectedReasoningEfforts
                    },
                    defaultEffort = initialModel.effectiveReasoningCapabilities
                        ?.defaultEffort
                        ?.takeIf { it in selectedReasoningEfforts },
                    defaultEnabled = true,
                    mandatory = !canDisable,
                    canDisable = canDisable,
                )
            } else {
                null
            },
            customBody = (customBodyParsed as? CustomBodyFilter.ParseResult.Valid)?.entries ?: initialModel.customBody,
        )
    }

    val onSave: () -> Unit = {
        if (canSave) {
            scope.launch {
                isSaving = true
                try {
                    val saved = ModelRepository.saveModel(provider.id, buildUpdatedModel())
                    RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                    Toast.makeText(
                        context,
                        resources.getString(R.string.provider_model_saved, saved.displayName),
                        Toast.LENGTH_SHORT,
                    ).show()
                    onBack()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (throwable: Throwable) {
                    Toast.makeText(
                        context,
                        throwable.message ?: resources.getString(R.string.page_save_failed_40525a),
                        Toast.LENGTH_SHORT,
                    ).show()
                } finally {
                    isSaving = false
                }
            }
        }
    }

    val onConfirmDelete: () -> Unit = {
        if (!isSaving && !isNew) {
            scope.launch {
                isSaving = true
                try {
                    ModelRepository.deleteModel(provider.id, initialModel.id)
                    RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                    showDeleteDialog = false
                    Toast.makeText(
                        context,
                        resources.getString(R.string.provider_model_deleted, initialModel.displayName),
                        Toast.LENGTH_SHORT,
                    ).show()
                    onDeleted()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (throwable: Throwable) {
                    showDeleteDialog = false
                    Toast.makeText(
                        context,
                        throwable.message ?: resources.getString(R.string.provider_delete_failed),
                        Toast.LENGTH_SHORT,
                    ).show()
                } finally {
                    isSaving = false
                }
            }
        }
    }

    val thinkingTitle = stringResource(
        if (nativeGemini) R.string.provider_i18n_gemini_thinking_levels else R.string.ui_support_thinking_5b9e4c,
    )
    val effortHelp = stringResource(
        when {
            nativeGemini -> R.string.provider_i18n_gemini_effort_help
            else -> R.string.ui_only_check_the_ranges_actually_supported_by_the_mode_2c343d
        },
    )
    val deleteConfirmText = stringResource(
        if (isSaving) R.string.page_deleting_6f941d else R.string.page_delete_3755f5,
    )
    val confirmButtonText = stringResource(
        if (isSaving) R.string.page_saving_d70d42 else R.string.model_edit_confirm,
    )

    val tabs = listOf(
        RikkaPillTabItem(
            label = stringResource(R.string.provider_i18n_tab_basic),
            icon = MiuixIcons.Symbol.Layers,
        ),
        RikkaPillTabItem(
            label = stringResource(R.string.provider_i18n_tab_advanced),
            icon = MiuixIcons.Symbol.Settings,
        ),
    )
    var currentTab by rememberSaveable(formKey) { mutableIntStateOf(0) }
    val pagerState = rememberPagerState(initialPage = currentTab, pageCount = { tabs.size })
    val currentPage by remember { derivedStateOf { pagerState.currentPage } }
    LaunchedEffect(currentPage) {
        currentTab = currentPage
    }

    val basicListState = rememberLazyListState()
    val advancedListState = rememberLazyListState()
    val basicTopBarState = rememberTopAppBarState()
    val advancedTopBarState = rememberTopAppBarState()
    val basicScrollBehavior = MiuixScrollBehavior(state = basicTopBarState)
    val advancedScrollBehavior = MiuixScrollBehavior(state = advancedTopBarState)
    val activeListState = if (currentPage == 0) basicListState else advancedListState
    val activeScrollBehavior = if (currentPage == 0) basicScrollBehavior else advancedScrollBehavior
    val isContentScrolled by remember(activeListState) {
        derivedStateOf { activeListState.canScrollBackward }
    }

    PageScaffold(
        title = pageTitle,
        onBack = onBack,
        scrollBehavior = activeScrollBehavior,
        isContentScrolled = isContentScrolled,
        topBarBottomContent = { _ ->
            RikkaPillTabRow(
                tabs = tabs,
                selectedIndex = pagerState.targetPage,
                onSelect = { index ->
                    currentTab = index
                    scope.launch { pagerState.springAnimateToPage(index) }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = GlassTopAppBarDefaults.HorizontalPadding)
                    .padding(top = 6.dp, bottom = 10.dp),
            )
        },
        overlay = {
            if (!isNew) {
                GlassDialog(
                    show = showDeleteDialog,
                    backdrop = currentGlassOverlayBackdrop(),
                    title = stringResource(R.string.ui_delete_model_cf24da),
                    summary = stringResource(R.string.provider_model_delete_summary, initialModel.displayName),
                    onDismissRequest = { if (!isSaving) showDeleteDialog = false },
                ) {
                    DialogActions(
                        confirmText = deleteConfirmText,
                        cancelEnabled = !isSaving,
                        confirmEnabled = !isSaving,
                        destructive = true,
                        onCancel = { showDeleteDialog = false },
                        onConfirm = onConfirmDelete,
                    )
                }
            }
        },
    ) { paddingValues, _, sidePadding ->
        val topPadding = paddingValues.calculateTopPadding()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .horizontalCutoutPadding()
                .imePadding(),
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                userScrollEnabled = true,
                beyondViewportPageCount = 0,
                key = { it },
            ) { page ->
                when (page) {
                    0 -> ModelBasicSettingsTab(
                        provider = provider,
                        modelIdState = modelIdState,
                        displayNameState = displayNameState,
                        contextWindowState = contextWindowState,
                        trimmedModelId = trimmedModelId,
                        trimmedDisplayName = trimmedDisplayName,
                        modelIdError = modelIdError,
                        modelKind = modelKind,
                        onSelectModelKind = ::onSelectModelKind,
                        textInput = textInput,
                        imageInput = imageInput,
                        onToggleTextInput = ::onToggleTextInput,
                        onToggleImageInput = ::onToggleImageInput,
                        textOutput = textOutput,
                        imageOutput = imageOutput,
                        onToggleTextOutput = ::onToggleTextOutput,
                        onToggleImageOutput = ::onToggleImageOutput,
                        toolsEnabled = toolsEnabled,
                        onToggleTools = { toolsEnabled = !toolsEnabled },
                        reasoningEnabled = reasoningEnabled,
                        reasoningOverrideActive = reasoningOverrideActive,
                        onToggleReasoning = {
                            reasoningOverrideActive = true
                            reasoningEnabled = !reasoningEnabled
                        },
                        thinkingTitle = thinkingTitle,
                        effortHelp = effortHelp,
                        availableEfforts = availableEfforts,
                        selectedReasoningEfforts = selectedReasoningEfforts,
                        onToggleReasoningEffort = { effort ->
                            reasoningOverrideActive = true
                            val next = if (effort in selectedReasoningEfforts) {
                                selectedReasoningEfforts - effort
                            } else {
                                selectedReasoningEfforts + effort
                            }
                            selectedEffortWires = next.map { it.wireValue }
                        },
                        onResetAutomaticReasoning = ::resetAutomaticReasoning,
                        isCustomContext = isCustomContext,
                        onCustomContextChange = { isCustomContext = it },
                        contextText = contextText,
                        contextValue = contextValue,
                        contextError = contextError,
                        enabled = !isSaving,
                        listState = basicListState,
                        scrollBehavior = basicScrollBehavior,
                        contentSidePadding = sidePadding,
                        contentTopPadding = topPadding,
                    )
                    1 -> ModelAdvancedSettingsTab(
                        initialModel = initialModel,
                        maxOutputTokensState = maxOutputTokensState,
                        maxOutputText = maxOutputText,
                        maxOutputError = maxOutputError,
                        allowProtocolOverride = allowProtocolOverride,
                        providerProtocol = providerProtocol,
                        protocolOverride = protocolOverride,
                        onProtocolOverrideChange = { next ->
                            protocolOverrideWire = next?.wireId
                            if (next == null) {
                                baseUrlOverrideState.setTextAndPlaceCursorAtEnd("")
                            }
                        },
                        baseUrlOverrideState = baseUrlOverrideState,
                        showBaseUrlOverride = showBaseUrlOverride,
                        baseUrlOverrideError = baseUrlOverrideError,
                        overrideEndpointPreview = overrideEndpointPreview,
                        customBodyJson = customBodyJson,
                        onCustomBodyJsonChange = { customBodyJson = it },
                        customBodyExpanded = customBodyExpanded,
                        onCustomBodyExpandedChange = { customBodyExpanded = it },
                        reasoningEnabled = reasoningEnabled,
                        enabled = !isSaving,
                        listState = advancedListState,
                        scrollBehavior = advancedScrollBehavior,
                        contentSidePadding = sidePadding,
                        contentTopPadding = topPadding,
                    )
                }
            }

            ModelEditBottomBar(
                isNew = isNew,
                confirmText = confirmButtonText,
                confirmEnabled = canSave,
                cancelEnabled = !isSaving,
                deleteEnabled = !isSaving,
                sidePadding = sidePadding,
                onDelete = { showDeleteDialog = true },
                onCancel = onBack,
                onConfirm = onSave,
            )
        }
    }
}

@Composable
private fun ModelBasicSettingsTab(
    provider: ProviderSetting,
    modelIdState: TextFieldState,
    displayNameState: TextFieldState,
    contextWindowState: TextFieldState,
    trimmedModelId: String,
    trimmedDisplayName: String,
    modelIdError: String?,
    modelKind: ModelKind,
    onSelectModelKind: (ModelKind) -> Unit,
    textInput: Boolean,
    imageInput: Boolean,
    onToggleTextInput: () -> Unit,
    onToggleImageInput: () -> Unit,
    textOutput: Boolean,
    imageOutput: Boolean,
    onToggleTextOutput: () -> Unit,
    onToggleImageOutput: () -> Unit,
    toolsEnabled: Boolean,
    onToggleTools: () -> Unit,
    reasoningEnabled: Boolean,
    reasoningOverrideActive: Boolean,
    onToggleReasoning: () -> Unit,
    thinkingTitle: String,
    effortHelp: String,
    availableEfforts: List<ReasoningEffort>,
    selectedReasoningEfforts: Set<ReasoningEffort>,
    onToggleReasoningEffort: (ReasoningEffort) -> Unit,
    onResetAutomaticReasoning: () -> Unit,
    isCustomContext: Boolean,
    onCustomContextChange: (Boolean) -> Unit,
    contextText: String,
    contextValue: Int?,
    contextError: String?,
    enabled: Boolean,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentSidePadding: Dp,
    contentTopPadding: Dp,
) {
    val scrollState = scrollBehavior.state
    val onOverscrollChanged: (Float) -> Unit = remember(scrollState) {
        { scrollState.overscrollOffset = it }
    }
    val colors = MiuixTheme.colorScheme
    val capabilitiesEnabled = enabled && modelKind != ModelKind.EMBEDDING

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .scrollEndHaptic()
            .overScrollVertical(onOffsetChanged = onOverscrollChanged)
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(
            start = contentSidePadding + 20.dp,
            top = contentTopPadding + 10.dp,
            end = contentSidePadding + 20.dp,
            bottom = 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        overscrollEffect = null,
    ) {
        item(key = "identity") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    RikkaOutlinedField(
                        state = modelIdState,
                        label = "Model ID",
                        placeholder = stringResource(R.string.provider_i18n_model_id_placeholder),
                        enabled = enabled,
                        isError = modelIdError != null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Next,
                        ),
                        leadingContent = {
                            ModelAvatar(
                                modelId = trimmedModelId,
                                sourceType = provider.sourceType,
                                displayName = trimmedDisplayName,
                                size = 28.dp,
                            )
                        },
                        labelBackgroundColor = colors.surface,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    modelIdError?.let { errorText ->
                        Text(
                            text = errorText,
                            style = MiuixTheme.textStyles.footnote2,
                            color = StatusError,
                            modifier = Modifier.padding(start = 6.dp, top = 6.dp),
                        )
                    }
                }

                RikkaOutlinedField(
                    state = displayNameState,
                    label = stringResource(R.string.model_edit_name_label),
                    placeholder = stringResource(R.string.provider_i18n_model_name_placeholder),
                    enabled = enabled,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    labelBackgroundColor = colors.surface,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item(key = "model_type") {
            Column(modifier = Modifier.fillMaxWidth()) {
                ModelEditGroupTitle(text = stringResource(R.string.model_edit_type_label))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    RikkaTogglePill(
                        text = stringResource(R.string.model_edit_type_chat),
                        selected = modelKind == ModelKind.CHAT,
                        onClick = { onSelectModelKind(ModelKind.CHAT) },
                        showCheckmark = false,
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                    )
                    RikkaTogglePill(
                        text = stringResource(R.string.model_edit_type_image),
                        selected = modelKind == ModelKind.IMAGE,
                        onClick = { onSelectModelKind(ModelKind.IMAGE) },
                        showCheckmark = false,
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                    )
                    RikkaTogglePill(
                        text = stringResource(R.string.model_edit_type_embedding),
                        selected = modelKind == ModelKind.EMBEDDING,
                        onClick = { onSelectModelKind(ModelKind.EMBEDDING) },
                        showCheckmark = false,
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        item(key = "input_modalities") {
            Column(modifier = Modifier.fillMaxWidth()) {
                ModelEditGroupTitle(text = stringResource(R.string.model_edit_input_modalities))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RikkaTogglePill(
                        text = stringResource(R.string.model_edit_modality_text),
                        selected = textInput,
                        onClick = onToggleTextInput,
                        showCheckmark = true,
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                    )
                    RikkaTogglePill(
                        text = stringResource(R.string.model_edit_modality_image),
                        selected = imageInput,
                        onClick = onToggleImageInput,
                        showCheckmark = true,
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        item(key = "output_modalities") {
            Column(modifier = Modifier.fillMaxWidth()) {
                ModelEditGroupTitle(text = stringResource(R.string.model_edit_output_modalities))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RikkaTogglePill(
                        text = stringResource(R.string.model_edit_modality_text),
                        selected = textOutput,
                        onClick = onToggleTextOutput,
                        showCheckmark = true,
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                    )
                    RikkaTogglePill(
                        text = stringResource(R.string.model_edit_modality_image),
                        selected = imageOutput,
                        onClick = onToggleImageOutput,
                        showCheckmark = true,
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        item(key = "capabilities") {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.model_edit_capabilities),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (reasoningOverrideActive && !reasoningEnabled && capabilitiesEnabled) {
                        Text(
                            text = stringResource(R.string.ui_restore_automatic_8d4e1e),
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.Medium,
                            color = colors.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = enabled, role = Role.Button, onClick = onResetAutomaticReasoning)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RikkaTogglePill(
                        text = stringResource(R.string.model_edit_capability_tools),
                        selected = toolsEnabled,
                        onClick = onToggleTools,
                        showCheckmark = true,
                        enabled = capabilitiesEnabled,
                        modifier = Modifier.weight(1f),
                    )
                    RikkaTogglePill(
                        text = stringResource(R.string.model_edit_capability_reasoning),
                        selected = reasoningEnabled,
                        onClick = onToggleReasoning,
                        showCheckmark = true,
                        enabled = capabilitiesEnabled,
                        modifier = Modifier.weight(1f),
                    )
                }

                AnimatedVisibility(
                    visible = reasoningEnabled && modelKind != ModelKind.EMBEDDING,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.surfaceContainer)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = thinkingTitle,
                                style = MiuixTheme.textStyles.footnote1,
                                fontWeight = FontWeight.Medium,
                                color = colors.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (reasoningOverrideActive) {
                                Text(
                                    text = stringResource(R.string.ui_restore_automatic_8d4e1e),
                                    style = MiuixTheme.textStyles.footnote1,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(
                                            enabled = enabled,
                                            role = Role.Button,
                                            onClick = onResetAutomaticReasoning,
                                        )
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            availableEfforts.forEach { effort ->
                                ChoiceChip(
                                    text = effort.displayName,
                                    selected = effort in selectedReasoningEfforts,
                                    onClick = { onToggleReasoningEffort(effort) },
                                    enabled = enabled,
                                )
                            }
                        }
                        Text(
                            text = effortHelp,
                            style = MiuixTheme.textStyles.footnote2,
                            color = colors.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }

        item(key = "context_length") {
            Column(modifier = Modifier.fillMaxWidth()) {
                ModelEditGroupTitle(text = stringResource(R.string.model_edit_context_length))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    modelEditContextPresets.forEach { preset ->
                        RikkaTogglePill(
                            text = formatCompactTokenCount(preset),
                            selected = !isCustomContext && contextValue == preset,
                            onClick = {
                                onCustomContextChange(false)
                                contextWindowState.setTextAndPlaceCursorAtEnd(preset.toString())
                            },
                            showCheckmark = false,
                            enabled = enabled,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    RikkaTogglePill(
                        text = stringResource(R.string.provider_i18n_context_custom),
                        selected = isCustomContext,
                        onClick = { onCustomContextChange(true) },
                        showCheckmark = false,
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                    )
                }

                AnimatedVisibility(
                    visible = isCustomContext,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                    ) {
                        RikkaOutlinedField(
                            state = contextWindowState,
                            placeholder = stringResource(R.string.ui_context_length_tokens_227860),
                            enabled = enabled,
                            isError = contextError != null && contextText.isNotBlank(),
                            singleLine = true,
                            inputTransformation = DecimalDigits,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done,
                            ),
                            labelBackgroundColor = colors.surface,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                val contextFootnoteError = if (contextError != null && contextText.isNotBlank()) {
                    stringResource(R.string.provider_context_window_invalid)
                } else {
                    null
                }
                val contextFootnoteText = contextFootnoteError ?: when {
                    contextText.isBlank() -> stringResource(R.string.provider_context_window_hint)
                    isCustomContext && contextValue != null && contextValue !in modelEditContextPresets ->
                        stringResource(R.string.provider_context_window_value, formatCompactTokenCount(contextValue))
                    else -> null
                }
                contextFootnoteText?.let { footnote ->
                    Text(
                        text = footnote,
                        style = MiuixTheme.textStyles.footnote2,
                        color = if (contextFootnoteError != null) StatusError else colors.onSurfaceVariantSummary,
                        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ModelEditGroupTitle(text: String) {
    Text(
        text = text,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        color = MiuixTheme.colorScheme.onSurface,
        modifier = Modifier.padding(bottom = 10.dp),
    )
}

@Composable
private fun ModelAdvancedSettingsTab(
    initialModel: Model,
    maxOutputTokensState: TextFieldState,
    maxOutputText: String,
    maxOutputError: String?,
    allowProtocolOverride: Boolean,
    providerProtocol: ApiProtocol,
    protocolOverride: ApiProtocol?,
    onProtocolOverrideChange: (ApiProtocol?) -> Unit,
    baseUrlOverrideState: TextFieldState,
    showBaseUrlOverride: Boolean,
    baseUrlOverrideError: String?,
    overrideEndpointPreview: String?,
    customBodyJson: String,
    onCustomBodyJsonChange: (String) -> Unit,
    customBodyExpanded: Boolean,
    onCustomBodyExpandedChange: (Boolean) -> Unit,
    reasoningEnabled: Boolean,
    enabled: Boolean,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentSidePadding: Dp,
    contentTopPadding: Dp,
) {
    val scrollState = scrollBehavior.state
    val onOverscrollChanged: (Float) -> Unit = remember(scrollState) {
        { scrollState.overscrollOffset = it }
    }
    val dividerColor = MiuixTheme.colorScheme.dividerLine
    val maxOutputPlaceholder = initialModel.maxOutputTokens?.let { fallback ->
        stringResource(
            R.string.provider_i18n_max_output_tokens_fallback,
            formatCompactTokenCount(fallback),
        )
    } ?: "8192"

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .scrollEndHaptic()
            .overScrollVertical(onOffsetChanged = onOverscrollChanged)
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(
            start = contentSidePadding,
            top = contentTopPadding + 4.dp,
            end = contentSidePadding,
            bottom = 24.dp,
        ),
        overscrollEffect = null,
    ) {
        item(key = "max_output_tokens") {
            ProviderSection(title = stringResource(R.string.provider_i18n_max_output_tokens_label)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    TextField(
                        state = maxOutputTokensState,
                        enabled = enabled,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        inputTransformation = DecimalDigits,
                        label = maxOutputPlaceholder,
                        useLabelAsPlaceholder = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            val outputFootnoteText = maxOutputError ?: if (
                maxOutputText.isBlank() && initialModel.maxOutputTokens != null
            ) {
                stringResource(
                    R.string.provider_i18n_max_output_tokens_fallback,
                    formatCompactTokenCount(initialModel.maxOutputTokens),
                )
            } else {
                null
            }
            outputFootnoteText?.let { footnote ->
                SectionFootnote(
                    text = footnote,
                    color = if (maxOutputError != null) {
                        StatusError
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                )
            }
        }

        if (allowProtocolOverride) {
            item(key = "protocol") {
                ProviderSection(title = stringResource(R.string.provider_i18n_model_protocol_title)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ChoiceChip(
                                text = stringResource(R.string.provider_i18n_model_protocol_inherit),
                                selected = protocolOverride == null,
                                onClick = { onProtocolOverrideChange(null) },
                                enabled = enabled,
                            )
                            ApiProtocol.MODEL_OVERRIDABLE.forEach { protocol ->
                                ChoiceChip(
                                    text = protocol.shortLabel,
                                    selected = protocolOverride == protocol,
                                    onClick = { onProtocolOverrideChange(protocol) },
                                    enabled = enabled,
                                )
                            }
                        }
                        AnimatedVisibility(
                            visible = showBaseUrlOverride,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut(),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = dividerColor,
                                    modifier = Modifier.padding(bottom = 12.dp),
                                )
                                RikkaFieldLabel(
                                    text = stringResource(R.string.provider_i18n_model_base_url_override_label),
                                )
                                TextField(
                                    state = baseUrlOverrideState,
                                    enabled = enabled,
                                    lineLimits = TextFieldLineLimits.SingleLine,
                                    label = (protocolOverride ?: providerProtocol).placeholderBaseUrl,
                                    useLabelAsPlaceholder = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Uri,
                                        imeAction = ImeAction.Done,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                if (baseUrlOverrideError != null) {
                                    Text(
                                        text = baseUrlOverrideError,
                                        style = MiuixTheme.textStyles.footnote2,
                                        color = StatusError,
                                        modifier = Modifier.padding(start = 4.dp, top = 6.dp),
                                    )
                                } else {
                                    overrideEndpointPreview?.let { preview ->
                                        Text(
                                            text = "POST $preview",
                                            style = MiuixTheme.textStyles.footnote2.copy(
                                                fontFamily = FontFamily.Monospace,
                                            ),
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            softWrap = true,
                                            modifier = Modifier.padding(start = 4.dp, top = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (!showBaseUrlOverride) {
                    SectionFootnote(
                        text = stringResource(
                            R.string.provider_i18n_model_protocol_inherit_hint,
                            providerProtocol.displayName,
                        ),
                    )
                }
            }
        }

        providerCustomBodyEditor(
            customBodyJson = customBodyJson,
            onCustomBodyJsonChange = onCustomBodyJsonChange,
            expanded = customBodyExpanded,
            onExpandedChange = onCustomBodyExpandedChange,
            summaryRes = R.string.provider_i18n_custom_body_model_summary,
            thinkingEnabled = reasoningEnabled,
            enabled = enabled,
        )
    }
}

/** RikkaHub 风格底部操作行：左侧可选删除按钮，右侧「取消」文字按钮与「确认」实心药丸主按钮。 */
@Composable
private fun ModelEditBottomBar(
    isNew: Boolean,
    confirmText: String,
    confirmEnabled: Boolean,
    cancelEnabled: Boolean,
    deleteEnabled: Boolean,
    sidePadding: Dp,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .navigationBarsPadding()
            .padding(
                start = sidePadding + 16.dp,
                end = sidePadding + 20.dp,
                top = 10.dp,
                bottom = 14.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isNew) {
            IconButton(
                onClick = onDelete,
                enabled = deleteEnabled,
                minWidth = 42.dp,
                minHeight = 42.dp,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                    contentDescription = stringResource(R.string.ui_delete_model_cf24da),
                    modifier = Modifier.size(22.dp),
                    tint = if (deleteEnabled) {
                        colors.error
                    } else {
                        colors.disabledOnSecondaryVariant
                    },
                )
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        Box(
            modifier = Modifier
                .defaultMinSize(minHeight = 42.dp)
                .clip(RoundedCornerShape(50))
                .clickable(enabled = cancelEnabled, role = Role.Button, onClick = onCancel)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.action_cancel),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = if (cancelEnabled) colors.primary else colors.disabledOnSecondaryVariant,
                maxLines = 1,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 88.dp, minHeight = 44.dp)
                .clip(RoundedCornerShape(50))
                .background(if (confirmEnabled) colors.primary else colors.disabledPrimary)
                .clickable(enabled = confirmEnabled, role = Role.Button, onClick = onConfirm)
                .padding(horizontal = 24.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = confirmText,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = if (confirmEnabled) colors.onPrimary else colors.disabledOnPrimary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SectionFootnote(
    text: String,
    color: Color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.footnote1,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 28.dp, end = 28.dp, bottom = 14.dp),
    )
}
