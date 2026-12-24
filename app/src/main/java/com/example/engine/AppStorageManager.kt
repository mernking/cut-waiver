package com.example.engine

import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.example.model.AppSettings
import com.example.model.GradenProject
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale

enum class AppStorageTarget {
    PHONE_INTERNAL,
    PHONE_SHARED,
    SD_CARD
}

data class StorageVolumeOption(
    val id: String,
    val target: AppStorageTarget,
    val label: String,
    val subtitle: String,
    val rootPath: String,
    val isRemovable: Boolean,
    val isMounted: Boolean,
    val freeBytes: Long,
    val totalBytes: Long,
    val appUsedBytes: Long
)

data class StorageMigrationResult(
    val success: Boolean,
    val targetOption: StorageVolumeOption? = null,
    val filesCopied: Int = 0,
    val bytesCopied: Long = 0L,
    val rewrittenProjects: Int = 0,
    val updatedActiveProject: GradenProject? = null,
    val updatedSettings: AppSettings? = null,
    val message: String = ""
)

@Serializable
private data class AppStorageConfig(
    val volumeId: String = VOLUME_INTERNAL,
    val rootPath: String = ""
) {
    companion object {
        const val VOLUME_INTERNAL = "phone_internal"
    }
}

/**
 * Play-policy-compliant app data storage manager.
 *
 * Uses strictly app-scoped directories (`context.filesDir` and `context.getExternalFilesDirs(null)`),
 * requiring zero broad storage permissions while supporting removable SD cards and live data migration.
 * Lightweight metadata (`app_settings.json`, `app_storage_config.json`, `.starter_initialized`)
 * always stays in `context.filesDir` so app startup remains instant and deterministic.
 */
object AppStorageManager {

    private const val CONFIG_FILE_NAME = "app_storage_config.json"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    @Volatile
    private var cachedRoot: File? = null
    @Volatile
    private var cachedRootConfigPath: String? = null

    val DATA_SUBDIRS: List<String> = listOf(
        "graden_projects",
        "graden_media",
        "graden_thumbs",
        "graden_proxies",
        "proxies",
        "onnx_models",
        "graden_fonts"
    )

    private fun configFile(context: Context): File = File(context.filesDir, CONFIG_FILE_NAME)

    private fun loadConfig(context: Context): AppStorageConfig {
        val file = configFile(context)
        if (!file.exists()) return AppStorageConfig(rootPath = context.filesDir.absolutePath)
        return runCatching { json.decodeFromString<AppStorageConfig>(file.readText()) }
            .getOrElse { AppStorageConfig(rootPath = context.filesDir.absolutePath) }
    }

    private fun saveConfig(context: Context, config: AppStorageConfig) {
        runCatching {
            configFile(context).writeText(json.encodeToString(config))
        }
        invalidateRootCache()
    }

    fun invalidateRootCache() {
        cachedRoot = null
        cachedRootConfigPath = null
    }

    fun activeStorageId(context: Context): String {
        val cfg = loadConfig(context)
        if (cfg.rootPath.isBlank()) return "phone_internal"
        val volumes = availableVolumes(context)
        return volumes.firstOrNull { it.rootPath == cfg.rootPath && it.isMounted }?.id
            ?: "phone_internal"
    }

    /**
     * Returns the active root directory for bulky app data (projects, imported media, thumbnails,
     * proxies, ONNX models, custom fonts). Falls back cleanly to `context.filesDir` if a removable
     * SD card was unmounted.
     */
    fun activeDataRoot(context: Context): File {
        val cfgPath = context.filesDir.absolutePath
        val hit = cachedRoot
        if (hit != null && cachedRootConfigPath == cfgPath) {
            return hit
        }
        val cfg = loadConfig(context)
        val path = cfg.rootPath.trim()
        val resolved = if (path.isNotEmpty() && path != cfgPath) {
            val candidate = File(path)
            val mounted = runCatching {
                Environment.getExternalStorageState(candidate) == Environment.MEDIA_MOUNTED
            }.getOrDefault(false)
            if (mounted && (candidate.exists() || candidate.mkdirs()) && candidate.canWrite()) {
                candidate
            } else {
                context.filesDir
            }
        } else {
            context.filesDir
        }
        cachedRoot = resolved
        cachedRootConfigPath = cfgPath
        return resolved
    }

