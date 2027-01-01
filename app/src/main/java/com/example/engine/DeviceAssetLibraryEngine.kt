package com.example.engine

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.model.DeviceLibraryEntry
import com.example.model.LinkedAssetFolder
import com.example.model.MediaFilter
import com.example.model.MediaType
import java.util.Locale

/**
 * Indexes and browses user-linked device folders via Android Storage Access Framework (SAF)
 * using zero broad storage permissions. Supports recursive folder traversal, subfolder
 * navigation, and extension-based media classification for video, images, and audio.
 */
object DeviceAssetLibraryEngine {

    private val videoExts = setOf("mp4", "mov", "mkv", "webm", "avi", "m4v", "3gp", "ts")
    private val imageExts = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
    private val audioExts = setOf("mp3", "wav", "m4a", "aac", "ogg", "flac", "opus")

    /** Classifies a file into a timeline [MediaType] from MIME type and filename extension. */
    fun classifyMediaType(displayName: String, mimeType: String?): MediaType? {
        val mime = mimeType.orEmpty().lowercase(Locale.US)
        if (mime.startsWith("video/")) return MediaType.VIDEO
        if (mime.startsWith("image/")) return MediaType.IMAGE
        if (mime.startsWith("audio/")) return MediaType.AUDIO
        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
        return when {
            ext in videoExts -> MediaType.VIDEO
            ext in imageExts -> MediaType.IMAGE
            ext in audioExts -> MediaType.AUDIO
            else -> null
        }
    }

    /** Returns entries inside a single SAF folder level (non-recursive) for instant subfolder drill-down. */
    fun listFolderLevel(
        context: Context,
        folder: LinkedAssetFolder,
        parentDocId: String? = null,
        folderPath: String = ""
    ): List<DeviceLibraryEntry> {
        val treeUri = runCatching { Uri.parse(folder.treeUriString) }.getOrNull() ?: return emptyList()
        val docId = parentDocId ?: runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return emptyList()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        val dirs = ArrayList<DeviceLibraryEntry>()
        val files = ArrayList<DeviceLibraryEntry>()

        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                while (cursor.moveToNext()) {
                    val childId = if (idIdx >= 0) cursor.getString(idIdx) ?: continue else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: "Untitled" else "Untitled"
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) ?: "" else ""
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId).toString()

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        val subPath = if (folderPath.isBlank()) name else "$folderPath/$name"
                        dirs += DeviceLibraryEntry(
                            id = "${folder.id}:dir:$childId",
                            rootFolderId = folder.id,
                            folderPath = subPath,
                            displayName = name,
                            uriString = docUri,
                            mediaType = MediaType.IMAGE,
                            mimeType = mime,
                            sizeBytes = 0L,
                            isDirectory = true,
                            childDocId = childId
                        )
                    } else {
                        val mType = classifyMediaType(name, mime) ?: continue
                        files += DeviceLibraryEntry(
                            id = "${folder.id}:file:$childId",
                            rootFolderId = folder.id,
                            folderPath = folderPath,
                            displayName = name,
                            uriString = docUri,
                            mediaType = mType,
                            mimeType = mime,
                            sizeBytes = size,
                            isDirectory = false,
                            childDocId = childId
                        )
                    }
                }
            }
        }

        dirs.sortBy { it.displayName.lowercase(Locale.US) }
        files.sortBy { it.displayName.lowercase(Locale.US) }
        return dirs + files
    }

    /**
     * Recursively indexes media files across all [linkedFolders] (capped cleanly for fast UI & AI
     * inspection). Used for search, `@` mention indexing, and `inspect_asset_library` tool calls.
     */
    fun indexAllMediaFiles(
        context: Context,
        linkedFolders: List<LinkedAssetFolder>,
        maxFilesPerRoot: Int = 300
    ): List<DeviceLibraryEntry> {
        val all = ArrayList<DeviceLibraryEntry>()
        for (folder in linkedFolders) {
            val treeUri = runCatching { Uri.parse(folder.treeUriString) }.getOrNull() ?: continue
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: continue
            val queue = ArrayDeque<Pair<String, String>>()
            queue.add(rootDocId to folder.displayName)
            var countForRoot = 0
            while (queue.isNotEmpty() && countForRoot < maxFilesPerRoot) {
                val (docId, relPath) = queue.removeFirst()
                val level = listFolderLevel(context, folder, docId, relPath)
                for (entry in level) {
                    if (entry.isDirectory) {
                        queue.add(entry.childDocId to entry.folderPath)
                    } else {
                        all += entry
                        countForRoot++
                        if (countForRoot >= maxFilesPerRoot) break
                    }
                }
            }
        }
        return all
    }

    /** Pure filter/search helper usable in JVM tests and Compose UI. */
    fun filterEntries(
        entries: List<DeviceLibraryEntry>,
        filter: MediaFilter,
        query: String
    ): List<DeviceLibraryEntry> {
        val q = query.trim().lowercase(Locale.US)
        return entries.filter { entry ->
            val matchesQuery = q.isEmpty() ||
                entry.displayName.lowercase(Locale.US).contains(q) ||
                entry.folderPath.lowercase(Locale.US).contains(q)
            if (entry.isDirectory) {
                matchesQuery
            } else {
                val matchesType = when (filter) {
                    MediaFilter.ALL -> true
                    MediaFilter.VIDEO -> entry.mediaType == MediaType.VIDEO || entry.mediaType == MediaType.IMAGE
                    MediaFilter.AUDIO -> entry.mediaType == MediaType.AUDIO
                    MediaFilter.TEXT -> false
                }
                matchesQuery && matchesType
            }
        }
    }
}
