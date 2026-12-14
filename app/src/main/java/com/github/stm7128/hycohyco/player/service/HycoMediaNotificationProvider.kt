package com.github.stm7128.hycohyco.player.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import com.github.stm7128.hycohyco.R
import com.github.stm7128.hycohyco.player.NicoPlaybackTransitionGuard
import com.google.common.collect.ImmutableList

/** HyperOS スーパー島用共有メタデータ。 */
internal data class HyperOsSuperIslandMetadata(
    val videoId: String,
    val title: String,
    val artist: String,
)

/**
 * [Player.getMediaMetadata]（切替中の仮想状態含む）を優先し、通常時のみ `currentMediaItem` を補完して
 * HyperOS スーパー島用のメタデータを解決する。切替中は旧動画のタイトル・投稿者・ID を参照しない。
 */
internal fun resolveHyperOsSuperIslandMetadata(
    sessionMetadata: MediaMetadata,
    sessionVideoIdOverride: String? = null,
    currentItemMediaId: String? = null,
    currentItemTitle: String? = null,
    currentItemArtist: String? = null,
): HyperOsSuperIslandMetadata? {
    val overrideId = sessionVideoIdOverride?.takeIf { it.isNotBlank() }
        ?: sessionMetadata.extras
            ?.getString(NicoPlaybackTransitionGuard.EXTRA_SESSION_VIDEO_ID)
            ?.takeIf { it.isNotBlank() }
    val sessionTitle = sessionMetadata.title?.toString()?.takeIf { it.isNotBlank() }
    val sessionArtist = sessionMetadata.artist?.toString().orEmpty()
    if (overrideId != null) {
        return HyperOsSuperIslandMetadata(
            videoId = overrideId,
            title = sessionTitle ?: overrideId,
            artist = sessionArtist,
        )
    }
    val itemId = currentItemMediaId?.takeIf { it.isNotBlank() } ?: return null
    val resolvedTitle = sessionTitle
        ?: currentItemTitle?.takeIf { it.isNotBlank() }
        ?: itemId
    val resolvedArtist = sessionArtist.ifBlank { currentItemArtist.orEmpty() }
    return HyperOsSuperIslandMetadata(
        videoId = itemId,
        title = resolvedTitle,
        artist = resolvedArtist,
    )
}

/** HyperOS スーパー島 (`miui.focus.param.media`) JSON 文字列を構築する。 */
internal fun buildHyperOsSuperIslandJson(metadata: HyperOsSuperIslandMetadata): String {
    val shareUrl = "https://www.nicovideo.jp/watch/${metadata.videoId}"
    val content = metadata.artist.ifBlank { "ニコニコ動画" }
    return buildString {
        append("{\"param_v2\":{\"param_island\":{\"shareData\":{")
        append("\"title\":\"").append(escapeJsonString(metadata.title)).append("\",")
        append("\"content\":\"").append(escapeJsonString(content)).append("\",")
        append("\"shareContent\":\"").append(escapeJsonString(shareUrl)).append("\"")
        append("}}}}")
    }
}

private fun escapeJsonString(value: String): String = buildString(value.length + 8) {
    for (ch in value) {
        when (ch) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
        }
    }
}

/**
 * HycoHyco 用カスタムメディア通知プロバイダー
 *
 * Media3 標準の [DefaultMediaNotificationProvider] を委譲ラップし、以下を担う：
 * 1. Android 8.0+ の再生用通知チャネル (`hyco_playback_channel`) の確実な作成
 * 2. 通知小アイコン（アプリアイコン `R.drawable.ic_launcher_foreground`）の適用
 * 3. Xiaomi HyperOS 3「スーパー島（焦点通知 / Dynamic Island）」向けの拡張メタデータ
 *    (`miui.focus.param.media`) の付与
 */
@OptIn(UnstableApi::class)
class HycoMediaNotificationProvider(
    context: Context
) : MediaNotification.Provider {

    companion object {
        const val CHANNEL_ID = "hyco_playback_channel"
        const val NOTIFICATION_ID = 1001
        private const val EXTRA_MIUI_FOCUS_MEDIA = "miui.focus.param.media"
    }

    init {
        ensureNotificationChannel(context)
    }

    private val delegate: DefaultMediaNotificationProvider =
        DefaultMediaNotificationProvider.Builder(context)
            .setChannelId(CHANNEL_ID)
            .setChannelName(R.string.playback_channel_name)
            .setNotificationId(NOTIFICATION_ID)
            .build()
            .apply {
                setSmallIcon(R.drawable.ic_launcher_foreground)
            }

    override fun createNotification(
        mediaSession: MediaSession,
        customLayout: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback
    ): MediaNotification {
        val mediaNotification = delegate.createNotification(
            mediaSession,
            customLayout,
            actionFactory,
            onNotificationChangedCallback
        )
        attachHyperOsSuperIslandExtras(mediaNotification.notification, mediaSession)
        return mediaNotification
    }

    override fun handleCustomCommand(
        session: MediaSession,
        action: String,
        extras: Bundle
    ): Boolean {
        return delegate.handleCustomCommand(session, action, extras)
    }

    override fun getNotificationChannelInfo(): MediaNotification.Provider.NotificationChannelInfo {
        return delegate.notificationChannelInfo
    }

    /**
     * Android 8.0 以降向けにバックグラウンド再生用の通知チャネルを登録する
     */
    private fun ensureNotificationChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.playback_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "動画・音声のバックグラウンド再生コントロールおよびスーパー島表示"
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    /**
     * Xiaomi HyperOS 3/4 の「スーパー島（焦点通知）」および島上ドラッグ共有に対応する拡張 JSON を付与する
     */
    private fun attachHyperOsSuperIslandExtras(
        notification: Notification,
        mediaSession: MediaSession
    ) {
        val player = mediaSession.player
        val currentItem = player.currentMediaItem
        val resolved = resolveHyperOsSuperIslandMetadata(
            sessionMetadata = player.mediaMetadata,
            currentItemMediaId = currentItem?.mediaId,
            currentItemTitle = currentItem?.mediaMetadata?.title?.toString(),
            currentItemArtist = currentItem?.mediaMetadata?.artist?.toString(),
        ) ?: return

        try {
            notification.extras.putString(EXTRA_MIUI_FOCUS_MEDIA, buildHyperOsSuperIslandJson(resolved))
        } catch (_: Exception) {
            // 通知 extras 設定失敗時は標準の MediaStyle 通知として継続
        }
    }
}
