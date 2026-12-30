package io.github.mangi.eta.ui.screens.providers

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.data.model.ProviderAuthModes
import io.github.mangi.eta.ui.components.StatusError
import io.github.mangi.eta.ui.components.StatusSuccess
import io.github.mangi.eta.ui.components.StatusWarning
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ConnectionSpeed
import top.yukonga.miuix.kmp.icon.symbol.ContactsCircle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val AccountPillCornerRadius = 24.dp
private val DeviceCodeBoxShape = RoundedCornerShape(14.dp)

@Composable
internal fun ProviderAccountControls(
    state: ProviderLoginState,
    authMode: String,
    enabled: Boolean,
    browserError: String?,
    onOpenBrowser: () -> Unit,
    onManageUsage: () -> Unit,
    onLogin: () -> Unit,
    onDisconnect: () -> Unit,
    onCancel: () -> Unit,
) {
    val prompt = state.prompt
    val account = state.account
    val loggedIn = account != null && !account.needsReauthentication
    val activeSession = loggedIn && account.planEnabled
    val needsLogin = !activeSession
    val brand = if (authMode == ProviderAuthModes.XAI_GROK) "Grok" else "ChatGPT"
    val title = account?.email ?: account?.displayName ?: stringResource(R.string.provider_i18n_account_title, brand)
    val isWarningSummary = browserError != null ||
        account?.needsReauthentication == true ||
        (account != null && !account.planEnabled)
    val summary = browserError ?: state.message ?: when (state.phase) {
        ProviderLoginPhase.Loading -> stringResource(R.string.provider_i18n_login_loading)
        ProviderLoginPhase.Saving -> stringResource(R.string.provider_i18n_login_saving)
        ProviderLoginPhase.Disconnecting -> stringResource(R.string.provider_i18n_login_disconnecting)
        ProviderLoginPhase.Authorizing -> stringResource(
            if (prompt == null) R.string.provider_i18n_login_preparing else R.string.provider_i18n_login_browser_prompt,
        )
        ProviderLoginPhase.SyncingModels -> stringResource(R.string.provider_i18n_login_syncing_models)
        ProviderLoginPhase.Idle -> when {
            account == null -> stringResource(
                if (authMode == ProviderAuthModes.OPENAI_CHATGPT) {
                    R.string.provider_i18n_login_chatgpt_hint
                } else {
                    R.string.provider_i18n_login_grok_hint
                },
            )
            account.needsReauthentication -> stringResource(R.string.provider_i18n_login_reauth)
            !account.planEnabled -> stringResource(R.string.provider_i18n_login_plan_disabled)
            authMode == ProviderAuthModes.OPENAI_CHATGPT -> stringResource(R.string.provider_i18n_logged_in_codex)
            else -> stringResource(R.string.provider_i18n_logged_in_grok)
        }
    }
    val openBrowserText = stringResource(R.string.provider_i18n_open_browser)
    val cancelText = stringResource(R.string.action_cancel)
    val loginActionText = if (loggedIn) {
        stringResource(R.string.provider_i18n_reauthorize)
    } else {
        stringResource(R.string.provider_i18n_sign_in_with, brand)
    }
    val manageUsageText = stringResource(R.string.provider_i18n_manage_usage)
    val signOutText = stringResource(R.string.provider_i18n_sign_out)
    val badgeText = stringResource(
        if (activeSession) R.string.status_authorized else R.string.status_unauthorized,
    )
    val badgeTone = if (activeSession) TagChipTone.Success else TagChipTone.Warning
    val avatarBackground = when {
        state.isBusy -> MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)
        activeSession -> StatusSuccess.copy(alpha = 0.14f)
        loggedIn -> StatusWarning.copy(alpha = 0.16f)
        else -> MiuixTheme.colorScheme.secondaryContainer
    }
    val avatarTint = when {
        activeSession -> StatusSuccess
        loggedIn -> StatusWarning
        else -> MiuixTheme.colorScheme.onSurfaceVariantActions
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(avatarBackground),
            contentAlignment = Alignment.Center,
        ) {
            if (state.isBusy) {
                InfiniteProgressIndicator(size = 20.dp)
            } else {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.ContactsCircle),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = avatarTint,
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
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
                if (!state.isBusy) {
                    TagChip(
                        text = badgeText,
                        tone = badgeTone,
                    )
                }
            }
            Text(
                text = summary,
                style = MiuixTheme.textStyles.footnote1,
                color = if (isWarningSummary) {
                    StatusError
                } else {
                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                },
            )
        }
    }

    prompt?.userCode?.let { userCode ->
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
                .clip(DeviceCodeBoxShape)
                .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f))
                .border(
                    width = 0.5.dp,
                    color = MiuixTheme.colorScheme.outline.copy(alpha = 0.35f),
                    shape = DeviceCodeBoxShape,
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            SelectionContainer {
                Text(
                    text = userCode,
                    style = MiuixTheme.textStyles.headline1.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp,
                    ),
                    color = MiuixTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }

    if (state.isBusy) {
        val canCancel = state.phase in setOf(
            ProviderLoginPhase.Saving,
            ProviderLoginPhase.Authorizing,
            ProviderLoginPhase.SyncingModels,
        )
        if (prompt != null || canCancel) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (prompt != null) {
                    TextButton(
                        text = openBrowserText,
                        onClick = onOpenBrowser,
                        cornerRadius = AccountPillCornerRadius,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    )
                }
                if (canCancel) {
                    TextButton(
                        text = cancelText,
                        onClick = onCancel,
                        cornerRadius = AccountPillCornerRadius,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        return
    }

    if (needsLogin) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TextButton(
                text = loginActionText,
                enabled = enabled,
                onClick = onLogin,
                cornerRadius = AccountPillCornerRadius,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            )
            if (loggedIn) {
                TextButton(
                    text = signOutText,
                    enabled = enabled,
                    onClick = onDisconnect,
                    cornerRadius = AccountPillCornerRadius,
                    colors = ButtonDefaults.textButtonColors(
                        textColor = MiuixTheme.colorScheme.error,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    } else {
        if (authMode == ProviderAuthModes.OPENAI_CHATGPT) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.5.dp,
                color = MiuixTheme.colorScheme.dividerLine,
            )
            ArrowPreference(
                title = manageUsageText,
                enabled = enabled,
                startAction = {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.ConnectionSpeed),
                        contentDescription = null,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(22.dp),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                    )
                },
                onClick = onManageUsage,
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 16.dp),
            thickness = 0.5.dp,
            color = MiuixTheme.colorScheme.dividerLine,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            TextButton(
                text = signOutText,
                enabled = enabled,
                onClick = onDisconnect,
                cornerRadius = AccountPillCornerRadius,
                colors = ButtonDefaults.textButtonColors(
                    textColor = MiuixTheme.colorScheme.error,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

internal fun openProviderAccountLink(context: Context, url: String): String? = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    null
} catch (_: ActivityNotFoundException) {
    context.getString(R.string.provider_i18n_no_browser)
} catch (_: SecurityException) {
    context.getString(R.string.provider_i18n_cannot_open_browser)
}
