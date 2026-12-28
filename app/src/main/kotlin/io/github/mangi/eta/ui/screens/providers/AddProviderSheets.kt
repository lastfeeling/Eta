package io.github.mangi.eta.ui.screens.providers

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.provider.BuiltinProviders
import io.github.mangi.eta.data.provider.effectiveProtocol
import io.github.mangi.eta.data.repository.ProviderAddTemplate
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.components.glassOverlayFieldBackgroundColor
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.GlobalVpn
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Router
import top.yukonga.miuix.kmp.icon.symbol.Store
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun AddProviderSheet(
    show: Boolean,
    magpieSummary: String,
    onDismissRequest: () -> Unit,
    onSelectTemplate: (ProviderAddTemplate) -> Unit,
    onOpenPresets: () -> Unit,
    onOpenCommunityCatalog: () -> Unit,
    onOpenLocalMagpie: () -> Unit,
) {
    val density = LocalDensity.current
    val maxSheetHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() } * 0.80f

    GlassBottomSheet(
        show = show,
        backdrop = currentGlassOverlayBackdrop(),
        progressiveBlur = false,
        title = stringResource(R.string.provider_i18n_add_provider_title),
        onDismissRequest = onDismissRequest,
        insideMargin = DpSize(0.dp, 0.dp),
    ) { _ ->
        LazyColumn(
            contentPadding = PaddingValues(bottom = 16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxSheetHeight)
                .navigationBarsPadding(),
        ) {
            item(key = "group_subscription_title") {
                SmallTitle(text = stringResource(R.string.provider_i18n_add_group_subscription))
            }
            item(key = "group_subscription_card") {
                SheetGroupCard {
                    TemplateOptionRow(
                        title = "ChatGPT",
                        badge = stringResource(R.string.provider_i18n_subscription_badge),
                        summary = stringResource(R.string.provider_i18n_add_chatgpt_sub_summary),
                        logoRes = R.drawable.provider_logo_openai,
                        onClick = { onSelectTemplate(ProviderAddTemplate.CHATGPT_SUBSCRIPTION) },
                    )
                    TemplateOptionRow(
                        title = "Grok",
                        badge = stringResource(R.string.provider_i18n_subscription_badge),
                        summary = stringResource(R.string.provider_i18n_add_grok_sub_summary),
                        logoRes = R.drawable.model_logo_grok,
                        onClick = { onSelectTemplate(ProviderAddTemplate.GROK_SUBSCRIPTION) },
                    )
                }
            }

            item(key = "group_apikey_title") {
                SmallTitle(text = stringResource(R.string.provider_i18n_add_group_api_key))
            }
            item(key = "group_apikey_card") {
                SheetGroupCard {
                    TemplateOptionRow(
                        title = "OpenAI",
                        badge = "API Key",
                        summary = stringResource(R.string.provider_i18n_add_openai_api_summary),
                        logoRes = R.drawable.provider_logo_openai,
                        onClick = { onSelectTemplate(ProviderAddTemplate.OPENAI_API_KEY) },
                    )
                    TemplateOptionRow(
                        title = "Google Gemini",
                        badge = "API Key",
                        summary = stringResource(R.string.provider_i18n_add_gemini_api_summary),
                        logoRes = R.drawable.model_logo_gemini,
                        onClick = { onSelectTemplate(ProviderAddTemplate.GEMINI_API_KEY) },
                    )
                    TemplateOptionRow(
                        title = "Anthropic Claude",
                        badge = "API Key",
                        summary = stringResource(R.string.provider_i18n_add_claude_api_summary),
                        logoRes = R.drawable.provider_logo_anthropic,
                        onClick = { onSelectTemplate(ProviderAddTemplate.CLAUDE_API_KEY) },
                    )
                    TemplateOptionRow(
                        title = stringResource(R.string.provider_i18n_add_custom_api_title),
                        badge = "API Key",
                        summary = stringResource(R.string.provider_i18n_add_custom_summary),
                        symbolIcon = MiuixIcons.Symbol.Router,
                        onClick = { onSelectTemplate(ProviderAddTemplate.CUSTOM_API_KEY) },
                    )
                }
            }

            item(key = "group_more_title") {
                SmallTitle(text = stringResource(R.string.provider_i18n_add_group_more))
            }
            item(key = "group_more_card") {
                SheetGroupCard {
                    TemplateOptionRow(
                        title = stringResource(R.string.provider_i18n_preset_providers_title),
                        summary = stringResource(R.string.provider_i18n_preset_providers_summary),
                        symbolIcon = MiuixIcons.Symbol.Store,
                        onClick = onOpenPresets,
                    )
                    TemplateOptionRow(
                        title = stringResource(R.string.catalog_i18n_title),
                        summary = stringResource(R.string.catalog_i18n_entry_summary),
                        symbolIcon = MiuixIcons.Symbol.GlobalVpn,
                        onClick = onOpenCommunityCatalog,
                    )
                    TemplateOptionRow(
                        title = stringResource(R.string.magpie_provider_shortcut_title),
                        summary = magpieSummary,
                        drawableIconRes = R.drawable.ic_magpie,
                        onClick = onOpenLocalMagpie,
                    )
                }
            }
        }
    }
}

