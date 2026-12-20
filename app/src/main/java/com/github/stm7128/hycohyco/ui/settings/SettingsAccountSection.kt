package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.settings.search.SettingId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCatalog
import com.github.stm7128.hycohyco.ui.settings.search.SettingsCategoryId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchTarget
import com.github.stm7128.hycohyco.ui.settings.search.settingsSearchAnchor
import com.github.stm7128.hycohyco.ui.user.UserDetailSheet

/**
 * 設定画面のニコニコアカウントセクション。
 */
@Composable
internal fun SettingsAccountSection(
    userSession: UserSession,
    onLoginClick: () -> Unit,
    onLogoutClick: () -> Unit,
    onProfileClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    HycoPreferenceSection(
        title = SettingsCatalog.titleOf(SettingsCategoryId.ACCOUNT),
        modifier = modifier.settingsSearchAnchor(SettingsSearchTarget.Category(SettingsCategoryId.ACCOUNT)),
    ) {
        NicoAccountCard(
            userSession = userSession,
            wrapInCard = false,
            onLoginClick = onLoginClick,
            onLogoutClick = onLogoutClick,
            onProfileClick = onProfileClick,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.ACCOUNT_CARD)),
        )
    }
}

/**
 * アカウントセクションに紐付くログイン・マイプロフィール表示オーバーレイ群。
 */
@Composable
internal fun SettingsAccountOverlays(
    isLoginSheetVisible: Boolean,
    profileUserId: Long?,
    authRepository: AuthRepository,
    onDismissLoginSheet: () -> Unit,
    onLoginSuccess: () -> Unit,
    onDismissProfile: () -> Unit,
    onPlayVideo: (String) -> Unit,
    onOpenShort: (String, List<VideoSummary>) -> Unit,
) {
    LoginSheet(
        visible = isLoginSheetVisible,
        authRepository = authRepository,
        onDismissRequest = onDismissLoginSheet,
        onLoginSuccess = { onLoginSuccess() },
    )

    HycoAnimatedOverlaySlot(targetState = profileUserId) { visible, userId, onDismissFinished ->
        UserDetailSheet(
            visible = visible,
            userId = userId,
            onDismissRequest = onDismissProfile,
            onVideoClick = onPlayVideo,
            onShortClick = { videoId, queue ->
                onDismissProfile()
                onOpenShort(videoId, queue)
            },
            onDismissFinished = onDismissFinished,
        )
    }
}
