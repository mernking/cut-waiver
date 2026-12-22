package com.example.ui.components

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.engine.BrollSuggestion
import com.example.engine.ReframeApplyMode
import com.example.engine.ReframeAspectTarget
import com.example.engine.ReframeSmoothness
import com.example.engine.TtsVoiceInfo
import com.example.engine.formatDurationShort
import com.example.model.EffectType
import com.example.model.MediaAsset
import com.example.model.TimelineClip
import com.example.ui.theme.LocalGradenColors
import java.util.Locale

@Composable
fun AiAutoReframeDialog(
    clip: TimelineClip,
    onDismiss: () -> Unit,
    onApply: (ReframeAspectTarget, ReframeSmoothness, ReframeApplyMode, Boolean) -> Unit
) {
    val colors = LocalGradenColors.current
    var target by remember { mutableStateOf(ReframeAspectTarget.VERTICAL_9_16) }
    var smoothness by remember { mutableStateOf(ReframeSmoothness.BALANCED) }
    var applyMode by remember { mutableStateOf(ReframeApplyMode.PAN_AND_FILL) }
    var resizeProject by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panel,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.CropFree, contentDescription = null, tint = colors.accent)
                Column {
                    Text("AI Auto Reframe", color = colors.textPrimary)
                    Text(clip.name, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Tracks the foreground subject using on-device saliency masking and generates smooth framing keyframes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )

                Text("Target Aspect Ratio", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ReframeAspectTarget.entries.forEach { opt ->
                        StudioChip(
                            label = opt.displayName,
                            selected = target == opt,
                            accent = colors.accent,
                            testTag = "reframe_target_${opt.name.lowercase()}",
                            onClick = { target = opt }
                        )
                    }
                }

                Text("Tracking Smoothness", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ReframeSmoothness.entries.forEach { opt ->
                        StudioChip(
                            label = opt.displayName,
                            selected = smoothness == opt,
                            accent = colors.clipBlue,
                            modifier = Modifier.weight(1f),
                            testTag = "reframe_smooth_${opt.name.lowercase()}",
                            onClick = { smoothness = opt }
                        )
                    }
                }

                Text("Reframe Mode", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
                ReframeApplyMode.entries.forEach { mode ->
                    val active = applyMode == mode
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) colors.accentContainer.copy(alpha = 0.45f) else colors.card)
                            .border(0.8.dp, if (active) colors.accent else colors.borderSubtle, RoundedCornerShape(10.dp))
                            .clickable { applyMode = mode }
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                            .testTag("reframe_mode_${mode.name.lowercase()}")
                    ) {
                        Text(mode.displayName, style = MaterialTheme.typography.labelLarge, color = if (active) colors.accent else colors.textPrimary)
                        Text(mode.subtitle, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Resize project canvas", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                        Text("Also switch timeline aspect to ${target.aspectLabel}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                    }
                    Switch(
                        checked = resizeProject,
                        onCheckedChange = { resizeProject = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = colors.accent, checkedTrackColor = colors.accentContainer),
                        modifier = Modifier.testTag("reframe_resize_canvas_switch")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(target, smoothness, applyMode, resizeProject) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("reframe_apply_button")
            ) {
                Text("Analyze & Reframe")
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
fun AiVoiceIsolationStudioDialog(
    clip: TimelineClip,
    onDismiss: () -> Unit,
    onApply: (
        isolationEnabled: Boolean,
        isolationStrength: Float,
        isolationClarity: Float,
        isolationFloor: Float,
        denoiseEnabled: Boolean,
        denoiseAmount: Float,
        denoiseSensitivity: Float,
        denoiseTone: Float,
        noiseGateEnabled: Boolean,
        noiseGateThreshold: Float
    ) -> Unit
) {
    val colors = LocalGradenColors.current
    val existingIso = remember(clip.id) { clip.effects.firstOrNull { it.type == EffectType.VOICE_ISOLATION } }
    val existingDenoise = remember(clip.id) { clip.effects.firstOrNull { it.type == EffectType.NOISE_REDUCTION } }
    val existingGate = remember(clip.id) { clip.effects.firstOrNull { it.type == EffectType.NOISE_GATE } }

    var isoEnabled by remember(clip.id) { mutableStateOf(existingIso?.enabled ?: true) }
    var isoStrength by remember(clip.id) { mutableFloatStateOf(existingIso?.intensity ?: 0.72f) }
    var isoClarity by remember(clip.id) { mutableFloatStateOf(existingIso?.secondaryParam ?: 0.58f) }
    var isoFloor by remember(clip.id) { mutableFloatStateOf(existingIso?.tertiaryParam ?: 0.42f) }

    var denoiseEnabled by remember(clip.id) { mutableStateOf(existingDenoise?.enabled ?: true) }
    var denoiseAmount by remember(clip.id) { mutableFloatStateOf(existingDenoise?.intensity ?: 0.65f) }
    var denoiseSens by remember(clip.id) { mutableFloatStateOf(existingDenoise?.secondaryParam ?: 0.50f) }
    var denoiseTone by remember(clip.id) { mutableFloatStateOf(existingDenoise?.tertiaryParam ?: 0.40f) }

    var gateEnabled by remember(clip.id) { mutableStateOf(existingGate?.enabled ?: false) }
    var gateThresh by remember(clip.id) { mutableFloatStateOf(existingGate?.intensity ?: 0.38f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panel,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Mic, contentDescription = null, tint = colors.audioGreen)
                Column {
                    Text("Voice Isolate & De-Noise", color = colors.textPrimary)
                    Text(clip.name, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StudioChip("Podcast Clean", false, colors.audioGreen, testTag = "voice_preset_podcast") {
                        isoEnabled = true; isoStrength = 0.78f; isoClarity = 0.68f; isoFloor = 0.45f
                        denoiseEnabled = true; denoiseAmount = 0.62f; denoiseSens = 0.48f; denoiseTone = 0.38f
                        gateEnabled = true; gateThresh = 0.34f
                    }
                    StudioChip("Wind & Room", false, colors.clipBlue, testTag = "voice_preset_room") {
                        isoEnabled = true; isoStrength = 0.60f; isoClarity = 0.50f; isoFloor = 0.35f
                        denoiseEnabled = true; denoiseAmount = 0.85f; denoiseSens = 0.66f; denoiseTone = 0.55f
                        gateEnabled = false
                    }
                    StudioChip("Max Isolation", false, colors.accent, testTag = "voice_preset_max") {
                        isoEnabled = true; isoStrength = 0.94f; isoClarity = 0.75f; isoFloor = 0.62f
                        denoiseEnabled = true; denoiseAmount = 0.82f; denoiseSens = 0.62f; denoiseTone = 0.48f
                        gateEnabled = true; gateThresh = 0.46f
                    }
                }

                // Voice Isolation DSP block
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("AI Voice Isolation", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                    Switch(
                        checked = isoEnabled,
                        onCheckedChange = { isoEnabled = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = colors.audioGreen, checkedTrackColor = colors.audioGreen.copy(alpha = 0.3f)),
                        modifier = Modifier.testTag("voice_iso_toggle")
                    )
                }
                if (isoEnabled) {
                    StudioSlider("Isolation Strength", "${(isoStrength * 100).toInt()}%", isoStrength, colors.audioGreen) { isoStrength = it }
                    StudioSlider("Vocal Clarity", "${(isoClarity * 100).toInt()}%", isoClarity, colors.audioGreen) { isoClarity = it }
                    StudioSlider("Ambient Floor Cut", "${(isoFloor * 100).toInt()}%", isoFloor, colors.audioGreen) { isoFloor = it }
                }

                HorizontalDivider(color = colors.borderSubtle)

                // Noise Removal DSP block
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Noise Removal (De-Noise)", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                    Switch(
                        checked = denoiseEnabled,
                        onCheckedChange = { denoiseEnabled = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = colors.clipBlue, checkedTrackColor = colors.clipBlue.copy(alpha = 0.3f)),
                        modifier = Modifier.testTag("voice_denoise_toggle")
                    )
                }
                if (denoiseEnabled) {
                    StudioSlider("Noise Reduction", "${(denoiseAmount * 100).toInt()}%", denoiseAmount, colors.clipBlue) { denoiseAmount = it }
                    StudioSlider("Sensitivity", "${(denoiseSens * 100).toInt()}%", denoiseSens, colors.clipBlue) { denoiseSens = it }
                    StudioSlider("Hiss Tone Filter", "${(denoiseTone * 100).toInt()}%", denoiseTone, colors.clipBlue) { denoiseTone = it }
                }

                HorizontalDivider(color = colors.borderSubtle)

                // Noise Gate
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Silence Noise Gate", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                    Switch(
                        checked = gateEnabled,
                        onCheckedChange = { gateEnabled = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = colors.accent, checkedTrackColor = colors.accentContainer),
                        modifier = Modifier.testTag("voice_gate_toggle")
                    )
                }
                if (gateEnabled) {
                    StudioSlider("Gate Threshold", "${(gateThresh * 100).toInt()}%", gateThresh, colors.accent) { gateThresh = it }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onApply(
                        isoEnabled, isoStrength, isoClarity, isoFloor,
                        denoiseEnabled, denoiseAmount, denoiseSens, denoiseTone,
                        gateEnabled, gateThresh
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.audioGreen,
                    contentColor = Color(0xFF0A140F)
                ),
                modifier = Modifier.testTag("voice_iso_apply_button")
            ) {
                Text("Apply to Clip")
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
fun AiSmartBrollDialog(
    suggestions: List<BrollSuggestion>,
    playheadMs: Long,
    onDismiss: () -> Unit,
    onInsertAsset: (MediaAsset, Long) -> Unit
) {
    val colors = LocalGradenColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panel,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Movie, contentDescription = null, tint = colors.accent)
                Column {
                    Text("Smart B-Roll Suggest", color = colors.textPrimary)
                    Text("Matches Media Bin cutaways at ${formatDurationShort(playheadMs)}", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                }
            }
        },
        text = {
            if (suggestions.isEmpty()) {
                Text(
                    "Import additional videos or photos into your Media Bin to get smart B-roll cutaway suggestions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(280.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(suggestions, key = { it.asset.id }) { suggestion ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.card)
                                .border(0.7.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(suggestion.asset.name, style = MaterialTheme.typography.labelLarge, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(suggestion.reason, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Score ${suggestion.score} · ${formatDurationShort(suggestion.asset.durationMs)}", style = MaterialTheme.typography.labelSmall, color = colors.accent)
                            }
                            Button(
                                onClick = { onInsertAsset(suggestion.asset, suggestion.suggestedAtMs) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = MaterialTheme.colorScheme.onPrimary),
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("broll_insert_${suggestion.asset.id}")
                            ) {
                                Text("Insert", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = colors.textSecondary)
            }
        }
    )
}

@Composable
fun TtsAndVoiceRoomDialog(
    voices: List<TtsVoiceInfo>,
    isLoadingVoices: Boolean,
    isSynthesizing: Boolean,
    isPreviewing: Boolean,
    onRefreshVoices: () -> Unit,
    onInstallVoiceData: () -> Unit,
    onPreviewVoice: (voiceId: String?, text: String, pitch: Float, rate: Float) -> Unit,
    onStopPreview: () -> Unit,
    onSynthesize: (text: String, voiceId: String?, voiceLabel: String, pitch: Float, rate: Float, addSyncedCaption: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalGradenColors.current
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Synthesize, 1 = Voices Room
    var scriptText by remember { mutableStateOf("") }
    var pitch by remember { mutableFloatStateOf(1.0f) }
    var rate by remember { mutableFloatStateOf(1.0f) }
    var addCaption by remember { mutableStateOf(true) }
    var voiceSearch by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") } // All, Installed, Downloadable

    val defaultInstalled = remember(voices) { voices.firstOrNull { it.isInstalled } ?: voices.firstOrNull() }
    var selectedVoiceId by remember(defaultInstalled?.id) { mutableStateOf(defaultInstalled?.id) }
    val selectedVoice = remember(voices, selectedVoiceId) {
        voices.firstOrNull { it.id == selectedVoiceId } ?: defaultInstalled
    }

    LaunchedEffect(voices) {
        if (selectedVoiceId == null && defaultInstalled != null) {
            selectedVoiceId = defaultInstalled.id
        }
    }

    val filteredVoices = remember(voices, voiceSearch, selectedFilter) {
        val q = voiceSearch.trim().lowercase(Locale.US)
        voices.filter { v ->
            val matchesFilter = when (selectedFilter) {
                "Installed" -> v.isInstalled
                "Downloadable" -> !v.isInstalled
                else -> true
            }
            val matchesQ = q.isEmpty() ||
                v.displayName.lowercase(Locale.US).contains(q) ||
                v.localeTag.lowercase(Locale.US).contains(q) ||
                v.languageDisplay.lowercase(Locale.US).contains(q)
            matchesFilter && matchesQ
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = colors.canvas,
            modifier = Modifier
                .fillMaxSize()
                .testTag("tts_voice_room_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.panel)
                        .border(0.5.dp, colors.borderSubtle)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, tint = colors.accent)
                        Column {
                            Text("AI Text-to-Speech", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary)
                            Text("Generate narration & download voices", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("tts_dialog_close")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close TTS", tint = colors.textPrimary)
                    }
                }

                // Tab bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioChip(
                        label = "Synthesize Speech",
                        selected = activeTab == 0,
                        accent = colors.accent,
                        modifier = Modifier.weight(1f),
                        testTag = "tts_tab_synthesize",
                        onClick = { activeTab = 0 }
                    )
                    val installedCount = voices.count { it.isInstalled }
                    StudioChip(
                        label = "Voices Room ($installedCount/${voices.size})",
                        selected = activeTab == 1,
                        accent = colors.clipBlue,
                        modifier = Modifier.weight(1f),
                        testTag = "tts_tab_voices",
                        onClick = { activeTab = 1 }
                    )
                }

                if (activeTab == 0) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = scriptText,
                            onValueChange = { scriptText = it },
                            label = { Text("Narration script") },
                            placeholder = { Text("Type what you want spoken in your video...", color = colors.textMuted) },
                            minLines = 4,
                            maxLines = 8,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.accent,
                                unfocusedBorderColor = colors.border,
                                focusedTextColor = colors.textPrimary,
                                unfocusedTextColor = colors.textPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tts_script_input")
                        )

                        // Active voice selector card
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.card)
                                .border(0.8.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                                .clickable { activeTab = 1 }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("tts_open_voice_picker"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Selected Voice", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
                                Text(
                                    text = selectedVoice?.displayName ?: "System Default Voice",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = selectedVoice?.let { "${it.localeTag} · ${it.qualityLabel} · ${it.latencyLabel}" } ?: "Tap to browse Voices Room",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.accent
                                )
                            }
                            Text("Browse", style = MaterialTheme.typography.labelMedium, color = colors.clipBlue)
                        }

                        StudioSlider("Pitch", "${String.format(Locale.US, "%.2f", pitch)}x", pitch, colors.accent, 0.5f..1.8f) { pitch = it }
                        StudioSlider("Speaking Rate", "${String.format(Locale.US, "%.2f", rate)}x", rate, colors.clipBlue, 0.5f..2.0f) { rate = it }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Add synced caption clip", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                                Text("Automatically places matching subtitle blocks above the voiceover", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                            }
                            Switch(
                                checked = addCaption,
                                onCheckedChange = { addCaption = it },
                                colors = SwitchDefaults.colors(checkedThumbColor = colors.accent, checkedTrackColor = colors.accentContainer),
                                modifier = Modifier.testTag("tts_add_caption_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (isPreviewing) onStopPreview()
                                    else onPreviewVoice(selectedVoice?.id, scriptText, pitch, rate)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("tts_preview_button")
                            ) {
                                Icon(if (isPreviewing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isPreviewing) "Stop" else "Audition")
                            }

                            Button(
                                onClick = {
                                    onSynthesize(
                                        scriptText,
                                        selectedVoice?.id,
                                        selectedVoice?.displayName ?: "Default Voice",
                                        pitch,
                                        rate,
                                        addCaption
                                    )
                                },
                                enabled = scriptText.isNotBlank() && !isSynthesizing,
                                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = MaterialTheme.colorScheme.onPrimary),
                                modifier = Modifier
                                    .weight(1.3f)
                                    .height(48.dp)
                                    .testTag("tts_generate_button")
                            ) {
                                if (isSynthesizing) {
                                    CircularProgressIndicator(strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Generating...")
                                } else {
                                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Add to Timeline")
                                }
                            }
                        }
                    }
                } else {
                    // Voices Room: Installed + Downloadable Language Packs
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = voiceSearch,
                                onValueChange = { voiceSearch = it },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.textMuted) },
                                placeholder = { Text("Search language or voice...", color = colors.textMuted) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = colors.clipBlue,
                                    unfocusedBorderColor = colors.border,
                                    focusedTextColor = colors.textPrimary,
                                    unfocusedTextColor = colors.textPrimary
                                ),
                                modifier = Modifier.weight(1f).testTag("tts_voice_search_input")
                            )
                            IconButton(
                                onClick = onRefreshVoices,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("tts_voices_refresh_button")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh voices", tint = colors.textPrimary)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf("All", "Installed", "Downloadable").forEach { f ->
                                StudioChip(f, selectedFilter == f, colors.clipBlue, testTag = "tts_filter_${f.lowercase()}") {
                                    selectedFilter = f
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            Row(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.accentContainer)
                                    .border(0.8.dp, colors.accent, RoundedCornerShape(10.dp))
                                    .clickable(onClick = onInstallVoiceData)
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("tts_download_more_packs_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = "Download voice packs", tint = colors.accent, modifier = Modifier.size(15.dp))
                                Text("Install Voices", style = MaterialTheme.typography.labelSmall, color = colors.accent)
                            }
                        }

                        if (isLoadingVoices) {
                            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = colors.clipBlue)
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentPadding = PaddingValues(bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(filteredVoices, key = { it.id }) { voice ->
                                    val isSelected = selectedVoice?.id == voice.id
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isSelected) colors.accentContainer.copy(alpha = 0.4f) else colors.card)
                                            .border(
                                                if (isSelected) 1.3.dp else 0.7.dp,
                                                if (isSelected) colors.accent else colors.borderSubtle,
                                                RoundedCornerShape(12.dp)
                                            )
                                            .clickable {
                                                selectedVoiceId = voice.id
                                                if (voice.isInstalled) activeTab = 0
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                            .testTag("tts_voice_row_${voice.id}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (voice.isInstalled) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
                                            contentDescription = if (voice.isInstalled) "Installed" else "Downloadable",
                                            tint = if (voice.isInstalled) colors.audioGreen else colors.clipBlue,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(voice.displayName, style = MaterialTheme.typography.labelLarge, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                "${voice.localeTag} · ${voice.qualityLabel} · ${voice.latencyLabel}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.textSecondary
                                            )
                                        }
                                        if (voice.isInstalled) {
                                            IconButton(
                                                onClick = { onPreviewVoice(voice.id, scriptText, pitch, rate) },
                                                modifier = Modifier.minimumInteractiveComponentSize().testTag("tts_audition_${voice.id}")
                                            ) {
                                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Audition voice", tint = colors.accent)
                                            }
                                        } else {
                                            TextButton(
                                                onClick = onInstallVoiceData,
                                                modifier = Modifier.minimumInteractiveComponentSize().testTag("tts_install_${voice.id}")
                                            ) {
                                                Text("Download", color = colors.clipBlue)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioChip(
    label: String,
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    testTag: String,
    onClick: () -> Unit
) {
    val colors = LocalGradenColors.current
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) accent.copy(alpha = 0.2f) else colors.card)
            .border(0.8.dp, if (selected) accent else colors.borderSubtle, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            color = if (selected) accent else colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StudioSlider(
    label: String,
    valueLabel: String,
    value: Float,
    accent: Color,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    onChange: (Float) -> Unit
) {
    val colors = LocalGradenColors.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
            Text(valueLabel, style = MaterialTheme.typography.labelSmall, color = accent)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent, inactiveTrackColor = colors.border),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
