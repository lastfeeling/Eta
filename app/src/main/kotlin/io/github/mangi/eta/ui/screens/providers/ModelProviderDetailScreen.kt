@file:android.annotation.SuppressLint("LocalContextGetResourceValueCall")

package io.github.mangi.eta.ui.screens.providers

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.model.AnthropicProviderSetting
import io.github.mangi.eta.data.model.CustomProviderSetting
import io.github.mangi.eta.data.model.GeminiEndpointMode
import io.github.mangi.eta.data.model.GeminiProviderSetting
import io.github.mangi.eta.data.model.OpenAiEndpointMode
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.model.withId
import io.github.mangi.eta.data.model.withModels
import io.github.mangi.eta.data.provider.BuiltinProviders
import io.github.mangi.eta.data.provider.OfficialModelCatalog
import io.github.mangi.eta.data.repository.ProviderAddTemplate
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.data.repository.catalog.RemoteModelFetcher
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.PageScaffold
import io.github.mangi.eta.ui.components.ScaffoldPage
import io.github.mangi.eta.ui.components.StatusError
import io.github.mangi.eta.ui.components.StatusSuccess
import io.github.mangi.eta.ui.components.captureGlassBackdrop
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.components.rememberDraftTextFieldState
import io.github.mangi.eta.ui.components.rememberGlassBackdrop
import io.github.mangi.eta.ui.layout.horizontalCutoutPadding
import io.github.mangi.eta.ui.navigation.AppRoute
import io.github.mangi.eta.ui.navigation.NewProviderType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbar
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbarDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.utils.springAnimateToPage

private data class ActionFeedback(
    val message: String,
    val isError: Boolean = false,
    val isInProgress: Boolean = false,
)

