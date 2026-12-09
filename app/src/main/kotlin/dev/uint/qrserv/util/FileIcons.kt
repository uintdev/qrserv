package dev.uint.qrserv.util

import androidx.compose.ui.graphics.vector.ImageVector
import dev.uint.qrserv.ui.icons.AppIcons

private val archiveExt = setOf("7z", "xz", "bz2", "gz", "tar", "zip", "rar", "cab")
private val imageExt = setOf(
    "png", "jpg", "jpeg", "webp", "avif", "bmp", "gif", "heic", "heif", "svg", "tif", "tiff"
)
private val videoExt = setOf("3gp", "avi", "mkv", "mov", "mp4", "mpeg", "mpg", "webm", "wmv")
private val audioExt = setOf(
    "aac", "aiff", "flac", "m4a", "mid", "midi", "mka", "mp3", "ogg", "wav", "weba", "wma"
)

fun iconForFileName(fileName: String): ImageVector {
    val dotIndex = fileName.lastIndexOf('.')
    if (dotIndex == -1) return AppIcons.InsertDriveFile
    val ext = fileName.substring(dotIndex + 1).lowercase()

    return when (ext) {
        in archiveExt -> AppIcons.FolderZip
        in imageExt -> AppIcons.Image
        in videoExt -> AppIcons.VideoFile
        in audioExt -> AppIcons.AudioFile
        "apk" -> AppIcons.Android
        else -> AppIcons.InsertDriveFile
    }
}
