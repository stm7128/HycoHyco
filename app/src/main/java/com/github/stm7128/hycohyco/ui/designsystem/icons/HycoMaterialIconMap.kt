package com.github.stm7128.hycohyco.ui.designsystem.icons

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.ViewSidebar
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.CommentsDisabled
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SentimentSatisfied
import androidx.compose.material.icons.filled.SentimentSatisfiedAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SyncDisabled
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Material You モード用および MiuixIcons 未収録分のフォールバック定義（`ui/designsystem/` 内隔離）。
 */
internal object HycoMaterialIconMap {
    val accessTime: ImageVector get() = Icons.Default.AccessTime
    val accountCircle: ImageVector get() = Icons.Default.AccountCircle
    val add: ImageVector get() = Icons.Default.Add
    val arrowBack: ImageVector get() = Icons.AutoMirrored.Filled.ArrowBack
    val arrowDownward: ImageVector get() = Icons.Default.ArrowDownward
    val arrowDropDown: ImageVector get() = Icons.Default.ArrowDropDown
    val arrowForward: ImageVector get() = Icons.AutoMirrored.Filled.ArrowForward
    val arrowForwardIos: ImageVector get() = Icons.AutoMirrored.Filled.ArrowForwardIos
    val audioFile: ImageVector get() = Icons.Default.AudioFile
    val autorenew: ImageVector get() = Icons.Default.Autorenew
    val barChart: ImageVector get() = Icons.Default.BarChart
    val bolt: ImageVector get() = Icons.Default.Bolt
    val bookmark: ImageVector get() = Icons.Default.Bookmark
    val brightnessHigh: ImageVector get() = Icons.Default.BrightnessHigh
    val brokenImage: ImageVector get() = Icons.Default.BrokenImage
    // Material You 全体で Filled トーンへ統一し、同義エイリアス（Comment / Delete）の視覚差異をなくす
    val chatBubbleOutline: ImageVector get() = Icons.AutoMirrored.Filled.Comment
    val check: ImageVector get() = Icons.Default.Check
    val checkCircle: ImageVector get() = Icons.Default.CheckCircle
    val clear: ImageVector get() = Icons.Default.Clear
    val close: ImageVector get() = Icons.Default.Close
    val cloudDone: ImageVector get() = Icons.Default.CloudDone
    val colorLens: ImageVector get() = Icons.Default.ColorLens
    val comment: ImageVector get() = Icons.AutoMirrored.Filled.Comment
    val commentsDisabled: ImageVector get() = Icons.Default.CommentsDisabled
    val contentCopy: ImageVector get() = Icons.Default.ContentCopy
    val delete: ImageVector get() = Icons.Default.Delete
    val deleteOutline: ImageVector get() = Icons.Default.Delete
    val download: ImageVector get() = Icons.Default.Download
    val downloadDone: ImageVector get() = Icons.Default.DownloadDone
    val dragHandle: ImageVector get() = Icons.Default.DragHandle
    val edit: ImageVector get() = Icons.Default.Edit
    val fastForward: ImageVector get() = Icons.Default.FastForward
    val fastRewind: ImageVector get() = Icons.Default.FastRewind
    val favorite: ImageVector get() = Icons.Default.Favorite
    val favoriteBorder: ImageVector get() = Icons.Default.FavoriteBorder
    val fileDownload: ImageVector get() = Icons.Default.FileDownload
    val fileUpload: ImageVector get() = Icons.Default.FileUpload
    val folder: ImageVector get() = Icons.Default.Folder
    val fullscreen: ImageVector get() = Icons.Default.Fullscreen
    val fullscreenExit: ImageVector get() = Icons.Default.FullscreenExit
    val history: ImageVector get() = Icons.Default.History
    val info: ImageVector get() = Icons.Default.Info
    val key: ImageVector get() = Icons.Default.Key
    val keyboardArrowDown: ImageVector get() = Icons.Default.KeyboardArrowDown
    val keyboardArrowLeft: ImageVector get() = Icons.AutoMirrored.Filled.KeyboardArrowLeft
    val keyboardArrowRight: ImageVector get() = Icons.AutoMirrored.Filled.KeyboardArrowRight
    val keyboardArrowUp: ImageVector get() = Icons.Default.KeyboardArrowUp
    val language: ImageVector get() = Icons.Default.Language
    val lock: ImageVector get() = Icons.Default.Lock
    val lockOpen: ImageVector get() = Icons.Default.LockOpen
    val login: ImageVector get() = Icons.AutoMirrored.Filled.Login
    val logout: ImageVector get() = Icons.AutoMirrored.Filled.Logout
    val moreVert: ImageVector get() = Icons.Default.MoreVert
    val musicNote: ImageVector get() = Icons.Default.MusicNote
    val numbers: ImageVector get() = Icons.Default.Numbers
    val openInNew: ImageVector get() = Icons.AutoMirrored.Filled.OpenInNew
    val pause: ImageVector get() = Icons.Default.Pause
    val person: ImageVector get() = Icons.Default.Person
    val phoneAndroid: ImageVector get() = Icons.Default.PhoneAndroid
    val pictureInPictureAlt: ImageVector get() = Icons.Default.PictureInPictureAlt
    val playArrow: ImageVector get() = Icons.Default.PlayArrow
    val playCircleOutline: ImageVector get() = Icons.Default.PlayCircleOutline
    val playlistAdd: ImageVector get() = Icons.AutoMirrored.Filled.PlaylistAdd
    val playlistPlay: ImageVector get() = Icons.AutoMirrored.Filled.PlaylistPlay
    val queueMusic: ImageVector get() = Icons.AutoMirrored.Filled.QueueMusic
    val queuePlayNext: ImageVector get() = Icons.Default.QueuePlayNext
    val refresh: ImageVector get() = Icons.Default.Refresh
    val schedule: ImageVector get() = Icons.Default.Schedule
    val search: ImageVector get() = Icons.Default.Search
    val send: ImageVector get() = Icons.AutoMirrored.Filled.Send
    val sentimentSatisfied: ImageVector get() = Icons.Default.SentimentSatisfied
    val sentimentSatisfiedAlt: ImageVector get() = Icons.Default.SentimentSatisfiedAlt
    val settings: ImageVector get() = Icons.Default.Settings
    val share: ImageVector get() = Icons.Default.Share
    val skipNext: ImageVector get() = Icons.Default.SkipNext
    val skipPrevious: ImageVector get() = Icons.Default.SkipPrevious
    val star: ImageVector get() = Icons.Default.Star
    val swapVert: ImageVector get() = Icons.Default.SwapVert
    val sync: ImageVector get() = Icons.Default.Sync
    val syncDisabled: ImageVector get() = Icons.Default.SyncDisabled
    val thumbUp: ImageVector get() = Icons.Default.ThumbUp
    val tune: ImageVector get() = Icons.Default.Tune
    val videoLibrary: ImageVector get() = Icons.Default.VideoLibrary
    val videocam: ImageVector get() = Icons.Default.Videocam
    val viewSidebar: ImageVector get() = Icons.AutoMirrored.Filled.ViewSidebar
    val visibility: ImageVector get() = Icons.Default.Visibility
    val visibilityOff: ImageVector get() = Icons.Default.VisibilityOff
    val volumeDown: ImageVector get() = Icons.AutoMirrored.Filled.VolumeDown
    val volumeMute: ImageVector get() = Icons.AutoMirrored.Filled.VolumeMute
    val volumeUp: ImageVector get() = Icons.AutoMirrored.Filled.VolumeUp
    val watchLater: ImageVector get() = Icons.Default.WatchLater
}
