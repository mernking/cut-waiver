package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.engine.formatBytesHuman
import com.example.engine.formatDurationShort
import com.example.model.BitDepthOption
import com.example.model.ExportFormat
import com.example.model.ExportSettings
import com.example.model.GradenProject
import com.example.model.MasterPlatformTarget
import com.example.model.RenderJobStatus
import com.example.model.RenderQueueItem
import com.example.model.ResolutionPreset
import com.example.model.VideoCodecOption
import com.example.ui.theme.LocalGradenColors

@Composable
fun RenderQueueScreen(
    projects: List<GradenProject>,
    renderQueue: List<RenderQueueItem>,
    defaultExportSettings: ExportSettings,
    onBack: () -> Unit,
    onEnqueueProjects: (List<String>, ExportSettings) -> Unit,
    onCancelJob: (String) -> Unit,
    onRemoveJob: (String) -> Unit,
    onRetryJob: (String) -> Unit,
    onMoveJob: (String, Int) -> Unit,
    onClearCompleted: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalGradenColors.current
    var showAddDialog by remember { mutableStateOf(false) }

    var pendingEnqueue by remember { mutableStateOf<Pair<List<String>, ExportSettings>?>(null) }
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        pendingEnqueue?.let { (ids, settings) -> onEnqueueProjects(ids, settings) }
        pendingEnqueue = null
    }
    val enqueueWithNotificationPermission: (List<String>, ExportSettings) -> Unit = { ids, settings ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingEnqueue = ids to settings
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onEnqueueProjects(ids, settings)
        }
    }

    val activeCount = renderQueue.count { it.status == RenderJobStatus.RENDERING || it.status == RenderJobStatus.QUEUED }
    val finishedCount = renderQueue.count {
        it.status == RenderJobStatus.COMPLETED || it.status == RenderJobStatus.FAILED || it.status == RenderJobStatus.CANCELLED
    }

    Scaffold(
        containerColor = colors.canvas,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas)
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.displayCutout)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .testTag("render_queue_screen")
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.panel)
                    .border(0.5.dp, colors.borderSubtle)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("render_queue_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.textPrimary
                        )
                    }
                    Column {
                        Text(
                            text = "Render Queue",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary
                        )
                        Text(
                            text = if (activeCount > 0) "$activeCount active/queued · sequential export"
                            else "Batch export projects one after another",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                }

                if (finishedCount > 0) {
                    TextButton(
                        onClick = onClearCompleted,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("render_queue_clear_finished")
                    ) {
                        Text("Clear Done", color = colors.textSecondary)
                    }
                }
            }

            // Primary Queue Action Header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Button(
                    onClick = { showAddDialog = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("render_queue_add_projects_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Select Projects to Render", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                }
            }

            if (renderQueue.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(colors.card)
                                .border(0.8.dp, colors.border, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QueuePlayNext,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Text(
                            text = "No queued renders yet",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Select one or more projects, configure your export settings, and Cweaver will render them sequentially in the background.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    itemsIndexed(renderQueue, key = { _, item -> item.id }) { index, item ->
                        val prevQueued = index > 0 && renderQueue[index - 1].status == RenderJobStatus.QUEUED
                        val nextQueued = index < renderQueue.lastIndex && renderQueue[index + 1].status == RenderJobStatus.QUEUED
                        RenderQueueJobCard(
                            item = item,
                            canMoveUp = item.status == RenderJobStatus.QUEUED && prevQueued,
                            canMoveDown = item.status == RenderJobStatus.QUEUED && nextQueued,
                            onMoveUp = { onMoveJob(item.id, -1) },
                            onMoveDown = { onMoveJob(item.id, 1) },
                            onCancel = { onCancelJob(item.id) },
                            onRetry = { onRetryJob(item.id) },
                            onRemove = { onRemoveJob(item.id) }
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddProjectsToQueueDialog(
            projects = projects,
            initialSettings = defaultExportSettings,
            onDismiss = { showAddDialog = false },
            onConfirmQueue = { ids, settings ->
                showAddDialog = false
                enqueueWithNotificationPermission(ids, settings)
            }
        )
    }
}

@Composable
private fun RenderQueueJobCard(
    item: RenderQueueItem,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit
) {
    val colors = LocalGradenColors.current
    val statusColor = when (item.status) {
        RenderJobStatus.RENDERING -> colors.accent
        RenderJobStatus.QUEUED -> colors.clipBlue
        RenderJobStatus.COMPLETED -> colors.audioGreen
        RenderJobStatus.FAILED -> colors.error
        RenderJobStatus.CANCELLED -> colors.textMuted
    }
    Column(
        modifier = Modifier
            .widthIn(max = 600.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.card)
            .border(
                width = if (item.status == RenderJobStatus.RENDERING) 1.2.dp else 0.7.dp,
                color = if (item.status == RenderJobStatus.RENDERING) colors.accent else colors.borderSubtle,
                shape = RoundedCornerShape(16.dp)
            )
            .padding(14.dp)
            .testTag("render_job_card_${item.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (item.status) {
                RenderJobStatus.RENDERING -> CircularProgressIndicator(
                    progress = { (item.progressPercent / 100f).coerceIn(0f, 1f) },
                    color = colors.accent,
                    trackColor = colors.panel,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(24.dp)
                )
                RenderJobStatus.QUEUED -> Icon(Icons.Rounded.Schedule, contentDescription = "Queued", tint = statusColor, modifier = Modifier.size(22.dp))
                RenderJobStatus.COMPLETED -> Icon(Icons.Rounded.CheckCircle, contentDescription = "Completed", tint = statusColor, modifier = Modifier.size(22.dp))
                RenderJobStatus.FAILED -> Icon(Icons.Rounded.ErrorOutline, contentDescription = "Failed", tint = statusColor, modifier = Modifier.size(22.dp))
                RenderJobStatus.CANCELLED -> Icon(Icons.Rounded.Close, contentDescription = "Cancelled", tint = statusColor, modifier = Modifier.size(22.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.projectName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val specSummary = "${item.settings.format.label} · ${item.settings.codec.label} · ${item.settings.resolutionPreset.label} · ${item.settings.fps} fps"
                Text(
                    text = specSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(statusColor.copy(alpha = 0.16f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (item.status == RenderJobStatus.RENDERING) "${item.progressPercent}%" else item.status.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = statusColor
                )
            }
        }

        if (item.status == RenderJobStatus.RENDERING) {
            LinearProgressIndicator(
                progress = { (item.progressPercent / 100f).coerceIn(0f, 1f) },
                color = colors.accent,
                trackColor = colors.panel,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
            val etaLabel = item.estimatedRemainingMs?.takeIf { it > 0L }?.let { " · ~${formatDurationShort(it)} left" }.orEmpty()
            Text(
                text = "${item.stageLabel}$etaLabel",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        } else if (item.status == RenderJobStatus.COMPLETED && !item.outputPath.isNullOrBlank()) {
            Text(
                text = "Saved ${if (item.fileSizeBytes > 0) "(${formatBytesHuman(item.fileSizeBytes)}) " else ""}to ${item.outputPath}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.audioGreen,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        } else if (item.status == RenderJobStatus.FAILED && !item.errorMessage.isNullOrBlank()) {
            Text(
                text = item.errorMessage,
                style = MaterialTheme.typography.labelSmall,
                color = colors.error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (canMoveUp) {
                IconButton(
                    onClick = onMoveUp,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("render_job_up_${item.id}")
                ) {
                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                }
            }
            if (canMoveDown) {
                IconButton(
                    onClick = onMoveDown,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("render_job_down_${item.id}")
                ) {
                    Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                }
            }
            if (item.status == RenderJobStatus.RENDERING || item.status == RenderJobStatus.QUEUED) {
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("render_job_cancel_${item.id}")
                ) {
                    Text("Cancel", color = colors.error)
                }
            }
            if (item.status == RenderJobStatus.FAILED || item.status == RenderJobStatus.CANCELLED) {
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("render_job_retry_${item.id}")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Retry", color = colors.accent)
                }
            }
            if (item.status != RenderJobStatus.RENDERING) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("render_job_remove_${item.id}")
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove job", tint = colors.textMuted, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun AddProjectsToQueueDialog(
    projects: List<GradenProject>,
    initialSettings: ExportSettings,
    onDismiss: () -> Unit,
    onConfirmQueue: (List<String>, ExportSettings) -> Unit
) {
    val colors = LocalGradenColors.current
    var selectedIds by remember(projects) { mutableStateOf(projects.take(1).map { it.id }.toSet()) }
    var settings by remember(initialSettings) { mutableStateOf(initialSettings) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panel,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = colors.accent)
                Text("Queue Projects", color = colors.textPrimary)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Select Projects (${selectedIds.size}/${projects.size})", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                if (projects.isEmpty()) {
                    Text("Create a project first to add it to the render queue.", style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        projects.forEach { proj ->
                            val checked = proj.id in selectedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (checked) colors.accentContainer.copy(alpha = 0.45f) else colors.card)
                                    .border(
                                        0.8.dp,
                                        if (checked) colors.accent else colors.borderSubtle,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        selectedIds = if (checked) selectedIds - proj.id else selectedIds + proj.id
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .testTag("queue_select_project_${proj.id}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        selectedIds = if (it) selectedIds + proj.id else selectedIds - proj.id
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = colors.accent)
                                )
                                Icon(Icons.Rounded.Movie, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(proj.name, style = MaterialTheme.typography.labelLarge, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${proj.aspectLabel} · ${proj.fps} fps · ${formatDurationShort(proj.totalDurationMs)}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = colors.borderSubtle)
                Text("Export Settings", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)

                // Format
                QueueSettingRow("Format") {
                    listOf(
                        ExportFormat.MP4,
                        ExportFormat.MOV,
                        ExportFormat.AVI,
                        ExportFormat.WEBM,
                        ExportFormat.THREE_GP,
                        ExportFormat.GIF,
                        ExportFormat.M4A,
                        ExportFormat.WAV
                    ).forEach { fmt ->
                        QueueChip(fmt.label, settings.format == fmt, "queue_fmt_${fmt.name.lowercase()}") {
                            settings = settings.copy(format = fmt)
                        }
                    }
                }

                // Codec
                QueueSettingRow("Codec") {
                    VideoCodecOption.entries.forEach { codec ->
                        QueueChip(codec.label, settings.codec == codec, "queue_codec_${codec.name.lowercase()}") {
                            settings = settings.copy(codec = codec)
                        }
                    }
                }

                // Bit Depth
                QueueSettingRow("Bit Depth") {
                    BitDepthOption.entries.forEach { bd ->
                        QueueChip(bd.label, settings.bitDepth == bd, "queue_bit_${bd.name.lowercase()}") {
                            settings = settings.copy(bitDepth = bd)
                        }
                    }
                }

                // Resolution
                QueueSettingRow("Resolution") {
                    ResolutionPreset.entries.filter { it != ResolutionPreset.CUSTOM }.forEach { res ->
                        QueueChip(res.label, settings.resolutionPreset == res, "queue_res_${res.name.lowercase()}") {
                            settings = settings.copy(resolutionPreset = res)
                        }
                    }
                }

                // FPS
                QueueSettingRow("Frame Rate") {
                    listOf(24, 25, 30, 60).forEach { fps ->
                        QueueChip("$fps fps", settings.fps == fps, "queue_fps_$fps") {
                            settings = settings.copy(fps = fps)
                        }
                    }
                }

                // Sound Target
                QueueSettingRow("Sound Target") {
                    MasterPlatformTarget.entries.forEach { target ->
                        QueueChip(target.displayName, settings.masterPlatformTarget == target, "queue_sound_${target.name.lowercase()}") {
                            settings = settings.copy(masterPlatformTarget = target)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Normalize Audio", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                    Switch(
                        checked = settings.normalizeAudio,
                        onCheckedChange = { settings = settings.copy(normalizeAudio = it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = colors.accent, checkedTrackColor = colors.accentContainer),
                        modifier = Modifier.testTag("queue_normalize_audio_switch")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmQueue(selectedIds.toList(), settings) },
                enabled = selectedIds.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("queue_confirm_add_button")
            ) {
                Text("Add to Render Queue (${selectedIds.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textSecondary)
            }
        }
    )
}

@Composable
private fun QueueSettingRow(
    label: String,
    content: @Composable () -> Unit
) {
    val colors = LocalGradenColors.current
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            content()
        }
    }
}

@Composable
private fun QueueChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val colors = LocalGradenColors.current
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.accentContainer else colors.card)
            .border(0.8.dp, if (selected) colors.accent else colors.borderSubtle, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            color = if (selected) colors.accent else colors.textPrimary,
            maxLines = 1
        )
    }
}
