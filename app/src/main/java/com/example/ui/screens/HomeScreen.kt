package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.ThumbnailBitmapCache
import com.example.model.AppSettings
import com.example.model.GradenProject
import com.example.model.MediaType
import com.example.model.SocialAspectPreset
import com.example.ui.components.NewProjectSetupDialog
import com.example.ui.theme.LocalGradenColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun HomeScreen(
    projects: List<GradenProject>,
    showNewProjectDialog: Boolean,
    appSettings: AppSettings = AppSettings(),
    statusToast: String?,
    onSetShowNewProjectDialog: (Boolean) -> Unit,
    activeRenderCount: Int = 0,
    onOpenRenderQueue: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onCreateProject: (String, SocialAspectPreset, Int) -> Unit,
    onCreateProjectDetailed: ((String, SocialAspectPreset, Int, Int, Int) -> Unit)? = null,
    onImportProjectClick: () -> Unit,
    onOpenProject: (String) -> Unit,
    onRenameProject: (String, String) -> Unit,
    onDuplicateProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onUpdateProjectDimensions: (projectId: String, width: Int, height: Int, aspectLabel: String, fps: Int, proxyEnabled: Boolean) -> Unit = { _, _, _, _, _, _ -> },
    onClearToast: () -> Unit
) {
    val colors = LocalGradenColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    var actionTargetProject by remember { mutableStateOf<GradenProject?>(null) }
    var renameTargetProject by remember { mutableStateOf<GradenProject?>(null) }
    var dimensionsTargetProject by remember { mutableStateOf<GradenProject?>(null) }

    LaunchedEffect(statusToast) {
        if (statusToast != null) {
            snackbarHostState.showSnackbar(statusToast)
            onClearToast()
        }
    }

    Scaffold(
        containerColor = colors.canvas,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas)
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.displayCutout)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("home_screen_root"),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Brand Header matching screenshot: Orange filmstrip badge + Cweaver + Settings button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_cut_weaver_logo),
                        contentDescription = "Cweaver logo",
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                    )
                    Column {
                        Text(
                            text = "Cweaver",
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary
                        )
                        Text(
                            text = "${projects.size} project${if (projects.size == 1) "" else "s"} · Proxy ${appSettings.proxyRatio.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(
                        onClick = onOpenRenderQueue,
                        modifier = Modifier.testTag("home_render_queue_button")
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(if (activeRenderCount > 0) colors.accentContainer else colors.card)
                                    .border(0.8.dp, if (activeRenderCount > 0) colors.accent else colors.border, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.QueuePlayNext,
                                    contentDescription = "Render Queue",
                                    tint = if (activeRenderCount > 0) colors.accent else colors.textPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            if (activeRenderCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(colors.accent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = activeRenderCount.coerceAtMost(9).toString(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("home_settings_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(colors.card)
                                .border(0.8.dp, colors.border, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Settings",
                                tint = colors.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Primary Action Row: + New project (orange gradient) + Import project (dark elevated card)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val newBtnFg = if (colors.accent.luminance() > 0.45f) Color(0xFF111115) else Color.White
                Box(
                    modifier = Modifier
                        .weight(2.15f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(22.dp))
                        .background(colors.accent)
                        .clickable { onSetShowNewProjectDialog(true) }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("home_new_project_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(newBtnFg.copy(alpha = 0.16f))
                                .border(1.dp, newBtnFg.copy(alpha = 0.28f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "New project",
                                tint = newBtnFg,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "New project",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = newBtnFg,
                                maxLines = 1
                            )
                            Text(
                                text = "Pick a shape, size and frame rate",
                                style = MaterialTheme.typography.bodySmall,
                                color = newBtnFg.copy(alpha = 0.84f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = newBtnFg.copy(alpha = 0.85f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(22.dp))
                        .background(colors.card)
                        .border(0.8.dp, colors.border, RoundedCornerShape(22.dp))
                        .clickable(onClick = onImportProjectClick)
                        .padding(10.dp)
                        .testTag("home_import_project_card"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(colors.accentContainer)
                            .border(1.dp, colors.accent.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = "Import project",
                            tint = colors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Import",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textPrimary,
                        maxLines = 1
                    )
                    Text(
                        text = "project",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                        maxLines = 1
                    )
                }
            }

            // Recent Section Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Recent",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary
                )
                Text(
                    text = "Hold a project for more",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted
                )
            }

            // Recent Projects Grid or Clean Empty State
            if (projects.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(colors.panel)
                        .border(0.8.dp, colors.borderSubtle, RoundedCornerShape(18.dp))
                        .padding(24.dp)
                        .testTag("home_empty_projects_state"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_cut_weaver_logo),
                            contentDescription = "Cweaver",
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = "No projects yet",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Start a new Cweaver edit or import a .cweaver project file.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                        Button(
                            onClick = { onSetShowNewProjectDialog(true) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("home_empty_create_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Create New Project")
                        }
                    }
                }
            } else {
                val featuredProject = projects.first()
                val remainingProjects = projects.drop(1)
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    val isWideGrid = maxWidth >= 680.dp
                    val minCardWidth = if (isWideGrid) 196.dp else 156.dp
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = minCardWidth),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item(
                            key = "featured_${featuredProject.id}",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            FeaturedProjectHeroCard(
                                project = featuredProject,
                                isWideLayout = isWideGrid,
                                onClick = { onOpenProject(featuredProject.id) },
                                onLongClick = { actionTargetProject = featuredProject },
                                onEditDimensions = { dimensionsTargetProject = featuredProject }
                            )
                        }
                        if (remainingProjects.isNotEmpty()) {
                            item(
                                key = "more_projects_header",
                                span = { GridItemSpan(maxLineSpan) }
                            ) {
                                Text(
                                    text = "More Projects",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.textSecondary,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                            items(remainingProjects, key = { it.id }) { proj ->
                                RecentProjectCard(
                                    project = proj,
                                    onClick = { onOpenProject(proj.id) },
                                    onLongClick = { actionTargetProject = proj },
                                    onEditDimensions = { dimensionsTargetProject = proj }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewProjectDialog) {
        NewProjectSetupDialog(
            defaultIndex = projects.size + 1,
            onDismiss = { onSetShowNewProjectDialog(false) },
            onCreate = onCreateProject,
            onCreateDetailed = onCreateProjectDetailed
        )
    }

    // Long-press Context Menu Dialog for Recent project
    val menuProj = actionTargetProject
    if (menuProj != null) {
        AlertDialog(
            onDismissRequest = { actionTargetProject = null },
            containerColor = colors.panel,
            title = {
                Text(
                    text = menuProj.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HomeMenuActionRow(
                        icon = Icons.Rounded.FolderOpen,
                        label = "Open in Editor",
                        tint = colors.accent
                    ) {
                        actionTargetProject = null
                        onOpenProject(menuProj.id)
                    }
                    HomeMenuActionRow(
                        icon = Icons.Rounded.AspectRatio,
                        label = "Dimensions & FPS",
                        tint = colors.textPrimary
                    ) {
                        actionTargetProject = null
                        dimensionsTargetProject = menuProj
                    }
                    HomeMenuActionRow(
                        icon = Icons.Rounded.Edit,
                        label = "Rename project",
                        tint = colors.textPrimary
                    ) {
                        actionTargetProject = null
                        renameTargetProject = menuProj
                    }
                    HomeMenuActionRow(
                        icon = Icons.Rounded.ContentCopy,
                        label = "Duplicate project",
                        tint = colors.textPrimary
                    ) {
                        actionTargetProject = null
                        onDuplicateProject(menuProj.id)
                    }
                    HomeMenuActionRow(
                        icon = Icons.Rounded.DeleteOutline,
                        label = "Delete project",
                        tint = colors.error
                    ) {
                        actionTargetProject = null
                        onDeleteProject(menuProj.id)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { actionTargetProject = null }) {
                    Text("Close", color = colors.textSecondary)
                }
            }
        )
    }

    val dimTarget = dimensionsTargetProject
    if (dimTarget != null) {
        ProjectDimensionsDialog(
            project = dimTarget,
            onDismiss = { dimensionsTargetProject = null },
            onSave = { w, h, label, fps, proxy ->
                onUpdateProjectDimensions(dimTarget.id, w, h, label, fps, proxy)
                dimensionsTargetProject = null
            }
        )
    }

    val renaming = renameTargetProject
    if (renaming != null) {
        var newName by remember(renaming.id) { mutableStateOf(renaming.name) }
        AlertDialog(
            onDismissRequest = { renameTargetProject = null },
            containerColor = colors.panel,
            title = { Text("Rename Project", color = colors.textPrimary) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameProject(renaming.id, newName)
                        renameTargetProject = null
                    },
                    enabled = newName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTargetProject = null }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun ProjectDimensionsDialog(
    project: GradenProject,
    onDismiss: () -> Unit,
    onSave: (width: Int, height: Int, aspectLabel: String, fps: Int, proxyEnabled: Boolean) -> Unit
) {
    val colors = LocalGradenColors.current
    var widthText by remember(project.id) { mutableStateOf(project.width.toString()) }
    var heightText by remember(project.id) { mutableStateOf(project.height.toString()) }
    var aspectLabel by remember(project.id) { mutableStateOf(project.aspectLabel) }
    var selectedFps by remember(project.id) { mutableStateOf(project.fps) }
    var proxyEnabled by remember(project.id) { mutableStateOf(project.proxyEnabled) }

    val parsedW = (widthText.toIntOrNull() ?: project.width).coerceIn(320, 7680).let { (it / 2) * 2 }
    val parsedH = (heightText.toIntOrNull() ?: project.height).coerceIn(240, 4320).let { (it / 2) * 2 }

    BackHandler(onBack = onDismiss)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.66f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = RoundedCornerShape(22.dp),
            color = colors.panel,
            border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Project Dimensions & FPS",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                    Text(
                        text = "$parsedW × $parsedH · $aspectLabel · $selectedFps fps",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.accent
                    )
                }

                Text("Aspect & Resolution Presets", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SocialAspectPreset.entries.forEach { preset ->
                        val isSel = parsedW == preset.width && parsedH == preset.height
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSel) colors.accentContainer else colors.card)
                                .border(
                                    if (isSel) 1.2.dp else 0.7.dp,
                                    if (isSel) colors.accent else colors.borderSubtle,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    widthText = preset.width.toString()
                                    heightText = preset.height.toString()
                                    aspectLabel = preset.ratioLabel
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                                .testTag("project_dim_preset_${preset.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = preset.ratioLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isSel) colors.accent else colors.textPrimary
                                )
                                Text(
                                    text = "${preset.width}×${preset.height}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textMuted
                                )
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("Width (px)", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.card)
                                .border(0.8.dp, colors.border, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                        ) {
                            BasicTextField(
                                value = widthText,
                                onValueChange = { txt ->
                                    widthText = txt.filter { it.isDigit() }.take(4)
                                    aspectLabel = "Custom"
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                cursorBrush = SolidColor(colors.accent),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.Medium
                                ),
                                modifier = Modifier.fillMaxWidth().testTag("project_dim_width_input")
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("Height (px)", style = MaterialTheme.typography.labelSmall, color = colors.textMuted)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.card)
                                .border(0.8.dp, colors.border, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                        ) {
                            BasicTextField(
                                value = heightText,
                                onValueChange = { txt ->
                                    heightText = txt.filter { it.isDigit() }.take(4)
                                    aspectLabel = "Custom"
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                cursorBrush = SolidColor(colors.accent),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.Medium
                                ),
                                modifier = Modifier.fillMaxWidth().testTag("project_dim_height_input")
                            )
                        }
                    }
                }

                Text("Frame Rate", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(24, 25, 30, 50, 60).forEach { fps ->
                        val isSel = selectedFps == fps
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSel) colors.accent else colors.card)
                                .border(0.7.dp, if (isSel) colors.accent else colors.borderSubtle, RoundedCornerShape(8.dp))
                                .clickable { selectedFps = fps }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("project_dim_fps_$fps"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$fps",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSel) MaterialTheme.colorScheme.onPrimary else colors.textPrimary
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Proxy Playback", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                        Text("Speeds up timeline scrubbing", style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
                    }
                    Switch(
                        checked = proxyEnabled,
                        onCheckedChange = { proxyEnabled = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = colors.accent),
                        modifier = Modifier.testTag("project_dim_proxy_switch")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = colors.textSecondary)
                    }
                    Button(
                        onClick = { onSave(parsedW, parsedH, aspectLabel, selectedFps, proxyEnabled) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.testTag("project_dim_save_button")
                    ) {
                        Text("Apply")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeaturedProjectHeroCard(
    project: GradenProject,
    isWideLayout: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onEditDimensions: () -> Unit
) {
    val colors = LocalGradenColors.current
    val thumbBitmap = rememberProjectThumbnail(project)
    val projAspect = (project.width.coerceAtLeast(1).toFloat() / project.height.coerceAtLeast(1).toFloat())
        .coerceIn(0.45f, 2.2f)

    if (isWideLayout) {
        // Side-by-side 16:9 showcase on tablets / wide windows so the hero stays sleek and balanced
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(colors.panel)
                .border(1.dp, colors.accent.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(12.dp)
                .testTag("home_project_card_${project.id}"),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1.35f)
                    .widthIn(max = 520.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF060608))
                    .border(0.8.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
                    .testTag("home_featured_project_card"),
                contentAlignment = Alignment.Center
            ) {
                HeroPreviewFrame(
                    project = project,
                    thumbBitmap = thumbBitmap,
                    projAspect = projAspect
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.accent.copy(alpha = 0.18f))
                        .border(0.6.dp, colors.accent.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "LATEST EDIT",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.accent
                    )
                }
                Text(
                    text = project.name,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${formatRelativeTimeLabel(project.updatedAtMs)} · ${project.clips.size} clips · ${project.fps} fps · ${project.aspectLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.accent)
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Continue Editing",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onEditDimensions)
                            .testTag("home_project_dimensions_${project.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.card)
                                .border(0.8.dp, colors.border, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AspectRatio,
                                contentDescription = "Edit project dimensions and FPS",
                                tint = colors.accent,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "${project.width}×${project.height} · ${project.fps}fps",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.textPrimary,
                                maxLines = 1
                            )
                        }
                    }
                    IconButton(
                        onClick = onLongClick,
                        modifier = Modifier.testTag("home_project_menu_${project.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Project options",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    } else {
        // Full-width 16:9 hero card on phones & compact windows
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF060608))
                .border(1.dp, colors.accent.copy(alpha = 0.42f), RoundedCornerShape(22.dp))
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .testTag("home_project_card_${project.id}"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("home_featured_project_card"),
                contentAlignment = Alignment.Center
            ) {
                HeroPreviewFrame(
                    project = project,
                    thumbBitmap = thumbBitmap,
                    projAspect = projAspect
                )
                // Bottom gradient scrim with project title, metadata, and continue affordance
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f), Color.Black.copy(alpha = 0.90f))
                            )
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = project.name,
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${formatRelativeTimeLabel(project.updatedAtMs)} · ${project.clips.size} clips · ${project.fps} fps",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.80f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(colors.accent),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Open ${project.name}",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
                // Top-left Latest + tappable Dimensions/FPS badge
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 10.dp, top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(colors.accent)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "LATEST",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onEditDimensions)
                            .testTag("home_project_dimensions_${project.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(Color.Black.copy(alpha = 0.78f))
                                .border(0.6.dp, colors.accent.copy(alpha = 0.55f), RoundedCornerShape(7.dp))
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AspectRatio,
                                contentDescription = "Edit project dimensions and FPS",
                                tint = colors.accent,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "${project.width}×${project.height} · ${project.fps}fps",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.textPrimary,
                                maxLines = 1
                            )
                        }
                    }
                    IconButton(
                        onClick = onLongClick,
                        modifier = Modifier.testTag("home_project_menu_${project.id}")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.68f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Project options",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroPreviewFrame(
    project: GradenProject,
    thumbBitmap: Bitmap?,
    projAspect: Float
) {
    val colors = LocalGradenColors.current
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        if (thumbBitmap != null) {
            val img = remember(thumbBitmap) { thumbBitmap.asImageBitmap() }
            // Preserve non-16:9 aspect ratios cleanly while filling 16:9 projects edge-to-edge
            if (kotlin.math.abs(projAspect - (16f / 9f)) < 0.12f) {
                Image(
                    bitmap = img,
                    contentDescription = project.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Image(
                    bitmap = img,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.25f,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxHeight(0.92f)
                        .aspectRatio(projAspect, matchHeightConstraintsFirst = true)
                        .clip(RoundedCornerShape(10.dp))
                        .border(0.8.dp, colors.border.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                ) {
                    Image(
                        bitmap = img,
                        contentDescription = project.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(colors.panel, colors.card, Color(0xFF1A1410))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_cut_weaver_logo),
                    contentDescription = null,
                    modifier = Modifier.size(44.dp)
                )
            }
        }

        // Top-right duration badge
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Color.Black.copy(alpha = 0.72f))
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Text(
                text = formatHomeDuration(project.totalDurationMs),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary
            )
        }
    }
}

@Composable
private fun rememberProjectThumbnail(project: GradenProject): Bitmap? {
    val thumbPath = remember(project.id, project.clips, project.assets) {
        project.clips.firstOrNull { it.type != MediaType.AUDIO && it.thumbnailPaths.isNotEmpty() }
            ?.thumbnailPaths?.firstOrNull()
            ?: project.assets.firstOrNull {
                !it.fromOtherProject && it.type != MediaType.AUDIO && !it.thumbnailPath.isNullOrBlank()
            }?.thumbnailPath
    }
    val thumbBitmap by produceState<Bitmap?>(initialValue = ThumbnailBitmapCache.getCached(thumbPath, 480), thumbPath) {
        value = if (thumbPath.isNullOrBlank()) null else withContext(Dispatchers.IO) {
            ThumbnailBitmapCache.getOrDecode(thumbPath, 480)
        }
    }
    return thumbBitmap
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentProjectCard(
    project: GradenProject,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onEditDimensions: () -> Unit
) {
    val colors = LocalGradenColors.current
    val thumbBitmap = rememberProjectThumbnail(project)

    val projAspect = (project.width.coerceAtLeast(1).toFloat() / project.height.coerceAtLeast(1).toFloat())
        .coerceIn(0.45f, 2.2f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("home_project_card_${project.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.42f)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF060608))
                .border(0.8.dp, colors.borderSubtle, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight(0.9f)
                    .aspectRatio(projAspect, matchHeightConstraintsFirst = true)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.panel),
                contentAlignment = Alignment.Center
            ) {
                if (thumbBitmap != null) {
                    val img = remember(thumbBitmap) { thumbBitmap.asImageBitmap() }
                    Image(
                        bitmap = img,
                        contentDescription = project.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Image(
                        painter = painterResource(R.drawable.ic_cut_weaver_logo),
                        contentDescription = null,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            // Top-left tappable dimensions badge (e.g. "1080×1920")
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onEditDimensions)
                    .testTag("home_project_dimensions_${project.id}"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color.Black.copy(alpha = 0.76f))
                        .border(0.6.dp, colors.accent.copy(alpha = 0.50f), RoundedCornerShape(7.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AspectRatio,
                        contentDescription = "Edit project dimensions and FPS",
                        tint = colors.accent,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = "${project.width}×${project.height}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary,
                        maxLines = 1
                    )
                }
            }

            // Bottom-right duration pill (e.g. "0:41", "0:05")
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = formatHomeDuration(project.totalDurationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textPrimary
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = project.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${formatRelativeTimeLabel(project.updatedAtMs)} · ${project.clips.size} clips · ${project.fps} fps",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onLongClick,
                modifier = Modifier.testTag("home_project_menu_${project.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Project options",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun HomeMenuActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    val colors = LocalGradenColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = tint)
    }
}

private fun formatHomeDuration(durationMs: Long): String {
    val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", mins, secs)
}

private fun formatRelativeTimeLabel(updatedAtMs: Long): String {
    val diffSec = ((System.currentTimeMillis() - updatedAtMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "Just now"
        diffSec < 3600L -> "${diffSec / 60L} min ago"
        diffSec < 86400L -> "${diffSec / 3600L}h ago"
        else -> "${diffSec / 86400L}d ago"
    }
}
