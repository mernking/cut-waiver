package com.example.ui.screens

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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VideoSettings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.AppStorageManager
import com.example.engine.AppStorageTarget
import com.example.engine.OnnxModelBundle
import com.example.engine.OnnxModelStatus
import com.example.engine.OnnxSpeechAndMaskEngine
import com.example.engine.StorageVolumeOption
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.example.model.AiProviderProfile
import com.example.model.AiProviderType
import com.example.model.AppAccentColor
import com.example.model.AppSettings
import com.example.model.AppThemeMode
import com.example.model.ExportFormat
import com.example.model.MasterPlatformTarget
import com.example.model.PreviewQualityRatio
import com.example.model.ResolutionPreset
import com.example.model.TranscriptionEngineMode
import com.example.model.VideoCodecOption
import com.example.ui.theme.LocalGradenColors
import java.util.Locale

private enum class SettingsTab(val label: String, val icon: ImageVector) {
    GENERAL("General", Icons.Rounded.Settings),
    AI("AI Models", Icons.Rounded.AutoAwesome),
    RENDERING("Rendering", Icons.Rounded.Speed),
    EXPORT("Export", Icons.Rounded.IosShare)
}

@Composable
fun SettingsScreen(
    appSettings: AppSettings,
    onnxStatus: OnnxModelStatus,
    onnxDownloadProgress: Int?,
    onnxDownloadMessage: String?,
    onBack: () -> Unit,
    onSelectProxyRatio: (PreviewQualityRatio) -> Unit,
    onSelectPreviewRatio: (PreviewQualityRatio) -> Unit,
    onPickProjectsFolder: () -> Unit,
    onResetProjectsFolder: () -> Unit,
    onPickExportsFolder: () -> Unit,
    onResetExportsFolder: () -> Unit,
    onUploadCustomFont: () -> Unit,
    onToggleAutoSave: (Boolean) -> Unit = {},
    onSelectAutoSaveInterval: (Int) -> Unit = {},
    onSetDefaultImageDuration: (Long) -> Unit = {},
    onSelectTranscriptionModel: (String) -> Unit = {},
    onDownloadTranscriptionModel: (String) -> Unit = {},
    onDeleteTranscriptionModel: (String) -> Unit = {},
    onToggleEditFriendlyImport: (Boolean) -> Unit = {},
    onToggleSeparateAudioOnInsert: (Boolean) -> Unit = {},
    onUpdateDefaultExport: (
        ExportFormat,
        VideoCodecOption,
        ResolutionPreset,
        Int,
        MasterPlatformTarget,
        Boolean
    ) -> Unit = { _, _, _, _, _, _ -> },
    onDownloadOnnxBundle: (OnnxModelBundle) -> Unit,
    onDeleteOnnxModels: () -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit = {},
    onSelectAccentColor: (AppAccentColor) -> Unit = {},
    onSelectCustomAccentColor: (Long?) -> Unit = {},
    storageVolumes: List<StorageVolumeOption> = emptyList(),
    activeStorageId: String = "phone_internal",
    isMigratingStorage: Boolean = false,
    storageMigrationProgress: Int = 0,
    storageMigrationMessage: String? = null,
    onRefreshStorageVolumes: () -> Unit = {},
    onMigrateStorage: (volumeId: String, migrateExistingData: Boolean) -> Unit = { _, _ -> },
    onAddLinkedAssetFolder: () -> Unit = {},
    onRemoveLinkedAssetFolder: (String) -> Unit = {},
    byokKeyPreviews: Map<String, String> = emptyMap(),
    aiConnectionTestStatus: String? = null,
    onUpsertAiProfile: (AiProviderProfile, String?) -> Unit = { _, _ -> },
    onDeleteAiProfile: (String) -> Unit = {},
    onSelectAiProfile: (String) -> Unit = {},
    onTestAiConnection: (AiProviderProfile, String?) -> Unit = { _, _ -> },
    onClearAiTestStatus: () -> Unit = {},
    onSelectTranscriptionEngineMode: (TranscriptionEngineMode) -> Unit = {},
    onSelectActiveTranscriptionProfile: (String?) -> Unit = {},
    onSetApiTranscriptionModelId: (String) -> Unit = {}
) {
    val colors = LocalGradenColors.current
    var selectedTab by rememberSaveable { mutableStateOf(SettingsTab.GENERAL) }
    var showCustomAccentDialog by remember { mutableStateOf(false) }
    var pendingMigrationVolume by remember { mutableStateOf<StorageVolumeOption?>(null) }
    var editingAiProfile by remember { mutableStateOf<AiProviderProfile?>(null) }
    var showAiConnectorDialog by remember { mutableStateOf(false) }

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
                .testTag("settings_screen_root"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.panel)
                    .border(0.5.dp, colors.borderSubtle)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.textPrimary
                        )
                    }
                    Column {
                        Text(
                            text = "Cweaver Settings",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary
                        )
                        Text(
                            text = "General · AI Models · Rendering · Default Export",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary
                        )
                    }
                }
                Button(
                    onClick = onBack,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("settings_done_button")
                ) {
                    Text("Done", style = MaterialTheme.typography.labelLarge)
                }
            }

            // 4-Tab Bar (General / AI / Rendering / Export)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.panel.copy(alpha = 0.72f))
                    .border(0.5.dp, colors.borderSubtle)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsTab.entries.forEach { tab ->
                    val isSelected = selectedTab == tab
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) colors.accentContainer else colors.card)
                            .border(
                                width = if (isSelected) 1.2.dp else 0.6.dp,
                                color = if (isSelected) colors.accent else colors.borderSubtle,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { selectedTab = tab }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                            .testTag("settings_tab_${tab.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = if (isSelected) colors.accent else colors.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (isSelected) colors.accent else colors.textPrimary
                        )
                    }
                }
            }

            // Tab Body
            Column(
                modifier = Modifier
                    .weight(1f)
                    .widthIn(max = 700.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                when (selectedTab) {
                    SettingsTab.GENERAL -> {
                        // Appearance: Theme Mode & Accent Color
                        SectionCard(
                            title = "Appearance",
                            icon = Icons.Rounded.Palette,
                            tint = colors.accent
                        ) {
                            Text(
                                text = "Choose a studio theme and highlight accent color.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AppThemeMode.entries.forEach { mode ->
                                    val isSelected = appSettings.themeMode == mode
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isSelected) colors.accentContainer else colors.panel)
                                            .border(
                                                width = if (isSelected) 1.3.dp else 0.7.dp,
                                                color = if (isSelected) colors.accent else colors.borderSubtle,
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .clickable { onSelectThemeMode(mode) }
                                            .padding(horizontal = 14.dp, vertical = 10.dp)
                                            .testTag("settings_theme_${mode.name.lowercase()}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                            ),
                                            color = if (isSelected) colors.accent else colors.textPrimary
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AppAccentColor.entries.forEach { accent ->
                                    val isSelected = appSettings.customAccentHex == null && appSettings.accentColor == accent
                                    val swatch = Color(accent.primaryHex)
                                    Column(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isSelected) colors.accentContainer else Color.Transparent)
                                            .border(
                                                width = if (isSelected) 1.2.dp else 0.dp,
                                                color = if (isSelected) swatch else Color.Transparent,
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .clickable { onSelectAccentColor(accent) }
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                            .testTag("settings_accent_${accent.name.lowercase()}"),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(CircleShape)
                                                .background(swatch)
                                                .border(
                                                    width = if (isSelected) 2.dp else 0.8.dp,
                                                    color = if (isSelected) colors.textPrimary else colors.borderSubtle,
                                                    shape = CircleShape
                                                )
                                        )
                                        Text(
                                            text = accent.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isSelected) colors.textPrimary else colors.textSecondary
                                        )
                                    }
                                }
                                val isCustomSelected = appSettings.customAccentHex != null
                                val customSwatchColor = appSettings.customAccentHex?.let { Color(it or 0xFF000000L) }
                                Column(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (isCustomSelected) colors.accentContainer else Color.Transparent)
                                        .border(
                                            width = if (isCustomSelected) 1.2.dp else 0.dp,
                                            color = if (isCustomSelected) (customSwatchColor ?: colors.accent) else Color.Transparent,
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        .clickable { showCustomAccentDialog = true }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                        .testTag("settings_accent_custom"),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (customSwatchColor != null) {
                                                    Brush.linearGradient(listOf(customSwatchColor, customSwatchColor))
                                                } else {
                                                    Brush.sweepGradient(
                                                        listOf(
                                                            Color(0xFFFF1744),
                                                            Color(0xFFFFD600),
                                                            Color(0xFF00E676),
                                                            Color(0xFF00E5FF),
                                                            Color(0xFF3D7BFF),
                                                            Color(0xFFFF00E5),
                                                            Color(0xFFFF1744)
                                                        )
                                                    )
                                                }
                                            )
                                            .border(
                                                width = if (isCustomSelected) 2.dp else 0.8.dp,
                                                color = if (isCustomSelected) colors.textPrimary else colors.borderSubtle,
                                                shape = CircleShape
                                            )
                                    )
                                    Text(
                                        text = "Custom",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isCustomSelected) colors.textPrimary else colors.textSecondary
                                    )
                                }
                            }
                            if (showCustomAccentDialog) {
                                CustomAccentColorDialog(
                                    initialHex = appSettings.customAccentHex ?: appSettings.accentColor.primaryHex,
                                    onDismiss = { showCustomAccentDialog = false },
                                    onConfirm = { hex ->
                                        onSelectCustomAccentColor(hex)
                                        showCustomAccentDialog = false
                                    }
                                )
                            }
                        }

                        // Default Imported Photo / Image Duration
                        SectionCard(
                            title = "Default Imported Image Duration",
                            icon = Icons.Rounded.Image,
                            tint = colors.clipBlue
                        ) {
                            val secStr = String.format(Locale.US, "%.1fs", appSettings.defaultImageDurationMs / 1000f)
                            Text(
                                text = "Still images added from Files will use $secStr as their initial timeline length.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(2000L, 3000L, 5000L, 8000L, 10000L).forEach { durMs ->
                                    val isSelected = appSettings.defaultImageDurationMs == durMs
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isSelected) colors.accentContainer else colors.panel)
                                            .border(
                                                width = if (isSelected) 1.3.dp else 0.7.dp,
                                                color = if (isSelected) colors.accent else colors.borderSubtle,
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .clickable { onSetDefaultImageDuration(durMs) }
                                            .padding(vertical = 8.dp)
                                            .testTag("settings_img_dur_${durMs / 1000}s"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${durMs / 1000}s",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (isSelected) colors.accent else colors.textPrimary
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Custom Step ($secStr)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textSecondary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SmallStepChip("-0.5s") {
                                        onSetDefaultImageDuration((appSettings.defaultImageDurationMs - 500L).coerceAtLeast(500L))
                                    }
                                    SmallStepChip("+0.5s") {
                                        onSetDefaultImageDuration((appSettings.defaultImageDurationMs + 500L).coerceAtMost(120_000L))
                                    }
                                }
                            }
                        }

                        // Auto-Save (5s default)
                        SectionCard(title = "Auto-Save (.cweaver)", icon = Icons.Rounded.Save, tint = colors.audioGreen) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Background Auto-Save",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "Automatically saves edits every ${appSettings.autoSaveIntervalSec}s while editing.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary
                                    )
                                }
                                Switch(
                                    checked = appSettings.autoSaveEnabled,
                                    onCheckedChange = onToggleAutoSave,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = colors.canvas,
                                        checkedTrackColor = colors.audioGreen,
                                        uncheckedThumbColor = colors.textSecondary,
                                        uncheckedTrackColor = colors.panel
                                    ),
                                    modifier = Modifier.testTag("settings_autosave_switch")
                                )
                            }

                            if (appSettings.autoSaveEnabled) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(5, 10, 30, 60).forEach { sec ->
                                        val isSelected = appSettings.autoSaveIntervalSec == sec
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (isSelected) colors.audioGreenContainer else colors.panel)
                                                .border(
                                                    width = if (isSelected) 1.3.dp else 0.7.dp,
                                                    color = if (isSelected) colors.audioGreen else colors.borderSubtle,
                                                    shape = RoundedCornerShape(12.dp)
                                                )
                                                .clickable { onSelectAutoSaveInterval(sec) }
                                                .padding(vertical = 8.dp)
                                                .testTag("settings_autosave_interval_${sec}s"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "${sec}s",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                color = if (isSelected) colors.audioGreen else colors.textPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // App Data Storage Location (Phone Storage <-> SD Card) & Live Migration
                        SectionCard(
                            title = "App Data Storage (Phone / SD Card)",
                            icon = Icons.Rounded.SdStorage,
                            tint = colors.accent
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Store projects, imported media, proxies, AI models & fonts on Phone or SD Card.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = onRefreshStorageVolumes,
                                    enabled = !isMigratingStorage,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("settings_refresh_storage_button")
                                ) {
                                    Text("Refresh", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                                }
                            }

                            if (isMigratingStorage) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(colors.panel)
                                        .border(0.8.dp, colors.accent, RoundedCornerShape(12.dp))
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "${storageMigrationMessage ?: "Migrating app data…"} ($storageMigrationProgress%)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.accent
                                    )
                                    LinearProgressIndicator(
                                        progress = { (storageMigrationProgress / 100f).coerceIn(0f, 1f) },
                                        color = colors.accent,
                                        trackColor = colors.card,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            if (storageVolumes.isEmpty()) {
                                Text(
                                    text = "Detecting device storage volumes…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textMuted
                                )
                            } else {
                                storageVolumes.forEach { vol ->
                                    val isCurrent = vol.id == activeStorageId
                                    val volIcon = if (vol.target == AppStorageTarget.SD_CARD || vol.isRemovable) {
                                        Icons.Rounded.SdStorage
                                    } else {
                                        Icons.Rounded.PhoneAndroid
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isCurrent) colors.accentContainer.copy(alpha = 0.45f) else colors.panel)
                                            .border(
                                                width = if (isCurrent) 1.3.dp else 0.6.dp,
                                                color = if (isCurrent) colors.accent else colors.borderSubtle,
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .clickable(enabled = vol.isMounted && !isCurrent && !isMigratingStorage) {
                                                pendingMigrationVolume = vol
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                            .testTag("settings_storage_volume_${vol.id}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = volIcon,
                                            contentDescription = vol.label,
                                            tint = if (isCurrent) colors.accent else if (vol.isMounted) colors.textPrimary else colors.textMuted,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = vol.label,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = if (vol.isMounted) colors.textPrimary else colors.textMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (isCurrent) {
                                                    Text(
                                                        text = "ACTIVE",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = colors.accent
                                                    )
                                                }
                                            }
                                            val spaceInfo = if (vol.isMounted) {
                                                "${AppStorageManager.formatBytes(vol.freeBytes)} free · App data: ${AppStorageManager.formatBytes(vol.appUsedBytes)}"
                                            } else {
                                                vol.subtitle
                                            }
                                            Text(
                                                text = spaceInfo,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (!isCurrent && vol.isMounted) {
                                            Row(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(colors.card)
                                                    .border(0.7.dp, colors.accent, RoundedCornerShape(8.dp))
                                                    .padding(horizontal = 9.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.SwapHoriz,
                                                    contentDescription = "Move to ${vol.label}",
                                                    tint = colors.accent,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = "Use / Move",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colors.accent
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        pendingMigrationVolume?.let { targetVol ->
                            val currentVol = storageVolumes.firstOrNull { it.id == activeStorageId }
                            val currentUsedBytes = currentVol?.appUsedBytes ?: 0L
                            AlertDialog(
                                onDismissRequest = { pendingMigrationVolume = null },
                                containerColor = colors.panel,
                                title = {
                                    Text("Switch Storage to ${targetVol.label}", color = colors.textPrimary)
                                },
                                text = {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = "Move your existing projects, imported clips, thumbnails, proxies, AI models, and custom fonts (${AppStorageManager.formatBytes(currentUsedBytes)}) to ${targetVol.label}, or switch for new files only?",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.textSecondary
                                        )
                                        Text(
                                            text = "Available on ${targetVol.label}: ${AppStorageManager.formatBytes(targetVol.freeBytes)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colors.accent
                                        )
                                    }
                                },
                                confirmButton = {
                                    Button(
                                        onClick = {
                                            pendingMigrationVolume = null
                                            onMigrateStorage(targetVol.id, true)
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colors.accent,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier.testTag("storage_migrate_move_confirm")
                                    ) {
                                        Text("Switch & Move Data")
                                    }
                                },
                                dismissButton = {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        TextButton(
                                            onClick = { pendingMigrationVolume = null },
                                            modifier = Modifier.testTag("storage_migrate_cancel")
                                        ) {
                                            Text("Cancel", color = colors.textSecondary)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                pendingMigrationVolume = null
                                                onMigrateStorage(targetVol.id, false)
                                            },
                                            modifier = Modifier.testTag("storage_migrate_switch_only")
                                        ) {
                                            Text("New Files Only", color = colors.textPrimary)
                                        }
                                    }
                                }
                            )
                        }

                        // Storage Locations
                        SectionCard(title = "Storage Folders (SAF)", icon = Icons.Rounded.FolderOpen, tint = colors.clipBlue) {
                            StorageLocationRow(
                                icon = Icons.Rounded.FolderOpen,
                                title = "Project Files (.cweaver)",
                                pathLabel = appSettings.customProjectsPathLabel,
                                hasCustomTree = appSettings.customProjectsTreeUri != null,
                                onPick = onPickProjectsFolder,
                                onReset = onResetProjectsFolder,
                                pickTag = "settings_pick_projects_folder",
                                resetTag = "settings_reset_projects_folder"
                            )

                            StorageLocationRow(
                                icon = Icons.Rounded.Movie,
                                title = "Exported Videos (.mp4 / .mov / .avi / .webm / .3gp)",
                                pathLabel = appSettings.customExportsPathLabel,
                                hasCustomTree = appSettings.customExportsTreeUri != null,
                                onPick = onPickExportsFolder,
                                onReset = onResetExportsFolder,
                                pickTag = "settings_pick_exports_folder",
                                resetTag = "settings_reset_exports_folder"
                            )
                        }

                        // Custom Typography Folder (.ttf / .otf)
                        SectionCard(title = "Custom Font Folder (.ttf / .otf)", icon = Icons.Rounded.FontDownload, tint = colors.accent) {
                            Text(
                                text = "Select a folder containing .ttf or .otf fonts. Cweaver scans it at startup and previews every font live.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                            Text(
                                text = "Folder: ${appSettings.customFontsPathLabel} (${appSettings.uploadedFonts.size} fonts)",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (appSettings.customFontsTreeUri != null) colors.accent else colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Button(
                                onClick = onUploadCustomFont,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.cardHigh,
                                    contentColor = colors.accent
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_upload_font_button")
                            ) {
                                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Select Font Folder")
                            }
                        }

                        // Linked Device Asset Library Folders (SAF)
                        SectionCard(title = "Device Asset Library Folders (SAF)", icon = Icons.Rounded.FolderOpen, tint = colors.audioGreen) {
                            Text(
                                text = "Link stock footage, B-roll, SFX, or music folders on your device. Browse subfolders inside the Media Bin and cite them with @ in AI Agent chat.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                            if (appSettings.linkedAssetFolders.isEmpty()) {
                                Text(
                                    text = "No device asset folders linked yet.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textMuted
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    appSettings.linkedAssetFolders.forEach { folder ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(colors.panel)
                                                .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = colors.audioGreen, modifier = Modifier.size(18.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(folder.displayName, style = MaterialTheme.typography.labelLarge, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("Auto-refresh on open", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                                            }
                                            IconButton(
                                                onClick = { onRemoveLinkedAssetFolder(folder.id) },
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("settings_remove_library_folder_${folder.id}")
                                            ) {
                                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Unlink ${folder.displayName}", tint = colors.error, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                            Button(
                                onClick = onAddLinkedAssetFolder,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.audioGreenContainer,
                                    contentColor = colors.audioGreen
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_add_library_folder_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Link Device Folder")
                            }
                        }
                    }

                    SettingsTab.AI -> {
                        SectionCard(
                            title = "BYOK AI Editing Connectors (Anthropic / OpenAI / Localhost)",
                            icon = Icons.Rounded.Hub,
                            tint = colors.accent
                        ) {
                            Text(
                                text = "Bring your own API keys (stored encrypted in Android Keystore) or point to a local server (Ollama, LM Studio, vLLM) to unlock the AI Director and Sub-Agents.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )

                            if (appSettings.aiProviderProfiles.isEmpty()) {
                                Text(
                                    text = "No AI connectors configured yet.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textMuted
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    appSettings.aiProviderProfiles.forEach { profile ->
                                        val isActive = profile.id == appSettings.activeAiProfileId ||
                                            (appSettings.activeAiProfileId == null && appSettings.aiProviderProfiles.firstOrNull()?.id == profile.id)
                                        val keyMask = byokKeyPreviews[profile.id]
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (isActive) colors.accentContainer.copy(alpha = 0.45f) else colors.panel)
                                                .border(
                                                    width = if (isActive) 1.2.dp else 0.6.dp,
                                                    color = if (isActive) colors.accent else colors.borderSubtle,
                                                    shape = RoundedCornerShape(12.dp)
                                                )
                                                .clickable { onSelectAiProfile(profile.id) }
                                                .padding(horizontal = 10.dp, vertical = 9.dp)
                                                .testTag("settings_ai_profile_${profile.id}"),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isActive) Icons.Rounded.CheckCircle else Icons.Rounded.Key,
                                                contentDescription = profile.label,
                                                tint = if (isActive) colors.accent else colors.textSecondary,
                                                modifier = Modifier.size(19.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = profile.label,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = colors.textPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (isActive) {
                                                        Text(
                                                            text = "ACTIVE",
                                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                            color = colors.accent
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = "${profile.providerType.displayName} · ${profile.modelId}${if (!keyMask.isNullOrBlank()) " · $keyMask" else " · No Key"}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colors.textSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    onClearAiTestStatus()
                                                    editingAiProfile = profile
                                                    showAiConnectorDialog = true
                                                },
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Icon(Icons.Rounded.Edit, contentDescription = "Edit ${profile.label}", tint = colors.textPrimary, modifier = Modifier.size(17.dp))
                                            }
                                            IconButton(
                                                onClick = { onDeleteAiProfile(profile.id) },
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete ${profile.label}", tint = colors.error, modifier = Modifier.size(17.dp))
                                            }
                                        }
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    onClearAiTestStatus()
                                    editingAiProfile = null
                                    showAiConnectorDialog = true
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.accent,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_add_ai_connector_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add AI Connector")
                            }
                        }

                        SectionCard(
                            title = "Speech Transcription Engine",
                            icon = Icons.Rounded.AutoAwesome,
                            tint = colors.audioGreen
                        ) {
                            Text(
                                text = "Switch freely between your downloaded on-device Whisper models (100% offline) and any OpenAI-compatible BYOK /audio/transcriptions API endpoint (OpenAI, Groq, localhost Whisper).",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )

                            SettingPillGroup(
                                label = "Default Transcription Source",
                                options = TranscriptionEngineMode.entries,
                                selected = appSettings.transcriptionEngineMode,
                                labelOf = { it.displayName },
                                onSelect = onSelectTranscriptionEngineMode
                            )

                            if (appSettings.transcriptionEngineMode == TranscriptionEngineMode.BYOK_API) {
                                var apiModelDraft by remember(appSettings.apiTranscriptionModelId) {
                                    mutableStateOf(appSettings.apiTranscriptionModelId)
                                }
                                HorizontalDivider(color = colors.borderSubtle)
                                Text(
                                    text = "BYOK Transcription Connector",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textSecondary
                                )
                                if (appSettings.aiProviderProfiles.isEmpty()) {
                                    Text(
                                        text = "Add an OpenAI or Custom / Localhost connector above to transcribe via API.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.error
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        appSettings.aiProviderProfiles.forEach { profile ->
                                            val isPicked = appSettings.activeTranscriptionProfileId == profile.id ||
                                                (appSettings.activeTranscriptionProfileId == null &&
                                                    (appSettings.activeAiProfileId == profile.id || appSettings.aiProviderProfiles.firstOrNull()?.id == profile.id))
                                            val anthropicNoOverride = profile.providerType == AiProviderType.ANTHROPIC &&
                                                profile.transcriptionEndpoint.isBlank()
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (isPicked) colors.audioGreenContainer.copy(alpha = 0.55f) else colors.panel)
                                                    .border(
                                                        width = if (isPicked) 1.2.dp else 0.6.dp,
                                                        color = if (isPicked) colors.audioGreen else colors.borderSubtle,
                                                        shape = RoundedCornerShape(10.dp)
                                                    )
                                                    .clickable { onSelectActiveTranscriptionProfile(profile.id) }
                                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                                    .testTag("settings_tx_profile_${profile.id}"),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isPicked) Icons.Rounded.CheckCircle else Icons.Rounded.Key,
                                                    contentDescription = profile.label,
                                                    tint = if (isPicked) colors.audioGreen else colors.textSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = profile.label,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = colors.textPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = if (anthropicNoOverride) {
                                                            "Set a Transcription Endpoint URL on this profile to use it for audio"
                                                        } else {
                                                            val mdl = profile.transcriptionModelId.ifBlank { appSettings.apiTranscriptionModelId }
                                                            "${profile.providerType.displayName} · $mdl"
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (anthropicNoOverride) colors.accent else colors.textSecondary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                OutlinedTextField(
                                    value = apiModelDraft,
                                    onValueChange = {
                                        apiModelDraft = it
                                        onSetApiTranscriptionModelId(it)
                                    },
                                    label = { Text("Default API Transcription Model") },
                                    placeholder = { Text("whisper-1 · gpt-4o-transcribe · whisper-large-v3-turbo") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("settings_api_tx_model_input")
                                )
                            }

                            HorizontalDivider(color = colors.borderSubtle)
                            Text(
                                text = "On-Device Downloaded Whisper Models (4 Models)",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Tap any model to make it active for offline transcription.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )

                            if (onnxDownloadProgress != null) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "${onnxDownloadMessage ?: "Downloading..."} ($onnxDownloadProgress%)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.accent
                                    )
                                    LinearProgressIndicator(
                                        progress = { (onnxDownloadProgress / 100f).coerceIn(0f, 1f) },
                                        color = colors.accent,
                                        trackColor = colors.panel,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            OnnxSpeechAndMaskEngine.WHISPER_MODELS.forEach { spec ->
                                val isDownloaded = spec.id in onnxStatus.downloadedModelIds
                                val isSelected = appSettings.transcriptionEngineMode == TranscriptionEngineMode.ON_DEVICE &&
                                    appSettings.selectedTranscriptionModelId == spec.id
                                val sizeMb = onnxStatus.modelSizesMb[spec.id]
                                WhisperModelRow(
                                    title = spec.displayName,
                                    subtitle = if (isDownloaded && sizeMb != null) {
                                        String.format(Locale.US, "%s · Ready (%.1f MB)", spec.subtitle, sizeMb)
                                    } else {
                                        "${spec.subtitle} · ~${spec.approxSizeMb} MB"
                                    },
                                    isDownloaded = isDownloaded,
                                    isSelected = isSelected,
                                    busy = onnxDownloadProgress != null,
                                    onSelect = { onSelectTranscriptionModel(spec.id) },
                                    onDownload = { onDownloadTranscriptionModel(spec.id) },
                                    onDelete = { onDeleteTranscriptionModel(spec.id) },
                                    testTag = "settings_whisper_${spec.id}"
                                )
                            }
                        }

                        SectionCard(
                            title = "Magic Subject Segmentation",
                            icon = Icons.Rounded.AutoAwesome,
                            tint = colors.clipBlue
                        ) {
                            OnnxModelBundleRow(
                                title = OnnxModelBundle.MAGIC_MASK_U2NETP.displayName,
                                subtitle = if (onnxStatus.magicMaskDownloaded) {
                                    String.format(Locale.US, "Ready · %.1f MB on disk", onnxStatus.magicMaskSizeMb)
                                } else {
                                    "~4.7 MB · Foreground subject AI cutout matte"
                                },
                                downloaded = onnxStatus.magicMaskDownloaded,
                                busy = onnxDownloadProgress != null,
                                onDownload = { onDownloadOnnxBundle(OnnxModelBundle.MAGIC_MASK_U2NETP) },
                                testTag = "settings_download_u2netp"
                            )

                            if (onnxStatus.whisperDownloaded || onnxStatus.magicMaskDownloaded) {
                                HorizontalDivider(color = colors.borderSubtle)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(
                                        onClick = onDeleteOnnxModels,
                                        modifier = Modifier.testTag("settings_delete_onnx_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Clear ONNX Models",
                                            tint = colors.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Remove All Downloaded Models", color = colors.error)
                                    }
                                }
                            }
                        }
                    }

                    SettingsTab.RENDERING -> {
                        SectionCard(title = "Playback & Proxy Resolution", icon = Icons.Rounded.Speed, tint = colors.accent) {
                            Text(
                                text = "Paused frames always render at crisp 1:1 native quality so color, effects, masks, and shapes preview cleanly. Active playback uses these ratios.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Native Playback Ratio (${appSettings.previewQualityRatio.subtitle})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textPrimary
                                )
                                RatioSelectorRow(
                                    selected = appSettings.previewQualityRatio,
                                    onSelect = onSelectPreviewRatio,
                                    tagPrefix = "settings_preview_ratio"
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Proxy Playback Ratio (${appSettings.proxyRatio.subtitle})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textPrimary
                                )
                                RatioSelectorRow(
                                    selected = appSettings.proxyRatio,
                                    onSelect = onSelectProxyRatio,
                                    tagPrefix = "settings_proxy_ratio"
                                )
                            }
                        }

                        SectionCard(
                            title = "Edit-Friendly Video Pipeline",
                            icon = Icons.Rounded.VideoSettings,
                            tint = colors.audioGreen
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Keep video audio on a separate track",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "Off (recommended): video clips keep their embedded audio in one track for lock-tight hardware A/V sync. On: placing a video spawns a separate linked audio track automatically.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary
                                    )
                                }
                                Switch(
                                    checked = appSettings.separateAudioOnInsert,
                                    onCheckedChange = onToggleSeparateAudioOnInsert,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = colors.canvas,
                                        checkedTrackColor = colors.audioGreen,
                                        uncheckedThumbColor = colors.textSecondary,
                                        uncheckedTrackColor = colors.panel
                                    ),
                                    modifier = Modifier.testTag("settings_separate_audio_switch")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Keep an extra seekable copy on demand",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "Each video builds one fast edit proxy (short GOP, zero B-frames, embedded audio) once. Enable this only if you import broken or fragmented MP4s that need remuxing.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary
                                    )
                                }
                                Switch(
                                    checked = appSettings.convertMediaToEditFriendly,
                                    onCheckedChange = onToggleEditFriendlyImport,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = colors.canvas,
                                        checkedTrackColor = colors.audioGreen,
                                        uncheckedThumbColor = colors.textSecondary,
                                        uncheckedTrackColor = colors.panel
                                    ),
                                    modifier = Modifier.testTag("settings_edit_friendly_switch")
                                )
                            }

                        }
                    }

                    SettingsTab.EXPORT -> {
                        SectionCard(
                            title = "Default Video Export Profile",
                            icon = Icons.Rounded.IosShare,
                            tint = colors.accent
                        ) {
                            Text(
                                text = "New projects inherit these defaults on the Export screen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Default Container Format",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textSecondary
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(
                                        ExportFormat.MP4,
                                        ExportFormat.MOV,
                                        ExportFormat.AVI,
                                        ExportFormat.WEBM,
                                        ExportFormat.THREE_GP,
                                        ExportFormat.GIF
                                    ).forEach { fmt ->
                                        val isSelected = appSettings.defaultExportFormat == fmt
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (isSelected) colors.accentContainer else colors.panel)
                                                .border(
                                                    width = if (isSelected) 1.2.dp else 0.7.dp,
                                                    color = if (isSelected) colors.accent else colors.borderSubtle,
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                                .clickable {
                                                    onUpdateDefaultExport(
                                                        fmt,
                                                        appSettings.defaultExportCodec,
                                                        appSettings.defaultExportResolution,
                                                        appSettings.defaultExportFps,
                                                        appSettings.defaultMasterPlatformTarget,
                                                        appSettings.defaultNormalizeAudio
                                                    )
                                                }
                                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                                .testTag("settings_default_format_${fmt.extension}"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = fmt.label,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (isSelected) colors.accent else colors.textPrimary,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }

                            SettingPillGroup(
                                label = "Video Codec",
                                options = VideoCodecOption.entries,
                                selected = appSettings.defaultExportCodec,
                                labelOf = { it.label },
                                onSelect = {
                                    onUpdateDefaultExport(
                                        appSettings.defaultExportFormat,
                                        it,
                                        appSettings.defaultExportResolution,
                                        appSettings.defaultExportFps,
                                        appSettings.defaultMasterPlatformTarget,
                                        appSettings.defaultNormalizeAudio
                                    )
                                }
                            )

                            SettingPillGroup(
                                label = "Default Resolution",
                                options = listOf(ResolutionPreset.TIMELINE, ResolutionPreset.P720, ResolutionPreset.P1440, ResolutionPreset.UHD_4K),
                                selected = appSettings.defaultExportResolution,
                                labelOf = { it.label },
                                onSelect = {
                                    onUpdateDefaultExport(
                                        appSettings.defaultExportFormat,
                                        appSettings.defaultExportCodec,
                                        it,
                                        appSettings.defaultExportFps,
                                        appSettings.defaultMasterPlatformTarget,
                                        appSettings.defaultNormalizeAudio
                                    )
                                }
                            )

                            SettingPillGroup(
                                label = "Frame Rate",
                                options = listOf(24, 30, 60),
                                selected = appSettings.defaultExportFps,
                                labelOf = { "${it} fps" },
                                onSelect = {
                                    onUpdateDefaultExport(
                                        appSettings.defaultExportFormat,
                                        appSettings.defaultExportCodec,
                                        appSettings.defaultExportResolution,
                                        it,
                                        appSettings.defaultMasterPlatformTarget,
                                        appSettings.defaultNormalizeAudio
                                    )
                                }
                            )
                        }

                        SectionCard(
                            title = "Default Loudness Mastering",
                            icon = Icons.Rounded.GraphicEq,
                            tint = colors.audioGreen
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Auto-Normalize Audio on Export",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "Applies Fairlight true-peak ceiling & platform LUFS target.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary
                                    )
                                }
                                Switch(
                                    checked = appSettings.defaultNormalizeAudio,
                                    onCheckedChange = {
                                        onUpdateDefaultExport(
                                            appSettings.defaultExportFormat,
                                            appSettings.defaultExportCodec,
                                            appSettings.defaultExportResolution,
                                            appSettings.defaultExportFps,
                                            appSettings.defaultMasterPlatformTarget,
                                            it
                                        )
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = colors.canvas,
                                        checkedTrackColor = colors.audioGreen,
                                        uncheckedThumbColor = colors.textSecondary,
                                        uncheckedTrackColor = colors.panel
                                    )
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                MasterPlatformTarget.entries.forEach { target ->
                                    val isSelected = appSettings.defaultMasterPlatformTarget == target
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isSelected) colors.audioGreenContainer else colors.panel)
                                            .border(
                                                width = if (isSelected) 1.2.dp else 0.6.dp,
                                                color = if (isSelected) colors.audioGreen else colors.borderSubtle,
                                                shape = RoundedCornerShape(10.dp)
                                            )
                                            .clickable {
                                                onUpdateDefaultExport(
                                                    appSettings.defaultExportFormat,
                                                    appSettings.defaultExportCodec,
                                                    appSettings.defaultExportResolution,
                                                    appSettings.defaultExportFps,
                                                    target,
                                                    appSettings.defaultNormalizeAudio
                                                )
                                            }
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = target.displayName,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (isSelected) colors.audioGreen else colors.textPrimary
                                        )
                                        Text(
                                            text = target.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }

        if (showAiConnectorDialog) {
            ByokConnectorEditorDialog(
                initialProfile = editingAiProfile,
                existingKeyMask = editingAiProfile?.let { byokKeyPreviews[it.id] },
                testStatus = aiConnectionTestStatus,
                onDismiss = {
                    showAiConnectorDialog = false
                    onClearAiTestStatus()
                },
                onTestConnection = onTestAiConnection,
                onSave = { profile, rawKey ->
                    onUpsertAiProfile(profile, rawKey)
                    showAiConnectorDialog = false
                    onClearAiTestStatus()
                }
            )
        }
    }
}

@Composable
private fun SmallStepChip(label: String, onClick: () -> Unit) {
    val colors = LocalGradenColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colors.panel)
            .border(0.7.dp, colors.border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = colors.accent)
    }
}

@Composable
private fun <T> SettingPillGroup(
    label: String,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit
) {
    val colors = LocalGradenColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { opt ->
                val isSelected = opt == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) colors.accentContainer else colors.panel)
                        .border(
                            width = if (isSelected) 1.2.dp else 0.7.dp,
                            color = if (isSelected) colors.accent else colors.borderSubtle,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelect(opt) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = labelOf(opt),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSelected) colors.accent else colors.textPrimary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun WhisperModelRow(
    title: String,
    subtitle: String,
    isDownloaded: Boolean,
    isSelected: Boolean,
    busy: Boolean,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
    testTag: String
) {
    val colors = LocalGradenColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) colors.accentContainer.copy(alpha = 0.45f) else colors.panel)
            .border(
                width = if (isSelected) 1.2.dp else 0.6.dp,
                color = when {
                    isSelected -> colors.accent
                    isDownloaded -> colors.audioGreen.copy(alpha = 0.55f)
                    else -> colors.borderSubtle
                },
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onSelect)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = if (isDownloaded) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
            contentDescription = title,
            tint = if (isDownloaded) colors.audioGreen else colors.accent,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isSelected) {
                    Text(
                        text = "ACTIVE",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.accent
                    )
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isDownloaded) {
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete $title",
                    tint = colors.error,
                    modifier = Modifier.size(18.dp)
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.accentContainer)
                    .border(0.8.dp, colors.accent, RoundedCornerShape(10.dp))
                    .clickable(enabled = !busy) { onDownload() }
                    .padding(horizontal = 10.dp, vertical = 7.dp)
                    .testTag("${testTag}_download")
            ) {
                Text(
                    text = "Download",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.accent
                )
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    icon: ImageVector,
    tint: Color,
    content: @Composable () -> Unit
) {
    val colors = LocalGradenColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.card)
            .border(0.8.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary
            )
        }
        content()
    }
}