@Composable
internal fun PresetProvidersSheet(
    show: Boolean,
    addedProviderIds: Set<String>,
    onDismissRequest: () -> Unit,
    onAddPreset: (ProviderSetting) -> Unit,
    onOpenExistingPreset: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val presets = BuiltinProviders.PROVIDERS
    val localizedNames = presets.associate { preset ->
        val nameRes = BuiltinProviders.defaultNameRes(preset.id, preset.name)
        preset.id to (if (nameRes != null) stringResource(nameRes) else preset.name)
    }
    val filtered = remember(presets, query, localizedNames) {
        val term = query.trim()
        if (term.isEmpty()) {
            presets
        } else {
            presets.filter { preset ->
                val displayName = localizedNames[preset.id] ?: preset.name
                displayName.contains(term, ignoreCase = true) ||
                    preset.name.contains(term, ignoreCase = true) ||
                    preset.baseUrl.contains(term, ignoreCase = true)
            }
        }
    }
    val density = LocalDensity.current
    val maxSheetHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() } * 0.76f

    GlassBottomSheet(
        show = show,
        backdrop = currentGlassOverlayBackdrop(),
        progressiveBlur = false,
        title = stringResource(R.string.provider_i18n_preset_providers_title),
        onDismissRequest = onDismissRequest,
        insideMargin = DpSize(0.dp, 0.dp),
    ) { _ ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxSheetHeight)
                .navigationBarsPadding(),
        ) {
            InputField(
                query = query,
                onQueryChange = { query = it },
                onSearch = {},
                expanded = false,
                onExpandedChange = {},
                label = stringResource(R.string.ui_search_provider_74e049),
                color = glassOverlayFieldBackgroundColor(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 4.dp, bottom = 8.dp),
            )
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth(),
            ) {
                if (filtered.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = stringResource(R.string.provider_no_matches),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                        )
                    }
                }
                items(filtered, key = { it.id }) { preset ->
                    val added = preset.id in addedProviderIds
                    val displayName = localizedNames[preset.id] ?: preset.name
                    PresetProviderRow(
                        preset = preset,
                        displayName = displayName,
                        added = added,
                        onAdd = { onAddPreset(preset) },
                        onOpen = { onOpenExistingPreset(preset.id) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SheetGroupCard(
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 8.dp)
            .squircleSurface(
                color = glassOverlayFieldBackgroundColor(),
                cornerRadius = 18.dp,
            ),
    ) {
        content()
    }
}

@Composable
private fun TemplateOptionRow(
    title: String,
    summary: String,
    badge: String? = null,
    @DrawableRes logoRes: Int? = null,
    @DrawableRes drawableIconRes: Int? = null,
    symbolIcon: VariableSymbol? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            logoRes != null -> Image(
                painter = painterResource(logoRes),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape),
            )
            drawableIconRes != null -> Box(
                modifier = Modifier.size(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(drawableIconRes),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = MiuixTheme.colorScheme.primary,
                )
            }
            symbolIcon != null -> Box(
                modifier = Modifier.size(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = rememberSymbolPainter(symbolIcon),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = MiuixTheme.colorScheme.primary,
                )
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.headline1,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (badge != null) {
                    TagChip(
                        text = badge,
                        tone = if (badge != "API Key") TagChipTone.Emphasized else TagChipTone.Normal,
                    )
                }
            }
            Text(
                text = summary,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
        )
    }
}

@Composable
private fun PresetProviderRow(
    preset: ProviderSetting,
    displayName: String,
    added: Boolean,
    onAdd: () -> Unit,
    onOpen: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .squircleSurface(
                color = glassOverlayFieldBackgroundColor(),
                cornerRadius = 16.dp,
            )
            .clickable(onClick = if (added) onOpen else onAdd)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProviderIcon(preset)
        Spacer(modifier = Modifier.width(4.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayName,
                style = MiuixTheme.textStyles.headline1,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${preset.effectiveProtocol().listLabel} · ${preset.baseUrl}",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        if (added) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MiuixTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.provider_i18n_preset_added),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
        } else {
            TextButton(
                text = stringResource(R.string.provider_i18n_preset_add_action),
                onClick = onAdd,
                minWidth = 0.dp,
                minHeight = 32.dp,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}
