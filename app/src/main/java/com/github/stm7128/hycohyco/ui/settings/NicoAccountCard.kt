package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.ui.common.HycoAsyncImage
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.hycoPreferenceSegmentSurface
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * ニコニコアカウントの状態表示・ログイン/ログアウト操作カード
 */
@Composable
fun NicoAccountCard(
    userSession: UserSession,
    onLoginClick: () -> Unit,
    onLogoutClick: () -> Unit,
    modifier: Modifier = Modifier,
    wrapInCard: Boolean = true,
    onProfileClick: ((Long) -> Unit)? = null
) {
    val content: @Composable () -> Unit = {
        NicoAccountCardContent(
            userSession = userSession,
            onLoginClick = onLoginClick,
            onLogoutClick = onLogoutClick,
            onProfileClick = onProfileClick
        )
    }
    if (wrapInCard) {
        HycoCard(
            modifier = modifier,
            contentPadding = PaddingValues(0.dp)
        ) {
            content()
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .hycoPreferenceSegmentSurface()
        ) {
            content()
        }
    }
}

@Composable
private fun NicoAccountCardContent(
    userSession: UserSession,
    onLoginClick: () -> Unit,
    onLogoutClick: () -> Unit,
    onProfileClick: ((Long) -> Unit)?
) {
    val colors = HycoTheme.colors
    Column(modifier = Modifier.padding(16.dp)) {
            if (userSession.isLoggedIn) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = onProfileClick != null) {
                            onProfileClick?.invoke(userSession.userId)
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (userSession.iconUrl.isNotBlank()) {
                        HycoAsyncImage(
                            url = userSession.iconUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        HycoIcon(
                            imageVector = HycoIcons.AccountCircle,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(48.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            HycoText(
                                text = userSession.nickname,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface
                            )
                            if (userSession.isPremium) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .background(Color(0xFFE53935), RoundedCornerShape(4.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    HycoText(
                                        text = "PREMIUM",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Black
                                    )
                                }
                            }
                        }
                        HycoText(
                            text = "ID: ${userSession.userId} • プロフィールを見る ›",
                            fontSize = 12.sp,
                            color = colors.primary
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    HycoButton(
                        onClick = onLogoutClick,
                        isOutlined = true,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        HycoIcon(HycoIcons.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        HycoText("ログアウト", fontSize = 12.sp)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HycoIcon(
                        imageVector = HycoIcons.AccountCircle,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        HycoText(
                            text = "未ログイン (ゲスト利用中)",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        HycoText(
                            text = "ログインするとセンシティブ動画の解放やあとで見る同期が利用できます",
                            fontSize = 11.sp,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                HycoButton(
                    onClick = onLoginClick,
                    modifier = Modifier.fillMaxWidth().height(42.dp)
                ) {
                    HycoIcon(HycoIcons.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    HycoText("ログインする", fontWeight = FontWeight.Bold)
                }
            }
        }
}
