package com.github.stm7128.hycohyco.ui.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import android.widget.RemoteViews
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionSendBroadcast
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.github.stm7128.hycohyco.R
import com.github.stm7128.hycohyco.ui.MainActivity

/**
 * API 31 未満端末向けウィジェット M3 カラースキーム。
 */
private object HycoWidgetColorScheme {
    private val accessibleBrandBlue = Color(0xFF0066CC)
    val colors = ColorProviders(
        light = lightColorScheme(primary = accessibleBrandBlue, onPrimary = Color.White),
        dark = darkColorScheme(primary = accessibleBrandBlue, onPrimary = Color.White),
    )
}

/**
 * ホーム画面から再生中の動画情報確認および再生/一時停止・10秒スキップ操作を行う Glance ウィジェット
 * (Jetpack Compose Glance 1.2.0 準拠)
 */
class HycoPlayerWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition
    override val sizeMode: SizeMode = SizeMode.Responsive(RESPONSIVE_BUCKETS)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<Preferences>()
            val isPlaying = prefs[HycoPlayerWidgetKeys.KEY_IS_PLAYING] ?: false
            val hasMedia = prefs[HycoPlayerWidgetKeys.KEY_HAS_MEDIA] ?: false
            val title = prefs[HycoPlayerWidgetKeys.KEY_TITLE] ?: ""
            val artist = prefs[HycoPlayerWidgetKeys.KEY_ARTIST] ?: ""
            val videoId = prefs[HycoPlayerWidgetKeys.KEY_VIDEO_ID] ?: ""

            val openAppAction = actionStartActivity<MainActivity>()
            val showAppBadge = LocalSize.current.width >= MEDIUM_SIZE.width

            GlanceTheme(
                colors = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    GlanceTheme.colors
                } else {
                    HycoWidgetColorScheme.colors
                }
            ) {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .appWidgetBackground()
                        .background(GlanceTheme.colors.widgetBackground)
                        .cornerRadius(16.dp)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = GlanceModifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 1. アプリアイコン（幅に余裕がある場合のみ表示・48dp タッチ領域）
                        if (showAppBadge) {
                            Box(
                                modifier = GlanceModifier
                                    .size(48.dp)
                                    .cornerRadius(12.dp)
                                    .background(GlanceTheme.colors.primaryContainer)
                                    .clickable(openAppAction),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    provider = ImageProvider(R.mipmap.ic_launcher),
                                    contentDescription = "HycoHyco",
                                    modifier = GlanceModifier.size(36.dp)
                                )
                            }

                            Spacer(modifier = GlanceModifier.width(10.dp))
                        }

                        // 2. 動画情報エリア（タップでアプリ復帰）
                        Column(
                            modifier = GlanceModifier
                                .defaultWeight()
                                .fillMaxHeight()
                                .clickable(openAppAction),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (hasMedia && title.isNotBlank()) title else "動画を再生していません",
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSurface,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                            Spacer(modifier = GlanceModifier.height(2.dp))
                            Text(
                                text = if (hasMedia) {
                                    if (artist.isNotBlank()) artist else (if (videoId.isNotBlank()) videoId else "再生中")
                                } else {
                                    "タップして HycoHyco を開く"
                                },
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSurfaceVariant,
                                    fontSize = 11.sp
                                ),
                                maxLines = 1
                            )
                        }

                        Spacer(modifier = GlanceModifier.width(6.dp))

                        // 3. メディア操作ボタン群（全ボタン 48dp タッチターゲット確保）
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // 10秒巻き戻し
                            val rewIntent = Intent(context, HycoPlayerWidgetReceiver::class.java).apply {
                                action = HycoPlayerWidgetKeys.ACTION_SEEK_BACKWARD
                            }
                            Box(
                                modifier = GlanceModifier
                                    .size(48.dp)
                                    .cornerRadius(24.dp)
                                    .clickable(actionSendBroadcast(rewIntent)),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    provider = ImageProvider(android.R.drawable.ic_media_rew),
                                    contentDescription = "10秒戻る",
                                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                                    modifier = GlanceModifier.size(20.dp)
                                )
                            }

                            // 再生 / 一時停止
                            val toggleIntent = Intent(context, HycoPlayerWidgetReceiver::class.java).apply {
                                action = HycoPlayerWidgetKeys.ACTION_TOGGLE_PLAY_PAUSE
                            }
                            val playPauseIconRes = if (isPlaying) {
                                android.R.drawable.ic_media_pause
                            } else {
                                android.R.drawable.ic_media_play
                            }
                            Box(
                                modifier = GlanceModifier
                                    .size(48.dp)
                                    .cornerRadius(24.dp)
                                    .background(GlanceTheme.colors.primary)
                                    .clickable(actionSendBroadcast(toggleIntent)),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    provider = ImageProvider(playPauseIconRes),
                                    contentDescription = if (isPlaying) "一時停止" else "再生",
                                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary),
                                    modifier = GlanceModifier.size(22.dp)
                                )
                            }

                            // 10秒早送り
                            val ffIntent = Intent(context, HycoPlayerWidgetReceiver::class.java).apply {
                                action = HycoPlayerWidgetKeys.ACTION_SEEK_FORWARD
                            }
                            Box(
                                modifier = GlanceModifier
                                    .size(48.dp)
                                    .cornerRadius(24.dp)
                                    .clickable(actionSendBroadcast(ffIntent)),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    provider = ImageProvider(android.R.drawable.ic_media_ff),
                                    contentDescription = "10秒進む",
                                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                                    modifier = GlanceModifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onCompositionError(
        context: Context,
        glanceId: GlanceId,
        appWidgetId: Int,
        throwable: Throwable,
    ) {
        Log.e(TAG, "ウィジェット描画中にエラーが発生しました (id=$appWidgetId)", throwable)
        try {
            val fallback = RemoteViews(context.packageName, android.R.layout.simple_list_item_1).apply {
                setTextViewText(android.R.id.text1, "HycoHyco ウィジェットを読み込めませんでした")
            }
            AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, fallback)
        } catch (fallbackError: Throwable) {
            Log.w(TAG, "フォールバックウィジェット更新に失敗しました", fallbackError)
        }
    }

    companion object {
        private const val TAG = "HycoPlayerWidget"
        private val COMPACT_SIZE = DpSize(180.dp, 80.dp)
        private val MEDIUM_SIZE = DpSize(260.dp, 80.dp)
        private val RESPONSIVE_BUCKETS = setOf(COMPACT_SIZE, MEDIUM_SIZE)
    }
}
