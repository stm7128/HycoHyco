package com.github.stm7128.hycohyco.ui.designsystem.icons

import androidx.compose.ui.graphics.vector.ImageVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.Alarm
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.Clear
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.CloudFill
import top.yukonga.miuix.kmp.icon.extended.Contacts
import top.yukonga.miuix.kmp.icon.extended.ContactsCircle
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Download
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.ExpandLess
import top.yukonga.miuix.kmp.icon.extended.ExpandMore
import top.yukonga.miuix.kmp.icon.extended.Favorites
import top.yukonga.miuix.kmp.icon.extended.FavoritesFill
import top.yukonga.miuix.kmp.icon.extended.FileDownloads
import top.yukonga.miuix.kmp.icon.extended.Folder
import top.yukonga.miuix.kmp.icon.extended.Forward
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.icon.extended.Lock
import top.yukonga.miuix.kmp.icon.extended.Unlock
import top.yukonga.miuix.kmp.icon.extended.Messages
import top.yukonga.miuix.kmp.icon.extended.More
import top.yukonga.miuix.kmp.icon.extended.Music
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.icon.extended.Pause
import top.yukonga.miuix.kmp.icon.extended.Phone
import top.yukonga.miuix.kmp.icon.extended.Play
import top.yukonga.miuix.kmp.icon.extended.Playlist
import top.yukonga.miuix.kmp.icon.extended.Recent
import top.yukonga.miuix.kmp.icon.extended.Recording
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.extended.Search
import top.yukonga.miuix.kmp.icon.extended.Send
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.icon.extended.Share
import top.yukonga.miuix.kmp.icon.extended.Sidebar
import top.yukonga.miuix.kmp.icon.extended.Sort
import top.yukonga.miuix.kmp.icon.extended.Theme
import top.yukonga.miuix.kmp.icon.extended.Tune
import top.yukonga.miuix.kmp.icon.extended.Update
import top.yukonga.miuix.kmp.icon.extended.UploadCloud
import top.yukonga.miuix.kmp.icon.extended.VolumeOff
import top.yukonga.miuix.kmp.icon.extended.VolumeUp
import top.yukonga.miuix.kmp.icon.extended.WorldClock

/**
 * HyperOS (Miuix) モードで利用可能な MiuixIcons 収録分マッピング（`ui/designsystem/` 内隔離）。
 * 未収録アイコンは [HycoMaterialIconMap] へフォールバックする。
 */
internal object HycoMiuixIconMap {
    val accessTime: ImageVector get() = MiuixIcons.WorldClock
    val accountCircle: ImageVector get() = MiuixIcons.ContactsCircle
    val add: ImageVector get() = MiuixIcons.Add
    val arrowBack: ImageVector get() = MiuixIcons.Back
    val arrowDropDown: ImageVector get() = MiuixIcons.ExpandMore
    val arrowForward: ImageVector get() = MiuixIcons.Forward
    val arrowForwardIos: ImageVector get() = MiuixIcons.ChevronForward
    val audioFile: ImageVector get() = MiuixIcons.Music
    val autorenew: ImageVector get() = MiuixIcons.Refresh
    val chatBubbleOutline: ImageVector get() = MiuixIcons.Messages
    val check: ImageVector get() = MiuixIcons.Ok
    val clear: ImageVector get() = MiuixIcons.Clear
    val close: ImageVector get() = MiuixIcons.Close
    val cloudDone: ImageVector get() = MiuixIcons.CloudFill
    val colorLens: ImageVector get() = MiuixIcons.Theme
    val comment: ImageVector get() = MiuixIcons.Messages
    val contentCopy: ImageVector get() = MiuixIcons.Copy
    val delete: ImageVector get() = MiuixIcons.Delete
    val deleteOutline: ImageVector get() = MiuixIcons.Delete
    val download: ImageVector get() = MiuixIcons.Download
    val edit: ImageVector get() = MiuixIcons.Edit
    val favorite: ImageVector get() = MiuixIcons.FavoritesFill
    val favoriteBorder: ImageVector get() = MiuixIcons.Favorites
    val fileDownload: ImageVector get() = MiuixIcons.FileDownloads
    val fileUpload: ImageVector get() = MiuixIcons.UploadCloud
    val folder: ImageVector get() = MiuixIcons.Folder
    val history: ImageVector get() = MiuixIcons.Recent
    val info: ImageVector get() = MiuixIcons.Info
    val keyboardArrowDown: ImageVector get() = MiuixIcons.ExpandMore
    val keyboardArrowUp: ImageVector get() = MiuixIcons.ExpandLess
    val lock: ImageVector get() = MiuixIcons.Lock
    val unlock: ImageVector get() = MiuixIcons.Unlock
    val moreVert: ImageVector get() = MiuixIcons.More
    val musicNote: ImageVector get() = MiuixIcons.Music
    val pause: ImageVector get() = MiuixIcons.Pause
    val person: ImageVector get() = MiuixIcons.Contacts
    val phoneAndroid: ImageVector get() = MiuixIcons.Phone
    val playArrow: ImageVector get() = MiuixIcons.Play
    val playlistPlay: ImageVector get() = MiuixIcons.Playlist
    val refresh: ImageVector get() = MiuixIcons.Refresh
    val schedule: ImageVector get() = MiuixIcons.Alarm
    val search: ImageVector get() = MiuixIcons.Search
    val send: ImageVector get() = MiuixIcons.Send
    val settings: ImageVector get() = MiuixIcons.Settings
    val share: ImageVector get() = MiuixIcons.Share
    val swapVert: ImageVector get() = MiuixIcons.Sort
    val sync: ImageVector get() = MiuixIcons.Update
    val tune: ImageVector get() = MiuixIcons.Tune
    val videoLibrary: ImageVector get() = MiuixIcons.Playlist
    val videocam: ImageVector get() = MiuixIcons.Recording
    val viewSidebar: ImageVector get() = MiuixIcons.Sidebar
    val volumeMute: ImageVector get() = MiuixIcons.VolumeOff
    val volumeUp: ImageVector get() = MiuixIcons.VolumeUp
}
