package com.example.render.export

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.engine.formatBytesHuman
import com.example.model.ExportStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class BackgroundRenderSnapshot(
    val isActive: Boolean = false,
    val projectName: String = "",
    val formatLabel: String = "MP4",
    val status: ExportStatus = ExportStatus.Idle
)

/**
 * Coordinates lifecycle & cancellation between [GradenViewModel], [BackgroundRenderService],
 * notification actions, and Android 15 foreground service timeouts.
 */
object BackgroundRenderCoordinator {
    private val _snapshot = MutableStateFlow(BackgroundRenderSnapshot())
    val snapshot: StateFlow<BackgroundRenderSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var cancelCallback: (() -> Unit)? = null

    fun beginSession(
        projectName: String,
        formatLabel: String,
        onCancel: () -> Unit
    ) {
        cancelCallback = onCancel
        _snapshot.value = BackgroundRenderSnapshot(
            isActive = true,
            projectName = projectName,
            formatLabel = formatLabel,
            status = ExportStatus.Rendering(0, "Preparing export…")
        )
    }

    fun updateStatus(status: ExportStatus) {
        val current = _snapshot.value
        val active = status is ExportStatus.Rendering
        _snapshot.value = current.copy(
            isActive = active,
            status = status
        )
        if (!active) {
            cancelCallback = null
        }
    }

    fun requestCancel() {
        val cb = cancelCallback
        cancelCallback = null
        _snapshot.value = _snapshot.value.copy(
            isActive = false,
            status = ExportStatus.Idle
        )
        cb?.invoke()
    }

    fun clearSession() {
        cancelCallback = null
        _snapshot.value = BackgroundRenderSnapshot()
    }
}

/**
 * Android Foreground Service (`mediaProcessing|dataSync`) that keeps exports running smoothly
 * when the user leaves the Export screen or puts Cweaver in the background.
 */
