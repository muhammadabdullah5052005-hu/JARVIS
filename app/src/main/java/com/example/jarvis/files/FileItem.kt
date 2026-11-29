package com.example.jarvis.files

import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class FileSourceType {
    DIRECT_FILE,
    SAF_TREE,
    MEDIA_STORE
}

enum class FileMediaType {
    IMAGES,
    VIDEOS,
    AUDIO,
    DOWNLOADS,
    DOCUMENTS
}

data class FileItem(
    val id: String,
    val name: String,
    val path: String,
    val sizeBytes: Long = 0L,
    val lastModified: Long = 0L,
    val isDirectory: Boolean = false,
    val extension: String = "",
    val mimeType: String = "*/*",
    val uriString: String? = null,
    val sourceType: FileSourceType = FileSourceType.DIRECT_FILE
) {
    val formattedSize: String
        get() {
            if (isDirectory) return "Folder"
            val kb = sizeBytes / 1024.0
            val mb = kb / 1024.0
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> String.format(Locale.getDefault(), "%.1f GB", gb)
                mb >= 1.0 -> String.format(Locale.getDefault(), "%.1f MB", mb)
                kb >= 1.0 -> String.format(Locale.getDefault(), "%.1f KB", kb)
                else -> "$sizeBytes B"
            }
        }

    val formattedDate: String
        get() {
            if (lastModified <= 0) return ""
            val sdf = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault())
            return sdf.format(Date(lastModified))
        }

    val uri: Uri?
        get() = uriString?.let { Uri.parse(it) }
}

data class AuthorizedFolder(
    val name: String,
    val uriString: String,
    val dateAdded: Long = System.currentTimeMillis()
)
