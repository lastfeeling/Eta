package io.github.mangi.eta.ui.screens.providers

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.TopLayer
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.components.rememberDraftTextFieldState
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDropdownPopup
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.ExpandList
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val HeaderCardShape = RoundedCornerShape(20.dp)
private const val HeaderPresetPopupExitDelayMs = 420L

/** 常用且允许用户手动配置的自定义 HTTP Header 预设（不含系统保留/鉴权头）。 */
internal val commonHeaderPresets: List<String> = listOf(
    "HTTP-Referer",
    "X-Title",
    "User-Agent",
    "OpenAI-Organization",
    "OpenAI-Project",
    "Anthropic-Beta",
    "Accept-Language",
    "Referer",
)

internal fun LazyListScope.providerHeadersEditor(
    headers: List<ProviderHeaderDraft>,
    onHeadersChange: (List<ProviderHeaderDraft>) -> Unit,
    enabled: Boolean = true,
    expanded: Boolean = true,
    onExpandedChange: (Boolean) -> Unit = {},
) {
    item(key = "custom_headers") {
        ProviderHeadersSection(
            headers = headers,
            onHeadersChange = onHeadersChange,
            enabled = enabled,
            expanded = expanded,
            onExpandedChange = onExpandedChange,
        )
    }
}

@Composable
internal fun ProviderHeadersSection(
    headers: List<ProviderHeaderDraft>,
    onHeadersChange: (List<ProviderHeaderDraft>) -> Unit,
    enabled: Boolean = true,
    expanded: Boolean = true,
    onExpandedChange: (Boolean) -> Unit = {},
) {
    val colors = MiuixTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.provider_headers_title),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        if (enabled) {
                            colors.primary.copy(alpha = if (isDark) 0.22f else 0.14f)
                        } else {
                            colors.onSurface.copy(alpha = 0.06f)
                        },
                    )
                    .clickable(
                        enabled = enabled,
                        role = Role.Button,
                        onClick = {
                            if (!expanded) onExpandedChange(true)
                            onHeadersChange(headers + ProviderHeaderDraft())
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                    contentDescription = stringResource(R.string.provider_i18n_add_header),
                    modifier = Modifier.size(20.dp),
                    tint = if (enabled) colors.primary else colors.disabledOnSecondaryVariant,
                )
            }
        }

        if (headers.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .clip(HeaderCardShape)
                    .background(colors.surfaceContainer)
                    .clickable(
                        enabled = enabled,
                        role = Role.Button,
                        onClick = {
                            if (!expanded) onExpandedChange(true)
                            onHeadersChange(headers + ProviderHeaderDraft())
                        },
                    )
                    .padding(horizontal = 16.dp, vertical = 18.dp),
            ) {
                Text(
                    text = stringResource(R.string.provider_headers_empty_hint),
                    style = MiuixTheme.textStyles.body2,
                    color = colors.onSurfaceVariantSummary,
                )
            }
        } else {
            headers.forEach { row ->
                key(row.id) {
                    ProviderHeaderCard(
                        row = row,
                        enabled = enabled,
                        onNameChange = { value ->
                            onHeadersChange(
                                headers.map {
                                    if (it.id == row.id) it.copy(header = it.header.copy(name = value)) else it
                                },
                            )
                        },
                        onValueChange = { value ->
                            onHeadersChange(
                                headers.map {
                                    if (it.id == row.id) it.copy(header = it.header.copy(value = value)) else it
                                },
                            )
                        },
                        onRemove = {
                            onHeadersChange(headers.filterNot { it.id == row.id })
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderHeaderCard(
    row: ProviderHeaderDraft,
    enabled: Boolean,
    onNameChange: (String) -> Unit,
    onValueChange: (String) -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val nameState = rememberDraftTextFieldState(row.header.name, onNameChange)
    val valueState = rememberDraftTextFieldState(row.header.value, onValueChange)
    var showPresets by remember(row.id) { mutableStateOf(false) }
    var presetsMounted by remember(row.id) { mutableStateOf(false) }
    var presetAnchorBounds by remember(row.id) { mutableStateOf(Rect.Zero) }
    val overlayBackdrop = currentGlassOverlayBackdrop()

    LaunchedEffect(enabled) {
        if (!enabled) showPresets = false
    }
    LaunchedEffect(showPresets) {
        if (showPresets) {
            presetsMounted = true
        } else if (presetsMounted) {
            delay(HeaderPresetPopupExitDelayMs)
            presetsMounted = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(HeaderCardShape)
            .background(colors.surfaceContainer),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 14.dp, end = 6.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RikkaOutlinedField(
                    state = nameState,
                    placeholder = stringResource(R.string.provider_header_name_placeholder),
                    enabled = enabled,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Next,
                    ),
                    trailingIcon = {
                        IconButton(
                            onClick = { showPresets = true },
                            enabled = enabled,
                            minWidth = 38.dp,
                            minHeight = 38.dp,
                            modifier = Modifier.onGloballyPositioned { coords ->
                                if (coords.isAttached) {
                                    presetAnchorBounds = coords.boundsInWindow()
                                }
                            },
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.ExpandList),
                                contentDescription = stringResource(R.string.provider_header_presets),
                                modifier = Modifier.size(18.dp),
                                tint = if (enabled) {
                                    colors.onSurfaceVariantActions
                                } else {
                                    colors.disabledOnSecondaryVariant
                                },
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                RikkaOutlinedField(
                    state = valueState,
                    placeholder = stringResource(R.string.provider_header_value_placeholder),
                    enabled = enabled,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            IconButton(
                onClick = onRemove,
                enabled = enabled,
                minWidth = 40.dp,
                minHeight = 40.dp,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                    contentDescription = stringResource(R.string.ui_delete_3755f5),
                    modifier = Modifier.size(22.dp),
                    tint = if (enabled) {
                        colors.onSurfaceVariantActions
                    } else {
                        colors.disabledOnSecondaryVariant
                    },
                )
            }
        }
    }

    if (presetsMounted && presetAnchorBounds != Rect.Zero) {
        val currentName = nameState.text.toString().trim()
        TopLayer {
            GlassDropdownPopup(
                show = showPresets && enabled,
                onDismissRequest = { showPresets = false },
                anchorBounds = presetAnchorBounds,
                backdrop = overlayBackdrop,
                sizing = GlassPopupSizing(
                    minWidth = 200.dp,
                    maxWidth = 280.dp,
                    maxHeight = 340.dp,
                ),
            ) {
                commonHeaderPresets.forEach { preset ->
                    GlassPopupItem(
                        text = preset,
                        selected = currentName.equals(preset, ignoreCase = true),
                        onClick = {
                            showPresets = false
                            nameState.setTextAndPlaceCursorAtEnd(preset)
                            onNameChange(preset)
                        },
                    )
                }
            }
        }
    }
}
