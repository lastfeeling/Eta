@file:android.annotation.SuppressLint("LocalContextGetResourceValueCall")

package io.github.mangi.eta.ui.screens.providers

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.auth.ProviderAuthException
import io.github.mangi.eta.data.model.Model
import io.github.mangi.eta.data.model.ProviderAuthModes
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.provider.effectiveProtocol
import io.github.mangi.eta.data.provider.supportsModelProtocolOverride
import io.github.mangi.eta.data.repository.ModelRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.data.repository.catalog.RemoteModelFetcher
import io.github.mangi.eta.data.repository.catalog.normalizedModelId
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.StatusError
import io.github.mangi.eta.ui.components.StatusSuccess
import io.github.mangi.eta.ui.components.captureGlassBackdrop
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.components.rememberGlassBackdrop
import io.github.mangi.eta.ui.model.ModelSearchQuery
import io.github.mangi.eta.ui.model.formatCompactTokenCount
import io.github.mangi.eta.ui.navigation.AppRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbar
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Processor
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.SearchBoxClear
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/**
 * 常见上下文窗口档位。取十进制整数：标称 262,144、1,048,576 的模型按 256K、1M 填写只会略早压缩，
 * 不会越过真实上限。
 */
internal val contextWindowPresets = listOf(128_000, 200_000, 256_000, 512_000, 1_000_000)

internal fun contextWindowInputError(
    value: String,
    errorMessage: String = "Context window must be a positive integer",
): String? {
    val normalized = value.trim()
    return if (normalized.toIntOrNull()?.let { it > 0 } == true) {
        null
    } else {
        errorMessage
    }
}

internal fun filterProviderModels(models: List<Model>, query: String): List<Model> {
    val search = ModelSearchQuery(query)
    return models
        .sortedBy { it.sortOrder }
        .filter { model -> search.matches(model.displayName, model.modelId) }
}

// 顶部固定占位项：model_search (0)、models_title (1)，首个模型项索引恒为 2。
private const val MODELS_FIRST_ITEM_INDEX = 2
private val ModelCardShape = RoundedCornerShape(20.dp)

private fun modelRowKey(model: Model): String = "model:${model.id}"

