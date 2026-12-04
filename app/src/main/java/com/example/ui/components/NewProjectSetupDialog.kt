package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.SocialAspectPreset
import com.example.ui.theme.LocalGradenColors

@Composable
fun NewProjectSetupDialog(
    defaultIndex: Int,
    onDismiss: () -> Unit,
    onCreate: (String, SocialAspectPreset, Int) -> Unit
) {
    val colors = LocalGradenColors.current
    var name by remember { mutableStateOf("Project $defaultIndex") }
    var selectedAspect by remember { mutableStateOf(SocialAspectPreset.LANDSCAPE_16_9) }
    var selectedFps by remember { mutableIntStateOf(30) }
    val fpsOptions = listOf(24, 25, 30, 50, 60)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.panel,
        title = {
            Text("New Project", color = colors.textPrimary, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Project Name", color = colors.textSecondary) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Aspect Ratio & Platform",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textSecondary
                )

                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.height(190.dp)
                ) {
                    items(SocialAspectPreset.entries) { preset ->
                        val isSelected = selectedAspect == preset
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) colors.accentContainer else colors.card)
                                .border(
                                    width = if (isSelected) 1.2.dp else 0.6.dp,
                                    color = if (isSelected) colors.accent else colors.borderSubtle,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { selectedAspect = preset }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("new_project_aspect_${preset.name.lowercase()}")
                        ) {
                            Text(
                                text = preset.title,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isSelected) colors.accent else colors.textPrimary
                            )
                            Text(
                                text = "${preset.width}×${preset.height}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                            Text(
                                text = preset.platformHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Text(
                    text = "Frame Rate",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textSecondary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    fpsOptions.forEach { fps ->
                        val isSel = selectedFps == fps
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSel) colors.accent else colors.card)
                                .border(0.6.dp, if (isSel) colors.accent else colors.border, RoundedCornerShape(8.dp))
                                .clickable { selectedFps = fps }
                                .padding(vertical = 7.dp)
                                .testTag("new_project_fps_$fps"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$fps fps",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSel) MaterialTheme.colorScheme.onPrimary else colors.textPrimary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, selectedAspect, selectedFps) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("confirm_new_project_button")
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textSecondary)
            }
        }
    )
}