@Composable
internal fun ModelProviderDetailScreen(
    providerId: String? = null,
    newType: NewProviderType? = null,
    onNavigate: (AppRoute) -> Unit = {},
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val initialProviders = remember { ProviderRepository.cachedProviders() }
    val providers by ProviderRepository.providersFlow().collectAsStateWithLifecycle(initialValue = initialProviders)
    var createdId by remember { mutableStateOf<String?>(null) }
    val effectiveId = providerId ?: createdId
    val provider = remember(providers, effectiveId) {
        effectiveId?.let { id -> providers.firstOrNull { it.id == id } }
    }
    val draft = remember(newType) {
        when (newType) {
            NewProviderType.Custom,
            NewProviderType.Anthropic -> AnthropicProviderSetting(
                id = "",
                name = "",
                baseUrl = "",
            )
            NewProviderType.OpenAiCompatible -> CustomProviderSetting(
                id = "",
                name = "",
                baseUrl = "",
                endpointMode = OpenAiEndpointMode.CHAT_COMPLETIONS,
            )
            NewProviderType.Gemini -> GeminiProviderSetting(
                id = "",
                name = "",
                endpointMode = GeminiEndpointMode.AI_STUDIO,
                baseUrl = "",
            )
            NewProviderType.ChatGptSubscription -> ProviderAddTemplate.CHATGPT_SUBSCRIPTION.createProvider(
                id = "",
                name = "ChatGPT",
            )
            NewProviderType.GrokSubscription -> ProviderAddTemplate.GROK_SUBSCRIPTION.createProvider(
                id = "",
                name = "Grok",
            )
            null -> null
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            if (ProviderRepository.cachedProviders().isEmpty()) {
                RuntimeConfigRepository.ensureDefaults(EtaApp.serviceInstance)
            }
        }
    }

    if (provider == null && draft == null) {
        ScaffoldPage(
            title = stringResource(R.string.route_provider_details),
            onBack = onBack,
        ) {
            item(key = "missing_provider") {
                Column(
                    modifier = Modifier.fillParentMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(R.string.ui_provider_does_not_exist_83cee6))
                    Spacer(modifier = Modifier.height(12.dp))
                    TextButton(text = stringResource(R.string.ui_return_11d024), onClick = onBack)
                }
            }
        }
        return
    }

    val initial = provider ?: draft!!
    val isNew = provider == null
    val providerDisplayName = BuiltinProviders.defaultNameRes(initial.id, initial.name)?.let { stringResource(it) } ?: initial.name
    var currentTab by remember { mutableIntStateOf(0) }
    var configDraft by rememberSaveable(
        initial.id,
        stateSaver = ProviderConfigDraftSaver,
    ) {
        mutableStateOf(
            ProviderConfigDraft.from(initial).let { base ->
                if (isNew) base else base.copy(name = providerDisplayName)
            },
        )
    }

    // 共享编辑/测试/账号状态：跨越「配置」「模型」「高级」三页不中断、可从任一页保存或触发弹窗。
    var customBodyExpanded by rememberSaveable(providerId ?: initial.id) { mutableStateOf(false) }
    var status by remember(providerId) { mutableStateOf<ActionFeedback?>(null) }
    var testStatus by remember(providerId) { mutableStateOf<ActionFeedback?>(null) }
    var latestFeedbackIsTest by remember(providerId) { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var isWorking by remember { mutableStateOf(false) }
    var isTesting by remember { mutableStateOf(false) }
    var creationCommitted by remember(initial.id) { mutableStateOf(false) }
    var pendingAutoLogin by remember { mutableStateOf(false) }
    var loginInProgress by rememberSaveable(initial.id) { mutableStateOf(false) }
    var pendingInterruption by remember(initial.id) { mutableStateOf(loginInProgress) }
    val loginStore = remember(initial.id, scope) { ProviderLoginStore(initial.id, scope) }
    val loginState by loginStore.state.collectAsStateWithLifecycle()
    var browserError by remember(loginState.prompt) { mutableStateOf<String?>(null) }
    val isBusy = isWorking || isTesting || loginState.isBusy
    val hasBuiltInPreset = remember(initial.id) { BuiltinProviders.providerById(initial.id) != null }
    val saveText = stringResource(
        when {
            isWorking -> R.string.page_saving_d70d42
            creationCommitted -> R.string.page_created_62cfc5
            isNew -> R.string.page_create_fcbd09
            else -> R.string.page_save_configuration_817af1
        },
    )
    val activeConfigFeedback = if (latestFeedbackIsTest) testStatus ?: status else status ?: testStatus
    val openBrowser: () -> Unit = {
        loginState.prompt?.let { browserError = openProviderAccountLink(context, it.authorizationUrl) }
    }
    DisposableEffect(loginStore) {
        onDispose { loginStore.close() }
    }
    LaunchedEffect(loginStore, configDraft.authMode, initial.authMode) {
        loginStore.load(configDraft.authMode, interrupted = pendingInterruption)
        pendingInterruption = false
    }
    LaunchedEffect(loginStore, isNew, pendingAutoLogin) {
        if (!isNew && initial.id.isNotBlank() && pendingAutoLogin) {
            pendingAutoLogin = false
            loginStore.login(configDraft.toProvider(initial))
        }
    }
    LaunchedEffect(loginState.phase) {
        loginInProgress = loginState.phase == ProviderLoginPhase.Saving || loginState.phase == ProviderLoginPhase.Authorizing
    }
    LaunchedEffect(loginState.prompt) {
        val prompt = loginState.prompt
        if (prompt != null && prompt.userCode == null) openBrowser()
    }

    val onTestConnection: () -> Unit = {
        val validationError = validateProviderDraft(context, configDraft)
        latestFeedbackIsTest = true
        if (validationError != null) {
            testStatus = ActionFeedback(
                message = context.getString(R.string.provider_error, validationError),
                isError = true,
            )
        } else {
            scope.launch {
                isTesting = true
                testStatus = ActionFeedback(
                    message = context.getString(R.string.page_testing_f43705),
                    isInProgress = true,
                )
                try {
                    testStatus = testConnection(
                        context,
                        configDraft.toProvider(initial),
                    )
                } finally {
                    isTesting = false
                }
            }
        }
    }

    val onSaveOrCreate: () -> Unit = {
        val validationError = validateProviderDraft(context, configDraft)
        latestFeedbackIsTest = false
        if (validationError != null) {
            status = ActionFeedback(
                message = context.getString(R.string.provider_error, validationError),
                isError = true,
            )
        } else {
            scope.launch {
                isWorking = true
                val built = configDraft.toProvider(initial)
                try {
                    if (isNew) {
                        val seeded = if (built is GeminiProviderSetting && built.isVertexAi && built.models.isEmpty()) {
                            val presets = OfficialModelCatalog.modelsForProvider(built).map { model ->
                                model.copy(id = ProviderRepository.newId(), isBuiltIn = false)
                            }
                            built.withModels(presets)
                        } else {
                            built
                        }
                        val added = ProviderRepository.addProvider(
                            seeded.withId(ProviderRepository.newId()),
                        )
                        if (added.isEnabled) {
                            RuntimeConfigRepository.setSelectedProviderId(added.id)
                        }
                        RuntimeConfigRepository.syncToRemotePreferences(
                            EtaApp.serviceInstance,
                        )
                        status = ActionFeedback(
                            message = context.getString(R.string.capability_provider_created),
                        )
                        creationCommitted = true
                        createdId = added.id
                    } else {
                        ProviderRepository.updateProvider(built)
                        if (built.isEnabled) {
                            RuntimeConfigRepository.setSelectedProviderId(built.id)
                        }
                        RuntimeConfigRepository.syncToRemotePreferences(
                            EtaApp.serviceInstance,
                        )
                        status = ActionFeedback(
                            message = when {
                                !built.isEnabled -> context.getString(R.string.page_saved_provider_not_enabled_7afa54)
                                else -> context.getString(R.string.capability_provider_saved)
                            },
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (throwable: Throwable) {
                    status = ActionFeedback(
                        message = context.getString(
                            R.string.provider_error,
                            throwable.message ?: context.getString(R.string.provider_save_failed),
                        ),
                        isError = true,
                    )
                } finally {
                    isWorking = false
                }
            }
        }
    }

    val onLogin: () -> Unit = {
        val validationError = validateProviderDraft(context, configDraft)
        if (validationError != null) {
            latestFeedbackIsTest = false
            status = ActionFeedback(
                message = context.getString(R.string.provider_error, validationError),
                isError = true,
            )
        } else if (isNew) {
            scope.launch {
                isWorking = true
                try {
                    val added = ProviderRepository.addProvider(
                        configDraft.toProvider(initial).withId(ProviderRepository.newId()),
                    )
                    if (added.isEnabled) {
                        RuntimeConfigRepository.setSelectedProviderId(added.id)
                    }
                    RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                    creationCommitted = true
                    pendingAutoLogin = true
                    createdId = added.id
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (throwable: Throwable) {
                    latestFeedbackIsTest = false
                    status = ActionFeedback(
                        message = context.getString(
                            R.string.provider_error,
                            throwable.message ?: context.getString(R.string.provider_save_failed),
                        ),
                        isError = true,
                    )
                } finally {
                    isWorking = false
                }
            }
        } else {
            loginStore.login(configDraft.toProvider(initial))
        }
    }

    val deleteConfirmText = stringResource(if (isWorking) R.string.page_deleting_6f941d else R.string.page_delete_3755f5)
    val onConfirmDelete: () -> Unit = {
        scope.launch {
            isWorking = true
            try {
                ProviderRepository.deleteProvider(initial.id)
                RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                showDeleteDialog = false
                onBack()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (throwable: Throwable) {
                latestFeedbackIsTest = false
                status = ActionFeedback(
                    message = context.getString(
                        R.string.provider_error,
                        throwable.message ?: context.getString(R.string.provider_delete_failed),
                    ),
                    isError = true,
                )
                showDeleteDialog = false
            } finally {
                isWorking = false
            }
        }
    }

    val resetConfirmText = stringResource(if (isWorking) R.string.page_resetting_616090 else R.string.page_reset_3d8134)
    val onConfirmReset: () -> Unit = {
        scope.launch {
            isWorking = true
            try {
                ProviderRepository.resetBuiltIn(initial.id)
                ProviderRepository.providerById(initial.id)?.let { reset ->
                    val resetName = BuiltinProviders.defaultNameRes(reset.id, reset.name)
                        ?.let(context::getString)
                        ?: reset.name
                    configDraft = ProviderConfigDraft.from(reset).copy(name = resetName)
                }
                RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
                latestFeedbackIsTest = false
                status = ActionFeedback(
                    message = context.getString(R.string.page_reset_a0cc65),
                )
                showResetDialog = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (throwable: Throwable) {
                latestFeedbackIsTest = false
                status = ActionFeedback(
                    message = context.getString(
                        R.string.provider_error,
                        throwable.message ?: context.getString(R.string.provider_reset_failed),
                    ),
                    isError = true,
                )
                showResetDialog = false
            } finally {
                isWorking = false
            }
        }
    }

    val title = if (isNew) stringResource(R.string.page_create_new_provider_36cab9) else providerDisplayName
    val tabs = listOf(
        RikkaPillTabItem(
            label = stringResource(R.string.page_configuration_d7d7ce),
            icon = MiuixIcons.Symbol.Tune,
        ),
        RikkaPillTabItem(
            label = stringResource(R.string.page_model_98fd0c),
            icon = MiuixIcons.Symbol.Layers,
        ),
        RikkaPillTabItem(
            label = stringResource(R.string.provider_i18n_tab_advanced),
            icon = MiuixIcons.Symbol.Settings,
        ),
    )

    val pagerState = rememberPagerState(
        initialPage = currentTab.coerceIn(0, if (isNew) 0 else tabs.lastIndex),
        pageCount = { if (isNew) 1 else tabs.size },
    )
    val currentPage by remember { derivedStateOf { pagerState.currentPage } }
    LaunchedEffect(currentPage) {
        currentTab = currentPage
    }
    val configListState = rememberLazyListState()
    val modelsListState = rememberLazyListState()
    val advancedListState = rememberLazyListState()
    val configTopBarState = rememberTopAppBarState()
    val modelsTopBarState = rememberTopAppBarState()
    val advancedTopBarState = rememberTopAppBarState()
    val configScrollBehavior = MiuixScrollBehavior(state = configTopBarState)
    val modelsScrollBehavior = MiuixScrollBehavior(state = modelsTopBarState)
    val advancedScrollBehavior = MiuixScrollBehavior(state = advancedTopBarState)
    val activeListState = when (currentPage) {
        0 -> configListState
        1 -> modelsListState
        else -> advancedListState
    }
    val scrollBehavior = when (currentPage) {
        0 -> configScrollBehavior
        1 -> modelsScrollBehavior
        else -> advancedScrollBehavior
    }
    val isContentScrolled by remember(activeListState) {
        derivedStateOf { activeListState.canScrollBackward }
    }

    PageScaffold(
        title = title,
        onBack = onBack,
        scrollBehavior = scrollBehavior,
        isContentScrolled = isContentScrolled,
        topBarBottomContent = { _ ->
            if (!isNew) {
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
            }
        },
        overlay = {
            val overlayBackdrop = currentGlassOverlayBackdrop()
            GlassDialog(
                show = showDeleteDialog,
                backdrop = overlayBackdrop,
                title = stringResource(R.string.ui_remove_provider_9f848f),
                summary = stringResource(R.string.provider_delete_summary, providerDisplayName),
                onDismissRequest = { if (!isWorking) showDeleteDialog = false },
            ) {
                DialogActions(
                    confirmText = deleteConfirmText,
                    cancelEnabled = !isWorking,
                    confirmEnabled = !isWorking,
                    destructive = true,
                    onCancel = { showDeleteDialog = false },
                    onConfirm = onConfirmDelete,
                )
            }
            GlassDialog(
                show = showResetDialog,
                backdrop = overlayBackdrop,
                title = stringResource(R.string.ui_reset_built_in_configuration_35b6ec),
                summary = stringResource(R.string.provider_reset_summary, providerDisplayName),
                onDismissRequest = { if (!isWorking) showResetDialog = false },
            ) {
                DialogActions(
                    confirmText = resetConfirmText,
                    cancelEnabled = !isWorking,
                    confirmEnabled = !isWorking,
                    destructive = true,
                    onCancel = { showResetDialog = false },
                    onConfirm = onConfirmReset,
                )
            }
        },
    ) { paddingValues, _, sidePadding ->
        val topPadding = paddingValues.calculateTopPadding()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .horizontalCutoutPadding(),
        ) {
            if (isNew) {
                ProviderConfigTab(
                    provider = initial,
                    draft = configDraft,
                    onDraftChange = { configDraft = it },
                    isNew = true,
                    isBusy = isBusy,
                    isTesting = isTesting,
                    saveText = saveText,
                    saveEnabled = !isBusy && !creationCommitted,
                    feedback = activeConfigFeedback,
                    loginState = loginState,
                    browserError = browserError,
                    scrollBehavior = configScrollBehavior,
                    contentSidePadding = sidePadding,
                    contentTopPadding = topPadding,
                    listState = configListState,
                    onOpenBrowser = openBrowser,
                    onManageUsage = {
                        browserError = openProviderAccountLink(context, "https://chatgpt.com/codex/settings/usage")
                    },
                    onLogin = onLogin,
                    onDisconnect = loginStore::disconnect,
                    onCancelLogin = loginStore::cancel,
                    onTestConnection = onTestConnection,
                    onRequestDelete = { showDeleteDialog = true },
                    onSave = onSaveOrCreate,
                )
            } else {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    userScrollEnabled = true,
                    beyondViewportPageCount = 0,
                    key = { it },
                ) { page ->
                    when (page) {
                        0 -> ProviderConfigTab(
                            provider = initial,
                            draft = configDraft,
                            onDraftChange = { configDraft = it },
                            isNew = false,
                            isBusy = isBusy,
                            isTesting = isTesting,
                            saveText = saveText,
                            saveEnabled = !isBusy && !creationCommitted,
                            feedback = activeConfigFeedback,
                            loginState = loginState,
                            browserError = browserError,
                            scrollBehavior = configScrollBehavior,
                            contentSidePadding = sidePadding,
                            contentTopPadding = topPadding,
                            listState = configListState,
                            onOpenBrowser = openBrowser,
                            onManageUsage = {
                                browserError = openProviderAccountLink(context, "https://chatgpt.com/codex/settings/usage")
                            },
                            onLogin = onLogin,
                            onDisconnect = loginStore::disconnect,
                            onCancelLogin = loginStore::cancel,
                            onTestConnection = onTestConnection,
                            onRequestDelete = { showDeleteDialog = true },
                            onSave = onSaveOrCreate,
                        )
                        1 -> ProviderModelsTab(
                            provider = initial,
                            scope = scope,
                            scrollBehavior = modelsScrollBehavior,
                            contentSidePadding = sidePadding,
                            contentTopPadding = topPadding,
                            listState = modelsListState,
                            onNavigate = onNavigate,
                        )
                        2 -> ProviderAdvancedTab(
                            draft = configDraft,
                            onDraftChange = { configDraft = it },
                            customBodyExpanded = customBodyExpanded,
                            onCustomBodyExpandedChange = { customBodyExpanded = it },
                            hasBuiltInPreset = !isNew && hasBuiltInPreset,
                            isBusy = isBusy,
                            saveText = saveText,
                            saveEnabled = !isBusy && !creationCommitted,
                            feedback = status,
                            scrollBehavior = advancedScrollBehavior,
                            contentSidePadding = sidePadding,
                            contentTopPadding = topPadding,
                            listState = advancedListState,
                            onRequestReset = { showResetDialog = true },
                            onSave = onSaveOrCreate,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderConfigTab(
    provider: ProviderSetting,
    draft: ProviderConfigDraft,
    onDraftChange: (ProviderConfigDraft) -> Unit,
    isNew: Boolean,
    isBusy: Boolean,
    isTesting: Boolean,
    saveText: String,
    saveEnabled: Boolean,
    feedback: ActionFeedback?,
    loginState: ProviderLoginState,
    browserError: String?,
    scrollBehavior: ScrollBehavior? = null,
    contentSidePadding: Dp,
    contentTopPadding: Dp = 0.dp,
    listState: LazyListState = rememberLazyListState(),
    onOpenBrowser: () -> Unit,
    onManageUsage: () -> Unit,
    onLogin: () -> Unit,
    onDisconnect: () -> Unit,
    onCancelLogin: () -> Unit,
    onTestConnection: () -> Unit,
    onRequestDelete: () -> Unit,
    onSave: () -> Unit,
) {
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val tabBackdrop = rememberGlassBackdrop()
    val scrollState = scrollBehavior?.state
    val nestedScrollConnection = scrollBehavior?.nestedScrollConnection
    val onOverscrollChanged: (Float) -> Unit = remember(scrollState) {
        { scrollState?.overscrollOffset = it }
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
                bottom = 112.dp,
            ),
            overscrollEffect = null,
        ) {
            item(key = "enable_provider") {
                ProviderSection(
                    title = null,
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    SwitchPreference(
                        title = stringResource(R.string.ui_enable_this_provider_683a76),
                        checked = draft.isEnabled,
                        enabled = !isBusy,
                        onCheckedChange = { onDraftChange(draft.copy(isEnabled = it)) },
                    )
                }
            }

            item(key = "connection") {
                ProviderConnectionFields(
                    provider = provider,
                    isNew = isNew,
                    draft = draft,
                    onDraftChange = onDraftChange,
                    loginState = loginState,
                    enabled = !isBusy,
                    browserError = browserError,
                    onOpenBrowser = onOpenBrowser,
                    onManageUsage = onManageUsage,
                    onLogin = onLogin,
                    onDisconnect = onDisconnect,
                    onCancel = onCancelLogin,
                )
            }

            if (draft.protocol.supportsHostedWebSearch) {
                item(key = "hosted_web_search") {
                    ProviderSection(title = null) {
                        SwitchPreference(
                            title = if (draft.protocol.isGemini) {
                                "Google Search"
                            } else {
                                stringResource(R.string.ui_server_side_web_search_ddb8e0)
                            },
                            summary = if (draft.protocol.isGemini) {
                                null
                            } else {
                                stringResource(R.string.ui_allows_the_model_to_call_web_searches_provided_by_th_2f752f)
                            },
                            checked = draft.hostedWebSearchEnabled,
                            enabled = !isBusy,
                            onCheckedChange = { onDraftChange(draft.copy(hostedWebSearchEnabled = it)) },
                        )
                    }
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.navigationBarsPadding())
            }
        }

        AnimatedVisibility(
            visible = !imeVisible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.85f),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                feedback?.let { ProviderFeedbackPill(feedback = it) }
                ProviderConfigFloatingToolbar(
                    saveText = saveText,
                    isNew = isNew,
                    isTesting = isTesting,
                    saveEnabled = saveEnabled,
                    actionsEnabled = !isBusy,
                    backdrop = tabBackdrop,
                    onTestConnection = onTestConnection,
                    onDelete = onRequestDelete,
                    onSave = onSave,
                )
            }
        }
    }
}

@Composable
private fun ProviderAdvancedTab(
    draft: ProviderConfigDraft,
    onDraftChange: (ProviderConfigDraft) -> Unit,
    customBodyExpanded: Boolean,
    onCustomBodyExpandedChange: (Boolean) -> Unit,
    hasBuiltInPreset: Boolean,
    isBusy: Boolean,
    saveText: String,
    saveEnabled: Boolean,
    feedback: ActionFeedback?,
    scrollBehavior: ScrollBehavior? = null,
    contentSidePadding: Dp,
    contentTopPadding: Dp = 0.dp,
    listState: LazyListState = rememberLazyListState(),
    onRequestReset: () -> Unit,
    onSave: () -> Unit,
) {
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val tabBackdrop = rememberGlassBackdrop()
    val scrollState = scrollBehavior?.state
    val nestedScrollConnection = scrollBehavior?.nestedScrollConnection
    val onOverscrollChanged: (Float) -> Unit = remember(scrollState) {
        { scrollState?.overscrollOffset = it }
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
                bottom = 112.dp,
            ),
            overscrollEffect = null,
        ) {
            providerHeadersEditor(
                headers = draft.headers,
                onHeadersChange = { onDraftChange(draft.copy(headers = it)) },
                enabled = !isBusy,
            )

            providerCustomBodyEditor(
                customBodyJson = draft.customBodyJson,
                expanded = customBodyExpanded,
                onExpandedChange = onCustomBodyExpandedChange,
                onCustomBodyJsonChange = { onDraftChange(draft.copy(customBodyJson = it)) },
                enabled = !isBusy,
            )

            item(key = "system_prompt") {
                ProviderSection(title = stringResource(R.string.ui_system_prompt_word_193981)) {
                    TextField(
                        state = rememberDraftTextFieldState(draft.systemPrompt) {
                            onDraftChange(draft.copy(systemPrompt = it))
                        },
                        enabled = !isBusy,
                        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 4),
                        label = stringResource(R.string.ui_leave_blank_to_use_the_default_mobile_agent_prompt_w_21e7c8),
                        useLabelAsPlaceholder = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    )
                }
            }

            if (hasBuiltInPreset) {
                item(key = "reset_builtin") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(top = 4.dp, bottom = 12.dp),
                    ) {
                        TextButton(
                            text = stringResource(R.string.page_reset_built_in_configuration_35b6ec),
                            enabled = !isBusy,
                            colors = ButtonDefaults.textButtonColors(
                                textColor = MiuixTheme.colorScheme.error,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = onRequestReset,
                        )
                    }
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.navigationBarsPadding())
            }
        }

        AnimatedVisibility(
            visible = !imeVisible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.85f),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                feedback?.let { ProviderFeedbackPill(feedback = it) }
                ProviderAdvancedFloatingToolbar(
                    saveText = saveText,
                    saveEnabled = saveEnabled,
                    backdrop = tabBackdrop,
                    onSave = onSave,
                )
            }
        }
    }
}

@Composable
private fun ProviderFeedbackPill(feedback: ActionFeedback) {
    val feedbackColor = when {
        feedback.isInProgress -> MiuixTheme.colorScheme.onSurfaceVariantSummary
        feedback.isError -> StatusError
        else -> StatusSuccess
    }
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
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (feedback.isInProgress) {
            InfiniteProgressIndicator(size = 12.dp)
        }
        Text(
            text = feedback.message,
            style = MiuixTheme.textStyles.footnote2,
            color = feedbackColor,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** RikkaHub 风格底部悬浮工具栏：集成连接测试、删除与保存主操作，使用 OS4 GlassFloatingToolbar。 */
@Composable
private fun ProviderConfigFloatingToolbar(
    saveText: String,
    isNew: Boolean,
    isTesting: Boolean,
    saveEnabled: Boolean,
    actionsEnabled: Boolean,
    backdrop: Backdrop?,
    onTestConnection: () -> Unit,
    onDelete: () -> Unit,
    onSave: () -> Unit,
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
    GlassFloatingToolbar(
        backdrop = backdrop,
        outSidePadding = outSidePadding,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onTestConnection,
                enabled = actionsEnabled,
                minWidth = 40.dp,
                minHeight = 40.dp,
            ) {
                if (isTesting) {
                    InfiniteProgressIndicator(size = 18.dp)
                } else {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Link),
                        contentDescription = stringResource(R.string.ui_test_connection_10b7d8),
                        modifier = Modifier.size(22.dp),
                        tint = if (actionsEnabled) {
                            MiuixTheme.colorScheme.onSurface
                        } else {
                            MiuixTheme.colorScheme.disabledOnSecondaryVariant
                        },
                    )
                }
            }
            if (!isNew) {
                IconButton(
                    onClick = onDelete,
                    enabled = actionsEnabled,
                    minWidth = 40.dp,
                    minHeight = 40.dp,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                        contentDescription = stringResource(R.string.ui_remove_provider_9f848f),
                        modifier = Modifier.size(22.dp),
                        tint = if (actionsEnabled) {
                            MiuixTheme.colorScheme.error
                        } else {
                            MiuixTheme.colorScheme.disabledOnSecondaryVariant
                        },
                    )
                }
            }
            TextButton(
                text = saveText,
                enabled = saveEnabled,
                onClick = onSave,
                cornerRadius = cornerRadius,
                minHeight = 38.dp,
                insideMargin = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

@Composable
private fun ProviderAdvancedFloatingToolbar(
    saveText: String,
    saveEnabled: Boolean,
    backdrop: Backdrop?,
    onSave: () -> Unit,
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
    GlassFloatingToolbar(
        backdrop = backdrop,
        outSidePadding = outSidePadding,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                text = saveText,
                enabled = saveEnabled,
                onClick = onSave,
                cornerRadius = cornerRadius,
                minHeight = 38.dp,
                insideMargin = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

private suspend fun testConnection(
    context: android.content.Context,
    provider: ProviderSetting,
): ActionFeedback {
    if (provider is GeminiProviderSetting && provider.isVertexAi) {
        val selectedModelId = RuntimeConfigRepository.cachedSelectedModelId()
            ?.takeIf { selected -> provider.models.any { it.id == selected && it.isEnabled } }
            ?: provider.id.takeIf(String::isNotBlank)?.let { SettingsDataStore.selectedModelIdForProvider(it) }
        return RemoteModelFetcher.testVertexConnection(provider, preferredModelId = selectedModelId)
            .map { modelId ->
                ActionFeedback(
                    message = context.getString(R.string.provider_i18n_vertex_test_ok, modelId),
                )
            }
            .getOrElse { throwable ->
                ActionFeedback(
                    message = context.getString(
                        R.string.provider_error,
                        throwable.message ?: throwable.javaClass.simpleName,
                    ),
                    isError = true,
                )
            }
    }
    return RemoteModelFetcher.fetch(provider)
        .map { models ->
            ActionFeedback(
                message = context.resources.getQuantityString(R.plurals.provider_models_fetched, models.size, models.size),
            )
        }
        .getOrElse { throwable ->
            ActionFeedback(
                message = context.getString(
                    R.string.provider_error,
                    throwable.message ?: throwable.javaClass.simpleName,
                ),
                isError = true,
            )
        }
}
