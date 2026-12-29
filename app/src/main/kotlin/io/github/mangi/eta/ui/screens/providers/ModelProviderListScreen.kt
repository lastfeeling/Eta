package io.github.mangi.eta.ui.screens.providers

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.auth.ProviderAccountSummary
import io.github.mangi.eta.data.model.ProviderAuthModes
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.model.withEnabled
import io.github.mangi.eta.data.provider.BuiltinProviders
import io.github.mangi.eta.data.provider.effectiveProtocol
import io.github.mangi.eta.data.repository.ProviderAddTemplate
import io.github.mangi.eta.data.repository.ProviderCredentialRepository
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.ListEmptyState
import io.github.mangi.eta.ui.components.ScaffoldPage
import io.github.mangi.eta.ui.components.TopBarActionButton
import io.github.mangi.eta.ui.components.TopLayer
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.components.rememberSymbolVector
import io.github.mangi.eta.ui.navigation.AppRoute
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDropdownPopup
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Prohibit
import top.yukonga.miuix.kmp.icon.symbol.Router
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.SearchBoxClear
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

// index 0 固定为常驻 search_bar，因此提供商卡片首项索引恒为 1。
private const val REORDER_FIRST_ITEM_INDEX = 1
private val ProviderCardShape = RoundedCornerShape(20.dp)

private fun providerRowKey(id: String): String = "provider:$id"

private data class ProviderCardMenuState(
    val provider: ProviderSetting,
    val anchorBounds: Rect,
)

