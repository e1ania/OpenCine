package com.opencapture.opencine.cameracontrols

import com.opencapture.opencine.vocabulary.MediaClipFormatting
import com.opencapture.opencine.vocabulary.MediaFile
import com.opencapture.opencine.vocabulary.MediaKind
import com.opencapture.opencine.vocabulary.MediaLibraryTab

enum class MediaBrowserLayout {
    GRID,
    LIST,
}

enum class MediaThumbnailSize {
    SMALL,
    MEDIUM,
    LARGE,
    ;

    val gridMinimumDp: Int
        get() =
            when (this) {
                SMALL -> 148
                MEDIUM -> 210
                LARGE -> 280
            }

    val gridMaximumDp: Int
        get() =
            when (this) {
                SMALL -> 200
                MEDIUM -> 300
                LARGE -> 380
            }

    val gridIconSizeDp: Int
        get() =
            when (this) {
                SMALL -> 9
                MEDIUM -> 12
                LARGE -> 15
            }

    val accessibilityLabel: String
        get() =
            when (this) {
                SMALL -> "Small thumbnails"
                MEDIUM -> "Medium thumbnails"
                LARGE -> "Large thumbnails"
            }
}

object MediaClipPresentation {
    fun resolutionLabel(resolution: String?): String? {
        if (resolution.isNullOrEmpty()) return null
        val width = resolution.substringBefore('x').toIntOrNull()
        return when {
            width == null -> resolution
            width >= 3840 -> "4K"
            width >= 2560 -> "2.7K"
            width >= 1920 -> "1080p"
            width >= 1280 -> "720p"
            else -> resolution
        }
    }

    fun dateLabel(dateKey: String): String {
        if (dateKey.length != 8) return dateKey
        return "${dateKey.substring(0, 4)}-${dateKey.substring(4, 6)}-${dateKey.substring(6, 8)}"
    }

    fun metadataLine(file: MediaFile, durationOverride: String? = null): String {
        val parts = ArrayList<String>(3)
        resolutionLabel(file.resolution)?.let { parts.add(it) }
        val bytes = MediaClipFormatting.byteLabel(file.sizeBytes)
        if (bytes.isNotEmpty()) parts.add(bytes)
        if (file.kind == MediaKind.VIDEO) {
            parts.add(durationOverride ?: MediaClipFormatting.durationLabel(file.durationSeconds))
        }
        return parts.joinToString(" · ")
    }
}

/** Operator-facing media-browser copy. Never name a sister app. */
object MediaLibraryCopy {
    const val FILTER_EMPTY = "此标签页没有符合筛选条件的项目。"
    const val EMPTY_ALL = "相机上还没有素材。录制一段后下拉刷新。"
    const val EMPTY_FAVORITES = "还没有收藏。给片段加星即可在此找到。"
    const val EMPTY_VIDEOS = "相机上还没有视频。录制一段后下拉刷新。"
    const val EMPTY_PHOTOS = "相机上还没有照片。拍一张后下拉刷新。"
    const val DISCONNECTED = "连接相机后可列出机身上的片段。"
    const val DISCONNECTED_EMPTY_CACHE =
        "这里没有缓存的片段。连接相机后可列出机身上的片段。"
    /**
     * Offline, the gallery shows only clips cached on this phone; the last card listing stays
     * hidden (the documented offline browse: downloaded clips only), and the gallery says so.
     */
    const val DISCONNECTED_CACHED_ONLY = "相机已断开，显示本机缓存的片段。"
    const val BROWSE_HINT = "点按打开 · 按住后拖动可多选"
    const val SELECTING_HINT = "滑动滚动 · 按住或横向拖动可多选"
    const val READING_HINT = "正在读取相机素材…"
    const val LISTING_TITLE = "正在列出相机上的片段…"
    const val FILTER_EMPTY_TITLE = "没有符合条件的片段"
    const val DISCONNECTED_TITLE = "相机已断开"
    const val NO_CACHED_TITLE = "没有缓存的片段"
    const val EMPTY_TITLE = "还没有片段"

    /** The gallery's hint line under its item count (Swift `MonitorMediaGalleryCopy.galleryHint`). */
    fun galleryHint(fetching: Boolean, selecting: Boolean, isLive: Boolean): String =
        when {
            fetching -> READING_HINT
            selecting -> SELECTING_HINT
            isLive -> BROWSE_HINT
            else -> DISCONNECTED_CACHED_ONLY
        }

    /**
     * The empty gallery's heading, in the same order as [emptySubtitle]: "No clips yet" only when a
     * connected camera listed nothing for this tab.
     */
    fun emptyTitle(listing: Boolean, isLive: Boolean, hasListedClips: Boolean, activeFilterCount: Int): String =
        when {
            listing -> LISTING_TITLE
            !isLive && !hasListedClips -> DISCONNECTED_TITLE
            activeFilterCount > 0 -> FILTER_EMPTY_TITLE
            !isLive -> NO_CACHED_TITLE
            else -> EMPTY_TITLE
        }
    const val PROXY_TAG = "代理"
    const val PROXY_HELP = "720p 预览。连接相机后可分享原始文件。"

    fun headerTitle(category: MediaLibraryTab): String =
        when (category) {
            MediaLibraryTab.ALL -> "All clips"
            MediaLibraryTab.VIDEOS -> "Videos"
            MediaLibraryTab.PHOTOS -> "Photos"
            MediaLibraryTab.FAVORITES -> "Favorites"
        }

    /**
     * The empty gallery's line: offline with nothing listed, filtered (before the cache is blamed,
     * ZIB-413), offline with listed clips, or the tab's own.
     */
    fun emptySubtitle(isLive: Boolean, hasListedClips: Boolean, activeFilterCount: Int, category: MediaLibraryTab): String =
        when {
            !isLive && !hasListedClips -> DISCONNECTED
            activeFilterCount > 0 -> FILTER_EMPTY
            !isLive -> DISCONNECTED_EMPTY_CACHE
            category == MediaLibraryTab.FAVORITES -> EMPTY_FAVORITES
            category == MediaLibraryTab.VIDEOS -> EMPTY_VIDEOS
            category == MediaLibraryTab.PHOTOS -> EMPTY_PHOTOS
            else -> EMPTY_ALL
        }
}

object MediaOperatorCopy {
    const val LISTING = "正在列出相机片段…"
    const val NOT_CONNECTED = "连接相机后可列出片段。"
    const val PLAYBACK_FAILED = "相机未进入回放。"
    const val BROWSING_ON_CAMERA = "相机已进入回放。关闭后返回实时画面。"
    const val NO_CLIPS = "相机上没有片段。"
    const val LIST_FAILED = "无法列出相机片段。"
    const val NOT_DELETABLE = "该片段无法在此删除。"
    const val DELETE_FAILED = "无法删除该片段。"
    const val DOWNLOAD_FAILED = "无法下载该片段。"
    const val THUMB_FAILED = "无法载入该缩略图。"
    const val CLIP_OPEN_FAILED = "无法打开该片段。"
    const val CLIP_LOADING = "正在从相机载入片段…"
    const val CLIP_NOT_CACHED = "该片段尚未缓存在本机。"
}
