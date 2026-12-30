package io.github.mangi.eta.ui.screens.providers

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.model.provider.ProviderUrls
import io.github.mangi.eta.data.model.ApiProtocol
import io.github.mangi.eta.data.model.GeminiProviderSetting
import io.github.mangi.eta.data.model.ProviderAuthModes
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.provider.BuiltinProviders
import io.github.mangi.eta.data.provider.allowedProtocols
import io.github.mangi.eta.ui.components.GlassSpinnerPreference
import io.github.mangi.eta.ui.components.SecretVisibilityToggleButton
import io.github.mangi.eta.ui.components.SecureTextField
import io.github.mangi.eta.ui.components.rememberDraftTextFieldState
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val UrlKeyboardOptions = KeyboardOptions(
    autoCorrectEnabled = false,
    keyboardType = KeyboardType.Uri,
)

@Composable
internal fun ProviderConnectionFields(
    provider: ProviderSetting,
    isNew: Boolean,
    draft: ProviderConfigDraft,
    onDraftChange: (ProviderConfigDraft) -> Unit,
    loginState: ProviderLoginState,
    enabled: Boolean,
    browserError: String?,
    onOpenBrowser: () -> Unit,
    onManageUsage: () -> Unit,
    onLogin: () -> Unit,
    onDisconnect: () -> Unit,
    onCancel: () -> Unit,
) {
    val nameState = rememberDraftTextFieldState(draft.name) { onDraftChange(draft.copy(name = it)) }
    val baseUrlState = rememberDraftTextFieldState(draft.baseUrl) { onDraftChange(draft.copy(baseUrl = it)) }
    val apiKeyState = rememberDraftTextFieldState(draft.apiKey) { onDraftChange(draft.copy(apiKey = it)) }
    val vertexProjectState = rememberDraftTextFieldState(draft.vertexProject) { onDraftChange(draft.copy(vertexProject = it)) }
    val vertexLocationState = rememberDraftTextFieldState(draft.vertexLocation) { onDraftChange(draft.copy(vertexLocation = it)) }
    var apiKeyVisible by remember(provider.id) { mutableStateOf(false) }
    val oauth = ProviderAuthModes.isOAuth(draft.authMode)
    // 通过 RikkaHub 风格添加入口新建的提供商按创建时所选类型固定（API Key 或订阅账号），
    // 仅历史遗留的内置 OpenAI / xAI 节点保留原地的认证方式切换兼容。
    val accountMode = providerAccountAuthMode(provider).takeIf { provider.isBuiltIn }
    val protocolOptions = remember(provider.id, provider.isBuiltIn, isNew) {
        provider.allowedProtocols(isNew)
    }
    val selectedProtocolIndex = protocolOptions.indexOf(draft.protocol).coerceAtLeast(0)
    val defaultBaseUrl = remember(provider.id, draft.protocol) {
        defaultBaseUrlFor(provider, draft.protocol)
    }
    val canResetBaseUrl = defaultBaseUrl.isNotBlank() && draft.baseUrl.trim() != defaultBaseUrl
    val endpointPreview = remember(draft.protocol, draft.baseUrl, draft.vertexProject, draft.vertexLocation) {
        ProviderUrls.previewInferenceUrl(
            protocol = draft.protocol,
            baseUrl = draft.baseUrl,
            vertexProject = draft.vertexProject,
            vertexLocation = draft.vertexLocation,
        )
    }
    val nameLabel = stringResource(R.string.ui_name_1be7ae)
    val authMethodTitle = stringResource(R.string.provider_i18n_auth_method)
    val accountLoginLabel = stringResource(R.string.provider_i18n_auth_account_login)
    val resetBaseUrlDescription = stringResource(R.string.provider_i18n_reset_base_url)

    Column(modifier = Modifier.fillMaxWidth()) {
        if (oauth) {
            val brand = if (draft.authMode == ProviderAuthModes.XAI_GROK) "Grok" else "ChatGPT"
            ProviderSection(title = null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    RikkaFieldLabel(text = nameLabel)
                    TextField(
                        state = nameState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        label = nameLabel,
                        useLabelAsPlaceholder = true,
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (accountMode != null) {
                    FieldDivider()
                    GlassSpinnerPreference(
                        title = authMethodTitle,
                        items = listOf(DropdownItem(text = "API Key"), DropdownItem(text = accountLoginLabel)),
                        selectedIndex = 1,
                        enabled = enabled,
                        onSelectedIndexChange = { index ->
                            onDraftChange(draft.withAuthMode(if (index == 0) ProviderAuthModes.API_KEY else accountMode, provider))
                        },
                    )
                }
            }

            ProviderSection(title = stringResource(R.string.provider_i18n_account_title, brand)) {
                ProviderAccountControls(
                    state = loginState,
                    authMode = draft.authMode,
                    enabled = enabled,
                    browserError = browserError,
                    onOpenBrowser = onOpenBrowser,
                    onManageUsage = onManageUsage,
                    onLogin = onLogin,
                    onDisconnect = onDisconnect,
                    onCancel = onCancel,
                )
            }
        } else {
            ProviderSection(title = null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    RikkaFieldLabel(text = nameLabel)
                    TextField(
                        state = nameState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        label = nameLabel,
                        useLabelAsPlaceholder = true,
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                FieldDivider()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    RikkaFieldLabel(text = "API Key")
                    SecureTextField(
                        state = apiKeyState,
                        label = "",
                        enabled = enabled,
                        visible = apiKeyVisible,
                        trailingIcon = {
                            SecretVisibilityToggleButton(
                                visible = apiKeyVisible,
                                enabled = enabled,
                                onToggle = { apiKeyVisible = !apiKeyVisible },
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                FieldDivider()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    RikkaFieldLabel(text = "Base URL")
                    TextField(
                        state = baseUrlState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        label = draft.protocol.placeholderBaseUrl,
                        useLabelAsPlaceholder = true,
                        enabled = enabled,
                        keyboardOptions = UrlKeyboardOptions,
                        trailingIcon = if (canResetBaseUrl) {
                            {
                                IconButton(
                                    onClick = { onDraftChange(draft.copy(baseUrl = defaultBaseUrl)) },
                                    enabled = enabled,
                                    modifier = Modifier.padding(end = 6.dp),
                                ) {
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                                        contentDescription = resetBaseUrlDescription,
                                        modifier = Modifier.size(20.dp),
                                        tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    when {
                        endpointPreview != null -> {
                            Text(
                                text = "POST $endpointPreview",
                                style = MiuixTheme.textStyles.footnote2.copy(fontFamily = FontFamily.Monospace),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                softWrap = true,
                                modifier = Modifier.padding(start = 4.dp, top = 6.dp),
                            )
                        }
                        draft.baseUrl.isBlank() -> {
                            Text(
                                text = stringResource(R.string.provider_i18n_base_url_example, draft.protocol.placeholderBaseUrl),
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(start = 4.dp, top = 6.dp),
                            )
                        }
                    }
                }
            }

            ProviderSection(title = null) {
                GlassSpinnerPreference(
                    title = stringResource(R.string.provider_i18n_api_protocol),
                    items = remember(protocolOptions) {
                        protocolOptions.map { DropdownItem(text = it.displayName) }
                    },
                    selectedIndex = selectedProtocolIndex,
                    enabled = enabled,
                    summary = protocolSummaryText(draft.protocol),
                    onSelectedIndexChange = { index ->
                        protocolOptions.getOrNull(index)?.let { selected ->
                            onDraftChange(draft.withProtocol(selected, provider.id.takeIf { provider.isBuiltIn }))
                        }
                    },
                )
                if (draft.protocol.isVertexAi) {
                    FieldDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        RikkaFieldLabel(text = "Project ID / Number")
                        TextField(
                            state = vertexProjectState,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            label = "Project ID / Number",
                            useLabelAsPlaceholder = true,
                            enabled = enabled,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    FieldDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        RikkaFieldLabel(text = "Location")
                        TextField(
                            state = vertexLocationState,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            label = "Location",
                            useLabelAsPlaceholder = true,
                            enabled = enabled,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (accountMode != null) {
                    FieldDivider()
                    GlassSpinnerPreference(
                        title = authMethodTitle,
                        items = listOf(DropdownItem(text = "API Key"), DropdownItem(text = accountLoginLabel)),
                        selectedIndex = 0,
                        enabled = enabled,
                        onSelectedIndexChange = { index ->
                            onDraftChange(draft.withAuthMode(if (index == 0) ProviderAuthModes.API_KEY else accountMode, provider))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun FieldDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 0.5.dp,
        color = MiuixTheme.colorScheme.dividerLine,
    )
}

private fun defaultBaseUrlFor(provider: ProviderSetting, protocol: ApiProtocol): String {
    BuiltinProviders.providerById(provider.id)?.let { builtIn ->
        return BuiltinProviders.switchBaseUrlForProtocol(builtIn.id, builtIn.baseUrl, protocol)
    }
    return when (protocol) {
        ApiProtocol.OPENAI_RESPONSES,
        ApiProtocol.OPENAI_CHAT_COMPLETIONS -> "https://api.openai.com/v1"
        ApiProtocol.ANTHROPIC_MESSAGES -> "https://api.anthropic.com"
        ApiProtocol.GEMINI_INTERACTIONS,
        ApiProtocol.GEMINI_GENERATE_CONTENT -> GeminiProviderSetting.DEFAULT_BASE_URL
        ApiProtocol.GEMINI_VERTEX_AI -> GeminiProviderSetting.DEFAULT_VERTEX_BASE_URL
    }
}

@Composable
private fun protocolSummaryText(protocol: ApiProtocol): String = stringResource(
    when (protocol) {
        ApiProtocol.OPENAI_RESPONSES -> R.string.provider_i18n_protocol_responses_summary
        ApiProtocol.ANTHROPIC_MESSAGES -> R.string.provider_i18n_protocol_messages_summary
        ApiProtocol.OPENAI_CHAT_COMPLETIONS -> R.string.provider_i18n_protocol_chat_summary
        ApiProtocol.GEMINI_INTERACTIONS -> R.string.provider_i18n_protocol_gemini_summary
        ApiProtocol.GEMINI_GENERATE_CONTENT -> R.string.provider_i18n_protocol_gemini_generate_summary
        ApiProtocol.GEMINI_VERTEX_AI -> R.string.provider_i18n_protocol_vertex_summary
    },
)