@Composable
internal fun ProviderModelsTab(
    provider: ProviderSetting,
    scope: CoroutineScope,
    scrollBehavior: ScrollBehavior? = null,
    contentSidePadding: Dp,
    contentTopPadding: Dp = 0.dp,
    listState: LazyListState = rememberLazyListState(),
    onNavigate: (AppRoute) -> Unit = {},
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val fetchScope = rememberCoroutineScope()
    val selectedModelId by RuntimeConfigRepository.selectedModelIdFlow().collectAsStateWithLifecycle(initialValue = null)

    var isFetching by remember(provider.id) { mutableStateOf(false) }
    var activeFetchJob by remember(provider.id) { mutableStateOf<Job?>(null) }
    var isMutatingModel by remember(provider.id) { mutableStateOf(false) }
    var message by remember(provider.id) { mutableStateOf<String?>(null) }
    var retainedMessage by remember(provider.id) { mutableStateOf<String?>(null) }
    if (message != null) retainedMessage = message
    var importRefreshError by remember(provider.id) { mutableStateOf<String?>(null) }
    var selectionMode by remember(provider.id) { mutableStateOf(false) }
    // 退出多选时不清空已选集合：编辑栏和删除按钮还在退场动画里，清空会让数量闪成 0。
    // 下次进入多选时会重置为空集合，旧选择不会带进新一轮。
    var selectedModelIds by remember(provider.id) { mutableStateOf(setOf<String>()) }
    var showBatchDeleteDialog by remember(provider.id) { mutableStateOf(false) }
    var modelToDelete by remember(provider.id) { mutableStateOf<Model?>(null) }
    var retainedModelToDelete by remember(provider.id) { mutableStateOf<Model?>(null) }
    if (modelToDelete != null) retainedModelToDelete = modelToDelete
    var modelSearchQuery by remember(provider.id) { mutableStateOf("") }
    var pendingImport by remember(provider.id) { mutableStateOf<RemoteModelImport?>(null) }

    val normalizedModelSearchQuery = modelSearchQuery.trim()
    val sortedModels = remember(provider.models) { provider.models.sortedBy { it.sortOrder } }
    var orderedModels by remember(provider.id) { mutableStateOf(sortedModels) }
    var pendingOrderIds by remember(provider.id) { mutableStateOf<List<String>?>(null) }
    val modelKeyOf: (Model) -> Any = remember { ::modelRowKey }
    val persistModelOrder: (List<Model>) -> Unit = { next ->
        val ids = next.map(Model::id)
        pendingOrderIds = ids
        scope.launch {
            try {
                ModelRepository.reorderModels(provider.id, ids)
                RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (throwable: Throwable) {
                if (pendingOrderIds == ids) pendingOrderIds = null
                message = context.getString(
                    R.string.provider_error,
                    throwable.message ?: context.getString(R.string.provider_save_failed),
                )
            }
        }
    }
    val reorderState = rememberLongPressReorderState(
        listState = listState,
        items = orderedModels,
        keyOf = modelKeyOf,
        firstItemIndex = MODELS_FIRST_ITEM_INDEX,
        onMove = { from, to -> orderedModels = moveListItem(orderedModels, from, to) },
        onDragEnd = { persistModelOrder(orderedModels) },
    )
    LaunchedEffect(sortedModels, reorderState.isDragging, pendingOrderIds) {
        if (reorderState.isDragging) return@LaunchedEffect
        val pending = pendingOrderIds
        if (pending != null) {
            val incomingIds = sortedModels.map(Model::id)
            if (incomingIds == pending) {
                pendingOrderIds = null
                orderedModels = sortedModels
            } else if (incomingIds.toSet() != pending.toSet()) {
                pendingOrderIds = null
                orderedModels = sortedModels
            } else {
                val byId = sortedModels.associateBy(Model::id)
                orderedModels = pending.mapNotNull { byId[it] }
            }
        } else {
            orderedModels = sortedModels
        }
    }
    LaunchedEffect(provider.models.isEmpty()) {
        if (provider.models.isEmpty() && selectionMode) {
            selectionMode = false
        }
    }
    val displayedModels = remember(orderedModels, modelSearchQuery) {
        if (modelSearchQuery.isBlank()) {
            orderedModels
        } else {
            filterProviderModels(orderedModels, modelSearchQuery)
        }
    }
    val canDragReorder = !selectionMode &&
        normalizedModelSearchQuery.isBlank() &&
        orderedModels.size > 1 &&
        !isFetching &&
        !isMutatingModel
    LaunchedEffect(provider.id) {
        reorderState.reset()
    }
    LaunchedEffect(canDragReorder) {
        if (!canDragReorder) reorderState.reset()
    }

    val selectionBackState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = selectionBackState,
        isBackEnabled = selectionMode,
        onBackCompleted = {
            selectionMode = false
        },
    )

    val onPullRemoteModels: () -> Unit = {
        activeFetchJob?.cancel()
        activeFetchJob = fetchScope.launch {
            isFetching = true
            message = null
            importRefreshError = null
            try {
                val catalog = RemoteModelFetcher.fetchCatalog(provider).getOrElse { throwable ->
                    val errorText = context.getString(
                        R.string.provider_error,
                        throwable.message ?: throwable.javaClass.simpleName,
                    )
                    if (pendingImport != null) {
                        importRefreshError = errorText
                    } else {
                        message = errorText
                    }
                    return@launch
                }
                if (ProviderAuthModes.isOAuth(provider.authMode)) {
                    val sync = ModelRepository.syncRemoteCatalog(catalog)
                    RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                    message = context.resources.getQuantityString(
                        R.plurals.provider_i18n_synced_remote_models,
                        sync.fetchedCount,
                        sync.fetchedCount,
                    )
                    return@launch
                }
                val allRemoteModels = catalog.models
                    .filter { it.modelId.isNotBlank() }
                    .distinctBy { it.modelId.normalizedModelId() }
                if (allRemoteModels.isEmpty()) {
                    val emptyError = context.getString(
                        R.string.page_the_remote_end_did_not_return_a_usable_conversation__781487,
                    )
                    if (pendingImport != null) {
                        importRefreshError = emptyError
                    } else {
                        message = emptyError
                    }
                    return@launch
                }
                val existingModelIds = ModelRepository.modelsByProvider(provider.id)
                    .mapTo(mutableSetOf()) { it.modelId.normalizedModelId() }
                pendingImport = RemoteModelImport(
                    catalog = catalog,
                    candidates = allRemoteModels,
                    existingModelIds = existingModelIds,
                    sourceType = provider.sourceType,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (throwable: Throwable) {
                val errorText = context.getString(
                    R.string.provider_error,
                    throwable.message ?: context.getString(R.string.provider_sync_failed),
                )
                if (pendingImport != null) {
                    importRefreshError = errorText
                } else {
                    message = errorText
                }
            } finally {
                isFetching = false
            }
        }
    }
    val onOpenAddCustomModel: () -> Unit = {
        onNavigate(AppRoute.ModelEditor(providerId = provider.id))
    }

    val tabBackdrop = rememberGlassBackdrop()
    val scrollState = scrollBehavior?.state
    val nestedScrollConnection = scrollBehavior?.nestedScrollConnection
    val onOverscrollChanged: (Float) -> Unit = remember(scrollState) {
        { scrollState?.overscrollOffset = it }
    }

    val searchPainter = rememberSymbolPainter(MiuixIcons.Symbol.Search)
    val clearPainter = rememberSymbolPainter(MiuixIcons.Symbol.SearchBoxClear)
    val editPainter = rememberSymbolPainter(MiuixIcons.Symbol.Tune)
    val deletePainter = rememberSymbolPainter(MiuixIcons.Symbol.Delete)
    val clearDescription = stringResource(R.string.page_clear_84fcd7)
    val failPrefix = stringResource(R.string.page_fail_3e3c80)

    val providerProtocol = provider.effectiveProtocol()
    val allowProtocolOverride = provider.supportsModelProtocolOverride()
    val modelListTitle = if (normalizedModelSearchQuery.isBlank()) {
        pluralStringResource(R.plurals.provider_models_count, provider.models.size, provider.models.size)
    } else {
        stringResource(
            R.string.provider_model_list_matches,
            displayedModels.size,
            provider.models.size,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .captureGlassBackdrop(if (!imeVisible) tabBackdrop else null)
                .scrollEndHaptic()
                .overScrollVertical(onOffsetChanged = onOverscrollChanged)
                .then(if (nestedScrollConnection != null) Modifier.nestedScroll(nestedScrollConnection) else Modifier),
            contentPadding = PaddingValues(
                start = contentSidePadding,
                top = contentTopPadding,
                end = contentSidePadding,
                bottom = 116.dp,
            ),
            overscrollEffect = null,
        ) {
            item(key = "model_search", contentType = "search") {
                InputField(
                    query = modelSearchQuery,
                    onQueryChange = { modelSearchQuery = it },
                    onSearch = {
                        keyboard?.hide()
                        focusManager.clearFocus()
                    },
                    expanded = false,
                    onExpandedChange = {},
                    label = stringResource(R.string.ui_search_model_df5586),
                    leadingIcon = {
                        Icon(
                            painter = searchPainter,
                            contentDescription = null,
                            modifier = Modifier
                                .padding(start = 16.dp, end = 8.dp)
                                .size(20.dp),
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    },
                    trailingIcon = {
                        AnimatedVisibility(
                            visible = modelSearchQuery.isNotEmpty(),
                            enter = fadeIn() + scaleIn(initialScale = 0.8f),
                            exit = fadeOut() + scaleOut(targetScale = 0.8f),
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(end = 8.dp)
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .semantics { contentDescription = clearDescription }
                                    .clickable(role = Role.Button) { modelSearchQuery = "" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = clearPainter,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 6.dp, bottom = 6.dp),
                )
            }

            item(key = "models_title", contentType = "section_title") {
                if (selectionMode) {
                    val visibleIds = displayedModels.mapTo(mutableSetOf()) { it.id }
                    val allVisibleSelected = visibleIds.isNotEmpty() && selectedModelIds.containsAll(visibleIds)
                    val selectedTitle = pluralStringResource(
                        R.plurals.provider_models_selected,
                        selectedModelIds.size,
                        selectedModelIds.size,
                    )
                    val actionLabel = stringResource(
                        if (allVisibleSelected) R.string.page_select_none_ba20eb else R.string.page_select_all_3e44b2,
                    )
                    val onToggleSelectAll: () -> Unit = {
                        selectedModelIds = if (allVisibleSelected) {
                            selectedModelIds - visibleIds
                        } else {
                            selectedModelIds + visibleIds
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = selectedTitle,
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        SelectionHeaderAction(
                            text = actionLabel,
                            color = MiuixTheme.colorScheme.primary,
                            enabled = !isFetching && visibleIds.isNotEmpty(),
                            onClick = onToggleSelectAll,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = modelListTitle,
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (provider.models.isNotEmpty()) {
                            SelectionHeaderAction(
                                text = stringResource(R.string.provider_i18n_models_batch_manage),
                                color = MiuixTheme.colorScheme.primary,
                                enabled = !isFetching && !isMutatingModel && !reorderState.isDragging,
                                onClick = {
                                    selectedModelIds = emptySet()
                                    selectionMode = true
                                },
                            )
                        }
                    }
                }
            }

            if (provider.models.isEmpty() || displayedModels.isEmpty()) {
                item(key = "models_empty", contentType = "empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .clip(ModelCardShape)
                            .background(MiuixTheme.colorScheme.surfaceContainer),
                    ) {
                        if (provider.models.isEmpty()) {
                            ListEmptyState(
                                title = stringResource(
                                    R.string.page_there_is_no_model_yet_please_pull_it_from_the_remote_ced865,
                                ),
                                summary = if (ProviderAuthModes.isOAuth(provider.authMode)) {
                                    null
                                } else {
                                    provider.baseUrl.takeIf(String::isNotBlank)?.let {
                                        stringResource(R.string.provider_models_endpoint_summary, it)
                                    }
                                },
                                icon = MiuixIcons.Symbol.Processor,
                            )
                        } else {
                            ListEmptyState(
                                title = stringResource(R.string.page_no_matching_model_found_ae7e96),
                                icon = MiuixIcons.Symbol.Search,
                                action = {
                                    TextButton(
                                        text = stringResource(R.string.page_clear_84fcd7),
                                        onClick = { modelSearchQuery = "" },
                                    )
                                },
                            )
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = displayedModels,
                    key = { _, model -> modelRowKey(model) },
                    contentType = { _, _ -> "model" },
                ) { _, model ->
                    val modelKey = modelRowKey(model)
                    val isDraggingOrSettling = reorderState.isItemDraggingOrSettling(modelKey)
                    val placementSpec = if (canDragReorder && !isDraggingOrSettling) {
                        spring<IntOffset>(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        )
                    } else {
                        null
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isDraggingOrSettling) 1f else 0f)
                            .animateItem(
                                fadeInSpec = null,
                                fadeOutSpec = null,
                                placementSpec = placementSpec,
                            )
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .longPressReorderItem(
                                state = reorderState,
                                key = modelKey,
                                enabled = canDragReorder,
                                dragShape = ModelCardShape,
                            ),
                    ) {
                        ModelCard(
                            model = model,
                            sourceType = provider.sourceType,
                            protocolBadge = model.effectiveApiProtocolOverride
                                ?.takeIf { allowProtocolOverride && it != providerProtocol }
                                ?.shortLabel,
                            enabled = !isFetching && !isMutatingModel,
                            isSelected = model.id == selectedModelId,
                            selectionMode = selectionMode,
                            checked = model.id in selectedModelIds,
                            isAnyDragging = reorderState.isDragging,
                            editPainter = editPainter,
                            deletePainter = deletePainter,
                            onToggleChecked = {
                                selectedModelIds = if (model.id in selectedModelIds) {
                                    selectedModelIds - model.id
                                } else {
                                    selectedModelIds + model.id
                                }
                            },
                            onEdit = {
                                if (!reorderState.isDragging) {
                                    onNavigate(AppRoute.ModelEditor(providerId = provider.id, modelId = model.id))
                                }
                            },
                            onDelete = {
                                if (!reorderState.isDragging) {
                                    modelToDelete = model
                                }
                            },
                            onSetCurrent = {
                                if (reorderState.isItemDraggingOrSettling(modelKey)) return@ModelCard
                                scope.launch {
                                    try {
                                        RuntimeConfigRepository.setSelectedModelId(model.id)
                                        RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (failure: ProviderAuthException) {
                                        message = context.getString(
                                            R.string.provider_error,
                                            failure.message ?: context.getString(
                                                R.string.state_ui_model_switching_failed_please_try_again_later_4af439,
                                            ),
                                        )
                                    } catch (_: Exception) {
                                        message = context.getString(
                                            R.string.provider_error,
                                            context.getString(
                                                R.string.state_ui_model_switching_failed_please_try_again_later_4af439,
                                            ),
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
                if (canDragReorder) {
                    item(key = "drag_hint", contentType = "footer") {
                        Text(
                            text = stringResource(R.string.provider_i18n_drag_to_reorder_hint),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 12.dp),
                        )
                    }
                }
            }

            item(key = "bottom_spacer", contentType = "spacer") {
                Spacer(modifier = Modifier.navigationBarsPadding())
            }
        }

        Column(
            modifier = Modifier.align(Alignment.BottomCenter),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedVisibility(
                visible = !imeVisible && message != null,
                enter = fadeIn() + scaleIn(initialScale = 0.9f),
                exit = fadeOut() + scaleOut(targetScale = 0.9f),
            ) {
                retainedMessage?.let { feedback ->
                    val isError = feedback.startsWith(failPrefix)
                    Row(
                        modifier = Modifier
                            .padding(horizontal = 24.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                            .border(
                                width = 0.5.dp,
                                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(50),
                            )
                            .clickable { message = null }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = feedback,
                            style = MiuixTheme.textStyles.footnote2,
                            color = if (isError) StatusError else StatusSuccess,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Box(contentAlignment = Alignment.BottomCenter) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = !imeVisible && !selectionMode,
                    enter = slideInVertically(selectionMotion()) { it } + fadeIn(selectionFade()),
                    exit = slideOutVertically(selectionMotion()) { it } + fadeOut(selectionFade()),
                ) {
                    ModelsFloatingToolbar(
                        isFetching = isFetching,
                        actionsEnabled = !isFetching && !isMutatingModel,
                        backdrop = tabBackdrop,
                        onPullRemoteModels = onPullRemoteModels,
                        onAddModel = onOpenAddCustomModel,
                    )
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = !imeVisible && selectionMode,
                    enter = slideInVertically(selectionMotion()) { it } + fadeIn(selectionFade()),
                    exit = slideOutVertically(selectionMotion()) { it } + fadeOut(selectionFade()),
                ) {
                    ModelDeleteBar(
                        selectedCount = selectedModelIds.size,
                        enabled = !isFetching && !isMutatingModel,
                        backdrop = tabBackdrop,
                        onCancel = { selectionMode = false },
                        onDelete = { showBatchDeleteDialog = true },
                    )
                }
            }
        }
    }

    val deleteConfirmText = stringResource(
        if (isMutatingModel) R.string.page_deleting_6f941d else R.string.action_delete,
    )
    val activeSingleDeleteTarget = modelToDelete ?: retainedModelToDelete
    val activeSingleDeleteName = activeSingleDeleteTarget?.let { target ->
        target.displayName.ifBlank { target.modelId }
    }.orEmpty()
    val onConfirmSingleDelete: () -> Unit = {
        val target = activeSingleDeleteTarget
        if (target != null) {
            scope.launch {
                isMutatingModel = true
                try {
                    ModelRepository.deleteModel(provider.id, target.id)
                    RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                    message = context.getString(R.string.provider_model_deleted, activeSingleDeleteName)
                    modelToDelete = null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (throwable: Throwable) {
                    message = context.getString(
                        R.string.provider_error,
                        throwable.message ?: context.getString(R.string.provider_delete_failed),
                    )
                    modelToDelete = null
                } finally {
                    isMutatingModel = false
                }
            }
        }
    }

    val batchSummary = pluralStringResource(
        R.plurals.provider_selected_delete_summary,
        selectedModelIds.size,
        selectedModelIds.size,
    )
    val onConfirmBatchDelete: () -> Unit = {
        scope.launch {
            val deletedCount = selectedModelIds.size
            isMutatingModel = true
            try {
                ModelRepository.deleteModels(provider.id, selectedModelIds)
                RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                message = context.resources.getQuantityString(
                    R.plurals.provider_models_deleted,
                    deletedCount,
                    deletedCount,
                )
                showBatchDeleteDialog = false
                selectionMode = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (throwable: Throwable) {
                message = context.getString(
                    R.string.provider_error,
                    throwable.message ?: context.getString(R.string.provider_delete_failed),
                )
                showBatchDeleteDialog = false
            } finally {
                isMutatingModel = false
            }
        }
    }

    val overlayBackdrop = currentGlassOverlayBackdrop() ?: tabBackdrop
    GlassDialog(
        show = modelToDelete != null,
        backdrop = overlayBackdrop,
        title = stringResource(R.string.ui_delete_model_cf24da),
        summary = stringResource(R.string.provider_model_delete_summary, activeSingleDeleteName),
        onDismissRequest = { if (!isMutatingModel) modelToDelete = null },
        onDismissFinished = { if (modelToDelete == null) retainedModelToDelete = null },
    ) {
        DialogActions(
            confirmText = deleteConfirmText,
            cancelEnabled = !isMutatingModel,
            confirmEnabled = !isMutatingModel,
            destructive = true,
            onCancel = { modelToDelete = null },
            onConfirm = onConfirmSingleDelete,
        )
    }

    GlassDialog(
        show = showBatchDeleteDialog,
        backdrop = overlayBackdrop,
        title = stringResource(R.string.ui_delete_model_cf24da),
        summary = batchSummary,
        onDismissRequest = { if (!isMutatingModel) showBatchDeleteDialog = false },
    ) {
        DialogActions(
            confirmText = deleteConfirmText,
            cancelEnabled = !isMutatingModel,
            confirmEnabled = !isMutatingModel,
            destructive = true,
            onCancel = { showBatchDeleteDialog = false },
            onConfirm = onConfirmBatchDelete,
        )
    }

    RemoteModelImportSheet(
        pending = pendingImport,
        isRefreshing = isFetching,
        errorMessage = importRefreshError,
        onRefresh = onPullRemoteModels,
        onDismissRequest = {
            if (isFetching) activeFetchJob?.cancel()
            pendingImport = null
            importRefreshError = null
        },
        onConfirm = { pending, adopted ->
            pendingImport = null
            importRefreshError = null
            scope.launch {
                isMutatingModel = true
                try {
                    val sync = ModelRepository.syncRemoteCatalog(pending.catalog, adopted)
                    if (sync.applied) {
                        RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                    }
                    message = when {
                        !sync.applied -> context.getString(
                            R.string.page_the_remote_end_did_not_return_a_usable_conversation__781487,
                        )
                        adopted.isEmpty() -> context.getString(R.string.provider_models_up_to_date)
                        else -> context.resources.getQuantityString(
                            R.plurals.provider_models_added,
                            sync.addedCount,
                            sync.addedCount,
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (throwable: Throwable) {
                    message = context.getString(
                        R.string.provider_error,
                        throwable.message ?: context.getString(R.string.provider_sync_failed),
                    )
                } finally {
                    isMutatingModel = false
                }
            }
        },
    )
}

/** 进出多选的统一节奏：强调型减速曲线，起步干脆、收尾柔和，几处动画共用同一时长。 */
private const val SelectionMotionMillis = 360
private val SelectionEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

private fun <T> selectionMotion() = tween<T>(SelectionMotionMillis, easing = SelectionEasing)

private fun selectionFade(delayMillis: Int = 0) =
    tween<Float>(SelectionMotionMillis / 2, delayMillis = delayMillis, easing = LinearEasing)

@Composable
private fun SelectionHeaderAction(
    text: String,
    color: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.subtitle,
        color = if (enabled) color else MiuixTheme.colorScheme.disabledOnSecondaryVariant,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

/** RikkaHub 风格模型列表底部悬浮工具栏：左侧拉取模型、右侧添加模型，使用 OS4 GlassFloatingToolbar。 */
@Composable
private fun ModelsFloatingToolbar(
    isFetching: Boolean,
    actionsEnabled: Boolean,
    backdrop: Backdrop?,
    onPullRemoteModels: () -> Unit,
    onAddModel: () -> Unit,
) {
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomPadding = if (navBarBottom > 0.dp) 20.dp + navBarBottom else 28.dp
    val outSidePadding = PaddingValues(
        start = 24.dp,
        top = 8.dp,
        end = 24.dp,
        bottom = bottomPadding,
    )
    val cornerRadius = GlassFloatingToolbarDefaults.CornerRadius
    val pillShape = RoundedCornerShape(cornerRadius)
    val refreshPainter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh)
    val addPainter = rememberSymbolPainter(MiuixIcons.Symbol.Add)

    GlassFloatingToolbar(
        backdrop = backdrop,
        outSidePadding = outSidePadding,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val fetchTextColor = if (actionsEnabled) {
                MiuixTheme.colorScheme.onSurface
            } else {
                MiuixTheme.colorScheme.disabledOnSecondaryVariant
            }
            Row(
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .clip(pillShape)
                    .background(MiuixTheme.colorScheme.secondaryContainer)
                    .clickable(
                        enabled = actionsEnabled,
                        role = Role.Button,
                        onClick = onPullRemoteModels,
                    )
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isFetching) {
                    InfiniteProgressIndicator(size = 16.dp)
                } else {
                    Icon(
                        painter = refreshPainter,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = fetchTextColor,
                    )
                }
                Text(
                    text = stringResource(
                        if (isFetching) R.string.page_retrieving_a880c9 else R.string.provider_i18n_remote_models_btn,
                    ),
                    style = MiuixTheme.textStyles.button,
                    fontWeight = FontWeight.Medium,
                    color = fetchTextColor,
                    maxLines = 1,
                )
            }

            val addBg = if (actionsEnabled) {
                MiuixTheme.colorScheme.primary
            } else {
                MiuixTheme.colorScheme.primary.copy(alpha = 0.38f)
            }
            val addFg = MiuixTheme.colorScheme.onPrimary
            Row(
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .clip(pillShape)
                    .background(addBg)
                    .clickable(
                        enabled = actionsEnabled,
                        role = Role.Button,
                        onClick = onAddModel,
                    )
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = addPainter,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = addFg,
                )
                Text(
                    text = stringResource(R.string.provider_i18n_add_new_model),
                    style = MiuixTheme.textStyles.button,
                    fontWeight = FontWeight.Medium,
                    color = addFg,
                    maxLines = 1,
                )
            }
        }
    }
}

/** 多选模式底部操作栏：使用 OS4 GlassFloatingToolbar，避开屏幕底部圆角裁切区。 */
@Composable
private fun ModelDeleteBar(
    selectedCount: Int,
    enabled: Boolean,
    backdrop: Backdrop?,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val active = enabled && selectedCount > 0
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomPadding = if (navBarBottom > 0.dp) 20.dp + navBarBottom else 28.dp
    val outSidePadding = PaddingValues(
        start = 24.dp,
        top = 8.dp,
        end = 24.dp,
        bottom = bottomPadding,
    )
    val cornerRadius = GlassFloatingToolbarDefaults.CornerRadius
    GlassFloatingToolbar(
        backdrop = backdrop,
        outSidePadding = outSidePadding,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                text = stringResource(R.string.action_cancel),
                onClick = onCancel,
                cornerRadius = cornerRadius,
                minHeight = 38.dp,
                insideMargin = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            )
            TextButton(
                text = if (selectedCount > 0) {
                    pluralStringResource(R.plurals.provider_delete_models_action, selectedCount, selectedCount)
                } else {
                    stringResource(R.string.action_delete)
                },
                enabled = active,
                onClick = onDelete,
                cornerRadius = cornerRadius,
                minHeight = 38.dp,
                insideMargin = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                colors = ButtonDefaults.textButtonColorsPrimary(
                    color = MiuixTheme.colorScheme.error,
                    textColor = MiuixTheme.colorScheme.onError,
                ),
            )
        }
    }
}

@Composable
private fun ModelCard(
    model: Model,
    sourceType: String,
    protocolBadge: String?,
    enabled: Boolean,
    isSelected: Boolean,
    selectionMode: Boolean,
    checked: Boolean,
    isAnyDragging: Boolean,
    editPainter: Painter,
    deletePainter: Painter,
    onToggleChecked: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onSetCurrent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val showPrimaryBorder = (isSelected && !selectionMode) || (selectionMode && checked)
    val displayTitle = model.displayName.ifBlank { model.modelId }
    val contextTag = model.effectiveContextWindow?.let { contextWindow ->
        stringResource(
            R.string.provider_context_tag,
            formatCompactTokenCount(contextWindow),
        )
    } ?: stringResource(R.string.page_context_unknown_b6ae7b)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(ModelCardShape)
            .background(MiuixTheme.colorScheme.surfaceContainer)
            .then(
                if (showPrimaryBorder) {
                    Modifier.border(1.dp, MiuixTheme.colorScheme.primary, ModelCardShape)
                } else {
                    Modifier
                },
            )
            .clickable(
                enabled = enabled,
                onClick = if (selectionMode) onToggleChecked else onSetCurrent,
            )
            .padding(
                start = 14.dp,
                top = 12.dp,
                end = if (selectionMode) 14.dp else 6.dp,
                bottom = 12.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModelAvatar(
            modelId = model.modelId,
            sourceType = sourceType,
            displayName = model.displayName,
            size = 38.dp,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = displayTitle,
                style = MiuixTheme.textStyles.headline1,
                fontWeight = FontWeight.SemiBold,
                color = if (isSelected && !selectionMode) {
                    MiuixTheme.colorScheme.primary
                } else {
                    MiuixTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (model.modelId.isNotBlank() && displayTitle != model.modelId) {
                Text(
                    text = model.modelId,
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) {
                protocolBadge?.let { badge ->
                    TagChip(text = badge, tone = TagChipTone.Normal)
                }
                TagChip(text = contextTag, tone = TagChipTone.Info)
                if (model.supportsReasoning) {
                    TagChip(
                        text = stringResource(R.string.page_support_thinking_5b9e4c),
                        tone = TagChipTone.Success,
                    )
                }
                if (isSelected) {
                    TagChip(
                        text = stringResource(R.string.ui_current_25e74d),
                        tone = TagChipTone.Emphasized,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(6.dp))
        if (selectionMode) {
            Checkbox(
                state = if (checked) ToggleableState.On else ToggleableState.Off,
                onClick = onToggleChecked,
                enabled = enabled,
            )
        } else {
            val actionEnabled = enabled && !isAnyDragging
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onEdit,
                    enabled = actionEnabled,
                    minWidth = 36.dp,
                    minHeight = 36.dp,
                ) {
                    Icon(
                        painter = editPainter,
                        contentDescription = stringResource(R.string.ui_edit_model_parameters_ba4864),
                        modifier = Modifier.size(20.dp),
                        tint = if (actionEnabled) {
                            MiuixTheme.colorScheme.onSurfaceVariantActions
                        } else {
                            MiuixTheme.colorScheme.disabledOnSecondaryVariant
                        },
                    )
                }
                IconButton(
                    onClick = onDelete,
                    enabled = actionEnabled,
                    minWidth = 36.dp,
                    minHeight = 36.dp,
                ) {
                    Icon(
                        painter = deletePainter,
                        contentDescription = stringResource(R.string.ui_delete_model_cf24da),
                        modifier = Modifier.size(20.dp),
                        tint = if (actionEnabled) {
                            MiuixTheme.colorScheme.error
                        } else {
                            MiuixTheme.colorScheme.disabledOnSecondaryVariant
                        },
                    )
                }
            }
        }
    }
}
