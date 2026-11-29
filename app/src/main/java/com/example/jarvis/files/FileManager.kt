package com.example.jarvis.files

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.example.jarvis.actions.ActionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.util.Locale

open class FileManager(private val context: Context) : IFileManager {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("jarvis_authorized_folders", Context.MODE_PRIVATE)

    companion object {
        private const val PREF_KEY_AUTHORIZED_URIS = "authorized_tree_uris"
        private const val MAX_READ_CHARS_DEFAULT = 8000
    }

    override fun isManageExternalStorageGranted(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            val read = ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_EXTERNAL_STORAGE)
            val write = ContextCompat.checkSelfPermission(context, android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
            read == PackageManager.PERMISSION_GRANTED && write == PackageManager.PERMISSION_GRANTED
        }
    }

    override fun getManageExternalStorageIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } catch (e: Exception) {
                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    override fun getAuthorizedFolders(): List<AuthorizedFolder> {
        val uriStrings = prefs.getStringSet(PREF_KEY_AUTHORIZED_URIS, emptySet()) ?: emptySet()
        val result = mutableListOf<AuthorizedFolder>()

        for (uriStr in uriStrings) {
            try {
                val uri = Uri.parse(uriStr)
                val doc = DocumentFile.fromTreeUri(context, uri)
                val displayName = doc?.name ?: uri.lastPathSegment ?: "Authorized Folder"
                result.add(AuthorizedFolder(name = displayName, uriString = uriStr))
            } catch (e: Exception) {
                // Skip invalid URIs
            }
        }
        return result
    }

    override fun persistAuthorizedFolder(uri: Uri): AuthorizedFolder {
        // Take persistable permission
        val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            context.contentResolver.takePersistableUriPermission(uri, takeFlags)
        } catch (e: Exception) {
            // Permission grant may already be recorded
        }

        val doc = DocumentFile.fromTreeUri(context, uri)
        val folderName = doc?.name ?: uri.lastPathSegment ?: "Authorized Folder"

        val currentSet = prefs.getStringSet(PREF_KEY_AUTHORIZED_URIS, emptySet())?.toMutableSet() ?: mutableSetOf()
        currentSet.add(uri.toString())
        prefs.edit().putStringSet(PREF_KEY_AUTHORIZED_URIS, currentSet).apply()

        return AuthorizedFolder(name = folderName, uriString = uri.toString())
    }

    override fun revokeAuthorizedFolder(uriString: String) {
        val currentSet = prefs.getStringSet(PREF_KEY_AUTHORIZED_URIS, emptySet())?.toMutableSet() ?: mutableSetOf()
        currentSet.remove(uriString)
        prefs.edit().putStringSet(PREF_KEY_AUTHORIZED_URIS, currentSet).apply()
        try {
            context.contentResolver.releasePersistableUriPermission(
                Uri.parse(uriString),
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (e: Exception) {
            // Ignore
        }
    }

    override suspend fun listFiles(pathOrUri: String?): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        try {
            val results = mutableListOf<FileItem>()

            // 1. If pathOrUri is a SAF content URI
            if (pathOrUri != null && pathOrUri.startsWith("content://")) {
                val treeUri = Uri.parse(pathOrUri)
                val document = DocumentFile.fromTreeUri(context, treeUri)
                    ?: return@withContext Result.failure(Exception("Could not open authorized folder URI."))

                for (child in document.listFiles()) {
                    results.add(documentFileToFileItem(child, treeUri.toString()))
                }
                return@withContext Result.success(results.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) })))
            }

            // 2. If path is a specific local directory
            val targetDir = if (!pathOrUri.isNullOrBlank()) {
                val f = File(pathOrUri)
                if (isUnsafePath(f.absolutePath)) {
                    return@withContext Result.failure(SecurityException("Access to system or sandbox directory is prohibited."))
                }
                f
            } else {
                // Default: Downloads directory
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            }

            if (targetDir.exists() && targetDir.canRead()) {
                val files = targetDir.listFiles()
                if (files != null) {
                    for (file in files) {
                        results.add(fileToFileItem(file))
                    }
                }
            } else if (!isManageExternalStorageGranted()) {
                // If permission is not granted, add authorized folders and public directories as items
                for (auth in getAuthorizedFolders()) {
                    results.add(
                        FileItem(
                            id = auth.uriString,
                            name = "📁 ${auth.name} (Authorized)",
                            path = auth.uriString,
                            isDirectory = true,
                            sourceType = FileSourceType.SAF_TREE,
                            uriString = auth.uriString
                        )
                    )
                }
            }

            Result.success(results.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) })))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun searchFiles(query: String, extension: String?): List<FileItem> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim().lowercase(Locale.ROOT)
        val cleanExt = extension?.trim()?.lowercase(Locale.ROOT)?.removePrefix(".")
        val results = mutableListOf<FileItem>()

        // 1. Search in authorized SAF folders
        for (auth in getAuthorizedFolders()) {
            try {
                val doc = DocumentFile.fromTreeUri(context, Uri.parse(auth.uriString))
                if (doc != null) {
                    searchDocumentTreeRecursively(doc, cleanQuery, cleanExt, results, maxDepth = 2)
                }
            } catch (e: Exception) {
                // Ignore errors in individual folders
            }
        }

        // 2. Search in standard public directories (Downloads, Documents)
        val publicDirs = listOf(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        )

        for (dir in publicDirs) {
            if (dir.exists() && dir.canRead()) {
                searchDirectoryRecursively(dir, cleanQuery, cleanExt, results, maxDepth = 2)
            }
        }

        // 3. Fallback to MediaStore if media-related or query matches
        if (results.isEmpty() || cleanExt in listOf("jpg", "jpeg", "png", "mp4", "mp3", "pdf")) {
            val mediaType = when (cleanExt) {
                "jpg", "jpeg", "png", "webp" -> FileMediaType.IMAGES
                "mp4", "mkv", "avi" -> FileMediaType.VIDEOS
                "mp3", "wav", "m4a", "flac" -> FileMediaType.AUDIO
                else -> FileMediaType.DOWNLOADS
            }
            val mediaFiles = queryMediaFiles(mediaType)
            val filteredMedia = mediaFiles.filter {
                (cleanQuery.isBlank() || it.name.lowercase(Locale.ROOT).contains(cleanQuery)) &&
                        (cleanExt == null || it.extension.lowercase(Locale.ROOT) == cleanExt)
            }
            results.addAll(filteredMedia)
        }

        results.distinctBy { it.id }
    }

    private fun searchDocumentTreeRecursively(
        doc: DocumentFile,
        query: String,
        ext: String?,
        results: MutableList<FileItem>,
        depth: Int = 0,
        maxDepth: Int = 2
    ) {
        if (depth > maxDepth || results.size >= 50) return

        for (child in doc.listFiles()) {
            val childName = child.name?.lowercase(Locale.ROOT) ?: ""
            val childExt = childName.substringAfterLast('.', "")

            val matchesQuery = query.isBlank() || childName.contains(query)
            val matchesExt = ext == null || childExt == ext

            if (matchesQuery && matchesExt && !child.isDirectory) {
                results.add(documentFileToFileItem(child, child.uri.toString()))
            }

            if (child.isDirectory && depth < maxDepth) {
                searchDocumentTreeRecursively(child, query, ext, results, depth + 1, maxDepth)
            }
        }
    }

    private fun searchDirectoryRecursively(
        dir: File,
        query: String,
        ext: String?,
        results: MutableList<FileItem>,
        depth: Int = 0,
        maxDepth: Int = 2
    ) {
        if (depth > maxDepth || results.size >= 50) return
        if (isUnsafePath(dir.absolutePath)) return

        val children = dir.listFiles() ?: return
        for (child in children) {
            val childName = child.name.lowercase(Locale.ROOT)
            val childExt = child.extension.lowercase(Locale.ROOT)

            val matchesQuery = query.isBlank() || childName.contains(query)
            val matchesExt = ext == null || childExt == ext

            if (matchesQuery && matchesExt && child.isFile) {
                results.add(fileToFileItem(child))
            }

            if (child.isDirectory && depth < maxDepth) {
                searchDirectoryRecursively(child, query, ext, results, depth + 1, maxDepth)
            }
        }
    }

    override suspend fun readTextFile(identifier: String, maxChars: Int): Result<String> = withContext(Dispatchers.IO) {
        try {
            val effectiveLimit = if (maxChars > 0) maxChars else MAX_READ_CHARS_DEFAULT

            val inputStream = if (identifier.startsWith("content://")) {
                context.contentResolver.openInputStream(Uri.parse(identifier))
                    ?: return@withContext Result.failure(Exception("Could not open stream for content URI."))
            } else {
                val file = File(identifier)
                if (isUnsafePath(file.absolutePath)) {
                    return@withContext Result.failure(SecurityException("Access to restricted system paths is denied."))
                }
                if (!file.exists()) {
                    return@withContext Result.failure(Exception("File \"${file.name}\" does not exist."))
                }
                if (!file.canRead()) {
                    return@withContext Result.failure(Exception("File \"${file.name}\" is not readable. Storage permission may be required."))
                }
                FileInputStream(file)
            }

            val reader = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8))
            val buffer = CharArray(effectiveLimit)
            val charsRead = reader.read(buffer, 0, effectiveLimit)
            reader.close()

            if (charsRead <= 0) {
                return@withContext Result.success("[File is empty]")
            }

            val content = String(buffer, 0, charsRead)
            val truncatedNotice = if (charsRead == effectiveLimit) "\n\n[... Truncated for display ...]" else ""
            Result.success(content + truncatedNotice)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun createTextFile(
        folderOrPath: String?,
        fileName: String,
        content: String
    ): Result<FileItem> = withContext(Dispatchers.IO) {
        try {
            val safeName = fileName.replace(Regex("""[\\/:*?"<>|]"""), "_").trim()
            if (safeName.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Invalid file name."))
            }
            val finalName = if (!safeName.contains('.')) "$safeName.txt" else safeName

            // 1. SAF URI destination
            if (folderOrPath != null && folderOrPath.startsWith("content://")) {
                val doc = DocumentFile.fromTreeUri(context, Uri.parse(folderOrPath))
                    ?: return@withContext Result.failure(Exception("Target folder URI is invalid or inaccessible."))

                val newFile = doc.createFile("text/plain", finalName)
                    ?: return@withContext Result.failure(Exception("Failed to create file in authorized folder."))

                context.contentResolver.openOutputStream(newFile.uri)?.use { os ->
                    os.write(content.toByteArray(Charsets.UTF_8))
                }

                return@withContext Result.success(documentFileToFileItem(newFile, newFile.uri.toString()))
            }

            // 2. Local File System destination
            val targetDir = if (!folderOrPath.isNullOrBlank()) {
                val f = File(folderOrPath)
                if (isUnsafePath(f.absolutePath)) {
                    return@withContext Result.failure(SecurityException("Cannot write to protected system directories."))
                }
                f
            } else {
                // Default to Documents, fallback to Downloads or external files dir
                val docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                if (docs.exists() && docs.canWrite()) docs else {
                    val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    if (downloads.exists() && downloads.canWrite()) downloads else {
                        context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
                    }
                }
            }

            if (!targetDir.exists()) {
                targetDir.mkdirs()
            }

            val targetFile = File(targetDir, finalName)
            FileOutputStream(targetFile).use { os ->
                os.write(content.toByteArray(Charsets.UTF_8))
            }

            Result.success(fileToFileItem(targetFile))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun renameFile(identifier: String, newName: String): Result<FileItem> = withContext(Dispatchers.IO) {
        try {
            val safeName = newName.replace(Regex("""[\\/:*?"<>|]"""), "_").trim()
            if (safeName.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Invalid target file name."))
            }

            if (identifier.startsWith("content://")) {
                val doc = DocumentFile.fromSingleUri(context, Uri.parse(identifier))
                    ?: return@withContext Result.failure(Exception("Could not locate document at URI."))
                val renamed = doc.renameTo(safeName)
                if (!renamed) {
                    return@withContext Result.failure(Exception("Could not rename document via Storage Access Framework."))
                }
                return@withContext Result.success(documentFileToFileItem(doc, identifier))
            }

            val file = File(identifier)
            if (isUnsafePath(file.absolutePath)) {
                return@withContext Result.failure(SecurityException("Cannot rename protected files."))
            }
            val parent = file.parentFile ?: return@withContext Result.failure(Exception("Parent directory not found."))
            val dest = File(parent, safeName)
            if (dest.exists()) {
                return@withContext Result.failure(Exception("A file named \"$safeName\" already exists in this folder."))
            }
            val success = file.renameTo(dest)
            if (!success) {
                return@withContext Result.failure(Exception("Filesystem rename operation failed. Permission may be missing."))
            }
            Result.success(fileToFileItem(dest))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun copyFile(sourceId: String, destFolderId: String): Result<FileItem> = withContext(Dispatchers.IO) {
        try {
            val srcFile = File(sourceId)
            val destDir = File(destFolderId)
            if (isUnsafePath(srcFile.absolutePath) || isUnsafePath(destDir.absolutePath)) {
                return@withContext Result.failure(SecurityException("Access to protected system paths is prohibited."))
            }
            val target = File(destDir, srcFile.name)
            srcFile.copyTo(target, overwrite = false)
            Result.success(fileToFileItem(target))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun moveFile(sourceId: String, destFolderId: String): Result<FileItem> = withContext(Dispatchers.IO) {
        try {
            val srcFile = File(sourceId)
            val destDir = File(destFolderId)
            if (isUnsafePath(srcFile.absolutePath) || isUnsafePath(destDir.absolutePath)) {
                return@withContext Result.failure(SecurityException("Access to protected system paths is prohibited."))
            }
            val target = File(destDir, srcFile.name)
            val renamed = srcFile.renameTo(target)
            if (!renamed) {
                srcFile.copyTo(target, overwrite = false)
                srcFile.delete()
            }
            Result.success(fileToFileItem(target))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteFile(identifier: String, confirmed: Boolean): Result<Boolean> = withContext(Dispatchers.IO) {
        if (!confirmed) {
            return@withContext Result.failure(SecurityException("File deletion requires user confirmation."))
        }

        try {
            if (identifier.startsWith("content://")) {
                val doc = DocumentFile.fromSingleUri(context, Uri.parse(identifier))
                    ?: return@withContext Result.failure(Exception("Document not found at URI."))
                val deleted = doc.delete()
                if (!deleted) {
                    return@withContext Result.failure(Exception("Failed to delete document via Storage Access Framework."))
                }
                return@withContext Result.success(true)
            }

            val file = File(identifier)
            if (isUnsafePath(file.absolutePath)) {
                return@withContext Result.failure(SecurityException("Restricted directory paths cannot be deleted."))
            }
            if (!file.exists()) {
                return@withContext Result.failure(Exception("File does not exist."))
            }
            val deleted = file.delete()
            if (!deleted) {
                return@withContext Result.failure(Exception("Could not delete file. Elevated permissions or SAF authorization may be needed."))
            }
            Result.success(true)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun openFile(identifier: String): ActionResult {
        return try {
            val uri: Uri
            val mimeType: String

            if (identifier.startsWith("content://")) {
                uri = Uri.parse(identifier)
                mimeType = context.contentResolver.getType(uri) ?: getMimeType(uri.lastPathSegment ?: "")
            } else {
                val file = File(identifier)
                if (!file.exists()) {
                    return ActionResult(false, "File \"${file.name}\" does not exist.")
                }
                mimeType = getMimeType(file.name)
                uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                ActionResult(true, "Opening file with supported application, Sir.")
            } else {
                ActionResult(false, "No installed application found capable of opening files of type \"$mimeType\".")
            }
        } catch (e: Exception) {
            ActionResult(false, "Unable to open file: ${e.localizedMessage}")
        }
    }

    override suspend fun queryMediaFiles(mediaType: FileMediaType): List<FileItem> = withContext(Dispatchers.IO) {
        val results = mutableListOf<FileItem>()
        val collection = when (mediaType) {
            FileMediaType.IMAGES -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            FileMediaType.VIDEOS -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            FileMediaType.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            FileMediaType.DOWNLOADS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Downloads.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Files.getContentUri("external")
            }
            FileMediaType.DOCUMENTS -> MediaStore.Files.getContentUri("external")
        }

        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE
        )

        val sortOrder = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC LIMIT 50"

        try {
            val cursor = context.contentResolver.query(collection, projection, null, null, sortOrder)
            cursor?.use {
                val idCol = it.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = it.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = it.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val dateCol = it.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                val mimeCol = it.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)

                while (it.moveToNext()) {
                    val id = it.getLong(idCol)
                    val name = it.getString(nameCol) ?: "Media_$id"
                    val size = it.getLong(sizeCol)
                    val dateModified = it.getLong(dateCol) * 1000L // convert s to ms
                    val mime = it.getString(mimeCol) ?: "*/*"
                    val contentUri = ContentUris.withAppendedId(collection, id)

                    results.add(
                        FileItem(
                            id = contentUri.toString(),
                            name = name,
                            path = contentUri.toString(),
                            sizeBytes = size,
                            lastModified = dateModified,
                            isDirectory = false,
                            extension = name.substringAfterLast('.', ""),
                            mimeType = mime,
                            uriString = contentUri.toString(),
                            sourceType = FileSourceType.MEDIA_STORE
                        )
                    )
                }
            }
        } catch (e: Exception) {
            // MediaStore query error fallback
        }

        results
    }

    private fun isUnsafePath(path: String): Boolean {
        val lower = path.lowercase(Locale.ROOT)
        // Block path traversal and private app sandboxes
        return lower.contains("/..") ||
                lower.startsWith("/data/data") ||
                lower.startsWith("/data/user") ||
                lower.startsWith("/system") ||
                lower.startsWith("/root")
    }

    private fun fileToFileItem(file: File): FileItem {
        val ext = file.extension.lowercase(Locale.ROOT)
        return FileItem(
            id = file.absolutePath,
            name = file.name,
            path = file.absolutePath,
            sizeBytes = if (file.isFile) file.length() else 0L,
            lastModified = file.lastModified(),
            isDirectory = file.isDirectory,
            extension = ext,
            mimeType = getMimeType(file.name),
            uriString = null,
            sourceType = FileSourceType.DIRECT_FILE
        )
    }

    private fun documentFileToFileItem(doc: DocumentFile, uriString: String): FileItem {
        val name = doc.name ?: "Unknown"
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return FileItem(
            id = uriString,
            name = name,
            path = uriString,
            sizeBytes = doc.length(),
            lastModified = doc.lastModified(),
            isDirectory = doc.isDirectory,
            extension = ext,
            mimeType = doc.type ?: getMimeType(name),
            uriString = uriString,
            sourceType = FileSourceType.SAF_TREE
        )
    }

    private fun getMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isBlank()) return "*/*"
        val map = MimeTypeMap.getSingleton()
        return map.getMimeTypeFromExtension(ext) ?: when (ext) {
            "txt", "log", "md" -> "text/plain"
            "json" -> "application/json"
            "csv" -> "text/csv"
            "pdf" -> "application/pdf"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "mp4" -> "video/mp4"
            "mp3" -> "audio/mpeg"
            else -> "*/*"
        }
    }
}
