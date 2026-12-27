package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.engine.TextBasedEditingEngine
import com.example.model.TimelineClip
import com.example.model.TranscriptDocument
import com.example.ui.theme.LocalGradenColors
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TextBasedEditingPanel(
    clip: TimelineClip,
    document: TranscriptDocument?,
    playheadMs: Long,
    isProcessingAiTask: Boolean,
    onTranscribeOffline: () -> Unit,
    onSeek: (Long) -> Unit,
    onCutWords: (Set<String>) -> Unit,
    onRestoreWords: (Set<String>) -> Unit,
    onBatchCutFillers: () -> Unit,
    onBatchCutPauses: (Long) -> Unit,
    onExportSrt: () -> Unit
) {
    val colors = LocalGradenColors.current
    var searchQuery by remember { mutableStateOf("") }
    var showDeleted by remember { mutableStateOf(true) }
    var showFillersOnly by remember { mutableStateOf(false) }
    var selectedWordIds by remember { mutableStateOf(emptySet<String>()) }
    var pauseThresholdMs by remember { mutableFloatStateOf((document?.silenceThresholdMs ?: 600L).toFloat()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header row: Offline Whisper Base EN badge + Export SRT
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = "Script Editor",
                    tint = colors.accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Text-Based Edit",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.accent.copy(alpha = 0.16f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "Base EN · Offline",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.accent
                    )
                }
            }
            if (document != null && document.words.isNotEmpty()) {
                OutlinedButton(
                    onClick = onExportSrt,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("script_export_srt"),
                    border = androidx.compose.foundation.BorderStroke(1.dp, colors.borderSubtle)
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = "Export SRT", modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("SRT", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        if (document == null || document.words.isEmpty()) {
            // Empty state with immediate offline bundled Whisper action
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.card)
                    .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Edit video like a document",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Transcribes on-device with the bundled Whisper Base EN model. Deleting words applies non-destructive ripple cuts synced to your timeline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = onTranscribeOffline,
                    enabled = !isProcessingAiTask,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("script_transcribe_offline_button")
                ) {
                    if (isProcessingAiTask) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = colors.canvas
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Transcribing...", color = colors.canvas)
                    } else {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = colors.canvas, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Transcribe (Offline — Base EN)", color = colors.canvas, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            return@Column
        }

        // Slim search bar + Filter chips
        CompactSearchBar(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = "Search transcript...",
            modifier = Modifier.testTag("script_search_bar")
        )

        val fillerCount = remember(document.words) { document.words.count { it.isFiller && !it.isDeleted } }
        val pauseCount = remember(document.words, pauseThresholdMs) {
            TextBasedEditingEngine.detectPauses(document, pauseThresholdMs.toLong()).size
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SegmentedPill(
                label = "Fillers ($fillerCount)",
                selected = showFillersOnly,
                accentColor = colors.accent,
                onClick = { showFillersOnly = !showFillersOnly },
                testTag = "script_filter_fillers"
            )
            if (fillerCount > 0) {
                SegmentedPill(
                    label = "Clean Fillers",
                    selected = false,
                    accentColor = colors.error,
                    onClick = onBatchCutFillers,
                    testTag = "script_clean_fillers"
                )
            }
            SegmentedPill(
                label = "Cut Pauses ($pauseCount)",
                selected = false,
                accentColor = colors.accent,
                onClick = { onBatchCutPauses(pauseThresholdMs.toLong()) },
                testTag = "script_clean_pauses"
            )
            SegmentedPill(
                label = if (showDeleted) "Hide Struck" else "Show Struck",
                selected = showDeleted,
                accentColor = colors.textSecondary,
                onClick = { showDeleted = !showDeleted },
                testTag = "script_toggle_deleted"
            )
        }

        // Pause threshold slider
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Pause > ${String.format(Locale.US, "%.1fs", pauseThresholdMs / 1000f)}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary
            )
            Slider(
                value = pauseThresholdMs,
                onValueChange = { pauseThresholdMs = it },
                valueRange = 250f..2000f,
                colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent),
                modifier = Modifier.weight(1f).height(24.dp)
            )
        }

        HorizontalDivider(color = colors.borderSubtle)

        // Selection floating bar
        if (selectedWordIds.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.accent.copy(alpha = 0.14f))
                    .border(0.6.dp, colors.accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${selectedWordIds.size} selected",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.accent
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            onCutWords(selectedWordIds)
                            selectedWordIds = emptySet()
                        },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("script_cut_selected")
                    ) {
                        Icon(Icons.Rounded.ContentCut, contentDescription = "Cut (Ripple)", tint = colors.error)
                    }
                    IconButton(
                        onClick = {
                            onRestoreWords(selectedWordIds)
                            selectedWordIds = emptySet()
                        },
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("script_restore_selected")
                    ) {
                        Icon(Icons.Rounded.Restore, contentDescription = "Restore Words", tint = colors.audioGreen)
                    }
                    IconButton(
                        onClick = { selectedWordIds = emptySet() },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear Selection", tint = colors.textSecondary)
                    }
                }
            }
        }

        // Word-flow transcript body
        val filteredWords = remember(document.words, searchQuery, showDeleted, showFillersOnly) {
            val q = searchQuery.trim().lowercase(Locale.US)
            document.words.filter { w ->
                (showDeleted || !w.isDeleted) &&
                    (!showFillersOnly || w.isFiller) &&
                    (q.isEmpty() || w.text.lowercase(Locale.US).contains(q))
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.card)
                .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                .padding(10.dp)
                .verticalScroll(rememberScrollState())
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                filteredWords.forEach { word ->
                    val isActiveAtPlayhead = playheadMs in word.startMs..word.endMs && !word.isDeleted
                    val isSelected = word.id in selectedWordIds
                    val bg = when {
                        isSelected -> colors.accent.copy(alpha = 0.28f)
                        isActiveAtPlayhead -> colors.accent.copy(alpha = 0.18f)
                        word.isDeleted -> colors.panel
                        word.isFiller -> colors.error.copy(alpha = 0.14f)
                        else -> colors.canvas.copy(alpha = 0.55f)
                    }
                    val borderCol = when {
                        isSelected -> colors.accent
                        isActiveAtPlayhead -> colors.accent.copy(alpha = 0.8f)
                        word.isFiller && !word.isDeleted -> colors.error.copy(alpha = 0.45f)
                        else -> colors.borderSubtle
                    }
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(7.dp))
                            .background(bg)
                            .border(0.6.dp, borderCol, RoundedCornerShape(7.dp))
                            .clickable {
                                onSeek(word.startMs)
                                selectedWordIds = if (isSelected) selectedWordIds - word.id else selectedWordIds + word.id
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("script_word_${word.id}")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            if (isSelected) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.accent, modifier = Modifier.size(12.dp))
                            }
                            Text(
                                text = word.text,
                                style = MaterialTheme.typography.bodySmall,
                                color = when {
                                    word.isDeleted -> colors.textMuted
                                    isActiveAtPlayhead -> colors.accent
                                    else -> colors.textPrimary
                                },
                                textDecoration = if (word.isDeleted) TextDecoration.LineThrough else TextDecoration.None
                            )
                        }
                    }
                }
            }
        }
    }
}
