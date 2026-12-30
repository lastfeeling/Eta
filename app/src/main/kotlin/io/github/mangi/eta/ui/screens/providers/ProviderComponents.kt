package io.github.mangi.eta.ui.screens.providers

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.provider.ProviderSourceRegistry
import io.github.mangi.eta.ui.components.StatusError
import io.github.mangi.eta.ui.components.StatusSuccess
import io.github.mangi.eta.ui.components.StatusWarning
import io.github.mangi.eta.ui.components.modelOrProviderBrandLogoRes
import io.github.mangi.eta.ui.components.providerBrandLogoRes as sharedProviderBrandLogoRes
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Processor
import top.yukonga.miuix.kmp.icon.symbol.Router
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ProviderSection(
    title: String?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier) {
        if (title != null) {
            SmallTitle(title)
        }
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = 12.dp),
        ) {
            content()
        }
    }
}

/** 厂商品牌原色图标；资源已经包含适合圆形裁剪的背景与安全区。 */
@Composable
internal fun ProviderBrandIcon(
    sourceType: String,
    modifier: Modifier = Modifier,
) {
    val logo = providerBrandLogoRes(sourceType) ?: return
    ProviderBrandImage(logo = logo, modifier = modifier)
}

@Composable
private fun ProviderBrandImage(
    @DrawableRes logo: Int,
    modifier: Modifier = Modifier,
) {
    Image(
        painter = painterResource(logo),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .padding(end = 8.dp)
            .size(24.dp)
            .clip(CircleShape),
    )
}

@DrawableRes
internal fun providerBrandLogoRes(provider: ProviderSetting): Int? =
    sharedProviderBrandLogoRes(provider)

@DrawableRes
internal fun providerBrandLogoRes(sourceType: String): Int? =
    sharedProviderBrandLogoRes(sourceType)

/** 列表展示只对已识别的官方/内置来源显示品牌图标，避免第三方兼容网关套用协议原厂 Logo。 */
@DrawableRes
internal fun providerDisplayBrandLogoRes(provider: ProviderSetting): Int? =
    ProviderSourceRegistry.resolveExplicitBrand(provider)?.let(::sharedProviderBrandLogoRes)

/** 已知厂商使用品牌图标，未知来源统一使用中性网关图标。 */
@Composable
internal fun ProviderIcon(
    provider: ProviderSetting,
    modifier: Modifier = Modifier,
) {
    val logo = providerDisplayBrandLogoRes(provider)
    if (logo != null) {
        ProviderBrandImage(logo = logo, modifier = modifier)
        return
    }

    Box(
        modifier = modifier
            .padding(end = 8.dp)
            .size(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Router),
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
        )
    }
}

/** RikkaHub 风格的圆形厂商头像，用于提供商卡片与添加模板列表。 */
@Composable
internal fun ProviderAvatar(
    provider: ProviderSetting,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    val logo = providerDisplayBrandLogoRes(provider)
    if (logo != null) {
        Image(
            painter = painterResource(logo),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = modifier
                .size(size)
                .clip(CircleShape),
        )
        return
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MiuixTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Router),
            contentDescription = null,
            modifier = Modifier.size(size * 0.54f),
            tint = MiuixTheme.colorScheme.primary,
        )
    }
}

/** RikkaHub 风格的模型品牌图标，自动按模型 ID / 名称匹配原厂 Logo。 */
@Composable
internal fun ModelAvatar(
    modelId: String?,
    sourceType: String? = null,
    displayName: String? = null,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
) {
    val logo = modelOrProviderBrandLogoRes(
        modelId = modelId,
        sourceType = sourceType,
        displayName = displayName,
    )
    if (logo != null) {
        Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
                .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(logo),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(size * 0.76f)
                    .clip(CircleShape),
            )
        }
        return
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(MiuixTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Processor),
            contentDescription = null,
            modifier = Modifier.size(size * 0.52f),
            tint = MiuixTheme.colorScheme.primary,
        )
    }
}