@Composable
internal fun ModelProviderListScreen(
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    val initialProviders = remember { ProviderRepository.cachedProviders() }
    val initialSelectedProviderId = remember { RuntimeConfigRepository.cachedSelectedProviderId() }
    val providers by ProviderRepository.providersFlow()
        .collectAsStateWithLifecycle(initialValue = initialProviders)
    val selectedProviderId by RuntimeConfigRepository.selectedProviderIdFlow()
        .collectAsStateWithLifecycle(initialValue = initialSelectedProviderId)

    var searchQuery by remember { mutableStateOf("") }
    var orderedProviders by remember { mutableStateOf(initialProviders) }
    var pendingPersistedOrder by remember { mutableStateOf<List<String>?>(null) }
    var showAddSheet by remember { mutableStateOf(false) }
    var pendingCreatedNavigation by remember { mutableStateOf<Deferred<String>?>(null) }
    var accountSummaries by remember { mutableStateOf<Map<String, ProviderAccountSummary>>(emptyMap()) }
    var activeCardMenu by remember { mutableStateOf<ProviderCardMenuState?>(null) }
    var retainedCardMenu by remember { mutableStateOf<ProviderCardMenuState?>(null) }
    if (activeCardMenu != null) retainedCardMenu = activeCardMenu
    LaunchedEffect(activeCardMenu) {
        if (activeCardMenu == null && retainedCardMenu != null) {
            delay(420L)
            if (activeCardMenu == null) retainedCardMenu = null
        }
    }
    var providerToDelete by remember { mutableStateOf<ProviderSetting?>(null) }
    var retainedProviderToDelete by remember { mutableStateOf<ProviderSetting?>(null) }
    if (providerToDelete != null) retainedProviderToDelete = providerToDelete

    val isSearching = searchQuery.isNotBlank()

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            if (ProviderRepository.cachedProviders().isEmpty()) {
                RuntimeConfigRepository.ensureDefaults(EtaApp.serviceInstance)
            }
        }
    }

    val oauthBindings = remember(providers) {
        providers.filter { ProviderAuthModes.isOAuth(it.authMode) }.map { it.id to it.authMode }
    }
    LaunchedEffect(oauthBindings) {
        accountSummaries = if (oauthBindings.isEmpty()) {
            emptyMap()
        } else {
            withContext(Dispatchers.IO) {
                buildMap {
                    oauthBindings.forEach { (id, authMode) ->
                        runCatching { ProviderCredentialRepository.account(id, authMode) }
                            .getOrNull()
                            ?.let { put(id, it) }
                    }
                }
            }
        }
    }

    val persistOrder: (List<ProviderSetting>) -> Unit = { next ->
        val ids = next.map(ProviderSetting::id)
        pendingPersistedOrder = ids
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { ProviderRepository.reorderProviders(ids) }
            }
            if (result.isFailure && pendingPersistedOrder == ids) {
                pendingPersistedOrder = null
            }
        }
    }

    val providerKeyOf = remember { { provider: ProviderSetting -> providerRowKey(provider.id) } }
    val reorderState = rememberLongPressReorderState(
        listState = listState,
        items = orderedProviders,
        keyOf = providerKeyOf,
        firstItemIndex = REORDER_FIRST_ITEM_INDEX,
        onMove = { from, to ->
            orderedProviders = moveListItem(orderedProviders, from, to)
        },
        onDragEnd = {
            persistOrder(orderedProviders)
        },
    )

    // 拖拽期间保持本地顺序；松手后等待 Room 落库回流，避免出现回弹闪烁。
    LaunchedEffect(providers, reorderState.isDragging) {
        if (reorderState.isDragging) return@LaunchedEffect
        val pendingIds = pendingPersistedOrder
        if (pendingIds != null) {
            val currentIds = providers.map(ProviderSetting::id)
            if (currentIds == pendingIds || currentIds.toSet() != pendingIds.toSet()) {
                pendingPersistedOrder = null
                orderedProviders = providers
            } else {
                val byId = providers.associateBy(ProviderSetting::id)
                orderedProviders = pendingIds.mapNotNull(byId::get)
            }
        } else {
            orderedProviders = providers
        }
    }

    val displayNames = remember(orderedProviders, configuration) {
        orderedProviders.associate { provider ->
            val nameRes = BuiltinProviders.defaultNameRes(provider.id, provider.name)
            provider.id to (if (nameRes != null) context.getString(nameRes) else provider.name)
        }
    }
    val filteredProviders = remember(orderedProviders, searchQuery, displayNames) {
        val query = searchQuery.trim()
        if (query.isEmpty()) {
            orderedProviders
        } else {
            orderedProviders.filter { provider ->
                val localizedName = displayNames[provider.id] ?: provider.name
                val protocol = provider.effectiveProtocol()
                provider.name.contains(query, ignoreCase = true) ||
                    localizedName.contains(query, ignoreCase = true) ||
                    provider.baseUrl.contains(query, ignoreCase = true) ||
                    protocol.displayName.contains(query, ignoreCase = true) ||
                    protocol.listLabel.contains(query, ignoreCase = true) ||
                    protocol.shortLabel.contains(query, ignoreCase = true)
            }
        }
    }

    val activeDeleteTarget = providerToDelete ?: retainedProviderToDelete
    val activeDeleteName = activeDeleteTarget?.let { target ->
        displayNames[target.id] ?: target.name
    }.orEmpty()
    val onConfirmDelete: () -> Unit = {
        val target = activeDeleteTarget
        providerToDelete = null
        if (target != null) {
            scope.launch(Dispatchers.IO) {
                ProviderRepository.deleteProvider(target.id)
                RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
            }
        }
    }
    val onSelectProvider: (ProviderSetting) -> Unit = { provider ->
        scope.launch(Dispatchers.IO) {
            RuntimeConfigRepository.setSelectedProviderId(provider.id)
            RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
        }
    }
    val onToggleProviderEnabled: (ProviderSetting) -> Unit = { provider ->
        scope.launch(Dispatchers.IO) {
            runCatching {
                ProviderRepository.updateProvider(provider.withEnabled(!provider.isEnabled))
                RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
            }
        }
    }

    val customDefaultName = stringResource(R.string.provider_i18n_add_custom_default_name)
    val onCreateFromTemplate: (ProviderAddTemplate) -> Unit = { template ->
        if (pendingCreatedNavigation == null) {
            searchQuery = ""
            pendingCreatedNavigation = scope.async(Dispatchers.IO) {
                val defaultName = if (template == ProviderAddTemplate.CUSTOM_API_KEY) customDefaultName else null
                val added = ProviderRepository.createFromTemplate(template, defaultName)
                if (added.isEnabled) {
                    RuntimeConfigRepository.setSelectedProviderId(added.id)
                }
                RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                added.id
            }
            showAddSheet = false
        }
    }
    val onAddSheetDismissFinished: () -> Unit = {
        val job = pendingCreatedNavigation
        if (!showAddSheet && job != null) {
            pendingCreatedNavigation = null
            scope.launch {
                runCatching { job.await() }.onSuccess { createdId ->
                    onNavigate(AppRoute.ModelProviderDetail(createdId))
                }
            }
        }
    }

    val morePainter = rememberSymbolPainter(MiuixIcons.Symbol.More)
    val searchPainter = rememberSymbolPainter(MiuixIcons.Symbol.Search)
    val clearPainter = rememberSymbolPainter(MiuixIcons.Symbol.SearchBoxClear)
    val clearDescription = stringResource(R.string.page_clear_84fcd7)

    ScaffoldPage(
        title = stringResource(R.string.ui_model_provider_e8c7f5),
        onBack = onBack,
        listState = listState,
        actions = {
            TopBarActionButton(
                icon = MiuixIcons.Symbol.Add,
                contentDescription = stringResource(R.string.provider_i18n_add_provider_title),
                onClick = { showAddSheet = true },
            )
        },
        overlay = {
            val overlayBackdrop = currentGlassOverlayBackdrop()

            val menuState = activeCardMenu ?: retainedCardMenu
            if (menuState != null && menuState.anchorBounds != Rect.Zero) {
                val menuProvider = orderedProviders.firstOrNull { it.id == menuState.provider.id } ?: menuState.provider
                val menuIsSelected = menuProvider.id == selectedProviderId
                TopLayer {
                    GlassDropdownPopup(
                        show = activeCardMenu != null,
                        onDismissRequest = { activeCardMenu = null },
                        anchorBounds = menuState.anchorBounds,
                        backdrop = overlayBackdrop,
                    ) {
                        if (menuProvider.isEnabled && !menuIsSelected) {
                            GlassPopupItem(
                                text = stringResource(R.string.provider_i18n_action_set_active),
                                icon = rememberSymbolVector(MiuixIcons.Symbol.Ok),
                                onClick = {
                                    activeCardMenu = null
                                    onSelectProvider(menuProvider)
                                },
                            )
                        }
                        GlassPopupItem(
                            text = stringResource(
                                if (menuProvider.isEnabled) {
                                    R.string.provider_i18n_action_disable
                                } else {
                                    R.string.provider_i18n_action_enable
                                },
                            ),
                            icon = rememberSymbolVector(
                                if (menuProvider.isEnabled) {
                                    MiuixIcons.Symbol.Prohibit
                                } else {
                                    MiuixIcons.Symbol.Ok
                                },
                            ),
                            onClick = {
                                activeCardMenu = null
                                onToggleProviderEnabled(menuProvider)
                            },
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(
                                horizontal = GlassPopupDefaults.DividerPaddingHorizontal,
                                vertical = GlassPopupDefaults.DividerPaddingVertical,
                            ),
                            thickness = GlassPopupDefaults.DividerThickness,
                        )
                        GlassPopupItem(
                            text = stringResource(R.string.page_delete_3755f5),
                            icon = rememberSymbolVector(MiuixIcons.Symbol.Delete),
                            contentColor = MiuixTheme.colorScheme.error,
                            onClick = {
                                activeCardMenu = null
                                providerToDelete = menuProvider
                            },
                        )
                    }
                }
            }

            AddProviderSheet(
                show = showAddSheet,
                onDismissRequest = { showAddSheet = false },
                onDismissFinished = onAddSheetDismissFinished,
                onSelectTemplate = onCreateFromTemplate,
            )

            GlassDialog(
                show = providerToDelete != null,
                backdrop = overlayBackdrop,
                title = stringResource(R.string.ui_remove_provider_9f848f),
                summary = stringResource(R.string.provider_delete_summary, activeDeleteName),
                onDismissRequest = { providerToDelete = null },
                onDismissFinished = { if (providerToDelete == null) retainedProviderToDelete = null },
            ) {
                DialogActions(
                    confirmText = stringResource(R.string.ui_delete_3755f5),
                    destructive = true,
                    onCancel = { providerToDelete = null },
                    onConfirm = onConfirmDelete,
                )
            }
        },
    ) {
        item(key = "search_bar", contentType = "search") {
            InputField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                onSearch = {
                    keyboard?.hide()
                    focusManager.clearFocus()
                },
                expanded = false,
                onExpandedChange = {},
                label = stringResource(R.string.catalog_i18n_search_providers),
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
                        visible = searchQuery.isNotEmpty(),
                        enter = fadeIn() + scaleIn(initialScale = 0.8f),
                        exit = fadeOut() + scaleOut(targetScale = 0.8f),
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .size(28.dp)
                                .clip(CircleShape)
                                .semantics { contentDescription = clearDescription }
                                .clickable(role = Role.Button) { searchQuery = "" },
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
                    .padding(top = 6.dp, bottom = 8.dp),
            )
        }

        if (filteredProviders.isEmpty()) {
            item(key = "list_empty", contentType = "empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .clip(ProviderCardShape)
                        .background(MiuixTheme.colorScheme.surfaceContainer),
                ) {
                    ListEmptyState(
                        title = stringResource(
                            if (orderedProviders.isEmpty()) R.string.provider_empty else R.string.provider_no_matches,
                        ),
                        summary = stringResource(R.string.provider_i18n_empty_hint),
                        icon = if (orderedProviders.isEmpty()) MiuixIcons.Symbol.Router else MiuixIcons.Symbol.Search,
                        action = {
                            TextButton(
                                text = stringResource(R.string.provider_i18n_add_provider_title),
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                onClick = { showAddSheet = true },
                            )
                        },
                    )
                }
            }
            return@ScaffoldPage
        }

        items(
            items = filteredProviders,
            key = { providerRowKey(it.id) },
            contentType = { "provider" },
        ) { provider ->
            val rowKey = providerRowKey(provider.id)
            val isDraggingOrSettling = reorderState.isItemDraggingOrSettling(rowKey)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(if (isDraggingOrSettling) 1f else 0f)
                    .animateItem(
                        fadeInSpec = null,
                        fadeOutSpec = null,
                        placementSpec = if (isDraggingOrSettling) {
                            null
                        } else {
                            spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            )
                        },
                    )
                    .padding(horizontal = 16.dp, vertical = 5.dp)
                    .longPressReorderItem(
                        state = reorderState,
                        key = rowKey,
                        enabled = !isSearching && orderedProviders.size > 1,
                        dragShape = ProviderCardShape,
                    ),
            ) {
                ProviderCard(
                    provider = provider,
                    displayName = displayNames[provider.id] ?: provider.name,
                    accountSummary = accountSummaries[provider.id],
                    isSelected = provider.id == selectedProviderId,
                    interactionEnabled = !reorderState.isDragging,
                    morePainter = morePainter,
                    onOpen = { onNavigate(AppRoute.ModelProviderDetail(provider.id)) },
                    onOpenMenu = { anchorBounds ->
                        if (anchorBounds != Rect.Zero) {
                            activeCardMenu = ProviderCardMenuState(
                                provider = provider,
                                anchorBounds = anchorBounds,
                            )
                        }
                    },
                )
            }
        }

        if (!isSearching && orderedProviders.size > 1) {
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderCard(
    provider: ProviderSetting,
    displayName: String,
    accountSummary: ProviderAccountSummary?,
    isSelected: Boolean,
    interactionEnabled: Boolean,
    morePainter: Painter,
    onOpen: () -> Unit,
    onOpenMenu: (Rect) -> Unit,
) {
    val isSubscription = ProviderAuthModes.isOAuth(provider.authMode)
    val modeLabel = when (provider.authMode) {
        ProviderAuthModes.OPENAI_CHATGPT -> stringResource(R.string.provider_i18n_type_subscription, "ChatGPT")
        ProviderAuthModes.XAI_GROK -> stringResource(R.string.provider_i18n_type_subscription, "Grok")
        else -> provider.effectiveProtocol().listLabel
    }
    val secondaryLine = if (isSubscription) {
        val signedInIdentity = accountSummary
            ?.takeUnless { it.needsReauthentication }
            ?.let { it.email ?: it.displayName }
        signedInIdentity ?: stringResource(R.string.provider_i18n_subscription_not_signed_in)
    } else {
        provider.baseUrl.ifBlank { stringResource(R.string.provider_i18n_base_url_unset) }
    }
    val containerColor = if (provider.isEnabled) {
        MiuixTheme.colorScheme.surfaceContainer
    } else {
        MiuixTheme.colorScheme.errorContainer.copy(alpha = 0.24f)
    }
    var moreButtonBounds by remember { mutableStateOf(Rect.Zero) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ProviderCardShape)
            .background(containerColor)
            .then(
                if (isSelected && provider.isEnabled) {
                    Modifier.border(
                        width = 1.dp,
                        color = MiuixTheme.colorScheme.primary.copy(alpha = 0.5f),
                        shape = ProviderCardShape,
                    )
                } else {
                    Modifier
                },
            )
            .clickable(
                enabled = interactionEnabled,
                role = Role.Button,
                onClick = onOpen,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 14.dp, end = 6.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProviderAvatar(
                provider = provider,
                size = 40.dp,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = displayName,
                    style = MiuixTheme.textStyles.headline1,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = secondaryLine,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TagChip(
                        text = stringResource(
                            if (provider.isEnabled) {
                                R.string.provider_i18n_status_enabled
                            } else {
                                R.string.provider_i18n_status_disabled
                            },
                        ),
                        tone = if (provider.isEnabled) TagChipTone.Success else TagChipTone.Warning,
                    )
                    TagChip(
                        text = pluralStringResource(
                            R.plurals.provider_models_count,
                            provider.models.size,
                            provider.models.size,
                        ),
                        tone = TagChipTone.Info,
                    )
                    TagChip(
                        text = modeLabel,
                        tone = TagChipTone.Normal,
                    )
                    if (isSelected) {
                        TagChip(
                            text = stringResource(R.string.ui_current_25e74d),
                            tone = TagChipTone.Emphasized,
                        )
                    }
                }
            }
            IconButton(
                onClick = { onOpenMenu(moreButtonBounds) },
                enabled = interactionEnabled,
                modifier = Modifier.onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        moreButtonBounds = coords.boundsInWindow()
                    }
                },
            ) {
                Icon(
                    painter = morePainter,
                    contentDescription = stringResource(R.string.provider_i18n_action_more),
                    modifier = Modifier.size(20.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                )
            }
        }
    }
}
