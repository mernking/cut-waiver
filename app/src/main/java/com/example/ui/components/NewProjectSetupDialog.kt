package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.SocialAspectPreset
import com.example.ui.theme.LocalGradenColors
import kotlin.math.roundToInt

private enum class ResolutionTier(val label: String, val shortEdge: Int) {
    HD_720P("720p", 720),
    FHD_1080P("1080p", 1080),
    QHD_1440P("1440p", 1440),
    UHD_4K("4K", 2160)
}

private data class FpsChoice(val label: String, val fpsInt: Int)

private val FPS_CHOICES = listOf(
    FpsChoice("23.976", 24),
    FpsChoice("24", 24),
    FpsChoice("25", 25),
    FpsChoice("29.97", 30),
    FpsChoice("30", 30),
    FpsChoice("50", 50),
    FpsChoice("60", 60)
)

private const val MAX_PROJECT_NAME_CHARS = 20

private fun aspectDrawableRes(preset: SocialAspectPreset): Int = when (preset) {
    SocialAspectPreset.LANDSCAPE_16_9 -> R.drawable.ic_aspect_16_9
    SocialAspectPreset.VERTICAL_9_16 -> R.drawable.ic_aspect_9_16
    SocialAspectPreset.SQUARE_1_1 -> R.drawable.ic_aspect_1_1
    SocialAspectPreset.PORTRAIT_4_5 -> R.drawable.ic_aspect_4_5
    SocialAspectPreset.CINEMA_21_9 -> R.drawable.ic_aspect_21_9
    SocialAspectPreset.UHD_4K -> R.drawable.ic_aspect_4k
}

private fun aspectPlatformTitle(preset: SocialAspectPreset): String = when (preset) {
    SocialAspectPreset.LANDSCAPE_16_9 -> "YouTube"
    SocialAspectPreset.VERTICAL_9_16 -> "TikTok"
    SocialAspectPreset.SQUARE_1_1 -> "Instagram"
    SocialAspectPreset.PORTRAIT_4_5 -> "Instagram"
    SocialAspectPreset.CINEMA_21_9 -> "Cinema"
    SocialAspectPreset.UHD_4K -> "YouTube"
}

private fun aspectShortDesc(preset: SocialAspectPreset): String = when (preset) {
    SocialAspectPreset.LANDSCAPE_16_9 -> "Widescreen"
    SocialAspectPreset.VERTICAL_9_16 -> "Reels · Shorts"
    SocialAspectPreset.SQUARE_1_1 -> "Square post"
    SocialAspectPreset.PORTRAIT_4_5 -> "Portrait post"
    SocialAspectPreset.CINEMA_21_9 -> "Ultrawide"
    SocialAspectPreset.UHD_4K -> "Ultra HD"
}

private fun computeDimensionsFor(preset: SocialAspectPreset, tier: ResolutionTier): Pair<Int, Int> {
    val shortEdge = tier.shortEdge
    val w = preset.width.toDouble()
    val h = preset.height.toDouble()
    val (rw, rh) = if (w >= h) {
        val scaledW = ((w / h) * shortEdge).roundToInt()
        scaledW to shortEdge
    } else {
        val scaledH = ((h / w) * shortEdge).roundToInt()
        shortEdge to scaledH
    }
    // Keep dimensions even for hardware video encoders
    val evenW = (rw / 2) * 2
    val evenH = (rh / 2) * 2
    return evenW to evenH
}

