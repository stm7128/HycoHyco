package com.github.stm7128.hycohyco.ui.settings

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.R
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoChromeBlurMode
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoHeroBrandTitle
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoHeroEffectBackground
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.hycoBackdropSource
import com.github.stm7128.hycohyco.ui.designsystem.components.hycoChromeBarSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.rememberHycoChromeBlurState
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons
import com.github.stm7128.hycohyco.ui.settings.search.SettingsAnchorRegistry
import com.github.stm7128.hycohyco.ui.settings.search.settingsSearchContainer

internal val ABOUT_HEADER_HEIGHT = 56.dp
private val ABOUT_HERO_HEIGHT = 276.dp
private val ABOUT_HEADER_BLUR_FADE_DISTANCE = 96.dp
private val ABOUT_ICON_BG_COLOR = Color(0xFF0F172A)
private const val ABOUT_HERO_VISIBLE_PROGRESS_LIMIT = 0.99f

/**
 * AGSL 動くグラデーション背景＋スクロール連動スティッキーヒーローを備えた「このアプリについて」画面。
 * `SettingsSearchNavigationEffect` の `ScrollState` と統合し、設定検索からの直接遷移・強調にも対応する。
 */
@Composable
internal fun SettingsAboutPage(
    themeSettings: ThemeSettings,
    diagnosticInfo: DiagnosticInfo,
    crashDiagnosticsSummary: String,
    scrollState: ScrollState,
    contentPadding: PaddingValues,
    anchorRegistry: SettingsAnchorRegistry,
    onBack: () -> Unit,
    onOpenUpdatesCheck: () -> Unit,
    onOpenCrashDiagnostics: () -> Unit,
    onOpenOperationGuide: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onCopyDiagnostics: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val layoutDirection = LocalLayoutDirection.current
    val density = LocalDensity.current
    val heroHeightPx = with(density) { ABOUT_HERO_HEIGHT.toPx() }
    val headerBlurFadePx = with(density) { ABOUT_HEADER_BLUR_FADE_DISTANCE.toPx() }
    val versionCode = remember(context) { resolveInstalledVersionCode(context) }
    val scrollProgress by remember(scrollState, heroHeightPx) {
        derivedStateOf {
            if (heroHeightPx <= 0f) 0f else (scrollState.value / heroHeightPx).coerceIn(0f, 1f)
        }
    }
    val headerBlurAlpha by remember(scrollState, headerBlurFadePx) {
        derivedStateOf {
            if (headerBlurFadePx <= 0f) 0f else (scrollState.value / headerBlurFadePx).coerceIn(0f, 1f)
        }
    }
    val headerBlurState = rememberHycoChromeBlurState(isChromeOccluded = false)

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hycoBackdropSource(headerBlurState),
        ) {
        // 画面全面のダイナミックバックグラウンド（スクロールに応じてフェードアウト、完全不可視時は駆動停止）
        HycoHeroEffectBackground(
            isAnimating = scrollProgress < ABOUT_HERO_VISIBLE_PROGRESS_LIMIT,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = (1f - scrollProgress).coerceIn(0f, 1f)
                },
        )

        // スティッキーヒーロー（スクロールに応じてフェード＆わずかに縮小）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(ABOUT_HERO_HEIGHT)
                .statusBarsPadding()
                .padding(top = 44.dp)
                .graphicsLayer {
                    val scale = 1f - 0.05f * scrollProgress
                    scaleX = scale
                    scaleY = scale
                    alpha = (1f - scrollProgress * 1.25f).coerceIn(0f, 1f)
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(ABOUT_ICON_BG_COLOR),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher_foreground),
                    contentDescription = "HycoHyco",
                    modifier = Modifier.size(110.dp),
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            HycoHeroBrandTitle(text = "HycoHyco")
            Spacer(modifier = Modifier.height(6.dp))
            val versionLabel = if (versionCode > 0L) {
                "v${diagnosticInfo.appVersion} ($versionCode)"
            } else {
                "v${diagnosticInfo.appVersion}"
            }
            HycoText(
                text = versionLabel,
                style = HycoTheme.typography.bodySmall,
                color = HycoTheme.colors.onSurfaceVariant,
            )
        }

        // 本文スクロール領域（既存の SettingsSearchNavigationEffect と共通の ScrollState を使用）
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(
                    start = contentPadding.calculateStartPadding(layoutDirection) + 16.dp,
                    end = contentPadding.calculateEndPadding(layoutDirection) + 16.dp,
                    bottom = contentPadding.calculateBottomPadding() + 20.dp,
                )
                .settingsSearchContainer(anchorRegistry),
        ) {
            Spacer(modifier = Modifier.height(ABOUT_HERO_HEIGHT))

            SettingsAppInfoCardSection(
                themeSettings = themeSettings,
                diagnosticInfo = diagnosticInfo,
                crashDiagnosticsSummary = crashDiagnosticsSummary,
                onOpenCrashDiagnostics = onOpenCrashDiagnostics,
                onCheckUpdatesShortcut = onOpenUpdatesCheck,
            )
            Spacer(modifier = Modifier.height(16.dp))

            SettingsSupportCardSection(
                diagnosticInfo = diagnosticInfo,
                onOpenOperationGuide = onOpenOperationGuide,
                onOpenExternalUrl = onOpenExternalUrl,
                onCopyDiagnostics = onCopyDiagnostics,
            )
        }
        }

        // 戻る付き透明ヘッダー（スクロールに連動して背景ブラー／単色とタイトルをフェードイン）
        val headerBgModifier = when (headerBlurState.mode) {
            HycoChromeBlurMode.LIVE_MIUIX_BLUR -> Modifier.hycoChromeBarSurface(headerBlurState)
            HycoChromeBlurMode.TRANSLUCENT_FALLBACK -> Modifier.background(headerBlurState.translucentSurfaceColor)
            HycoChromeBlurMode.SOLID -> Modifier.background(HycoTheme.colors.surface.copy(alpha = 0.96f))
        }
        val showHeaderHairline = headerBlurState.mode != HycoChromeBlurMode.SOLID
        Box(modifier = Modifier.fillMaxWidth()) {
            if (headerBlurAlpha > 0.005f) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = headerBlurAlpha },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(headerBgModifier),
                    )
                }
                if (showHeaderHairline) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(0.5.dp)
                            .graphicsLayer { alpha = headerBlurAlpha }
                            .background(headerBlurState.hairlineDividerColor),
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(ABOUT_HEADER_HEIGHT)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HycoIconButton(onClick = onBack) {
                    HycoIcon(
                        imageVector = HycoIcons.ArrowBack,
                        contentDescription = "戻る",
                        tint = HycoTheme.colors.onSurface,
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                HycoText(
                    text = SettingsGroupId.ABOUT.title,
                    style = HycoTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = HycoTheme.colors.onSurface,
                    modifier = Modifier.alpha(((scrollProgress - 0.3f) / 0.5f).coerceIn(0f, 1f)),
                )
            }
        }
    }
}

private fun resolveInstalledVersionCode(context: Context): Long =
    runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_META_DATA)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
    }.getOrDefault(0L)
