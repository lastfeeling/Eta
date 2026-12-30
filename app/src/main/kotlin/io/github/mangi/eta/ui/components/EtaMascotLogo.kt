package io.github.mangi.eta.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.app.LocalResolvedDarkMode
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 首页空态品牌徽标：与桌面图标、侧边栏顶部图标和启动页完全同源，轻触触发柔和微弹动效。
 */
@Composable
internal fun EtaMascotLogo(
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalResolvedDarkMode.current
    val tapScale = remember { Animatable(1f) }
    val interactionSource = remember { MutableInteractionSource() }
    val scope = rememberCoroutineScope()

    val iconSize = if (compact) 48.dp else 64.dp
    val cornerRadius = if (compact) 14.dp else 18.dp
    val borderColor = MiuixTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.16f else 0.08f)

    Image(
        painter = painterResource(R.drawable.ic_eta_brand_icon),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(iconSize)
            .graphicsLayer {
                val s = tapScale.value
                scaleX = s
                scaleY = s
            }
            .squircleClip(cornerRadius)
            .squircleBorder(
                width = 0.5.dp,
                color = borderColor,
                cornerRadius = cornerRadius,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    scope.launch {
                        tapScale.animateTo(
                            targetValue = 0.92f,
                            animationSpec = tween(durationMillis = 85, easing = FastOutLinearInEasing),
                        )
                        tapScale.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium,
                            ),
                        )
                    }
                },
            ),
    )
}