    fun availableVolumes(context: Context): List<StorageVolumeOption> {
        val result = mutableListOf<StorageVolumeOption>()
        val internalDir = context.filesDir
        result += buildOption(
            id = "phone_internal",
            target = AppStorageTarget.PHONE_INTERNAL,
            label = "Phone Internal Storage",
            subtitle = "Fast private app storage",
            dir = internalDir,
            isRemovable = false,
            isMounted = true
        )

        val extDirs = runCatching { context.getExternalFilesDirs(null) }.getOrNull().orEmpty()
        var sdIndex = 1
        extDirs.filterNotNull().forEachIndexed { idx, dir ->
            val removable = runCatching { Environment.isExternalStorageRemovable(dir) }.getOrDefault(idx > 0)
            val state = runCatching { Environment.getExternalStorageState(dir) }.getOrDefault(Environment.MEDIA_UNMOUNTED)
            val mounted = state == Environment.MEDIA_MOUNTED
            if (removable) {
                val sdId = if (sdIndex == 1) "sd_card" else "sd_card_$sdIndex"
                val sdLabel = if (sdIndex == 1) "SD Card" else "SD Card $sdIndex"
                sdIndex++
                result += buildOption(
                    id = sdId,
                    target = AppStorageTarget.SD_CARD,
                    label = sdLabel,
                    subtitle = if (mounted) "Removable external card" else "Not mounted ($state)",
                    dir = dir,
                    isRemovable = true,
                    isMounted = mounted
                )
            } else if (dir.absolutePath != internalDir.absolutePath) {
                result += buildOption(
                    id = "phone_shared",
                    target = AppStorageTarget.PHONE_SHARED,
                    label = "Phone App External",
                    subtitle = "App folder on shared phone storage",
                    dir = dir,
                    isRemovable = false,
                    isMounted = mounted
                )
            }
        }
        return result
    }

    private fun buildOption(
        id: String,
        target: AppStorageTarget,
        label: String,
        subtitle: String,
        dir: File,
        isRemovable: Boolean,
        isMounted: Boolean
    ): StorageVolumeOption {
        var free = 0L
        var total = 0L
        if (isMounted) {
            runCatching {
                if (!dir.exists()) dir.mkdirs()
                val stat = StatFs(dir.absolutePath)
                free = stat.availableBytes
                total = stat.totalBytes
            }.onFailure {
                free = dir.usableSpace
                total = dir.totalSpace
            }
        }
        val used = if (isMounted) appDataBytesInRoot(dir) else 0L
        return StorageVolumeOption(
            id = id,
            target = target,
            label = label,
            subtitle = subtitle,
            rootPath = dir.absolutePath,
            isRemovable = isRemovable,
            isMounted = isMounted,
            freeBytes = free,
            totalBytes = total,
            appUsedBytes = used
        )
    }

    fun appDataBytesInRoot(root: File): Long {
        var total = 0L
        for (sub in DATA_SUBDIRS) {
            total += directorySizeBytes(File(root, sub))
        }
        return total
    }