@Composable
private fun RatioSelectorRow(
    selected: PreviewQualityRatio,
    onSelect: (PreviewQualityRatio) -> Unit,
    tagPrefix: String
) {
    val colors = LocalGradenColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PreviewQualityRatio.entries.forEach { ratio ->
            val isSelected = selected == ratio
            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSelected) colors.accentContainer else colors.panel)
                    .border(
                        width = if (isSelected) 1.3.dp else 0.7.dp,
                        color = if (isSelected) colors.accent else colors.borderSubtle,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clickable { onSelect(ratio) }
                    .padding(vertical = 10.dp)
                    .testTag("${tagPrefix}_${ratio.label}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = ratio.label,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isSelected) colors.accent else colors.textPrimary
                )
            }
        }
    }
}

@Composable
private fun StorageLocationRow(
    icon: ImageVector,
    title: String,
    pathLabel: String,
    hasCustomTree: Boolean,
    onPick: () -> Unit,
    onReset: () -> Unit,
    pickTag: String,
    resetTag: String
) {
    val colors = LocalGradenColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.panel)
            .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, contentDescription = title, tint = colors.accent, modifier = Modifier.size(19.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
            Text(
                text = pathLabel,
                style = MaterialTheme.typography.bodySmall,
                color = if (hasCustomTree) colors.accent else colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (hasCustomTree) {
            IconButton(
                onClick = onReset,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(36.dp)
                    .testTag(resetTag)
            ) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset $title", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
            }
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(colors.card)
                .border(0.8.dp, colors.border, RoundedCornerShape(10.dp))
                .clickable(onClick = onPick)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag(pickTag)
        ) {
            Text(text = "Folder", style = MaterialTheme.typography.labelMedium, color = colors.accent)
        }
    }
}

