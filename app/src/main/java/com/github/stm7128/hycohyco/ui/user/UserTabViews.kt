package com.github.stm7128.hycohyco.ui.user

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.UserSeries
import com.github.stm7128.hycohyco.ui.common.HycoShareUtils
import com.github.stm7128.hycohyco.ui.common.HycoUrlShareSheet
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * ユーザー作成シリーズタブ
 */
@Composable
fun UserSeriesTab(
    seriesList: List<UserSeries>,
    onSeriesClick: (UserSeries) -> Unit = {}
) {
    val colors = HycoTheme.colors
    if (seriesList.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            HycoText("シリーズがありません", color = colors.onSurfaceVariant)
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(seriesList, key = { it.id }) { series ->
                HycoCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(12.dp),
                    onClick = { onSeriesClick(series) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HycoIcon(
                            HycoIcons.VideoLibrary,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            HycoText(text = series.title, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            HycoText(text = "${series.itemsCount} 本の動画", fontSize = 12.sp, color = colors.onSurfaceVariant)
                        }
                        HycoIcon(
                            imageVector = HycoIcons.ArrowForwardIos,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * ユーザー公開マイリストタブ
 */
@Composable
fun UserMylistsTab(
    mylists: List<CloudMylist>,
    onMylistClick: (CloudMylist) -> Unit = {}
) {
    val colors = HycoTheme.colors
    if (mylists.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            HycoText("公開マイリストがありません", color = colors.onSurfaceVariant)
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(mylists, key = { it.id }) { mylist ->
                HycoCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(12.dp),
                    onClick = { onMylistClick(mylist) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HycoIcon(
                            HycoIcons.Folder,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            HycoText(text = mylist.name, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            HycoText(text = "${mylist.itemsCount} 件の動画", fontSize = 12.sp, color = colors.onSurfaceVariant)
                        }
                        HycoIcon(
                            imageVector = HycoIcons.ArrowForwardIos,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * ユーザー詳細内のマイリスト／シリーズ共有オーバーレイホスト。
 */
@Composable
internal fun UserDetailShareSheets(
    showMylistShareSheet: Boolean,
    selectedMylist: CloudMylist?,
    onDismissMylistShare: () -> Unit,
    showSeriesShareSheet: Boolean,
    selectedSeries: UserSeries?,
    onDismissSeriesShare: () -> Unit,
) {
    HycoAnimatedOverlaySlot(
        targetState = if (showMylistShareSheet) selectedMylist else null,
    ) { shareVisible, mylist, onShareDismissFinished ->
        HycoUrlShareSheet(
            visible = shareVisible,
            headerTitle = "マイリストを共有",
            title = mylist.name,
            url = HycoShareUtils.mylistUrl(mylist.id),
            rawId = mylist.id.toString(),
            idLabel = "マイリストID",
            onDismissRequest = onDismissMylistShare,
            onDismissFinished = onShareDismissFinished,
        )
    }

    HycoAnimatedOverlaySlot(
        targetState = if (showSeriesShareSheet) selectedSeries else null,
    ) { shareVisible, series, onShareDismissFinished ->
        HycoUrlShareSheet(
            visible = shareVisible,
            headerTitle = "シリーズを共有",
            title = series.title,
            url = HycoShareUtils.seriesUrl(series.id),
            rawId = series.id.toString(),
            idLabel = "シリーズID",
            onDismissRequest = onDismissSeriesShare,
            onDismissFinished = onShareDismissFinished,
        )
    }
}