/** RikkaHub 表单项标题（标题在上、输入框在下的分组卡片样式）。 */
@Composable
internal fun RikkaFieldLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        fontWeight = FontWeight.Medium,
        color = MiuixTheme.colorScheme.onSurface,
        modifier = modifier.padding(bottom = 6.dp),
    )
}

internal enum class TagChipTone { Normal, Emphasized, Success, Warning, Info }

/** RikkaHub 风格小胶囊标签，用于启用状态、模型数量、协议与能力标记。 */
@Composable
internal fun TagChip(
    text: String,
    tone: TagChipTone = TagChipTone.Normal,
) {
    val background: Color
    val foreground: Color
    val weight: FontWeight
    when (tone) {
        TagChipTone.Normal -> {
            background = MiuixTheme.colorScheme.secondaryContainer
            foreground = MiuixTheme.colorScheme.onSurfaceVariantSummary
            weight = FontWeight.Normal
        }
        TagChipTone.Emphasized -> {
            background = MiuixTheme.colorScheme.tertiaryContainer
            foreground = MiuixTheme.colorScheme.onTertiaryContainer
            weight = FontWeight.Medium
        }
        TagChipTone.Success -> {
            background = StatusSuccess.copy(alpha = 0.14f)
            foreground = StatusSuccess
            weight = FontWeight.Medium
        }
        TagChipTone.Warning -> {
            background = StatusWarning.copy(alpha = 0.16f)
            foreground = StatusWarning
            weight = FontWeight.Medium
        }
        TagChipTone.Info -> {
            background = MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)
            foreground = MiuixTheme.colorScheme.primary
            weight = FontWeight.Medium
        }
    }
    Text(
        text = text,
        style = MiuixTheme.textStyles.footnote2,
        fontWeight = weight,
        color = foreground,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

internal data class RikkaPillTabItem(
    val label: String,
    val icon: VariableSymbol? = null,
)

/**
 * RikkaHub Material 3 Expressive 顶部胶囊标签行：
 * 选中项使用实心 `primary` 胶囊并展示前置图标与 `onPrimary` 文案，
 * 未选中项使用柔和中性底色且隐藏图标，与截图风格严格一致。
 */
@Composable
internal fun RikkaPillTabRow(
    tabs: List<RikkaPillTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val unselectedContainer = colors.onSurface.copy(alpha = if (isDark) 0.11f else 0.065f)

    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { index, tab ->
            val selected = index == selectedIndex
            val containerColor by animateColorAsState(
                targetValue = if (selected) colors.primary else unselectedContainer,
                animationSpec = tween(durationMillis = 180),
                label = "rikka_pill_tab_container",
            )
            val contentColor by animateColorAsState(
                targetValue = if (selected) colors.onPrimary else colors.onSurface,
                animationSpec = tween(durationMillis = 180),
                label = "rikka_pill_tab_content",
            )
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 40.dp)
                    .semantics { this.selected = selected }
                    .clip(RoundedCornerShape(50))
                    .background(containerColor)
                    .clickable(role = Role.Tab) { onSelect(index) }
                    .animateContentSize()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (selected && tab.icon != null) {
                    Icon(
                        painter = rememberSymbolPainter(tab.icon),
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                        tint = contentColor,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = tab.label,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * RikkaHub Material 3 Expressive 形态变换切换胶囊：
 * 选中时圆角平滑变为 `23.dp` 全圆角药丸（可选前置对勾），未选中时为 `12.dp` 柔角矩形。
 */
@Composable
internal fun RikkaTogglePill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showCheckmark: Boolean = true,
    enabled: Boolean = true,
) {
    val colors = MiuixTheme.colorScheme
    val isDark = colors.background.luminance() < 0.5f
    val cornerRadius by animateDpAsState(
        targetValue = if (selected) 23.dp else 12.dp,
        animationSpec = tween(durationMillis = 180),
        label = "rikka_toggle_pill_radius",
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            selected && !enabled -> colors.disabledPrimary
            selected -> colors.primary
            !enabled -> colors.onSurface.copy(alpha = if (isDark) 0.06f else 0.04f)
            else -> colors.onSurface.copy(alpha = if (isDark) 0.11f else 0.065f)
        },
        animationSpec = tween(durationMillis = 180),
        label = "rikka_toggle_pill_container",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            selected && !enabled -> colors.disabledOnPrimary
            selected -> colors.onPrimary
            !enabled -> colors.disabledOnSecondaryVariant
            else -> colors.onSurface.copy(alpha = 0.85f)
        },
        animationSpec = tween(durationMillis = 180),
        label = "rikka_toggle_pill_content",
    )

    Row(
        modifier = modifier
            .height(46.dp)
            .semantics { this.selected = selected }
            .clip(RoundedCornerShape(cornerRadius))
            .background(containerColor)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected && showCheckmark) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok),
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = contentColor,
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * RikkaHub 风格的清爽描边圆角输入框（`10.dp` 圆角、`1.dp` 描边，聚焦时高亮为 `primary`，
 * 可选顶部边框嵌字标签与右侧动作图标）。
 */
@Composable
internal fun RikkaOutlinedField(
    state: TextFieldState,
    placeholder: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    enabled: Boolean = true,
    isError: Boolean = false,
    singleLine: Boolean = true,
    inputTransformation: InputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    labelBackgroundColor: Color = MiuixTheme.colorScheme.surface,
) {
    val colors = MiuixTheme.colorScheme
    val errorColor = StatusError
    val isDark = colors.background.luminance() < 0.5f
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val borderColor by animateColorAsState(
        targetValue = when {
            isError -> errorColor
            focused -> colors.primary
            !enabled -> colors.outline.copy(alpha = 0.3f)
            else -> colors.outline.copy(alpha = if (isDark) 0.65f else 0.78f)
        },
        animationSpec = tween(durationMillis = 160),
        label = "rikka_outlined_field_border_color",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (focused || isError) 1.5.dp else 1.dp,
        animationSpec = tween(durationMillis = 160),
        label = "rikka_outlined_field_border_width",
    )
    val shape = RoundedCornerShape(10.dp)
    val cursorBrush = remember(isError, errorColor, colors.primary) {
        SolidColor(if (isError) errorColor else colors.primary)
    }
    val topInset = if (label != null) 7.dp else 0.dp

    Box(modifier = modifier) {
        BasicTextField(
            state = state,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = topInset),
            enabled = enabled,
            inputTransformation = inputTransformation,
            textStyle = MiuixTheme.textStyles.body1.copy(
                color = if (enabled) colors.onSurface else colors.disabledOnSurface,
            ),
            keyboardOptions = keyboardOptions,
            lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.Default,
            cursorBrush = cursorBrush,
            interactionSource = interactionSource,
            decorator = { innerTextField ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .clip(shape)
                        .background(Color.Transparent)
                        .border(
                            width = borderWidth,
                            color = borderColor,
                            shape = shape,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (leadingContent != null) {
                        Box(modifier = Modifier.padding(start = 12.dp)) {
                            leadingContent()
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(
                                start = if (leadingContent != null) 10.dp else 14.dp,
                                end = if (trailingIcon != null) 4.dp else 14.dp,
                                top = 13.dp,
                                bottom = 13.dp,
                            ),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (state.text.isEmpty() && placeholder.isNotEmpty()) {
                            Text(
                                text = placeholder,
                                style = MiuixTheme.textStyles.body1,
                                color = colors.onSurfaceVariantSummary.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                    if (trailingIcon != null) {
                        Box(modifier = Modifier.padding(end = 4.dp)) {
                            trailingIcon()
                        }
                    }
                }
            },
        )
        if (label != null) {
            Text(
                text = label,
                style = MiuixTheme.textStyles.footnote2,
                color = when {
                    isError -> StatusError
                    focused -> colors.primary
                    !enabled -> colors.disabledOnSecondaryVariant
                    else -> colors.onSurfaceVariantSummary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = 12.dp)
                    .background(labelBackgroundColor)
                    .padding(horizontal = 4.dp),
            )
        }
    }
}
