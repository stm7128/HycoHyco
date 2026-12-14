package com.github.stm7128.hycohyco.ui.user

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.OwnerProfile
import com.github.stm7128.hycohyco.domain.model.formatRegisteredVersionLabel
import com.github.stm7128.hycohyco.ui.common.HycoAsyncImage
import com.github.stm7128.hycohyco.ui.common.HycoFollowButton
import com.github.stm7128.hycohyco.ui.common.HycoShareUtils
import com.github.stm7128.hycohyco.ui.common.HycoUrlShareSheet
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.player.DescriptionLinkHandlers
import com.github.stm7128.hycohyco.ui.player.DescriptionLinkParser
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * ユーザー詳細画面のプロフィールヘッダー
 */
@Composable
fun UserHeaderSection(
    userId: Long,
    profile: OwnerProfile?,
    fallbackName: String,
    followeesCount: Int,
    followersCount: Int,
    onClose: () -> Unit,
    onPlayVideo: (String) -> Unit,
    onFolloweesClick: () -> Unit,
    onFollowersClick: () -> Unit,
    onUserClick: (Long) -> Unit,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    isFollowed: Boolean = false,
    isFollowSubmitting: Boolean = false,
    isSelfUser: Boolean = false,
    isLoading: Boolean = false,
    followFeedbackMessage: String? = null,
    onToggleFollow: () -> Unit = {},
    onDismissFollowFeedback: () -> Unit = {}
) {
    val colors = HycoTheme.colors
    var isDescExpanded by remember(userId) { mutableStateOf(false) }
    var showShareSheet by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                val icon = profile?.iconUrl.orEmpty()
                if (icon.isNotBlank()) {
                    HycoAsyncImage(
                        url = icon,
                        contentDescription = "ユーザーアイコン",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(56.dp).clip(CircleShape)
                    )
                } else {
                    HycoIcon(
                        HycoIcons.AccountCircle,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(56.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column {
                    val displayName = profile?.nickname?.takeIf { it.isNotBlank() }
                        ?: fallbackName.takeIf { it.isNotBlank() }
                        ?: "ユーザー $userId"
                    HycoText(
                        text = displayName,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    val versionLabel = formatRegisteredVersionLabel(profile?.registeredVersion)
                    val isPremium = profile?.isPremium
                    val idText = buildString {
                        append("ID: ")
                        append(userId)
                        if (versionLabel.isNotEmpty()) {
                            append(' ')
                            append(versionLabel)
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        HycoText(
                            text = idText,
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariant,
                        )
                        if (isPremium != null) {
                            HycoText(
                                text = if (isPremium) "プレミアム会員" else "一般会員",
                                fontSize = 12.sp,
                                fontWeight = if (isPremium) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isPremium) colors.nicoruAccent else colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                HycoIconButton(onClick = { showShareSheet = true }) {
                    HycoIcon(
                        imageVector = HycoIcons.Share,
                        contentDescription = "共有",
                        tint = colors.onSurfaceVariant
                    )
                }
                HycoIconButton(onClick = onClose) {
                    HycoIcon(HycoIcons.Close, contentDescription = "閉じる")
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val displayFollowerCount = profile?.followerCount
                    ?: if (!isLoading) followersCount.toLong() else null
                val displayFolloweeCount = profile?.followeeCount
                    ?: if (!isLoading) followeesCount.toLong() else null

                if (displayFollowerCount != null) {
                    HycoText(
                        text = "フォロワー: ${displayFollowerCount}人 ›",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                        modifier = Modifier.clickable { onFollowersClick() }
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                }
                if (displayFolloweeCount != null) {
                    HycoText(
                        text = "フォロー中: ${displayFolloweeCount}人 ›",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                        modifier = Modifier.clickable { onFolloweesClick() }
                    )
                }
            }

            if (!isLoading && !isSelfUser && userId > 0L) {
                Spacer(modifier = Modifier.width(8.dp))
                HycoFollowButton(
                    isFollowed = isFollowed,
                    isSubmitting = isFollowSubmitting,
                    onClick = onToggleFollow
                )
            }
        }

        if (!followFeedbackMessage.isNullOrBlank()) {
            HycoText(
                text = followFeedbackMessage,
                fontSize = 12.sp,
                color = colors.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onDismissFollowFeedback() }
                    .padding(top = 4.dp)
            )
        }

        if (profile?.description?.isNotBlank() == true) {
            val linkColor = colors.primary
            val annotated = remember(profile.description, linkColor) {
                DescriptionLinkParser.parseDescription(
                    rawHtml = profile.description,
                    handlers = DescriptionLinkHandlers(
                        onPlayVideo = onPlayVideo,
                        onUserClick = onUserClick,
                        onOpenUrl = onOpenUrl
                    ),
                    linkColor = linkColor
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            HycoText(
                text = annotated,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = colors.onSurfaceVariant,
                maxLines = if (isDescExpanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { isDescExpanded = !isDescExpanded }
            )
        }
    }

    val shareTitle = profile?.nickname?.takeIf { it.isNotBlank() }
        ?: fallbackName.takeIf { it.isNotBlank() }
        ?: "ユーザー $userId"
    HycoUrlShareSheet(
        visible = showShareSheet,
        headerTitle = "ユーザーを共有",
        title = shareTitle,
        url = HycoShareUtils.userUrl(userId),
        rawId = userId.toString(),
        idLabel = "ユーザーID",
        onDismissRequest = { showShareSheet = false }
    )
}
