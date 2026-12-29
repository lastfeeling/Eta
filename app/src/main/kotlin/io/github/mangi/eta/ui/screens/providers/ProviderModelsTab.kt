@file:android.annotation.SuppressLint("LocalContextGetResourceValueCall")

package io.github.mangi.eta.ui.screens.providers

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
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
import io.github.mangi.eta.data.repository.catalog.RemoteModelFetcher
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.ui.components.DialogActions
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
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbar
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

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

// 顶部固定占位项：actions (0)、model_search (1)、models_title (2)，首个模型项索引恒为 3。
private const val MODELS_FIRST_ITEM_INDEX = 3
private val ModelCardShape = RoundedCornerShape(16.dp)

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
    val fetchScope = rememberCoroutineScope()
    val selectedModelId by RuntimeConfigRepository.selectedModelIdFlow().collectAsStateWithLifecycle(initialValue = null)
    var isFetching by remember { mutableStateOf(false) }
    var isMutatingModel by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var selectionMode by remember(provider.id) { mutableStateOf(false) }
    // 退出多选时不清空已选集合：编辑栏和删除按钮还在退场动画里，清空会让数量闪成 0。
    // 下次进入多选时会重置为空集合，旧选择不会带进新一轮。
    var selectedModelIds by remember(provider.id) { mutableStateOf(setOf<String>()) }
    var showBatchDeleteDialog by remember { mutableStateOf(false) }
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
        fetchScope.launch {
            isFetching = true
            message = null
            try {
                val catalog = RemoteModelFetcher.fetchCatalog(provider).getOrElse { throwable ->
                    message = context.getString(
                        R.string.provider_error,
                        throwable.message ?: throwable.javaClass.simpleName,
                    )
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
                val candidates = ModelRepository.newRemoteModels(provider.id, catalog.models)
                if (candidates.isNotEmpty()) {
                    pendingImport = RemoteModelImport(catalog, candidates)
                    return@launch
                }
                val sync = ModelRepository.syncRemoteCatalog(catalog, emptySet())
                if (sync.applied) {
                    RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                }
                message = if (sync.applied) {
                    context.getString(R.string.provider_models_up_to_date)
                } else {
                    context.getString(R.string.page_the_remote_end_did_not_return_a_usable_conversation__781487)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (throwable: Throwable) {
                message = context.getString(
                    R.string.provider_error,
                    throwable.message ?: context.getString(R.string.provider_sync_failed),
                )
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

    val providerProtocol = provider.effectiveProtocol()
    val allowProtocolOverride = provider.supportsModelProtocolOverride()
    val modelListTitle = if (normalizedModelSearchQuery.isBlank()) {
        stringResource(R.string.provider_model_list_count, provider.models.size)
    } else {
        stringResource(
            R.string.provider_model_list_matches,
            displayedModels.size,
            provider.models.size,
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .captureGlassBackdrop(if (selectionMode) tabBackdrop else null)
                .scrollEndHaptic()
                .overScrollVertical(onOffsetChanged = onOverscrollChanged)
                .then(if (nestedScrollConnection != null) Modifier.nestedScroll(nestedScrollConnection) else Modifier),
            contentPadding = PaddingValues(
                start = contentSidePadding,
                top = contentTopPadding,
                end = contentSidePadding,
            ),
            overscrollEffect = null,
        ) {
            item(key = "actions", contentType = "section") {
                AnimatedVisibility(
                    visible = !selectionMode,
                    enter = expandVertically(selectionMotion(), expandFrom = Alignment.Top) +
                        fadeIn(selectionFade(delayMillis = SelectionMotionMillis / 3)),
                    exit = shrinkVertically(selectionMotion(), shrinkTowards = Alignment.Top) +
                        fadeOut(selectionFade()),
                ) {
                    ProviderSection(title = stringResource(R.string.ui_model_management_183414)) {
                        val pullTitle = stringResource(
                            if (isFetching) R.string.page_retrieving_a880c9 else R.string.page_automatically_pull_from_remote_f883d0,
                        )
                        val pullSummary = stringResource(R.string.provider_models_endpoint_summary, provider.baseUrl)
                        val customTitle = stringResource(R.string.ui_add_custom_model_a5ddc0)
                        val customSummary = stringResource(R.string.ui_manually_fill_in_the_display_name_and_model_id_077a7b)
                        ArrowPreference(
                            title = pullTitle,
                            summary = pullSummary,
                            enabled = !isFetching,
                            onClick = onPullRemoteModels,
                        )
                        ArrowPreference(
                            title = customTitle,
                            summary = customSummary,
                            enabled = !isFetching,
                            onClick = onOpenAddCustomModel,
                        )
                        val failPrefix = stringResource(R.string.page_fail_3e3c80)
                        message?.let {
                            Text(
                                text = it,
                                style = MiuixTheme.textStyles.footnote2,
                                color = if (it.startsWith(failPrefix)) StatusError else StatusSuccess,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                    }
                }
            }

            item(key = "model_search", contentType = "search") {
                InputField(
                    query = modelSearchQuery,
                    onQueryChange = { modelSearchQuery = it },
                    onSearch = {},
                    expanded = false,
                    onExpandedChange = {},
                    label = stringResource(R.string.ui_search_model_df5586),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(top = 4.dp, bottom = 8.dp),
                )
            }

            if (provider.models.isEmpty() || displayedModels.isEmpty()) {
                item(key = "models_empty", contentType = "empty") {
                    ProviderSection(
                        title = modelListTitle,
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(
                                    if (provider.models.isEmpty()) {
                                        R.string.page_there_is_no_model_yet_please_pull_it_from_the_remote_ced865
                                    } else {
                                        R.string.page_no_matching_model_found_ae7e96
                                    },
                                ),
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            } else {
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
                                .padding(end = 20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SmallTitle(
                                text = selectedTitle,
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
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SmallTitle(
                                    text = modelListTitle,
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
                            if (canDragReorder) {
                                Text(
                                    text = stringResource(R.string.provider_i18n_drag_to_reorder_hint),
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier
                                        .padding(horizontal = 24.dp)
                                        .padding(bottom = 4.dp),
                                )
                            }
                        }
                    }
                }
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
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .longPressReorderItem(
                                state = reorderState,
                                key = modelKey,
                                enabled = canDragReorder,
                                dragShape = ModelCardShape,
                            ),
                    ) {
                        ModelCard(
                            model = model,
                            protocolBadge = model.effectiveApiProtocolOverride
                                ?.takeIf { allowProtocolOverride && it != providerProtocol }
                                ?.shortLabel,
                            enabled = !isFetching && !isMutatingModel,
                            isSelected = model.id == selectedModelId,
                            selectionMode = selectionMode,
                            checked = model.id in selectedModelIds,
                            isAnyDragging = reorderState.isDragging,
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
                                            failure.message ?: context.getString(R.string.state_ui_model_switching_failed_please_try_again_later_4af439),
                                        )
                                    } catch (_: Exception) {
                                        message = context.getString(
                                            R.string.provider_error,
                                            context.getString(R.string.state_ui_model_switching_failed_please_try_again_later_4af439),
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
                item(key = "models_section_gap", contentType = "spacer") {
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }

            item(key = "bottom_spacer", contentType = "spacer") {
                // 多选操作栏悬浮在底部时，预留高度避免遮挡最后一个列表项；其余情况与大圆角屏幕下沿保持间距
                Spacer(
                    modifier = Modifier
                        .height(if (selectionMode) 88.dp else 24.dp)
                        .navigationBarsPadding(),
                )
            }
        }

        AnimatedVisibility(
            visible = selectionMode,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(selectionMotion()) { it } + fadeIn(selectionFade()),
            exit = slideOutVertically(selectionMotion()) { it } + fadeOut(selectionFade()),
        ) {
            ModelDeleteBar(
                selectedCount = selectedModelIds.size,
                enabled = !isFetching,
                backdrop = tabBackdrop,
                onCancel = { selectionMode = false },
                onDelete = { showBatchDeleteDialog = true },
            )
        }
    }

    val batchConfirmText = stringResource(if (isMutatingModel) R.string.page_deleting_6f941d else R.string.page_delete_3755f5)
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
        show = showBatchDeleteDialog,
        backdrop = overlayBackdrop,
        title = stringResource(R.string.ui_delete_model_cf24da),
        summary = batchSummary,
        onDismissRequest = { if (!isMutatingModel) showBatchDeleteDialog = false },
    ) {
        DialogActions(
            confirmText = batchConfirmText,
            cancelEnabled = !isMutatingModel,
            confirmEnabled = !isMutatingModel,
            destructive = true,
            onCancel = { showBatchDeleteDialog = false },
            onConfirm = onConfirmBatchDelete,
        )
    }

    RemoteModelImportSheet(
        pending = pendingImport,
        onDismissRequest = { pendingImport = null },
        onConfirm = { pending, adopted ->
            pendingImport = null
            scope.launch {
                isMutatingModel = true
                try {
                    val sync = ModelRepository.syncRemoteCatalog(pending.catalog, adopted)
                    if (sync.applied) {
                        RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                    }
                    message = when {
                        !sync.applied -> context.getString(R.string.page_the_remote_end_did_not_return_a_usable_conversation__781487)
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
                    stringResource(R.string.page_delete_3755f5)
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
    protocolBadge: String?,
    enabled: Boolean,
    isSelected: Boolean,
    selectionMode: Boolean,
    checked: Boolean,
    isAnyDragging: Boolean,
    onToggleChecked: () -> Unit,
    onEdit: () -> Unit,
    onSetCurrent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val showPrimaryBorder = (isSelected && !selectionMode) || (selectionMode && checked)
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
                start = 16.dp,
                top = 12.dp,
                end = if (selectionMode) 16.dp else 8.dp,
                bottom = 12.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = model.displayName,
                fontSize = MiuixTheme.textStyles.headline1.fontSize,
                fontWeight = FontWeight.Medium,
                color = if (isSelected && !selectionMode) {
                    MiuixTheme.colorScheme.primary
                } else {
                    MiuixTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = model.modelId,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(top = 6.dp),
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
        Spacer(modifier = Modifier.width(8.dp))
        if (selectionMode) {
            Checkbox(
                state = if (checked) ToggleableState.On else ToggleableState.Off,
                onClick = onToggleChecked,
                enabled = enabled,
            )
        } else {
            IconButton(onClick = onEdit, enabled = enabled && !isAnyDragging) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Tune),
                    contentDescription = stringResource(R.string.ui_edit_model_parameters_ba4864),
                    modifier = Modifier.size(22.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                )
            }
        }
    }
}