@Composable
fun NewProjectSetupDialog(
    defaultIndex: Int,
    onDismiss: () -> Unit,
    onCreate: (String, SocialAspectPreset, Int) -> Unit,
    onCreateDetailed: ((String, SocialAspectPreset, Int, Int, Int) -> Unit)? = null
) {
    val colors = LocalGradenColors.current
    var name by remember { mutableStateOf("Project $defaultIndex") }
    var selectedAspect by remember { mutableStateOf(SocialAspectPreset.LANDSCAPE_16_9) }
    var selectedResolution by remember { mutableStateOf(ResolutionTier.FHD_1080P) }
    var selectedFpsLabel by remember { mutableStateOf("30") }
    var customFpsText by remember { mutableStateOf("") }
    var showAdvancedDetails by remember { mutableStateOf(false) }

    val resolvedFps = remember(selectedFpsLabel, customFpsText) {
        val custom = customFpsText.trim().toIntOrNull()
        if (selectedFpsLabel == "Other" && custom != null) {
            custom.coerceIn(1, 240)
        } else {
            FPS_CHOICES.firstOrNull { it.label == selectedFpsLabel }?.fpsInt ?: 30
        }
    }
    val fpsDisplayLabel = remember(selectedFpsLabel, customFpsText) {
        if (selectedFpsLabel == "Other") "${customFpsText.trim().ifBlank { "30" }} fps"
        else "$selectedFpsLabel fps"
    }
    val (projectWidth, projectHeight) = remember(selectedAspect, selectedResolution) {
        computeDimensionsFor(selectedAspect, selectedResolution)
    }
    val specSummary = "$projectWidth × $projectHeight · ${selectedAspect.ratioLabel} · $fpsDisplayLabel"

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.62f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(colors.panel)
                    .border(
                        width = 0.8.dp,
                        color = colors.borderSubtle,
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                    )
                    .clickable(enabled = false) {}
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            ) {
                // Sheet drag handle
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.border)
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "New project",
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = colors.textPrimary
                        )
                        Text(
                            text = specSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("close_new_project_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(colors.cardHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close",
                                tint = colors.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Project name rounded input with live counter
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.card)
                        .border(0.8.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = name,
                        onValueChange = { if (it.length <= MAX_PROJECT_NAME_CHARS) name = it },
                        singleLine = true,
                        cursorBrush = SolidColor(colors.accent),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Medium
                        ),
                        decorationBox = { inner ->
                            if (name.isEmpty()) {
                                Text(
                                    text = "Project name",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.textMuted
                                )
                            }
                            inner()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("new_project_name_input")
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${name.length}/$MAX_PROJECT_NAME_CHARS",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textMuted
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                // CANVAS aspect ratio selector with crisp SVG vector icons
                Text(
                    text = "CANVAS",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.2.sp
                    ),
                    color = colors.textMuted
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SocialAspectPreset.entries.forEach { preset ->
                        val isSelected = selectedAspect == preset
                        val cardBg = if (isSelected) {
                            colors.accent.copy(alpha = 0.14f)
                        } else {
                            colors.card
                        }
                        val borderColor = if (isSelected) colors.accent else colors.borderSubtle
                        val iconTint = if (isSelected) colors.accent else colors.textSecondary
                        val titleColor = if (isSelected) colors.accent else colors.textPrimary

                        Column(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .width(102.dp)
                                .height(118.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(cardBg)
                                .border(
                                    width = if (isSelected) 1.5.dp else 0.8.dp,
                                    color = borderColor,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    selectedAspect = preset
                                    if (preset == SocialAspectPreset.UHD_4K) {
                                        selectedResolution = ResolutionTier.UHD_4K
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                                .testTag("new_project_aspect_${preset.name.lowercase()}"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = aspectDrawableRes(preset)),
                                    contentDescription = "${preset.ratioLabel} aspect ratio",
                                    tint = iconTint,
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    text = preset.ratioLabel,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = titleColor,
                                    maxLines = 1
                                )
                                Text(
                                    text = aspectPlatformTitle(preset),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = if (isSelected) colors.textPrimary else colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = aspectShortDesc(preset),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 9.5.sp
                                    ),
                                    color = colors.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // RESOLUTION pills
                Text(
                    text = "RESOLUTION",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.2.sp
                    ),
                    color = colors.textMuted
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ResolutionTier.entries.forEach { tier ->
                        val isSel = selectedResolution == tier
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (isSel) Color.White else colors.cardHigh)
                                .clickable { selectedResolution = tier }
                                .padding(horizontal = 16.dp, vertical = 9.dp)
                                .testTag("new_project_res_${tier.label.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tier.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = if (isSel) Color(0xFF101216) else colors.textPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // FRAME RATE pills + Other input
                Text(
                    text = "FRAME RATE",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.2.sp
                    ),
                    color = colors.textMuted
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FPS_CHOICES.forEach { choice ->
                        val isSel = selectedFpsLabel == choice.label
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(20.dp))
                                .background(if (isSel) Color.White else colors.cardHigh)
                                .clickable { selectedFpsLabel = choice.label }
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                                .testTag("new_project_fps_${choice.label.replace(".", "_")}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = choice.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = if (isSel) Color(0xFF101216) else colors.textPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isOther = selectedFpsLabel == "Other"
                    Box(
                        modifier = Modifier
                            .width(86.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.cardHigh)
                            .border(
                                width = if (isOther) 1.dp else 0.dp,
                                color = if (isOther) colors.accent else Color.Transparent,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { selectedFpsLabel = "Other" }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        BasicTextField(
                            value = customFpsText,
                            onValueChange = { raw ->
                                customFpsText = raw.filter { it.isDigit() }.take(3)
                                selectedFpsLabel = "Other"
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            cursorBrush = SolidColor(colors.accent),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                            decorationBox = { inner ->
                                if (customFpsText.isEmpty()) {
                                    Text(
                                        text = "Other",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textMuted
                                    )
                                }
                                inner()
                            },
                            modifier = Modifier.testTag("new_project_fps_other")
                        )
                    }
                    Text(
                        text = "fps",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                // ADVANCED card
                Text(
                    text = "ADVANCED",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.2.sp
                    ),
                    color = colors.textMuted
                )

                Spacer(modifier = Modifier.height(8.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.card)
                        .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                        .clickable { showAdvancedDetails = !showAdvancedDetails }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Colour and sound",
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Rec.709 γ2.4 · 8-bit · 48 kHz · -14 LUFS",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Colour and sound details",
                            tint = colors.textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (showAdvancedDetails) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Color space defaults to Rec.709 (8-bit SDR) and audio masters at 48 kHz stereo targeting -14 LUFS. You can switch to HDR or change loudness targets anytime inside Color or Sound mastering.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Primary Create project CTA button (warm amber/orange gradient matching reference)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    colors.accent,
                                    colors.accent.copy(alpha = 0.85f)
                                )
                            )
                        )
                        .clickable {
                            if (onCreateDetailed != null) {
                                onCreateDetailed(name, selectedAspect, projectWidth, projectHeight, resolvedFps)
                            } else {
                                onCreate(name, selectedAspect, resolvedFps)
                            }
                        }
                        .testTag("confirm_new_project_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Create project",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = Color(0xFF14110D)
                        )
                        Text(
                            text = specSummary,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp
                            ),
                            color = Color(0xFF14110D).copy(alpha = 0.72f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}
