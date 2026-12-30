package io.github.mangi.eta.ui.screens.providers

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.Model
import io.github.mangi.eta.data.repository.catalog.RemoteModelCatalog
import io.github.mangi.eta.data.repository.catalog.normalizedModelId
import io.github.mangi.eta.ui.components.StatusError
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.components.glassOverlayFieldBackgroundColor
import io.github.mangi.eta.ui.model.ModelSearchQuery
import io.github.mangi.eta.ui.model.formatCompactTokenCount
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.SearchBoxClear
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val RemoteModelCardShape = RoundedCornerShape(16.dp)
private val ErrorBannerShape = RoundedCornerShape(14.dp)

/** 一次拉取的待选结果；确认时保留连接和账号绑定，避免将过期目录写到另一连接。 */
internal data class RemoteModelImport(
    val catalog: RemoteModelCatalog,
    val candidates: List<Model>,
    val existingModelIds: Set<String> = emptySet(),
    val sourceType: String = catalog.connection.sourceType,
)

@Composable
internal fun RemoteModelImportSheet(
    pending: RemoteModelImport?,
    isRefreshing: Boolean = false,
    errorMessage: String? = null,
    onRefresh: (() -> Unit)? = null,
    onDismissRequest: () -> Unit,
    onConfirm: (RemoteModelImport, Set<String>) -> Unit,
) {
    var shown by remember { mutableStateOf(pending) }
    var wasOpen by remember { mutableStateOf(pending != null) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    if (pending != null && pending !== shown) {
        val previous = shown
        val reopened = !wasOpen
        shown = pending
        if (reopened || previous == null || previous.catalog.connection.id != pending.catalog.connection.id) {
            selected = emptySet()
        } else {
            val normalizedExisting = pending.existingModelIds.mapTo(mutableSetOf()) { it.normalizedModelId() }
            val selectableIds = pending.candidates
                .asSequence()
                .filter { it.modelId.isNotBlank() && it.modelId.normalizedModelId() !in normalizedExisting }
                .mapTo(mutableSetOf()) { it.modelId }
            selected = selected.intersect(selectableIds)
        }
    }
    wasOpen = pending != null

    GlassBottomSheet(
        show = pending != null,
        backdrop = currentGlassOverlayBackdrop(),
        progressiveBlur = false,
        title = stringResource(R.string.provider_i18n_available_models),
        onDismissRequest = onDismissRequest,
        onDismissFinished = {
            if (pending == null) {
                shown = null
                selected = emptySet()
            }
        },
        insideMargin = DpSize(0.dp, 0.dp),
    ) { _ ->
        shown?.let { current ->
            key(current.catalog.connection.id) {
                RemoteModelImportContent(
                    pending = current,
                    selected = selected,
                    isRefreshing = isRefreshing,
                    errorMessage = errorMessage,
                    onRefresh = onRefresh,
                    onSelectionChange = { selected = it },
                    onConfirm = { picked -> onConfirm(current, picked) },
                )
            }
        }
    }
}

@Composable
private fun RemoteModelImportContent(
    pending: RemoteModelImport,
    selected: Set<String>,
    isRefreshing: Boolean,
    errorMessage: String?,
    onRefresh: (() -> Unit)?,
    onSelectionChange: (Set<String>) -> Unit,
    onConfirm: (Set<String>) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val searchPainter = rememberSymbolPainter(MiuixIcons.Symbol.Search)
    val clearPainter = rememberSymbolPainter(MiuixIcons.Symbol.SearchBoxClear)
    val refreshPainter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh)
    val addPainter = rememberSymbolPainter(MiuixIcons.Symbol.Add)
    val okPainter = rememberSymbolPainter(MiuixIcons.Symbol.Ok)
    val clearDescription = stringResource(R.string.page_clear_84fcd7)

    val normalizedExisting = remember(pending.existingModelIds) {
        pending.existingModelIds.mapTo(mutableSetOf()) { it.normalizedModelId() }
    }
    val allCandidates = remember(pending.candidates) {
        pending.candidates
            .filter { it.modelId.isNotBlank() }
            .distinctBy { it.modelId.normalizedModelId() }
    }
    val selectableCount = remember(allCandidates, normalizedExisting) {
        allCandidates.count { it.modelId.normalizedModelId() !in normalizedExisting }
    }
    var query by remember { mutableStateOf("") }
    val visible = remember(allCandidates, query) {
        val search = ModelSearchQuery(query)
        allCandidates.filter { search.matches(it.displayName, it.modelId) }
    }
    val visibleSelectable = remember(visible, normalizedExisting) {
        visible.filter { it.modelId.normalizedModelId() !in normalizedExisting }
    }
    val allVisibleSelected = visibleSelectable.isNotEmpty() && visibleSelectable.all { it.modelId in selected }
    val density = LocalDensity.current
    val sheetHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() } * 0.80f
    val confirmText = when {
        selected.isNotEmpty() -> stringResource(R.string.remote_model_import_confirm, selected.size)
        selectableCount == 0 -> stringResource(R.string.provider_models_up_to_date)
        else -> stringResource(R.string.remote_model_import_pick_hint)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = sheetHeight)
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 12.dp, top = 2.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (selectableCount > 0) {
                    stringResource(R.string.remote_model_import_summary, selectableCount)
                } else {
                    stringResource(R.string.provider_models_up_to_date)
                },
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (onRefresh != null) {
                IconButton(
                    onClick = onRefresh,
                    enabled = !isRefreshing,
                    minWidth = 34.dp,
                    minHeight = 34.dp,
                ) {
                    if (isRefreshing) {
                        InfiniteProgressIndicator(size = 16.dp)
                    } else {
                        Icon(
                            painter = refreshPainter,
                            contentDescription = stringResource(R.string.page_refresh_38108e),
                            modifier = Modifier.size(19.dp),
                            tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                        )
                    }
                }
            }
            val toggleAll: () -> Unit = {
                val ids = visibleSelectable.mapTo(mutableSetOf()) { it.modelId }
                onSelectionChange(if (allVisibleSelected) selected - ids else selected + ids)
            }
            TextButton(
                text = stringResource(
                    if (allVisibleSelected) R.string.page_select_none_ba20eb else R.string.page_select_all_3e44b2,
                ),
                onClick = toggleAll,
                enabled = visibleSelectable.isNotEmpty() && !isRefreshing,
                minWidth = 0.dp,
                minHeight = 32.dp,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            )
        }

        if (!errorMessage.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(ErrorBannerShape)
                    .background(MiuixTheme.colorScheme.errorContainer)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(
                    text = errorMessage,
                    style = MiuixTheme.textStyles.footnote2,
                    color = StatusError,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        InputField(
            query = query,
            onQueryChange = { query = it },
            onSearch = {
                keyboard?.hide()
                focusManager.clearFocus()
            },
            expanded = false,
            onExpandedChange = {},
            label = stringResource(R.string.ui_search_model_df5586),
            color = glassOverlayFieldBackgroundColor(),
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
                    visible = query.isNotEmpty(),
                    enter = fadeIn() + scaleIn(initialScale = 0.8f),
                    exit = fadeOut() + scaleOut(targetScale = 0.8f),
                ) {
                    Box(
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(28.dp)
                            .clip(CircleShape)
                            .semantics { contentDescription = clearDescription }
                            .clickable(role = Role.Button) { query = "" },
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
                .padding(top = 4.dp, bottom = 8.dp),
        )

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth(),
        ) {
            if (visible.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = stringResource(R.string.page_no_matching_model_found_ae7e96),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 48.dp),
                    )
                }
            }
            items(
                items = visible,
                key = { it.modelId.normalizedModelId() },
                contentType = { "remote_model" },
            ) { model ->
                val alreadyAdded = model.modelId.normalizedModelId() in normalizedExisting
                val checked = !alreadyAdded && model.modelId in selected
                RemoteModelPickerCard(
                    model = model,
                    sourceType = pending.sourceType,
                    alreadyAdded = alreadyAdded,
                    checked = checked,
                    enabled = !alreadyAdded && !isRefreshing,
                    addPainter = addPainter,
                    okPainter = okPainter,
                    onToggle = {
                        onSelectionChange(if (checked) selected - model.modelId else selected + model.modelId)
                    },
                )
            }
        }

        TextButton(
            text = confirmText,
            onClick = { onConfirm(selected) },
            enabled = selected.isNotEmpty() && !isRefreshing,
            cornerRadius = GlassFloatingToolbarDefaults.CornerRadius,
            colors = ButtonDefaults.textButtonColorsPrimary(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 12.dp),
        )
    }
}

