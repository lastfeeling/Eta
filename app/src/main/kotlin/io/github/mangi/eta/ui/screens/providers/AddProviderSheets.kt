package io.github.mangi.eta.ui.screens.providers

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.repository.ProviderAddTemplate
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.components.glassOverlayFieldBackgroundColor
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Router
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun AddProviderSheet(
    show: Boolean,
    onDismissRequest: () -> Unit,
    onDismissFinished: () -> Unit = {},
    onSelectTemplate: (ProviderAddTemplate) -> Unit,
) {
    var keepContent by remember { mutableStateOf(show) }
    if (show) keepContent = true

    GlassBottomSheet(
        show = show,
        backdrop = currentGlassOverlayBackdrop(),
        progressiveBlur = false,
        title = stringResource(R.string.provider_i18n_add_provider_title),
        onDismissRequest = onDismissRequest,
        onDismissFinished = {
            if (!show) keepContent = false
            onDismissFinished()
        },
        insideMargin = DpSize(0.dp, 0.dp),
    ) { innerPadding ->
        if (!keepContent) return@GlassBottomSheet
        val chevronPainter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward)
        val routerPainter = rememberSymbolPainter(MiuixIcons.Symbol.Router)
        val subscriptionBadge = stringResource(R.string.provider_i18n_subscription_badge)
        val cardColor = glassOverlayFieldBackgroundColor()
        val dividerColor = MiuixTheme.colorScheme.dividerLine

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(innerPadding)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            SmallTitle(text = stringResource(R.string.provider_i18n_add_group_subscription))
            SheetGroupCard(backgroundColor = cardColor) {
                TemplateOptionRow(
                    title = "ChatGPT",
                    badge = subscriptionBadge,
                    emphasizedBadge = true,
                    summary = stringResource(R.string.provider_i18n_add_chatgpt_sub_summary),
                    logoRes = R.drawable.provider_logo_openai,
                    chevronPainter = chevronPainter,
                    onClick = { onSelectTemplate(ProviderAddTemplate.CHATGPT_SUBSCRIPTION) },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 62.dp, end = 16.dp),
                    thickness = 0.5.dp,
                    color = dividerColor,
                )
                TemplateOptionRow(
                    title = "Grok",
                    badge = subscriptionBadge,
                    emphasizedBadge = true,
                    summary = stringResource(R.string.provider_i18n_add_grok_sub_summary),
                    logoRes = R.drawable.model_logo_grok,
                    chevronPainter = chevronPainter,
                    onClick = { onSelectTemplate(ProviderAddTemplate.GROK_SUBSCRIPTION) },
                )
            }

            SmallTitle(text = stringResource(R.string.provider_i18n_add_group_api_key))
            SheetGroupCard(backgroundColor = cardColor) {
                TemplateOptionRow(
                    title = "OpenAI",
                    badge = "API Key",
                    emphasizedBadge = false,
                    summary = stringResource(R.string.provider_i18n_add_openai_api_summary),
                    logoRes = R.drawable.provider_logo_openai,
                    chevronPainter = chevronPainter,
                    onClick = { onSelectTemplate(ProviderAddTemplate.OPENAI_API_KEY) },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 62.dp, end = 16.dp),
                    thickness = 0.5.dp,
                    color = dividerColor,
                )
                TemplateOptionRow(
                    title = "Google Gemini",
                    badge = "API Key",
                    emphasizedBadge = false,
                    summary = stringResource(R.string.provider_i18n_add_gemini_api_summary),
                    logoRes = R.drawable.model_logo_gemini,
                    chevronPainter = chevronPainter,
                    onClick = { onSelectTemplate(ProviderAddTemplate.GEMINI_API_KEY) },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 62.dp, end = 16.dp),
                    thickness = 0.5.dp,
                    color = dividerColor,
                )
                TemplateOptionRow(
                    title = "Anthropic Claude",
                    badge = "API Key",
                    emphasizedBadge = false,
                    summary = stringResource(R.string.provider_i18n_add_claude_api_summary),
                    logoRes = R.drawable.provider_logo_anthropic,
                    chevronPainter = chevronPainter,
                    onClick = { onSelectTemplate(ProviderAddTemplate.CLAUDE_API_KEY) },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 62.dp, end = 16.dp),
                    thickness = 0.5.dp,
                    color = dividerColor,
                )
                TemplateOptionRow(
                    title = stringResource(R.string.provider_i18n_add_custom_api_title),
                    badge = "API Key",
                    emphasizedBadge = false,
                    summary = stringResource(R.string.provider_i18n_add_custom_summary),
                    symbolPainter = routerPainter,
                    chevronPainter = chevronPainter,
                    onClick = { onSelectTemplate(ProviderAddTemplate.CUSTOM_API_KEY) },
                )
            }
        }
    }
}

private val SheetGroupCardShape = RoundedCornerShape(18.dp)

@Composable
private fun SheetGroupCard(
    backgroundColor: androidx.compose.ui.graphics.Color,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 8.dp)
            .clip(SheetGroupCardShape)
            .background(backgroundColor),
    ) {
        content()
    }
}

@Composable
private fun TemplateOptionRow(
    title: String,
    summary: String,
    badge: String,
    emphasizedBadge: Boolean,
    @DrawableRes logoRes: Int? = null,
    symbolPainter: Painter? = null,
    chevronPainter: Painter,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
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
            symbolPainter != null -> Box(
                modifier = Modifier.size(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = symbolPainter,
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
                TagChip(
                    text = badge,
                    tone = if (emphasizedBadge) TagChipTone.Emphasized else TagChipTone.Normal,
                )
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
            painter = chevronPainter,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
        )
    }
}
