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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.engine.estimateExportSizeBytes
import com.example.engine.formatBytesHuman
import com.example.engine.formatTimecode
import com.example.model.BitDepthOption
import com.example.model.ExportFormat
import com.example.model.ExportStatus
import com.example.model.MasterPlatformTarget
import com.example.model.ResolutionPreset
import com.example.model.VideoCodecOption
import com.example.ui.theme.LocalGradenColors
import com.example.ui.theme.TimecodeSmallStyle
import com.example.viewmodel.EditorUiState

@Composable
fun ExportScreen(
    uiState: EditorUiState,
    onClose: () -> Unit,
    onSelectFormat: (ExportFormat) -> Unit = {},
    onSelectCodec: (VideoCodecOption) -> Unit,
    onSelectResolution: (ResolutionPreset) -> Unit,
    onUpdateCustomResolution: (Int, Int) -> Unit,
    onSelectFps: (Int) -> Unit,
    onSelectMasterTarget: (MasterPlatformTarget) -> Unit = {},
    onToggleNormalizeAudio: () -> Unit = {},
    onUpdateReelsReframe: (Boolean, com.example.model.ReframeMode) -> Unit = { _, _ -> },
    onPickExportsFolder: () -> Unit = {},
    onResetExportsFolder: () -> Unit = {},
    onRenderClick: () -> Unit,
    onRenderInBackgroundClick: () -> Unit = {},
    onMoveToBackground: () -> Unit = {},
    onExportArchive: () -> Unit = {},
    onCancelExport: () -> Unit,
    onDismissExportStatus: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalGradenColors.current
    val settings = uiState.exportSettings
    val estBytes = estimateExportSizeBytes(uiState.project.totalDurationMs, settings.bitrateMbps)

    var customWText by remember(settings.customWidth) { mutableStateOf(settings.customWidth.toString()) }
    var customHText by remember(settings.customHeight) { mutableStateOf(settings.customHeight.toString()) }

    var pendingBgAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        pendingBgAction?.invoke()
        pendingBgAction = null
    }
    val launchInBackgroundWithPermission: (() -> Unit) -> Unit = { action ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingBgAction = action
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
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
                .windowInsetsPadding(WindowInsets.displayCutout)
                .windowInsetsPadding(WindowInsets.navigationBars),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Bar matching Graden Screen 4
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("export_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close Export",
                        tint = colors.textPrimary
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column {
                    Text(
                        text = "Export",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "${uiState.project.name} · ${formatTimecode(uiState.project.totalDurationMs, settings.fps)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
            }

            // Scrollable Settings Body
            Column(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Supported real export formats
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Format",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            ExportFormat.MP4,
                            ExportFormat.MOV,
                            ExportFormat.AVI,
                            ExportFormat.WEBM,
                            ExportFormat.THREE_GP,
                            ExportFormat.GIF,
                            ExportFormat.M4A,
                            ExportFormat.WAV,
                            ExportFormat.PNG,
                            ExportFormat.CW_ARCHIVE
                        ).forEach { fmt ->
                            SegmentedPill(
                                label = fmt.label,
                                selected = settings.format == fmt,
                                onClick = { onSelectFormat(fmt) },
                                testTag = "export_format_${fmt.extension}"
                            )
                        }
                    }
                }

                val isGif = settings.format == ExportFormat.GIF
                val isAudioOnly = settings.format == ExportFormat.M4A || settings.format == ExportFormat.WAV
                val isPng = settings.format == ExportFormat.PNG
                val isArchive = settings.format == ExportFormat.CW_ARCHIVE

                val bannerText = when (settings.format) {
                    ExportFormat.MOV -> "QuickTime MOV · Hardware H.264/H.265 video + AAC audio packaged with QuickTime metadata for pro NLEs."
                    ExportFormat.AVI -> "RIFF AVI · Motion-JPEG video + uncompressed 16-bit PCM stereo audio for wide legacy playback."
                    ExportFormat.WEBM -> "WebM · VP9/VP8 video + Opus/Vorbis audio optimized for web browsers and lightweight sharing."
                    ExportFormat.THREE_GP -> "3GP · Compact H.264 AVC video + AAC audio in 3GPP mobile container."
                    ExportFormat.GIF -> "Animated GIF · Looping video only (no audio). Auto-sized up to 640 px for smooth playback and compact file size."
                    ExportFormat.M4A -> "M4A Audio Mix · Exports all audio tracks, video sound, EQ, effects, and keyframes as compact AAC audio."
                    ExportFormat.WAV -> "WAV Lossless Audio · Exports uncompressed 16-bit PCM stereo audio ideal for mastering or external DAWs."
                    ExportFormat.PNG -> "PNG Still Frame · Exports the exact graded frame at the current playhead (${formatTimecode(uiState.playheadMs, uiState.project.fps)})."
                    ExportFormat.CW_ARCHIVE -> "CW Archive (.cwarchive) · Packages this full project and ${uiState.project.assets.size} media files into one editable bundle you can share with anyone."
                    ExportFormat.MP4 -> null
                }
                if (bannerText != null) {
                    Text(
                        text = bannerText,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.accent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.accentContainer)
                            .border(0.6.dp, colors.accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("export_format_info_banner")
                    )
                }

                // Location Row: default is public Movies/Cweaver (MediaStore). Tapping opens the
                // system folder picker; a chosen folder becomes the sole export destination.
                SettingRow(label = "Location") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = uiState.appSettings.customExportsPathLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (uiState.appSettings.customExportsTreeUri != null) {
                            TextButton(onClick = onResetExportsFolder) {
                                Text("Default", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                            }
                        }
                        TextButton(onClick = onPickExportsFolder) {
                            Text("Change", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                        }
                    }
                }

                if (!isAudioOnly && !isArchive) {
                    HorizontalDivider(color = colors.borderSubtle)

                    Text(
                        text = if (isPng) "IMAGE" else "VIDEO",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textMuted
                    )
                }

                if (!isGif && !isAudioOnly && !isPng && !isArchive) {
                    when (settings.format) {
                        ExportFormat.MP4, ExportFormat.MOV -> {
                            SettingRow(label = "Codec") {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    VideoCodecOption.entries.forEach { codec ->
                                        SegmentedPill(
                                            label = codec.label,
                                            selected = settings.codec == codec,
                                            onClick = { onSelectCodec(codec) },
                                            testTag = "export_codec_${codec.label.lowercase()}"
                                        )
                                    }
                                }
                            }
                            SettingRow(label = "Encoder") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(colors.audioGreenContainer)
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = if (uiState.hwEncoderSupported) "HW" else "SW",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.audioGreen
                                        )
                                    }
                                    Text(
                                        text = uiState.hwEncoderName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textPrimary
                                    )
                                }
                            }
                            SettingRow(label = "Bit depth") {
                                Text(
                                    text = "8-bit",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textPrimary
                                )
                            }
                        }
                        ExportFormat.AVI -> {
                            SettingRow(label = "Codec") {
                                Text(
                                    text = "Motion-JPEG · PCM 16-bit",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textPrimary
                                )
                            }
                        }
                        ExportFormat.WEBM -> {
                            SettingRow(label = "Codec") {
                                Text(
                                    text = "VP9 / VP8 · Opus",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textPrimary
                                )
                            }
                        }
                        ExportFormat.THREE_GP -> {
                            SettingRow(label = "Codec") {
                                Text(
                                    text = "H.264 AVC · AAC (3GPP)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textPrimary
                                )
                            }
                        }
                        else -> Unit
                    }
                }

                val effectiveW = if (settings.resolutionPreset == ResolutionPreset.TIMELINE) uiState.project.width else settings.effectiveWidth
                val effectiveH = if (settings.resolutionPreset == ResolutionPreset.TIMELINE) uiState.project.height else settings.effectiveHeight

                if (!isAudioOnly && !isArchive) {
                // Resolution Header + Grid
                SettingRow(label = "Resolution") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "$effectiveW × $effectiveH",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.card)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = settings.resolutionPreset.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                        }
                    }
                }

                if (effectiveW != uiState.project.width || effectiveH != uiState.project.height) {
                    Text(
                        text = "Auto-scaling element positions & keyframes from ${uiState.project.width}×${uiState.project.height} → ${effectiveW}×${effectiveH}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.accent
                    )
                }

                // 3-column Resolution Presets Grid matching Graden
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ResolutionPresetCard(
                            preset = ResolutionPreset.TIMELINE,
                            overrideSublabel = "${uiState.project.width}×${uiState.project.height}",
                            selected = settings.resolutionPreset == ResolutionPreset.TIMELINE,
                            onClick = { onSelectResolution(ResolutionPreset.TIMELINE) },
                            modifier = Modifier.weight(1f)
                        )
                        ResolutionPresetCard(
                            preset = ResolutionPreset.P720,
                            selected = settings.resolutionPreset == ResolutionPreset.P720,
                            onClick = { onSelectResolution(ResolutionPreset.P720) },
                            modifier = Modifier.weight(1f)
                        )
                        ResolutionPresetCard(
                            preset = ResolutionPreset.P1440,
                            selected = settings.resolutionPreset == ResolutionPreset.P1440,
                            onClick = { onSelectResolution(ResolutionPreset.P1440) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ResolutionPresetCard(
                            preset = ResolutionPreset.UHD_4K,
                            selected = settings.resolutionPreset == ResolutionPreset.UHD_4K,
                            onClick = { onSelectResolution(ResolutionPreset.UHD_4K) },
                            modifier = Modifier.weight(1f)
                        )
                        ResolutionPresetCard(
                            preset = ResolutionPreset.UHD_8K,
                            selected = settings.resolutionPreset == ResolutionPreset.UHD_8K,
                            onClick = { onSelectResolution(ResolutionPreset.UHD_8K) },
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                // Custom Width x Height Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Custom",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        modifier = Modifier.width(64.dp)
                    )
                    OutlinedTextField(
                        value = customWText,
                        onValueChange = { raw ->
                            customWText = raw.filter { it.isDigit() }.take(4)
                            val w = customWText.toIntOrNull()
                            val h = customHText.toIntOrNull() ?: settings.customHeight
                            if (w != null && w >= 320) onUpdateCustomResolution(w, h)
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.border,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Text("×", color = colors.textMuted)
                    OutlinedTextField(
                        value = customHText,
                        onValueChange = { raw ->
                            customHText = raw.filter { it.isDigit() }.take(4)
                            val w = customWText.toIntOrNull() ?: settings.customWidth
                            val h = customHText.toIntOrNull()
                            if (h != null && h >= 240) onUpdateCustomResolution(w, h)
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.border,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                } // end resolution presets if (!isAudioOnly && !isArchive)

                if (!isAudioOnly && !isPng && !isArchive) {
                    // Frame rate Row
                    SettingRow(label = "Frame rate") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = colors.textMuted,
                                modifier = Modifier.size(14.dp)
                            )
                            val fpsChoices = if (isGif) listOf(8, 12, 15) else listOf(24, 30, 60)
                            fpsChoices.forEach { fpsOpt ->
                                SegmentedPill(
                                    label = "$fpsOpt fps",
                                    selected = settings.fps == fpsOpt,
                                    onClick = { onSelectFps(fpsOpt) },
                                    testTag = "export_fps_$fpsOpt"
                                )
                            }
                        }
                    }
                }

                if (!isAudioOnly && !isPng && !isArchive) {
                    HorizontalDivider(color = colors.borderSubtle)
                    SettingRow(label = "9:16 Reels (Auto Reframe)") {
                        Switch(
                            checked = settings.autoReframeToReels,
                            onCheckedChange = { enabled -> onUpdateReelsReframe(enabled, settings.reframeMode) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = colors.accent,
                                uncheckedTrackColor = colors.card
                            ),
                            modifier = Modifier.testTag("export_reels_reframe_switch")
                        )
                    }
                    if (settings.autoReframeToReels) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                com.example.model.ReframeMode.FOLLOW_SPEAKER to "Follow Speaker",
                                com.example.model.ReframeMode.SPLIT_TWO_SPEAKER to "2-Speaker Split"
                            ).forEach { (mode, label) ->
                                SegmentedPill(
                                    label = label,
                                    selected = settings.reframeMode == mode,
                                    onClick = { onUpdateReelsReframe(true, mode) },
                                    testTag = "export_reframe_mode_${mode.name.lowercase()}"
                                )
                            }
                        }
                        Text(
                            text = "Exports portrait 9:16 using ML Kit face tracking + audio energy VAD.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.accent
                        )
                    }
                }

                if (!isGif && !isPng && !isArchive) {
                    HorizontalDivider(color = colors.borderSubtle)

                    Text(
                        text = "AUDIO MASTERING",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textMuted
                    )

                    SettingRow(label = "Auto-Normalize Audio") {
                        Switch(
                            checked = settings.normalizeAudio,
                            onCheckedChange = { onToggleNormalizeAudio() },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = colors.audioGreen,
                                uncheckedTrackColor = colors.card
                            ),
                            modifier = Modifier.testTag("export_normalize_audio_switch")
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Platform Target (${settings.masterPlatformTarget.subtitle})",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MasterPlatformTarget.entries.forEach { target ->
                                val selected = settings.masterPlatformTarget == target
                                Column(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) colors.audioGreenContainer else colors.card)
                                        .border(
                                            width = if (selected) 1.2.dp else 0.6.dp,
                                            color = if (selected) colors.audioGreen else colors.borderSubtle,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable { onSelectMasterTarget(target) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                        .testTag("export_master_target_${target.name.lowercase()}")
                                ) {
                                    Text(
                                        text = target.displayName,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) colors.audioGreen else colors.textPrimary
                                    )
                                    Text(
                                        text = target.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textMuted
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = colors.borderSubtle)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.panel)
                        .border(0.7.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderZip,
                            contentDescription = "Portable Project Archive",
                            tint = colors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Portable CW Archive (.cwarchive)",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary
                        )
                    }
                    Text(
                        text = "Bundles this project file and all referenced media into one editable .cwarchive package so anyone can open and edit it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    OutlinedButton(
                        onClick = onExportArchive,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .height(48.dp)
                            .testTag("export_archive_cw_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderZip,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Export CW Archive (.cwarchive)")
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }

            // Bottom Sticky Render Bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.panel)
                    .border(0.6.dp, colors.borderSubtle)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val barW = if (settings.resolutionPreset == ResolutionPreset.TIMELINE) uiState.project.width else settings.effectiveWidth
                val barH = if (settings.resolutionPreset == ResolutionPreset.TIMELINE) uiState.project.height else settings.effectiveHeight
                Column(modifier = Modifier.fillMaxWidth()) {
                    when (settings.format) {
                        ExportFormat.GIF -> {
                            val longest = maxOf(barW, barH).coerceAtLeast(1)
                            val scale = (640f / longest).coerceAtMost(1f)
                            val gw = ((barW * scale).toInt().coerceAtLeast(32) and 1.inv())
                            val gh = ((barH * scale).toInt().coerceAtLeast(32) and 1.inv())
                            Text(
                                text = "GIF · ${gw}×${gh} · ${settings.fps} fps",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Looping animation · No audio",
                                style = TimecodeSmallStyle,
                                color = colors.textSecondary
                            )
                        }
                        ExportFormat.M4A, ExportFormat.WAV -> {
                            Text(
                                text = "${settings.format.label} Audio · ${formatTimecode(uiState.project.totalDurationMs, uiState.project.fps)}",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.textPrimary
                            )
                            Text(
                                text = if (settings.format == ExportFormat.WAV) "Lossless 16-bit PCM stereo"
                                else "AAC mix · ${if (settings.normalizeAudio) settings.masterPlatformTarget.displayName else "Raw Audio"}",
                                style = TimecodeSmallStyle,
                                color = colors.textSecondary
                            )
                        }
                        ExportFormat.PNG -> {
                            Text(
                                text = "PNG Frame · ${barW}×${barH}",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Playhead ${formatTimecode(uiState.playheadMs, uiState.project.fps)}",
                                style = TimecodeSmallStyle,
                                color = colors.textSecondary
                            )
                        }
                        ExportFormat.CW_ARCHIVE -> {
                            Text(
                                text = "CW Archive (.cwarchive)",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "${uiState.project.assets.size} media files + editable timeline",
                                style = TimecodeSmallStyle,
                                color = colors.textSecondary
                            )
                        }
                        else -> {
                            val codecSummary = when (settings.format) {
                                ExportFormat.AVI -> "AVI (MJPG + PCM)"
                                ExportFormat.WEBM -> "WebM (VP9/VP8)"
                                ExportFormat.THREE_GP -> "3GP (H.264)"
                                ExportFormat.MOV -> "MOV (${settings.codec.label})"
                                else -> settings.codec.label
                            }
                            Text(
                                text = "$codecSummary · ${barW}×${barH} · ${settings.fps} fps",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "${settings.bitrateMbps} Mbps · ≈ ${formatBytesHuman(estBytes)} · ${if (settings.normalizeAudio) settings.masterPlatformTarget.displayName else "Raw Audio"}",
                                style = TimecodeSmallStyle,
                                color = colors.textSecondary
                            )
                        }
                    }
                }

                val actionLabel = when (settings.format) {
                    ExportFormat.CW_ARCHIVE -> "Export Archive"
                    ExportFormat.PNG -> "Save Frame"
                    ExportFormat.M4A, ExportFormat.WAV -> "Export Audio"
                    else -> "Render"
                }

                val supportsBackgroundRender = settings.format == ExportFormat.MP4 ||
                    settings.format == ExportFormat.MOV ||
                    settings.format == ExportFormat.AVI ||
                    settings.format == ExportFormat.WEBM ||
                    settings.format == ExportFormat.THREE_GP ||
                    settings.format == ExportFormat.GIF ||
                    settings.format == ExportFormat.M4A ||
                    settings.format == ExportFormat.WAV

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (supportsBackgroundRender) {
                        OutlinedButton(
                            onClick = { launchInBackgroundWithPermission(onRenderInBackgroundClick) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .height(48.dp)
                                .testTag("export_background_button")
                        ) {
                            Text(
                                text = "Render in Background",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1
                            )
                        }
                    }
                    Button(
                        onClick = onRenderClick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .height(48.dp)
                            .testTag("export_render_button")
                    ) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                }
            }
        }
    }

    // Export Progress / Result Dialog
    when (val status = uiState.exportStatus) {
        is ExportStatus.Rendering -> {
            AlertDialog(
                onDismissRequest = {},
                containerColor = colors.panel,
                title = { Text("Exporting ${settings.format.label}", color = colors.textPrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(status.stageLabel, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                        LinearProgressIndicator(
                            progress = { (status.progressPercent / 100f).coerceIn(0f, 1f) },
                            color = colors.accent,
                            trackColor = colors.card,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "${status.progressPercent}%" +
                                (status.estimatedRemainingMs?.let { etaMs ->
                                    val secs = (etaMs / 1000L).coerceAtLeast(1L)
                                    val m = secs / 60
                                    val s = secs % 60
                                    if (m > 0) " · ~${m}m ${s}s remaining" else " · ~${s}s remaining"
                                } ?: ""),
                            style = TimecodeSmallStyle,
                            color = colors.accent
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { launchInBackgroundWithPermission(onMoveToBackground) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("export_dialog_background_button")
                    ) {
                        Text("Render in Background", color = colors.accent)
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = onCancelExport,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Cancel", color = colors.error)
                    }
                }
            )
        }

        is ExportStatus.Completed -> {
            AlertDialog(
                onDismissRequest = onDismissExportStatus,
                containerColor = colors.panel,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = colors.audioGreen,
                        modifier = Modifier.size(32.dp)
                    )
                },
                title = { Text("Export Complete", color = colors.textPrimary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Saved to ${uiState.appSettings.customExportsPathLabel} (${formatBytesHuman(status.fileSizeBytes)})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary
                        )
                        Text(
                            text = status.outputPath,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textMuted
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = onDismissExportStatus,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text("Done")
                    }
                }
            )
        }

        is ExportStatus.Failed -> {
            AlertDialog(
                onDismissRequest = onDismissExportStatus,
                containerColor = colors.panel,
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = colors.error,
                        modifier = Modifier.size(32.dp)
                    )
                },
                title = { Text("Export Failed", color = colors.textPrimary) },
                text = {
                    Text(status.message, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                },
                confirmButton = {
                    TextButton(onClick = onDismissExportStatus) {
                        Text("OK", color = colors.accent)
                    }
                }
            )
        }

        ExportStatus.Idle -> Unit
    }
}

@Composable
private fun SettingRow(
    label: String,
    content: @Composable () -> Unit
) {
    val colors = LocalGradenColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary
        )
        content()
    }
}

@Composable
private fun SegmentedPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val colors = LocalGradenColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.accent else colors.card)
            .border(0.6.dp, if (selected) colors.accent else colors.border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else colors.textPrimary
        )
    }
}

@Composable
private fun ResolutionPresetCard(
    preset: ResolutionPreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    overrideSublabel: String? = null
) {
    val colors = LocalGradenColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.accentContainer else colors.card)
            .border(
                width = if (selected) 1.2.dp else 0.6.dp,
                color = if (selected) colors.accent else colors.borderSubtle,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp)
            .testTag("export_res_${preset.name.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = preset.label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) colors.accent else colors.textPrimary
        )
        Text(
            text = overrideSublabel ?: preset.sublabel,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted
        )
    }
}