@Composable
private fun OnnxModelBundleRow(
    title: String,
    subtitle: String,
    downloaded: Boolean,
    busy: Boolean,
    onDownload: () -> Unit,
    testTag: String
) {
    val colors = LocalGradenColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.panel)
            .border(0.6.dp, if (downloaded) colors.audioGreen.copy(alpha = 0.6f) else colors.borderSubtle, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = if (downloaded) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
            contentDescription = title,
            tint = if (downloaded) colors.audioGreen else colors.accent,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
            Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(if (downloaded) colors.audioGreenContainer else colors.accentContainer)
                .border(0.8.dp, if (downloaded) colors.audioGreen else colors.accent, RoundedCornerShape(10.dp))
                .clickable(enabled = !busy) { onDownload() }
                .padding(horizontal = 10.dp, vertical = 7.dp)
                .testTag(testTag)
        ) {
            Text(
                text = if (downloaded) "Update" else "Download",
                style = MaterialTheme.typography.labelMedium,
                color = if (downloaded) colors.audioGreen else colors.accent
            )
        }
    }
}

@Composable
private fun CustomAccentColorDialog(
    initialHex: Long,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit
) {
    val colors = LocalGradenColors.current
    val initHsv = remember(initialHex) {
        FloatArray(3).also {
            android.graphics.Color.colorToHSV((initialHex or 0xFF000000L).toInt(), it)
        }
    }
    var hue by remember { mutableFloatStateOf(initHsv[0]) }
    var sat by remember { mutableFloatStateOf(initHsv[1].coerceIn(0f, 1f)) }
    var value by remember { mutableFloatStateOf(initHsv[2].coerceIn(0.15f, 1f)) }
    val previewColor = remember(hue, sat, value) {
        Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value)))
    }
    var hexInput by remember {
        mutableStateOf(String.format("%06X", (previewColor.toArgb() and 0xFFFFFF)))
    }

    fun syncHexFromHsv() {
        hexInput = String.format("%06X", (android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value)) and 0xFFFFFF))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panel,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(previewColor)
                        .border(1.5.dp, colors.textPrimary.copy(alpha = 0.7f), CircleShape)
                )
                Text("Custom Accent Color", color = colors.textPrimary)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(previewColor)
                        .border(1.dp, colors.border, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "#${String.format("%06X", previewColor.toArgb() and 0xFFFFFF)}",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = if (
                            (0.299f * previewColor.red + 0.587f * previewColor.green + 0.114f * previewColor.blue) > 0.5f
                        ) Color(0xFF111115) else Color.White
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Hue (${hue.toInt()}°)", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color(0xFFFF0000),
                                        Color(0xFFFFFF00),
                                        Color(0xFF00FF00),
                                        Color(0xFF00FFFF),
                                        Color(0xFF0000FF),
                                        Color(0xFFFF00FF),
                                        Color(0xFFFF0000)
                                    )
                                )
                            )
                    )
                    Slider(
                        value = hue,
                        onValueChange = { hue = it; syncHexFromHsv() },
                        valueRange = 0f..360f,
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent),
                        modifier = Modifier.testTag("custom_accent_hue_slider")
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Saturation (${(sat * 100).toInt()}%)", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    Slider(
                        value = sat,
                        onValueChange = { sat = it; syncHexFromHsv() },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(thumbColor = previewColor, activeTrackColor = previewColor),
                        modifier = Modifier.testTag("custom_accent_sat_slider")
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Brightness (${(value * 100).toInt()}%)", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    Slider(
                        value = value,
                        onValueChange = { value = it; syncHexFromHsv() },
                        valueRange = 0.15f..1f,
                        colors = SliderDefaults.colors(thumbColor = previewColor, activeTrackColor = previewColor),
                        modifier = Modifier.testTag("custom_accent_val_slider")
                    )
                }

                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { raw ->
                        val cleaned = raw.trim().removePrefix("#").uppercase(Locale.US).filter { it in "0123456789ABCDEF" }.take(6)
                        hexInput = cleaned
                        if (cleaned.length == 6) {
                            val parsed = cleaned.toLongOrNull(16)
                            if (parsed != null) {
                                val hsv = FloatArray(3)
                                android.graphics.Color.colorToHSV((parsed or 0xFF000000L).toInt(), hsv)
                                hue = hsv[0]
                                sat = hsv[1]
                                value = hsv[2].coerceIn(0.15f, 1f)
                            }
                        }
                    },
                    label = { Text("Hex Code") },
                    prefix = { Text("#", color = colors.textSecondary) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = previewColor,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_accent_hex_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val argb = (previewColor.toArgb().toLong() and 0xFFFFFFFFL) or 0xFF000000L
                    onConfirm(argb)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = previewColor,
                    contentColor = if (
                        (0.299f * previewColor.red + 0.587f * previewColor.green + 0.114f * previewColor.blue) > 0.5f
                    ) Color(0xFF111115) else Color.White
                ),
                modifier = Modifier.testTag("custom_accent_apply_button")
            ) {
                Text("Apply Color")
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
private fun ByokConnectorEditorDialog(
    initialProfile: AiProviderProfile?,
    existingKeyMask: String?,
    testStatus: String?,
    onDismiss: () -> Unit,
    onTestConnection: (AiProviderProfile, String?) -> Unit,
    onSave: (AiProviderProfile, String?) -> Unit
) {
    val colors = LocalGradenColors.current
    var providerType by remember(initialProfile) { mutableStateOf(initialProfile?.providerType ?: AiProviderType.OPENAI) }
    var label by remember(initialProfile) { mutableStateOf(initialProfile?.label ?: providerType.displayName) }
    var baseUrl by remember(initialProfile) { mutableStateOf(initialProfile?.baseUrl ?: providerType.defaultBaseUrl) }
    var modelId by remember(initialProfile) { mutableStateOf(initialProfile?.modelId ?: providerType.defaultModel) }
    var apiKey by remember(initialProfile) { mutableStateOf("") }
    var supportsVision by remember(initialProfile) { mutableStateOf(initialProfile?.supportsVision ?: true) }
    var supportsAudio by remember(initialProfile) { mutableStateOf(initialProfile?.supportsAudio ?: false) }
    var transcriptionEndpoint by remember(initialProfile) { mutableStateOf(initialProfile?.transcriptionEndpoint.orEmpty()) }
    var transcriptionModelId by remember(initialProfile) { mutableStateOf(initialProfile?.transcriptionModelId.orEmpty()) }

    val buildDraftProfile = {
        AiProviderProfile(
            id = initialProfile?.id ?: java.util.UUID.randomUUID().toString(),
            label = label.trim().ifBlank { providerType.displayName },
            providerType = providerType,
            baseUrl = baseUrl.trim().ifBlank { providerType.defaultBaseUrl },
            modelId = modelId.trim().ifBlank { providerType.defaultModel },
            supportsVision = supportsVision,
            supportsAudio = supportsAudio,
            transcriptionEndpoint = transcriptionEndpoint.trim(),
            transcriptionModelId = transcriptionModelId.trim(),
            requiresApiKey = providerType != AiProviderType.CUSTOM_OPENAI
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panel,
        title = {
            Text(
                text = if (initialProfile == null) "Add BYOK AI Connector" else "Edit ${initialProfile.label}",
                color = colors.textPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Provider", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AiProviderType.entries.forEach { pt ->
                        val selected = providerType == pt
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) colors.accentContainer else colors.card)
                                .border(0.9.dp, if (selected) colors.accent else colors.borderSubtle, RoundedCornerShape(10.dp))
                                .clickable {
                                    providerType = pt
                                    if (initialProfile == null || label == initialProfile.providerType.displayName) {
                                        label = pt.displayName
                                    }
                                    baseUrl = pt.defaultBaseUrl
                                    modelId = pt.defaultModel
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                                .testTag("byok_provider_${pt.name.lowercase()}")
                        ) {
                            Text(pt.displayName, style = MaterialTheme.typography.labelSmall, color = if (selected) colors.accent else colors.textPrimary)
                        }
                    }
                }

                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Profile Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("byok_label_input")
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL") },
                    placeholder = { Text(providerType.defaultBaseUrl) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("byok_baseurl_input")
                )
                OutlinedTextField(
                    value = modelId,
                    onValueChange = { modelId = it },
                    label = { Text("Model ID") },
                    placeholder = { Text(providerType.defaultModel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("byok_model_input")
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text(if (!existingKeyMask.isNullOrBlank()) "API Key ($existingKeyMask kept if blank)" else "API Key (optional for localhost)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("byok_apikey_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Vision Frame Inspection", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                        Text("Send preview frame screenshots to model", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    }
                    Switch(
                        checked = supportsVision,
                        onCheckedChange = { supportsVision = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.canvas,
                            checkedTrackColor = colors.accent
                        )
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Direct Audio Input (input_audio)", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                        Text("Send WAV audio clips directly to audio-capable models", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    }
                    Switch(
                        checked = supportsAudio,
                        onCheckedChange = { supportsAudio = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.canvas,
                            checkedTrackColor = colors.audioGreen
                        ),
                        modifier = Modifier.testTag("byok_supports_audio_switch")
                    )
                }

                OutlinedTextField(
                    value = transcriptionEndpoint,
                    onValueChange = { transcriptionEndpoint = it },
                    label = { Text("Transcription Endpoint (optional)") },
                    placeholder = { Text("/v1/audio/transcriptions or full URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("byok_tx_endpoint_input")
                )
                OutlinedTextField(
                    value = transcriptionModelId,
                    onValueChange = { transcriptionModelId = it },
                    label = { Text("Transcription Model ID (optional)") },
                    placeholder = { Text("whisper-1 / gpt-4o-transcribe") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("byok_tx_model_input")
                )

                if (!testStatus.isNullOrBlank()) {
                    Text(
                        text = testStatus,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (testStatus.startsWith("Connected", ignoreCase = true)) colors.audioGreen else colors.accent
                    )
                }

                OutlinedButton(
                    onClick = { onTestConnection(buildDraftProfile(), apiKey.takeIf { it.isNotBlank() }) },
                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("byok_test_connection_button")
                ) {
                    Text("Test Connection")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(buildDraftProfile(), apiKey.takeIf { it.isNotBlank() }) },
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = MaterialTheme.colorScheme.onPrimary),
                modifier = Modifier.testTag("byok_save_button")
            ) {
                Text("Save Connector")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textSecondary)
            }
        }
    )
}