    fun directorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        var sum = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) sum += f.length()
        }
        return sum
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", safe / 1_073_741_824.0)
            safe >= 1_048_576L -> String.format(Locale.US, "%.1f MB", safe / 1_048_576.0)
            safe >= 1_024L -> String.format(Locale.US, "%.0f KB", safe / 1_024.0)
            else -> "$safe B"
        }
    }

    /**
     * Rewrites all stored absolute/file-URI root references from [oldRootPath] to [newRootPath]
     * inside serialized `.cweaver` project JSON or `AppSettings` JSON text.
     */
    internal fun rewriteRootPathsInText(text: String, oldRootPath: String, newRootPath: String): String {
        val cleanOld = oldRootPath.trimEnd('/')
        val cleanNew = newRootPath.trimEnd('/')
        if (cleanOld.isBlank() || cleanNew.isBlank() || cleanOld == cleanNew) return text
        return text
            .replace("file://$cleanOld", "file://$cleanNew")
            .replace("file%3A%2F%2F$cleanOld", "file%3A%2F%2F$cleanNew")
            .replace(cleanOld, cleanNew)
    }

    /**
     * Transactionally migrates all existing app data (`graden_projects`, `graden_media`,
     * `graden_thumbs`, `graden_proxies`, `proxies`, `onnx_models`, `graden_fonts`) from the
     * current storage root to [targetOption], rewriting saved `.cweaver` project files and
     * [AppSettings] font paths cleanly before switching the active root config.
     */
    fun migrateAppData(
        context: Context,
        targetOption: StorageVolumeOption,
        migrateExistingData: Boolean = true,
        activeProject: GradenProject? = null,
        currentSettings: AppSettings = MediaPipeline.loadSettings(context),
        onProgress: (percent: Int, message: String) -> Unit = { _, _ -> }
    ): StorageMigrationResult {
        if (!targetOption.isMounted) {
            return StorageMigrationResult(success = false, message = "${targetOption.label} is not mounted.")
        }
        val currentRoot = activeDataRoot(context)
        val targetRoot = File(targetOption.rootPath)
        if (!targetRoot.exists() && !targetRoot.mkdirs()) {
            return StorageMigrationResult(success = false, message = "Cannot create folder on ${targetOption.label}.")
        }
        if (currentRoot.absolutePath == targetRoot.absolutePath) {
            saveConfig(context, AppStorageConfig(volumeId = targetOption.id, rootPath = targetRoot.absolutePath))
            return StorageMigrationResult(
                success = true,
                targetOption = targetOption,
                updatedActiveProject = activeProject,
                updatedSettings = currentSettings,
                message = "Already storing data on ${targetOption.label}."
            )
        }

        if (!migrateExistingData) {
            saveConfig(context, AppStorageConfig(volumeId = targetOption.id, rootPath = targetRoot.absolutePath))
            return StorageMigrationResult(
                success = true,
                targetOption = targetOption,
                updatedActiveProject = activeProject,
                updatedSettings = currentSettings,
                message = "Switched new project & media storage to ${targetOption.label}."
            )
        }

        onProgress(2, "Scanning existing data…")
        val existingBytes = appDataBytesInRoot(currentRoot)
        val usable = runCatching { StatFs(targetRoot.absolutePath).availableBytes }.getOrElse { targetRoot.usableSpace }
        val neededWithHeadroom = (existingBytes * 1.08).toLong() + 1_048_576L
        if (existingBytes > 0L && usable < neededWithHeadroom) {
            return StorageMigrationResult(
                success = false,
                message = "Not enough space on ${targetOption.label} (needs ${formatBytes(neededWithHeadroom)}, available ${formatBytes(usable)})."
            )
        }

        val filesToCopy = mutableListOf<Pair<File, File>>()
        for (sub in DATA_SUBDIRS) {
            val srcSub = File(currentRoot, sub)
            val dstSub = File(targetRoot, sub)
            if (!srcSub.exists()) continue
            srcSub.walkTopDown().forEach { srcFile ->
                if (srcFile.isFile) {
                    val rel = srcFile.relativeTo(srcSub).path
                    filesToCopy += srcFile to File(dstSub, rel)
                }
            }
        }

        var copiedFiles = 0
        var copiedBytes = 0L
        val totalFiles = filesToCopy.size.coerceAtLeast(1)
        val totalBytesSafe = existingBytes.coerceAtLeast(1L)

        try {
            for ((idx, pair) in filesToCopy.withIndex()) {
                val (src, dst) = pair
                dst.parentFile?.mkdirs()
                copyFileVerified(src, dst)
                copiedFiles++
                copiedBytes += src.length()
                if (idx % 4 == 0 || idx == filesToCopy.lastIndex) {
                    val pct = ((copiedBytes.toDouble() / totalBytesSafe) * 82.0).toInt()
                        .coerceIn(5, 86)
                    onProgress(pct, "Copying ${copiedFiles}/$totalFiles (${src.name})…")
                }
            }

            onProgress(90, "Updating project & font references…")
            val oldRoot = currentRoot.absolutePath
            val newRoot = targetRoot.absolutePath
            var rewrittenProjects = 0
            val targetProjectsDir = File(targetRoot, "graden_projects")
            if (targetProjectsDir.exists()) {
                targetProjectsDir.listFiles { f ->
                    f.isFile && (f.extension == MediaPipeline.PROJECT_EXTENSION || f.extension == "graden")
                }?.forEach { projFile ->
                    val raw = runCatching { projFile.readText() }.getOrNull() ?: return@forEach
                    val updated = rewriteRootPathsInText(raw, oldRoot, newRoot)
                    if (updated != raw) {
                        projFile.writeText(updated)
                        rewrittenProjects++
                    }
                }
            }

            val updatedFonts = currentSettings.uploadedFonts.map { entry ->
                entry.copy(filePath = rewriteRootPathsInText(entry.filePath, oldRoot, newRoot))
            }
            val updatedSettings = currentSettings.copy(uploadedFonts = updatedFonts)
            MediaPipeline.saveSettings(context, updatedSettings)

            val updatedActiveProject = activeProject?.let { proj ->
                val serialized = MediaPipeline.serializeProjectJson(proj)
                val rewritten = rewriteRootPathsInText(serialized, oldRoot, newRoot)
                MediaPipeline.deserializeProjectJson(rewritten) ?: proj
            }

            onProgress(96, "Finalizing storage switch…")
            saveConfig(context, AppStorageConfig(volumeId = targetOption.id, rootPath = targetRoot.absolutePath))

            // Clean old files only after verified copy + config switch.
            for (sub in DATA_SUBDIRS) {
                val oldSub = File(currentRoot, sub)
                if (oldSub.exists()) {
                    runCatching { oldSub.deleteRecursively() }
                }
            }

            onProgress(100, "Migration complete")
            return StorageMigrationResult(
                success = true,
                targetOption = targetOption,
                filesCopied = copiedFiles,
                bytesCopied = copiedBytes,
                rewrittenProjects = rewrittenProjects,
                updatedActiveProject = updatedActiveProject,
                updatedSettings = updatedSettings,
                message = "Migrated $copiedFiles files (${formatBytes(copiedBytes)}) to ${targetOption.label}."
            )
        } catch (t: Throwable) {
            // Roll back partial copies on target so old data remains intact.
            for (sub in DATA_SUBDIRS) {
                val partial = File(targetRoot, sub)
                if (partial.exists() && targetRoot.absolutePath != currentRoot.absolutePath) {
                    runCatching { partial.deleteRecursively() }
                }
            }
            return StorageMigrationResult(
                success = false,
                message = t.message ?: "Migration failed cleanly; original data untouched."
            )
        }
    }

    internal fun copyFileVerified(src: File, dst: File) {
        if (dst.exists() && dst.length() == src.length() && src.lastModified() <= dst.lastModified()) {
            return
        }
        val tmp = File(dst.parentFile, "${dst.name}.migtmp")
        FileInputStream(src).use { input ->
            FileOutputStream(tmp).use { output ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    output.write(buf, 0, n)
                }
                output.flush()
            }
        }
        if (tmp.length() != src.length()) {
            tmp.delete()
            throw IllegalStateException("Copy size mismatch for ${src.name}")
        }
        if (dst.exists()) dst.delete()
        if (!tmp.renameTo(dst)) {
            tmp.copyTo(dst, overwrite = true)
            tmp.delete()
        }
    }
}