@Composable
private fun RemoteModelPickerCard(
    model: Model,
    sourceType: String,
    alreadyAdded: Boolean,
    checked: Boolean,
    enabled: Boolean,
    addPainter: Painter,
    okPainter: Painter,
    onToggle: () -> Unit,
) {
    val name = model.displayName.ifBlank { model.modelId }
    val showSecondaryId = !name.equals(model.modelId, ignoreCase = true)
    val contextTag = model.effectiveContextWindow?.let { contextWindow ->
        stringResource(
            R.string.provider_context_tag,
            formatCompactTokenCount(contextWindow),
        )
    }
    val hasTags = contextTag != null || model.supportsReasoning || alreadyAdded

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RemoteModelCardShape)
            .background(glassOverlayFieldBackgroundColor())
            .then(
                if (checked) {
                    Modifier.border(
                        width = 1.dp,
                        color = MiuixTheme.colorScheme.primary.copy(alpha = 0.65f),
                        shape = RemoteModelCardShape,
                    )
                } else {
                    Modifier
                },
            )
            .clickable(
                enabled = enabled,
                role = Role.Checkbox,
                onClick = onToggle,
            )
            .padding(start = 12.dp, top = 10.dp, end = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModelAvatar(
            modelId = model.modelId,
            sourceType = sourceType,
            displayName = model.displayName,
            size = 36.dp,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = name,
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.Medium,
                color = if (alreadyAdded) {
                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                } else {
                    MiuixTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showSecondaryId) {
                Text(
                    text = model.modelId,
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (hasTags) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    contextTag?.let {
                        TagChip(text = it, tone = TagChipTone.Info)
                    }
                    if (model.supportsReasoning) {
                        TagChip(
                            text = stringResource(R.string.page_support_thinking_5b9e4c),
                            tone = TagChipTone.Success,
                        )
                    }
                    if (alreadyAdded) {
                        TagChip(
                            text = stringResource(R.string.provider_i18n_model_added),
                            tone = TagChipTone.Normal,
                        )
                    }
                }
            }
        }
        val toggleBackground = when {
            alreadyAdded -> MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
            checked -> MiuixTheme.colorScheme.primary
            else -> MiuixTheme.colorScheme.secondaryContainer
        }
        val toggleTint = when {
            alreadyAdded -> MiuixTheme.colorScheme.primary
            checked -> MiuixTheme.colorScheme.onPrimary
            else -> MiuixTheme.colorScheme.onSurface
        }
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(toggleBackground),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = if (alreadyAdded || checked) okPainter else addPainter,
                contentDescription = if (alreadyAdded) {
                    stringResource(R.string.provider_i18n_model_added)
                } else {
                    null
                },
                modifier = Modifier.size(18.dp),
                tint = toggleTint,
            )
        }
    }
}
