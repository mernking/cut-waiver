package com.example.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.ViewTimeline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.ai.AgentSkillsRegistry
import com.example.model.AgentAttachment
import com.example.model.AgentChatMessage
import com.example.model.AgentMentionRef
import com.example.model.AgentMessageRole
import com.example.model.AgentSkillId
import com.example.model.AiProviderProfile
import com.example.model.DeviceLibraryEntry
import com.example.model.GradenProject
import com.example.ui.theme.LocalGradenColors

@Composable
fun AgentChatPanel(
    project: GradenProject,
    deviceLibraryEntries: List<DeviceLibraryEntry>,
    profiles: List<AiProviderProfile>,
    activeProfileId: String?,
    messages: List<AgentChatMessage>,
    isRunning: Boolean,
    activeStatus: String?,
    selectedSkill: AgentSkillId?,
    pendingAttachments: List<AgentAttachment>,
    canUndoAgentRun: Boolean,
    onSelectProfile: (String) -> Unit,
    onOpenAiSettings: () -> Unit,
    onSelectSkill: (AgentSkillId?) -> Unit,
    onAttachFrame: () -> Unit,
    onAttachFile: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onSendPrompt: (String, List<AgentMentionRef>) -> Unit,
    onCancelRun: () -> Unit,
    onUndoAgentRun: () -> Unit,
    onClearChat: () -> Unit,
    onExitAgentMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    var promptText by remember { mutableStateOf("") }
    var chosenMentions by remember { mutableStateOf<List<AgentMentionRef>>(emptyList()) }
    var showProfileMenu by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val activeProfile = remember(profiles, activeProfileId) {
        profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull()
    }
    val atQuery = remember(promptText) { AgentSkillsRegistry.activeAtQuery(promptText) }
    val mentionCandidates = remember(atQuery, project.clips, project.assets, project.tracks, deviceLibraryEntries) {
        if (atQuery == null) emptyList()
        else AgentSkillsRegistry.buildMentionCandidates(project, deviceLibraryEntries, atQuery)
    }

    LaunchedEffect(messages.size, isRunning) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem((messages.size - 1).coerceAtLeast(0))
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag("agent_chat_panel_root")
    ) {
        // 1. Compact Studio AI Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.panel)
                .border(0.5.dp, colors.borderSubtle)
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box {
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (activeProfile != null) colors.accentContainer else colors.error.copy(alpha = 0.14f))
                        .border(
                            0.8.dp,
                            if (activeProfile != null) colors.accent else colors.error,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable {
                            if (profiles.isEmpty()) onOpenAiSettings() else showProfileMenu = true
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("agent_profile_selector"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = "AI Provider",
                        tint = if (activeProfile != null) colors.accent else colors.error,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = activeProfile?.let { "${it.label} · ${it.modelId}" } ?: "Setup BYOK Key",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (activeProfile != null) colors.accent else colors.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 170.dp)
                    )
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = if (activeProfile != null) colors.accent else colors.error,
                        modifier = Modifier.size(14.dp)
                    )
                }

                DropdownMenu(
                    expanded = showProfileMenu,
                    onDismissRequest = { showProfileMenu = false },
                    modifier = Modifier.background(colors.panel)
                ) {
                    profiles.forEach { p ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        text = p.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (p.id == activeProfile?.id) colors.accent else colors.textPrimary
                                    )
                                    Text(
                                        text = "${p.providerType.displayName} · ${p.modelId}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textSecondary
                                    )
                                }
                            },
                            leadingIcon = {
                                if (p.id == activeProfile?.id) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                                }
                            },
                            onClick = {
                                showProfileMenu = false
                                onSelectProfile(p.id)
                            }
                        )
                    }
                    HorizontalDivider(color = colors.borderSubtle)
                    DropdownMenuItem(
                        text = { Text("Manage BYOK Connectors…", color = colors.accent) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Settings, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                        },
                        onClick = {
                            showProfileMenu = false
                            onOpenAiSettings()
                        }
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (canUndoAgentRun) {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(9.dp))
                            .background(colors.card)
                            .border(0.8.dp, colors.accent, RoundedCornerShape(9.dp))
                            .clickable(enabled = !isRunning, onClick = onUndoAgentRun)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("agent_undo_run_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Rounded.Undo, contentDescription = "Undo Last Agent Run", tint = colors.accent, modifier = Modifier.size(14.dp))
                        Text("Undo Run", style = MaterialTheme.typography.labelSmall, color = colors.accent)
                    }
                }
                if (messages.isNotEmpty()) {
                    IconButton(
                        onClick = onClearChat,
                        enabled = !isRunning,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("agent_clear_chat_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Clear Chat",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(9.dp))
                        .background(colors.card)
                        .border(0.8.dp, colors.border, RoundedCornerShape(9.dp))
                        .clickable(onClick = onExitAgentMode)
                        .padding(horizontal = 9.dp, vertical = 6.dp)
                        .testTag("agent_exit_timeline_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.ViewTimeline, contentDescription = "Back to Timeline", tint = colors.textPrimary, modifier = Modifier.size(14.dp))
                    Text("Timeline", style = MaterialTheme.typography.labelSmall, color = colors.textPrimary)
                }
            }
        }

        // 2. Skill Pills Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.panel.copy(alpha = 0.5f))
                .border(0.4.dp, colors.borderSubtle)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Skill:",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted
            )
            AgentSkillId.entries.forEach { skill ->
                val isSelected = selectedSkill == skill
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isSelected) colors.accentContainer else colors.card)
                        .border(
                            width = if (isSelected) 1.1.dp else 0.6.dp,
                            color = if (isSelected) colors.accent else colors.borderSubtle,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable { onSelectSkill(if (isSelected) null else skill) }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("agent_skill_${skill.name.lowercase()}")
                ) {
                    Text(
                        text = skill.displayName,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (isSelected) colors.accent else colors.textPrimary,
                        maxLines = 1
                    )
                }
            }
        }

        // 3. Conversation Stream
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty()) {
                AgentWelcomePromptGrid(
                    hasProfile = activeProfile != null,
                    onOpenSettings = onOpenAiSettings,
                    onPickPrompt = { starter, skillHint ->
                        if (skillHint != null) onSelectSkill(skillHint)
                        promptText = starter
                    }
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(messages, key = { it.id }) { msg ->
                        AgentMessageBubble(msg = msg)
                    }
                    if (isRunning) {
                        item(key = "agent_running_indicator") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.panel)
                                    .border(0.7.dp, colors.accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                                    .testTag("agent_running_banner"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = colors.accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = activeStatus ?: "Director & Sub-Agents editing timeline…",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Live @ Mention Autocomplete Overlay
        AnimatedVisibility(visible = mentionCandidates.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .heightIn(max = 175.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.panel)
                    .border(1.dp, colors.accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    .testTag("agent_mention_suggestions")
            ) {
                Text(
                    text = "Reference timeline clip, bin asset, track, or library file",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
                HorizontalDivider(color = colors.borderSubtle)
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(mentionCandidates, key = { "${it.kind}:${it.targetId}" }) { cand ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val idx = promptText.lastIndexOf('@')
                                    if (idx >= 0) {
                                        promptText = promptText.substring(0, idx) + cand.token + " "
                                        chosenMentions = (chosenMentions + cand).distinctBy { "${it.kind}:${it.targetId}" }
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val icon = when (cand.kind) {
                                "clip" -> Icons.Rounded.Movie
                                "track" -> Icons.Rounded.Layers
                                "library" -> Icons.Rounded.Folder
                                else -> Icons.Rounded.AttachFile
                            }
                            Icon(icon, contentDescription = cand.kind, tint = colors.accent, modifier = Modifier.size(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cand.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${cand.token} · ${cand.extraInfo}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Pending Attachments Strip
        AnimatedVisibility(visible = pendingAttachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.panel.copy(alpha = 0.7f))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                pendingAttachments.forEach { att ->
                    AttachmentChip(attachment = att, onRemove = { onRemoveAttachment(att.id) })
                }
            }
        }

        // 6. Bottom Composer Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.panel)
                .border(0.5.dp, colors.borderSubtle)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = onAttachFrame,
                enabled = !isRunning,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("agent_attach_frame_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = "Attach current preview frame",
                    tint = colors.accent,
                    modifier = Modifier.size(19.dp)
                )
            }
            IconButton(
                onClick = onAttachFile,
                enabled = !isRunning,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("agent_attach_file_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.AttachFile,
                    contentDescription = "Attach media file",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(19.dp)
                )
            }

            OutlinedTextField(
                value = promptText,
                onValueChange = { promptText = it },
                placeholder = {
                    Text(
                        text = "Ask AI Director… (use @ to cite clips or library files)",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.textPrimary),
                maxLines = 3,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.border,
                    focusedContainerColor = colors.canvas,
                    unfocusedContainerColor = colors.canvas
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("agent_prompt_input")
            )

            if (isRunning) {
                IconButton(
                    onClick = onCancelRun,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(colors.error.copy(alpha = 0.16f))
                        .testTag("agent_stop_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = "Stop Agent Run",
                        tint = colors.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else {
                val canSend = promptText.isNotBlank() || pendingAttachments.isNotEmpty()
                IconButton(
                    onClick = {
                        val txt = promptText.trim()
                        if (txt.isNotEmpty() || pendingAttachments.isNotEmpty()) {
                            val activeMentions = chosenMentions.filter { txt.contains(it.token) }
                            onSendPrompt(txt.ifBlank { "Analyze attached media and suggest/apply pro edits." }, activeMentions)
                            promptText = ""
                            chosenMentions = emptyList()
                        }
                    },
                    enabled = canSend,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(if (canSend) colors.accent else colors.cardHigh)
                        .testTag("agent_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send to AI Director",
                        tint = if (canSend) MaterialTheme.colorScheme.onPrimary else colors.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AgentWelcomePromptGrid(
    hasProfile: Boolean,
    onOpenSettings: () -> Unit,
    onPickPrompt: (String, AgentSkillId?) -> Unit
) {
    val colors = LocalGradenColors.current
    val starters = listOf(
        Triple(
            "Documentary Edit (Iman Gadzhi)",
            "Transcribe the talking head, cut long pauses, add frosted IMAN_CARD motion graphics with 3D card tilt + Null zoom rig, and tuck subtle SFX from my device library.",
            AgentSkillId.IMAN_GADZHI
        ),
        Triple(
            "High-Retention Hooks (MrBeast)",
            "Detect silence gaps on the dialogue clip, tighten every cut, add bold BEAST_BURST kinetic captions, and punch-in scale keyframes with motion blur.",
            AgentSkillId.MRBEAST
        ),
        Triple(
            "OpenMotion UI Callout",
            "Create a Null controller rig at the playhead and animate an OPENMOTION_CALLOUT card with SPRING_POP + motion blur.",
            AgentSkillId.OPENMOTION
        ),
        Triple(
            "Cinema Color & Atmosphere",
            "Capture a preview frame screenshot, inspect framing and skin tones, balance Exposure/Contrast/Shadows, and add subtle Halation.",
            AgentSkillId.CINEMA_COLOR
        )
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!hasProfile) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.error.copy(alpha = 0.12f))
                        .border(0.8.dp, colors.error, RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenSettings)
                        .padding(12.dp)
                        .testTag("agent_no_profile_banner"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, tint = colors.error, modifier = Modifier.size(20.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Add a BYOK AI Connector", style = MaterialTheme.typography.labelLarge, color = colors.error)
                        Text(
                            "Connect Anthropic, OpenAI, or a Localhost/Custom model in Settings -> AI Models to run live edits.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.AlternateEmail, contentDescription = null, tint = colors.accent, modifier = Modifier.size(15.dp))
                Text(
                    text = "Tip: Type @ in the prompt to cite timeline clips, Media Bin items, or Device Library files.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
            }
        }
        items(starters) { (title, prompt, skill) ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.card)
                    .border(0.7.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                    .clickable { onPickPrompt(prompt, skill) }
                    .padding(horizontal = 12.dp, vertical = 9.dp)
                    .testTag("agent_starter_${skill.name.lowercase()}"),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = colors.accent, modifier = Modifier.size(14.dp))
                    Text(title, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary)
                }
                Text(
                    text = prompt,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun AgentMessageBubble(msg: AgentChatMessage) {
    val colors = LocalGradenColors.current
    val isUser = msg.role == AgentMessageRole.USER
    val isError = msg.role == AgentMessageRole.SYSTEM || msg.text.startsWith("Agent error:", ignoreCase = true)
    var tracesExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    when {
                        isError -> colors.error.copy(alpha = 0.14f)
                        isUser -> colors.accentContainer
                        else -> colors.card
                    }
                )
                .border(
                    0.8.dp,
                    when {
                        isError -> colors.error
                        isUser -> colors.accent.copy(alpha = 0.55f)
                        else -> colors.borderSubtle
                    },
                    RoundedCornerShape(14.dp)
                )
                .padding(horizontal = 11.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!isUser && (msg.skillUsed != null || isError)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(
                        imageVector = if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = if (isError) colors.error else colors.accent,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = msg.skillUsed?.displayName ?: "System Notice",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (isError) colors.error else colors.accent
                    )
                }
            }

            if (msg.attachments.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    msg.attachments.forEach { att ->
                        AttachmentChip(attachment = att, onRemove = null)
                    }
                }
            }

            if (msg.mentions.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    msg.mentions.forEach { m ->
                        Text(
                            text = m.token,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.panel)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Text(
                text = msg.text,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textPrimary
            )

            if (msg.toolTraces.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.panel)
                        .clickable { tracesExpanded = !tracesExpanded }
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                        .testTag("agent_traces_toggle_${msg.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(Icons.Rounded.Build, contentDescription = null, tint = colors.accent, modifier = Modifier.size(13.dp))
                        Text(
                            text = "${msg.toolTraces.size} timeline action${if (msg.toolTraces.size == 1) "" else "s"} executed",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary
                        )
                    }
                    Icon(
                        imageVector = if (tracesExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (tracesExpanded) "Collapse actions" else "Expand actions",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }

                AnimatedVisibility(visible = tracesExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        msg.toolTraces.forEach { trace ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(colors.canvas.copy(alpha = 0.7f))
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (trace.success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (trace.success) colors.audioGreen else colors.error,
                                    modifier = Modifier.size(13.dp).padding(top = 2.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (trace.subAgentRole != null) {
                                            Text(
                                                text = trace.subAgentRole,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                                color = colors.accent,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(colors.accentContainer)
                                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                        }
                                        Text(
                                            text = trace.toolName,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = colors.textPrimary
                                        )
                                    }
                                    Text(
                                        text = trace.resultSummary,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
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
private fun AttachmentChip(
    attachment: AgentAttachment,
    onRemove: (() -> Unit)?
) {
    val colors = LocalGradenColors.current
    val previewBmp = remember(attachment.base64Data) {
        val b64 = attachment.base64Data ?: return@remember null
        runCatching {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(colors.cardHigh)
            .border(0.7.dp, colors.border, RoundedCornerShape(9.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (previewBmp != null) {
            Image(
                bitmap = previewBmp,
                contentDescription = attachment.label,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(5.dp))
            )
        } else {
            Icon(Icons.Rounded.AttachFile, contentDescription = null, tint = colors.accent, modifier = Modifier.size(14.dp))
        }
        Text(
            text = attachment.label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 110.dp)
        )
        if (onRemove != null) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(20.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Remove ${attachment.label}", tint = colors.textSecondary, modifier = Modifier.size(12.dp))
            }
        }
    }
}
