package com.github.stm7128.hycohyco.ui.designsystem.icons

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.vector.ImageVector
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode

/**
 * HycoHyco 統合セマンティックアイコンレジストリ。
 *
 * `HYPER_OS` モード時は `MiuixIcons` 収録アイコンを返し、未収録分は `ui/designsystem/` 内に隔離された
 * フォールバック定義を返却することで、機能画面から Material Icons 直接参照を完全に排除する。
 */
object HycoIcons {
    @Composable @ReadOnlyComposable
    private fun pick(miuix: ImageVector, material: ImageVector): ImageVector =
        if (LocalAppThemeMode.current == AppThemeMode.HYPER_OS) miuix else material

    // ナビゲーション・矢印・展開
    val Add: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.add, HycoMaterialIconMap.add)
    val ArrowBack: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.arrowBack, HycoMaterialIconMap.arrowBack)
    val ArrowDownward: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.arrowDownward
    val ArrowDropDown: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.arrowDropDown, HycoMaterialIconMap.arrowDropDown)
    val ArrowForward: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.arrowForward, HycoMaterialIconMap.arrowForward)
    val ArrowForwardIos: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.arrowForwardIos, HycoMaterialIconMap.arrowForwardIos)
    val BarChart: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.barChart
    val KeyboardArrowDown: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.keyboardArrowDown, HycoMaterialIconMap.keyboardArrowDown)
    val KeyboardArrowLeft: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.keyboardArrowLeft
    val KeyboardArrowRight: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.keyboardArrowRight
    val KeyboardArrowUp: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.keyboardArrowUp, HycoMaterialIconMap.keyboardArrowUp)

    // 操作・UI・状態
    val Autorenew: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.autorenew, HycoMaterialIconMap.autorenew)
    val Check: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.check, HycoMaterialIconMap.check)
    val CheckCircle: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.checkCircle
    val Clear: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.clear, HycoMaterialIconMap.clear)
    val Close: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.close, HycoMaterialIconMap.close)
    val ContentCopy: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.contentCopy, HycoMaterialIconMap.contentCopy)
    val Delete: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.delete, HycoMaterialIconMap.delete)
    val DeleteOutline: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.deleteOutline, HycoMaterialIconMap.deleteOutline)
    val DragHandle: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.dragHandle
    val Edit: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.edit, HycoMaterialIconMap.edit)
    val Info: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.info, HycoMaterialIconMap.info)
    val Lock: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.lock, HycoMaterialIconMap.lock)
    val LockOpen: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.unlock, HycoMaterialIconMap.lockOpen)
    val MoreVert: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.moreVert, HycoMaterialIconMap.moreVert)
    val OpenInNew: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.openInNew
    val Refresh: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.refresh, HycoMaterialIconMap.refresh)
    val Search: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.search, HycoMaterialIconMap.search)
    val Send: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.send, HycoMaterialIconMap.send)
    val Settings: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.settings, HycoMaterialIconMap.settings)
    val Share: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.share, HycoMaterialIconMap.share)
    val SwapVert: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.swapVert, HycoMaterialIconMap.swapVert)
    val Sync: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.sync, HycoMaterialIconMap.sync)
    val SyncDisabled: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.syncDisabled
    val Tune: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.tune, HycoMaterialIconMap.tune)

    // 認証・ファイル・端末・設定
    val CloudDone: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.cloudDone, HycoMaterialIconMap.cloudDone)
    val ColorLens: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.colorLens, HycoMaterialIconMap.colorLens)
    val Download: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.download, HycoMaterialIconMap.download)
    val DownloadDone: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.downloadDone
    val FileDownload: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.fileDownload, HycoMaterialIconMap.fileDownload)
    val FileUpload: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.fileUpload, HycoMaterialIconMap.fileUpload)
    val Folder: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.folder, HycoMaterialIconMap.folder)
    val Key: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.key
    val Language: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.language
    val Login: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.login
    val Logout: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.logout
    val Numbers: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.numbers
    val PhoneAndroid: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.phoneAndroid, HycoMaterialIconMap.phoneAndroid)

    // ユーザー・評価・ライブラリ・時間
    val AccessTime: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.accessTime, HycoMaterialIconMap.accessTime)
    val AccountCircle: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.accountCircle, HycoMaterialIconMap.accountCircle)
    val Bookmark: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.bookmark
    val Favorite: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.favorite, HycoMaterialIconMap.favorite)
    val FavoriteBorder: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.favoriteBorder, HycoMaterialIconMap.favoriteBorder)
    val History: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.history, HycoMaterialIconMap.history)
    val Person: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.person, HycoMaterialIconMap.person)
    val PlaylistAdd: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.playlistAdd
    val PlaylistPlay: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.playlistPlay, HycoMaterialIconMap.playlistPlay)
    val QueueMusic: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.queueMusic
    val QueuePlayNext: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.queuePlayNext
    val Schedule: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.schedule, HycoMaterialIconMap.schedule)
    val SentimentSatisfied: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.sentimentSatisfied
    val SentimentSatisfiedAlt: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.sentimentSatisfiedAlt
    val SkipNext: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.skipNext
    val SkipPrevious: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.skipPrevious
    val Star: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.star
    val ThumbUp: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.thumbUp
    val VideoLibrary: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.videoLibrary, HycoMaterialIconMap.videoLibrary)
    val WatchLater: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.watchLater

    // プレイヤー・コメント・メディア
    val AudioFile: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.audioFile, HycoMaterialIconMap.audioFile)
    val Bolt: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.bolt
    val BrightnessHigh: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.brightnessHigh
    val BrokenImage: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.brokenImage
    val ChatBubbleOutline: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.chatBubbleOutline, HycoMaterialIconMap.chatBubbleOutline)
    val Comment: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.comment, HycoMaterialIconMap.comment)
    val CommentsDisabled: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.commentsDisabled
    val FastForward: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.fastForward
    val FastRewind: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.fastRewind
    val Fullscreen: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.fullscreen
    val FullscreenExit: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.fullscreenExit
    val MusicNote: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.musicNote, HycoMaterialIconMap.musicNote)
    val Pause: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.pause, HycoMaterialIconMap.pause)
    val PictureInPictureAlt: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.pictureInPictureAlt
    val PlayArrow: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.playArrow, HycoMaterialIconMap.playArrow)
    val PlayCircleOutline: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.playCircleOutline
    val Videocam: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.videocam, HycoMaterialIconMap.videocam)
    val ViewSidebar: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.viewSidebar, HycoMaterialIconMap.viewSidebar)
    val Visibility: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.visibility
    val VisibilityOff: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.visibilityOff
    val VolumeDown: ImageVector @Composable @ReadOnlyComposable get() = HycoMaterialIconMap.volumeDown
    val VolumeMute: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.volumeMute, HycoMaterialIconMap.volumeMute)
    val VolumeUp: ImageVector @Composable @ReadOnlyComposable get() = pick(HycoMiuixIconMap.volumeUp, HycoMaterialIconMap.volumeUp)
}
