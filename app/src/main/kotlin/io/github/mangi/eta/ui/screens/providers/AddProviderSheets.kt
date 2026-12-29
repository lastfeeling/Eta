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
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Router
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val SheetGroupCardShape = RoundedCornerShape(20.dp)

private data class AddProviderOption(
    val title: String,
    val badge: String,
    val badgeTone: TagChipTone,
    val summary: String,
    val template: ProviderAddTemplate,
    @param:DrawableRes val logoRes: Int? = null,
)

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
        val options = listOf(
            AddProviderOption(
                title = "OpenAI",
                badge = "API Key",
                badgeTone = TagChipTone.Info,
                summary = stringResource(R.string.provider_i18n_add_openai_api_summary),
                template = ProviderAddTemplate.OPENAI_API_KEY,
                logoRes = R.drawable.provider_logo_openai,
            ),
            AddProviderOption(
                title = "Google Gemini",
                badge = "API Key",
                badgeTone = TagChipTone.Info,
                summary = stringResource(R.string.provider_i18n_add_gemini_api_summary),
                template = ProviderAddTemplate.GEMINI_API_KEY,
                logoRes = R.drawable.model_logo_gemini,
            ),
            AddProviderOption(
                title = "Anthropic Claude",
                badge = "API Key",
                badgeTone = TagChipTone.Info,
                summary = stringResource(R.string.provider_i18n_add_claude_api_summary),
                template = ProviderAddTemplate.CLAUDE_API_KEY,
                logoRes = R.drawable.provider_logo_anthropic,
            ),
            AddProviderOption(
                title = "ChatGPT",
                badge = subscriptionBadge,
                badgeTone = TagChipTone.Emphasized,
                summary = stringResource(R.string.provider_i18n_add_chatgpt_sub_summary),
                template = ProviderAddTemplate.CHATGPT_SUBSCRIPTION,
                logoRes = R.drawable.provider_logo_openai,
            ),
            AddProviderOption(
                title = "Grok",
                badge = subscriptionBadge,
                badgeTone = TagChipTone.Emphasized,
                summary = stringResource(R.string.provider_i18n_add_grok_sub_summary),
                template = ProviderAddTemplate.GROK_SUBSCRIPTION,
                logoRes = R.drawable.model_logo_grok,
            ),
            AddProviderOption(
                title = stringResource(R.string.provider_i18n_add_custom_api_title),
                badge = "API Key",
                badgeTone = TagChipTone.Info,
                summary = stringResource(R.string.provider_i18n_add_custom_summary),
                template = ProviderAddTemplate.CUSTOM_API_KEY,
            ),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(innerPadding)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 16.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(SheetGroupCardShape)
                    .background(cardColor),
            ) {
                options.forEachIndexed { index, option ->
                    if (index > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 70.dp, end = 16.dp),
                            thickness = 0.5.dp,
                            color = dividerColor,
                        )
                    }
                    TemplateOptionRow(
                        title = option.title,
                        summary = option.summary,
                        badge = option.badge,
                        badgeTone = option.badgeTone,
                        logoRes = option.logoRes,
                        fallbackSymbolPainter = routerPainter,
                        chevronPainter = chevronPainter,
                        onClick = { onSelectTemplate(option.template) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TemplateOptionRow(
    title: String,
    summary: String,
    badge: String,
    badgeTone: TagChipTone,
    @DrawableRes logoRes: Int? = null,
    fallbackSymbolPainter: Painter,
    chevronPainter: Painter,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (logoRes != null) {
            Image(
                painter = painterResource(logoRes),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MiuixTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = fallbackSymbolPainter,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = MiuixTheme.colorScheme.primary,
                )
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.headline1,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                TagChip(
                    text = badge,
                    tone = badgeTone,
                )
            }
            Text(
                text = summary,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
