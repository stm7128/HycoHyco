package com.github.stm7128.hycohyco.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.ui.common.LocalLoginLauncher
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPullToRefreshBox
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 公式マイリスト一覧表示
 */
@Composable
fun CloudMylistListView(
    mylists: List<CloudMylist>,
    isLoading: Boolean,
    onMylistClick: (CloudMylist) -> Unit,
    modifier: Modifier = Modifier,
    onRefresh: () -> Unit = {},
    onCreateMylist: ((String, String, Boolean, Long) -> Unit)? = null,
    errorMessage: String? = null,
    bottomPadding: Dp = 0.dp,
    sessionGeneration: Long = 0L,
) {
    var createGeneration by remember(sessionGeneration) { mutableStateOf<Long?>(null) }
    Column(modifier.fillMaxSize()) {
        if (onCreateMylist != null) {
            HycoButton(
                text = "＋ 新しいマイリストを作成",
                onClick = { createGeneration = sessionGeneration },
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        CloudMylistItems(mylists, isLoading, errorMessage, onMylistClick, onRefresh, bottomPadding, Modifier.weight(1f))
    }
    if (onCreateMylist != null) {
        MylistEditorDialog(createGeneration != null, null, onDismiss = { createGeneration = null }) { name, description, isPublic ->
            val capturedGen = createGeneration
            createGeneration = null
            if (capturedGen != null) onCreateMylist(name, description, isPublic, capturedGen)
        }
    }
}

@Composable
private fun CloudMylistItems(
    mylists: List<CloudMylist>,
    isLoading: Boolean,
    errorMessage: String?,
    onMylistClick: (CloudMylist) -> Unit,
    onRefresh: () -> Unit,
    bottomPadding: Dp,
    modifier: Modifier
) {
    val colors = HycoTheme.colors

    if (isLoading && mylists.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            HycoProgressIndicator(modifier = Modifier.size(36.dp))
        }
        return
    }

    if (mylists.isEmpty() && errorMessage != null) {
        CloudEmptyErrorState(
            errorMessage = errorMessage,
            isRefreshing = isLoading,
            onRetry = onRefresh,
            modifier = modifier
        )
        return
    }

    if (mylists.isEmpty()) {
        HycoPullToRefreshBox(
            isRefreshing = isLoading,
            onRefresh = onRefresh,
            modifier = modifier.fillMaxSize()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item {
                    HycoText(
                        text = "公式マイリストがありません",
                        color = colors.onSurfaceVariant,
                        fontSize = 14.sp
                    )
                }
            }
        }
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (errorMessage != null) {
            CloudInlineErrorBanner(errorMessage = errorMessage, onRetry = onRefresh)
        }
        HycoPullToRefreshBox(
            isRefreshing = isLoading,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxWidth().weight(1f)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomPadding)
            ) {
            items(mylists, key = { it.id }) { mylist ->
                HycoCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    onClick = { onMylistClick(mylist) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HycoIcon(
                            imageVector = HycoIcons.Folder,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                HycoText(
                                    text = mylist.name,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onSurface
                                )
                                if (!mylist.isPublic) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    HycoIcon(
                                        imageVector = HycoIcons.Lock,
                                        contentDescription = "非公開",
                                        tint = colors.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            if (mylist.description.isNotBlank()) {
                                HycoText(
                                    text = mylist.description,
                                    fontSize = 12.sp,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            HycoText(
                                text = "${mylist.itemsCount} 本の動画",
                                fontSize = 11.sp,
                                color = colors.primary
                            )
                        }
                        HycoIcon(
                            imageVector = HycoIcons.ArrowForwardIos,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
internal fun LoginPromptBox(
    message: String,
    onLoginClick: (() -> Unit)? = LocalLoginLauncher.current,
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HycoText(
                text = message,
                color = HycoTheme.colors.onBackgroundVariant,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
            )
            if (onLoginClick != null) {
                HycoButton(text = "ログインする", onClick = onLoginClick)
            }
        }
    }
}

