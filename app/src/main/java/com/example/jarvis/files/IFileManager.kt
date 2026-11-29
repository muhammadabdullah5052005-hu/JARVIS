package com.example.jarvis.files

import android.content.Intent
import android.net.Uri
import com.example.jarvis.actions.ActionResult

interface IFileManager {
    suspend fun listFiles(pathOrUri: String? = null): Result<List<FileItem>>
    suspend fun searchFiles(query: String, extension: String? = null): List<FileItem>
    suspend fun readTextFile(identifier: String, maxChars: Int = 10000): Result<String>
    suspend fun createTextFile(folderOrPath: String?, fileName: String, content: String): Result<FileItem>
    suspend fun renameFile(identifier: String, newName: String): Result<FileItem>
    suspend fun copyFile(sourceId: String, destFolderId: String): Result<FileItem>
    suspend fun moveFile(sourceId: String, destFolderId: String): Result<FileItem>
    suspend fun deleteFile(identifier: String, confirmed: Boolean = true): Result<Boolean>
    fun openFile(identifier: String): ActionResult
    suspend fun queryMediaFiles(mediaType: FileMediaType): List<FileItem>
    fun getAuthorizedFolders(): List<AuthorizedFolder>
    fun persistAuthorizedFolder(uri: Uri): AuthorizedFolder
    fun revokeAuthorizedFolder(uriString: String)
    fun isManageExternalStorageGranted(): Boolean
    fun getManageExternalStorageIntent(): Intent
}
