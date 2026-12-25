package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.example.model.AppSettings
import com.example.model.GradenProject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Exports and imports self-contained portable `.zip` project archives bundling
 * `project.cweaver` alongside referenced media under `assets/`.
 */
object ProjectArchiveManager {
    const val ARCHIVE_EXTENSION = "cwarchive"
    const val ARCHIVE_MANIFEST_NAME = "project.cweaver"
    const val ARCHIVE_ASSETS_DIR = "assets/"
    private const val MAX_ENTRY_COUNT = 2000
    private const val MAX_TOTAL_UNCOMPRESSED_BYTES = 8L * 1024L * 1024L * 1024L // 8 GiB guard
    private const val COPY_BUFFER_SIZE = 16 * 1024

    /**
     * Checks whether a URI looks like a `.cwarchive` or `.zip` archive by extension, MIME type, or magic bytes.
     */
    fun isZipArchiveUri(context: Context, uri: Uri): Boolean {
        val name = MediaPipeline.queryDisplayName(context, uri)
            ?: uri.lastPathSegment
            ?: ""
        if (name.endsWith(".$ARCHIVE_EXTENSION", ignoreCase = true) ||
            name.endsWith(".zip", ignoreCase = true)
        ) return true
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
        if (mime.equals("application/zip", ignoreCase = true) ||
            mime.equals("application/x-zip-compressed", ignoreCase = true)
        ) {
            return true
        }
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val header = ByteArray(4)
                val read = stream.read(header)
                read == 4 && isZipMagic(header)
            } ?: false
        }.getOrDefault(false)
    }

    fun isZipMagic(header: ByteArray): Boolean {
        return header.size >= 4 &&
            header[0] == 0x50.toByte() && // 'P'
            header[1] == 0x4B.toByte() && // 'K'
            ((header[2] == 0x03.toByte() && header[3] == 0x04.toByte()) ||
                (header[2] == 0x05.toByte() && header[3] == 0x06.toByte()))
    }

    /**
     * Pure stream-based exporter usable in both Android and JVM/Robolectric tests.
     * Returns `(bundledMediaCount, skippedMediaCount)`.
     */
    fun exportArchiveToStream(
        project: GradenProject,
        outputStream: OutputStream,
        resolveSource: (String) -> InputStream?,
        suggestFileName: (uriString: String, fallbackName: String) -> String = { uriStr, fallback ->
            defaultAssetEntryName(uriStr, fallback)
        }
    ): Pair<Int, Int> {
        val uriToEntry = LinkedHashMap<String, String>()
        val usedNames = HashSet<String>()
        var bundled = 0
        var skipped = 0

        val allSources = buildList {
            project.assets.forEach { if (it.uriString.isNotBlank()) add(it.uriString to it.name) }
            project.clips.forEach { if (it.uriString.isNotBlank()) add(it.uriString to it.name) }
        }

        ZipOutputStream(BufferedOutputStream(outputStream)).use { zos ->
            for ((uriStr, displayName) in allSources) {
                if (uriStr in uriToEntry) continue
                val sourceStream = runCatching { resolveSource(uriStr) }.getOrNull()
                if (sourceStream == null) {
                    skipped++
                    continue
                }
                val baseName = sanitizeEntryFileName(suggestFileName(uriStr, displayName))
                val uniqueName = makeUniqueEntryName(baseName, usedNames)
                val entryPath = "$ARCHIVE_ASSETS_DIR$uniqueName"
                val copied = runCatching {
                    sourceStream.use { input ->
                        zos.putNextEntry(ZipEntry(entryPath))
                        input.copyTo(zos, COPY_BUFFER_SIZE)
                        zos.closeEntry()
                    }
                    true
                }.getOrDefault(false)
                if (copied) {
                    uriToEntry[uriStr] = entryPath
                    bundled++
                } else {
                    skipped++
                }
            }

            val portableProject = project.copy(
                assets = project.assets.map { asset ->
                    val mapped = uriToEntry[asset.uriString]
                    asset.copy(
                        uriString = mapped ?: asset.uriString,
                        thumbnailPath = null,
                        proxyPath = null,
                        proxyVideoPath = null
                    )
                },
                clips = project.clips.map { clip ->
                    val mapped = uriToEntry[clip.uriString]
                    clip.copy(
                        uriString = mapped ?: clip.uriString,
                        proxyUriString = null
                    )
                }
            )
            val manifestJson = MediaPipeline.serializeProjectJson(portableProject)
            zos.putNextEntry(ZipEntry(ARCHIVE_MANIFEST_NAME))
            zos.write(manifestJson.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            zos.finish()
        }
        return bundled to skipped
    }

    /**
     * Pure stream-based importer with strict Zip Slip canonical-path protection.
     * Throws [SecurityException] if any zip entry escapes [destRootDir].
     */
    fun importArchiveFromStream(
        inputStream: InputStream,
        destRootDir: File
    ): GradenProject? {
        destRootDir.mkdirs()
        val canonicalDest = destRootDir.canonicalFile
        val canonicalPrefix = canonicalDest.path + File.separator
        val extractedPaths = LinkedHashMap<String, File>()
        var manifestJson: String? = null
        var entryCount = 0
        var totalBytes = 0L
        val buffer = ByteArray(COPY_BUFFER_SIZE)

        ZipInputStream(BufferedInputStream(inputStream)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                entryCount++
                if (entryCount > MAX_ENTRY_COUNT) {
                    throw SecurityException("Archive contains too many entries")
                }
                val entryName = entry.name.replace('\\', '/')
                if (entryName.isBlank()) {
                    zis.closeEntry()
                    continue
                }
                val targetFile = File(canonicalDest, entryName).canonicalFile
                if (!targetFile.path.startsWith(canonicalPrefix)) {
                    throw SecurityException("Unsafe archive entry path: $entryName")
                }
                if (entry.isDirectory) {
                    targetFile.mkdirs()
                    zis.closeEntry()
                    continue
                }
                targetFile.parentFile?.mkdirs()

                if (entryName == ARCHIVE_MANIFEST_NAME || entryName.endsWith("/$ARCHIVE_MANIFEST_NAME")) {
                    val outBytes = java.io.ByteArrayOutputStream()
                    while (true) {
                        val read = zis.read(buffer)
                        if (read <= 0) break
                        totalBytes += read
                        if (totalBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                            throw SecurityException("Archive uncompressed size limit exceeded")
                        }
                        outBytes.write(buffer, 0, read)
                    }
                    manifestJson = outBytes.toString(Charsets.UTF_8.name())
                } else {
                    FileOutputStream(targetFile).use { fos ->
                        BufferedOutputStream(fos).use { bos ->
                            while (true) {
                                val read = zis.read(buffer)
                                if (read <= 0) break
                                totalBytes += read
                                if (totalBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                                    throw SecurityException("Archive uncompressed size limit exceeded")
                                }
                                bos.write(buffer, 0, read)
                            }
                        }
                    }
                    extractedPaths[entryName] = targetFile
                }
                zis.closeEntry()
            }
        }

        val rawManifest = manifestJson ?: return null
        val decoded = MediaPipeline.deserializeProjectJson(rawManifest) ?: return null

        fun resolveImportedUri(original: String): String {
            if (original.isBlank()) return original
            val normalized = original.replace('\\', '/').removePrefix("./")
            val match = extractedPaths[normalized]
                ?: extractedPaths.entries.firstOrNull { (k, _) ->
                    k.endsWith("/$normalized") || k == normalized
                }?.value
                ?: File(canonicalDest, normalized).canonicalFile.takeIf {
                    it.path.startsWith(canonicalPrefix) && it.exists()
                }
            return if (match != null) Uri.fromFile(match).toString() else original
        }

        return decoded.copy(
            assets = decoded.assets.map { asset ->
                asset.copy(
                    uriString = resolveImportedUri(asset.uriString),
                    thumbnailPath = null,
                    proxyPath = null,
                    proxyVideoPath = null
                )
            },
            clips = decoded.clips.map { clip ->
                clip.copy(
                    uriString = resolveImportedUri(clip.uriString),
                    proxyUriString = null
                )
            }
        )
    }

    /**
     * Exports [project] and its referenced media to a portable `.cwarchive` file on disk and publishes
     * a copy to Downloads/Cweaver (and custom SAF exports tree when configured).
     */
    suspend fun exportArchive(
        context: Context,
        project: GradenProject,
        appSettings: AppSettings = MediaPipeline.loadSettings(context)
    ): Triple<File, String, Pair<Int, Int>> = withContext(Dispatchers.IO) {
        val safeName = project.name.trim().replace(Regex("[^A-Za-z0-9_-]"), "_").trim('_')
            .ifBlank { "cweaver_project" }
        val stagingDir = File(context.cacheDir, "archive_staging").apply { mkdirs() }
        val archiveFile = File(stagingDir, "$safeName.$ARCHIVE_EXTENSION")

        val counts = FileOutputStream(archiveFile).use { fos ->
            exportArchiveToStream(
                project = project,
                outputStream = fos,
                resolveSource = { uriStr -> openMediaInputStream(context, uriStr) },
                suggestFileName = { uriStr, fallback ->
                    val parsed = runCatching { Uri.parse(uriStr) }.getOrNull()
                    val queried = parsed?.let { MediaPipeline.queryDisplayName(context, it) }
                    if (!queried.isNullOrBlank()) queried else defaultAssetEntryName(uriStr, fallback)
                }
            )
        }
        val displayPath = publishArchive(context, archiveFile, appSettings)
        Triple(archiveFile, displayPath, counts)
    }

    /**
     * Imports a `.zip` archive from [uri], extracting media into app-private storage, assigning a
     * fresh ID if it collides with an existing project, and saving it into the project library.
     */
    suspend fun importArchive(context: Context, uri: Uri): GradenProject? = withContext(Dispatchers.IO) {
        val importFolderName = "archive_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
        val destDir = File(File(AppStorageManager.activeDataRoot(context), "graden_media"), importFolderName)
        val importedRaw = try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                importArchiveFromStream(stream, destDir)
            }
        } catch (se: SecurityException) {
            runCatching { destDir.deleteRecursively() }
            throw se
        } ?: run {
            runCatching { destDir.deleteRecursively() }
            return@withContext null
        }

        val existingIds = MediaPipeline.loadAllProjects(context).map { it.id }.toSet()
        val finalized = importedRaw.copy(
            id = if (importedRaw.id in existingIds) UUID.randomUUID().toString() else importedRaw.id,
            updatedAtMs = System.currentTimeMillis()
        )
        MediaPipeline.saveProject(context, finalized)
        finalized
    }

    private fun openMediaInputStream(context: Context, uriStr: String): InputStream? {
        if (uriStr.startsWith("/")) {
            val file = File(uriStr)
            return if (file.exists() && file.isFile) FileInputStream(file) else null
        }
        val parsed = runCatching { Uri.parse(uriStr) }.getOrNull() ?: return null
        return when (parsed.scheme?.lowercase()) {
            "file" -> {
                val path = parsed.path ?: return null
                val file = File(path)
                if (file.exists() && file.isFile) FileInputStream(file) else null
            }
            "content" -> runCatching { context.contentResolver.openInputStream(parsed) }.getOrNull()
            else -> null
        }
    }

    private fun publishArchive(context: Context, archiveFile: File, appSettings: AppSettings): String {
        val isStaged = archiveFile.parentFile?.name == "archive_staging"
        // 1. Custom SAF folder (single destination)
        val tree = appSettings.customExportsTreeUri
        if (!tree.isNullOrBlank()) {
            val copied = runCatching {
                val treeUri = Uri.parse(tree)
                val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                val docUri = DocumentsContract.createDocument(
                    context.contentResolver,
                    parentUri,
                    "application/zip",
                    archiveFile.name
                ) ?: return@runCatching null
                context.contentResolver.openOutputStream(docUri)?.use { out ->
                    archiveFile.inputStream().use { it.copyTo(out, COPY_BUFFER_SIZE) }
                }
                docUri
            }.getOrNull()
            if (copied != null) {
                if (isStaged) runCatching { archiveFile.delete() }
                return "${appSettings.customExportsPathLabel}/${archiveFile.name}"
            }
        }
        // 2. Public MediaStore Downloads/Cweaver (single destination on Android 10+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var insertedUri: Uri? = null
            val mediaStorePath = runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, archiveFile.name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Cweaver")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching null
                insertedUri = uri
                val outStream = context.contentResolver.openOutputStream(uri)
                    ?: error("Could not open archive destination")
                outStream.use { out ->
                    archiveFile.inputStream().use { it.copyTo(out, COPY_BUFFER_SIZE) }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
                "${Environment.DIRECTORY_DOWNLOADS}/Cweaver/${archiveFile.name}"
            }.onFailure {
                insertedUri?.let { uri ->
                    runCatching { context.contentResolver.delete(uri, null, null) }
                }
            }.getOrNull()
            if (mediaStorePath != null) {
                if (isStaged) runCatching { archiveFile.delete() }
                return mediaStorePath
            }
        }
        // 3. Fallback for pre-Q or if publishing failed
        if (isStaged) {
            val fallbackDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "CweaverArchives")
                .apply { mkdirs() }
            val dest = File(fallbackDir, archiveFile.name)
            val moved = runCatching {
                if (archiveFile.renameTo(dest)) true
                else {
                    archiveFile.copyTo(dest, overwrite = true)
                    archiveFile.delete()
                    true
                }
            }.getOrDefault(false)
            if (moved && dest.exists()) return dest.absolutePath
        }
        return archiveFile.absolutePath
    }

    private fun defaultAssetEntryName(uriStr: String, fallbackName: String): String {
        val rawPath = uriStr.substringBefore('?').substringAfterLast('/')
        val candidate = if (rawPath.contains('.') && rawPath.length <= 96) rawPath else fallbackName
        val ext = rawPath.substringAfterLast('.', "").takeIf { it.isNotBlank() && it.length <= 8 }
        val base = candidate.ifBlank { "media" }
        return if (ext != null && !base.endsWith(".$ext", ignoreCase = true)) "$base.$ext" else base
    }

    private fun sanitizeEntryFileName(raw: String): String {
        val leaf = raw.replace('\\', '/').substringAfterLast('/')
        val cleaned = leaf.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('.', '_')
        return cleaned.ifBlank { "asset_${UUID.randomUUID().toString().take(6)}" }
    }

    private fun makeUniqueEntryName(name: String, used: MutableSet<String>): String {
        if (used.add(name)) return name
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 2
        while (true) {
            val candidate = "${stem}_$i$ext"
            if (used.add(candidate)) return candidate
            i++
        }
    }
}