class BackgroundRenderService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
    }

    override fun onDestroy() {
        releaseWakeLock()
        if (activeInstance === this) activeInstance = null
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannels()
        when (intent?.action) {
            ACTION_START -> {
                acquireWakeLock()
                val projectName = intent.getStringExtra(EXTRA_PROJECT_NAME).orEmpty().ifBlank { "Project" }
                val formatLabel = intent.getStringExtra(EXTRA_FORMAT_LABEL).orEmpty().ifBlank { "MP4" }
                val progress = intent.getIntExtra(EXTRA_PROGRESS, 0).coerceIn(0, 100)
                val stage = intent.getStringExtra(EXTRA_STAGE).orEmpty().ifBlank { "Rendering in background…" }
                val notif = buildProgressNotification(projectName, formatLabel, progress, stage, null)
                startForegroundCompat(notif)
            }
            ACTION_UPDATE -> {
                acquireWakeLock()
                val snap = BackgroundRenderCoordinator.snapshot.value
                val projectName = intent.getStringExtra(EXTRA_PROJECT_NAME) ?: snap.projectName.ifBlank { "Project" }
                val formatLabel = intent.getStringExtra(EXTRA_FORMAT_LABEL) ?: snap.formatLabel.ifBlank { "MP4" }
                val progress = intent.getIntExtra(EXTRA_PROGRESS, 0).coerceIn(0, 100)
                val stage = intent.getStringExtra(EXTRA_STAGE).orEmpty().ifBlank { "Rendering…" }
                val etaMs = intent.getLongExtra(EXTRA_ETA_MS, -1L).takeIf { it > 0L }
                val notif = buildProgressNotification(projectName, formatLabel, progress, stage, etaMs)
                startForegroundCompat(notif)
            }
            ACTION_COMPLETE -> {
                val projectName = intent.getStringExtra(EXTRA_PROJECT_NAME).orEmpty().ifBlank { "Project" }
                val outputPath = intent.getStringExtra(EXTRA_OUTPUT_PATH).orEmpty()
                val fileBytes = intent.getLongExtra(EXTRA_FILE_BYTES, 0L)
                postResultNotification(
                    title = "$projectName exported",
                    text = if (fileBytes > 0L) {
                        "Saved (${formatBytesHuman(fileBytes)}) · $outputPath"
                    } else {
                        "Saved to $outputPath"
                    },
                    isError = false
                )
                stopForegroundCompat()
                stopSelf()
            }
            ACTION_FAIL -> {
                val projectName = intent.getStringExtra(EXTRA_PROJECT_NAME).orEmpty().ifBlank { "Project" }
                val message = intent.getStringExtra(EXTRA_ERROR_MSG).orEmpty().ifBlank { "Export failed" }
                postResultNotification(
                    title = "$projectName export failed",
                    text = message,
                    isError = true
                )
                stopForegroundCompat()
                stopSelf()
            }
            ACTION_CANCEL -> {
                BackgroundRenderCoordinator.requestCancel()
                stopForegroundCompat()
                stopSelf()
            }
            ACTION_STOP -> {
                stopForegroundCompat()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        val snap = BackgroundRenderCoordinator.snapshot.value
        BackgroundRenderCoordinator.requestCancel()
        postResultNotification(
            title = "${snap.projectName.ifBlank { "Project" }} render paused",
            text = "Background processing limit reached. Open Cweaver to resume or re-render.",
            isError = true
        )
        stopForegroundCompat()
        stopSelf(startId)
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 35) {
            startForeground(
                NOTIF_ID_PROGRESS,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID_PROGRESS,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIF_ID_PROGRESS, notification)
        }
    }

    private fun acquireWakeLock() {
        runCatching {
            val existing = wakeLock
            if (existing != null && existing.isHeld) {
                return
            }
            val pm = getSystemService(PowerManager::class.java) ?: return
            val wl = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "Cweaver:BackgroundRenderWakeLock"
            ).apply {
                setReferenceCounted(false)
                // Safety timeout of 30 minutes so a hung job never drains battery indefinitely.
                acquire(30L * 60L * 1000L)
            }
            wakeLock = wl
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            wakeLock?.let { wl ->
                if (wl.isHeld) wl.release()
            }
        }
        wakeLock = null
    }

    private fun stopForegroundCompat() {
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun updateNotificationDirectly(
        projectName: String,
        formatLabel: String,
        progress: Int,
        stage: String,
        etaMs: Long?
    ) {
        ensureNotificationChannels()
        if (!canPostNotifications()) return
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val notif = buildProgressNotification(projectName, formatLabel, progress, stage, etaMs)
        nm.notify(NOTIF_ID_PROGRESS, notif)
    }

    private fun canPostNotifications(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
    }

    private fun ensureNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_PROGRESS) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_PROGRESS,
                    "Background Rendering",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows progress while exporting video or audio in the background"
                    setShowBadge(false)
                }
            )
        }
        if (nm.getNotificationChannel(CHANNEL_RESULT) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_RESULT,
                    "Export Status",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Notifies when a background export completes or fails"
                }
            )
        }
    }

    private fun buildContentIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            1001,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun buildCancelIntent(): PendingIntent {
        val intent = Intent(this, BackgroundRenderService::class.java).apply {
            action = ACTION_CANCEL
        }
        return PendingIntent.getService(
            this,
            1002,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun buildProgressNotification(
        projectName: String,
        formatLabel: String,
        progress: Int,
        stage: String,
        etaMs: Long?
    ): Notification {
        val etaText = etaMs?.let { ms ->
            val secs = (ms / 1000L).coerceAtLeast(1L)
            val m = secs / 60L
            val s = secs % 60L
            if (m > 0) " · ~${m}m ${s}s" else " · ~${s}s"
        }.orEmpty()
        return NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_cut_weaver_logo)
            .setContentTitle("Rendering $projectName ($formatLabel) · $progress%")
            .setContentText("$stage$etaText")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress.coerceIn(0, 100), progress <= 0)
            .setContentIntent(buildContentIntent())
            .addAction(0, "Cancel", buildCancelIntent())
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()
    }

    private fun postResultNotification(title: String, text: String, isError: Boolean) {
        if (!canPostNotifications()) return
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val notif = NotificationCompat.Builder(this, CHANNEL_RESULT)
            .setSmallIcon(R.drawable.ic_cut_weaver_logo)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(buildContentIntent())
            .setCategory(if (isError) NotificationCompat.CATEGORY_ERROR else NotificationCompat.CATEGORY_STATUS)
            .build()
        nm.notify(NOTIF_ID_RESULT, notif)
    }

    companion object {
        @Volatile
        private var activeInstance: BackgroundRenderService? = null

        private const val CHANNEL_PROGRESS = "cweaver_export_progress"
        private const val CHANNEL_RESULT = "cweaver_export_result"
        private const val NOTIF_ID_PROGRESS = 4041
        private const val NOTIF_ID_RESULT = 4042

        const val ACTION_START = "com.example.render.export.ACTION_START"
        const val ACTION_UPDATE = "com.example.render.export.ACTION_UPDATE"
        const val ACTION_COMPLETE = "com.example.render.export.ACTION_COMPLETE"
        const val ACTION_FAIL = "com.example.render.export.ACTION_FAIL"
        const val ACTION_CANCEL = "com.example.render.export.ACTION_CANCEL"
        const val ACTION_STOP = "com.example.render.export.ACTION_STOP"

        private const val EXTRA_PROJECT_NAME = "project_name"
        private const val EXTRA_FORMAT_LABEL = "format_label"
        private const val EXTRA_PROGRESS = "progress"
        private const val EXTRA_STAGE = "stage"
        private const val EXTRA_ETA_MS = "eta_ms"
        private const val EXTRA_OUTPUT_PATH = "output_path"
        private const val EXTRA_FILE_BYTES = "file_bytes"
        private const val EXTRA_ERROR_MSG = "error_msg"

        fun start(
            context: Context,
            projectName: String,
            formatLabel: String,
            progressPercent: Int = 0,
            stageLabel: String = "Rendering in background…"
        ) {
            runCatching {
                val intent = Intent(context, BackgroundRenderService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_PROJECT_NAME, projectName)
                    putExtra(EXTRA_FORMAT_LABEL, formatLabel)
                    putExtra(EXTRA_PROGRESS, progressPercent)
                    putExtra(EXTRA_STAGE, stageLabel)
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun updateProgress(
            context: Context,
            projectName: String,
            formatLabel: String,
            progressPercent: Int,
            stageLabel: String,
            estimatedRemainingMs: Long?
        ) {
            val inst = activeInstance
            if (inst != null) {
                runCatching {
                    inst.updateNotificationDirectly(
                        projectName = projectName,
                        formatLabel = formatLabel,
                        progress = progressPercent,
                        stage = stageLabel,
                        etaMs = estimatedRemainingMs
                    )
                }
                return
            }
            runCatching {
                val intent = Intent(context, BackgroundRenderService::class.java).apply {
                    action = ACTION_UPDATE
                    putExtra(EXTRA_PROJECT_NAME, projectName)
                    putExtra(EXTRA_FORMAT_LABEL, formatLabel)
                    putExtra(EXTRA_PROGRESS, progressPercent)
                    putExtra(EXTRA_STAGE, stageLabel)
                    putExtra(EXTRA_ETA_MS, estimatedRemainingMs ?: -1L)
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun notifyCompleted(
            context: Context,
            projectName: String,
            outputPath: String,
            fileSizeBytes: Long
        ) {
            val inst = activeInstance
            if (inst != null) {
                runCatching {
                    inst.ensureNotificationChannels()
                    inst.postResultNotification(
                        title = "$projectName exported",
                        text = if (fileSizeBytes > 0L) {
                            "Saved (${formatBytesHuman(fileSizeBytes)}) · $outputPath"
                        } else {
                            "Saved to $outputPath"
                        },
                        isError = false
                    )
                    inst.stopForegroundCompat()
                    inst.stopSelf()
                }
                return
            }
            runCatching {
                val intent = Intent(context, BackgroundRenderService::class.java).apply {
                    action = ACTION_COMPLETE
                    putExtra(EXTRA_PROJECT_NAME, projectName)
                    putExtra(EXTRA_OUTPUT_PATH, outputPath)
                    putExtra(EXTRA_FILE_BYTES, fileSizeBytes)
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun notifyFailed(
            context: Context,
            projectName: String,
            message: String
        ) {
            val inst = activeInstance
            if (inst != null) {
                runCatching {
                    inst.ensureNotificationChannels()
                    inst.postResultNotification(
                        title = "$projectName export failed",
                        text = message,
                        isError = true
                    )
                    inst.stopForegroundCompat()
                    inst.stopSelf()
                }
                return
            }
            runCatching {
                val intent = Intent(context, BackgroundRenderService::class.java).apply {
                    action = ACTION_FAIL
                    putExtra(EXTRA_PROJECT_NAME, projectName)
                    putExtra(EXTRA_ERROR_MSG, message)
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            val inst = activeInstance
            if (inst != null) {
                runCatching {
                    inst.stopForegroundCompat()
                    inst.stopSelf()
                }
                return
            }
            runCatching {
                val intent = Intent(context, BackgroundRenderService::class.java).apply {
                    action = ACTION_STOP
                }
                context.stopService(intent)
            }
        }
    }
}
