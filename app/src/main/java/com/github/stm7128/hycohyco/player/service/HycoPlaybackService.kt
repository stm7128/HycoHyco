package com.github.stm7128.hycohyco.player.service

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.github.stm7128.hycohyco.player.NicoPlaybackManager
import com.github.stm7128.hycohyco.ui.MainActivity
import org.koin.android.ext.android.inject

/**
 * バックグラウンド再生・メディア通知コントロール・HyperOS スーパー島表示を司る Foreground Service
 *
 * Media3 の [MediaSessionService] を継承し、以下を実行する：
 * 1. [HycoMediaNotificationProvider] を設定し、`MediaStyle` 通知と通知チャネルを管理
 * 2. 通知・スーパー島タップ時に [MainActivity] を開く `sessionActivity` ([PendingIntent]) を設定
 * 3. `addSession` を明示的に呼び出し、Media3 内部の通知管理ライフサイクルを即時有効化
 */
class HycoPlaybackService : MediaSessionService() {

    private val playbackManager: NicoPlaybackManager by inject()
    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        // 1. カスタム通知プロバイダーを登録（セッション追加より先に設定）
        setMediaNotificationProvider(HycoMediaNotificationProvider(this))

        // 2. 通知やスーパー島（Dynamic Island）タップ時にアプリ画面へ復帰する PendingIntent
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // 3. ExoPlayer と紐づく MediaSession を構築し、MediaSessionService に明示登録
        val session = MediaSession.Builder(this, playbackManager.exoPlayer)
            .setSessionActivity(sessionActivityPendingIntent)
            .setPeriodicPositionUpdateEnabled(true)
            .build()

        mediaSession = session
        addSession(session)
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession.takeIf { controllerInfo.isTrusted || controllerInfo.uid == android.os.Process.myUid() }
    }

    @OptIn(UnstableApi::class)
    override fun onTaskRemoved(rootIntent: Intent?) {
        // ユーザーがタスク一覧からアプリアイコンをスワイプ終了した場合
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
