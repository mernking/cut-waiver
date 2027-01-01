package com.example.ui.components

import com.example.engine.ThumbnailBitmapCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.formatDurationShort
import com.example.model.MediaAsset
import com.example.model.MediaFilter
import com.example.model.MediaFolder
import com.example.model.MediaType
import com.example.ui.theme.LocalGradenColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoFile
import com.example.model.DeviceLibraryEntry
import com.example.model.LinkedAssetFolder
import com.example.engine.DeviceAssetLibraryEngine
import com.example.engine.formatBytesHuman

private const val FOLDER_ALL = "__ALL__"
private const val FOLDER_ROOT = "__ROOT__"

data class LibraryBreadcrumbNode(
    val rootFolder: LinkedAssetFolder,
    val docId: String?,
    val label: String,
    val folderPath: String
)

private sealed interface MediaTreeRow {
    data class FolderNode(val folder: MediaFolder, val depth: Int, val isExpanded: Boolean, val itemCount: Int) : MediaTreeRow
    data class AssetNode(val asset: MediaAsset, val depth: Int) : MediaTreeRow
    data class SectionHeader(val title: String) : MediaTreeRow
}

@Composable
fun MediaBinPanel(
    assets: List<MediaAsset>,
    folders: List<MediaFolder> = emptyList(),
    filter: MediaFilter,
    onFilterChange: (MediaFilter) -> Unit,
    onImportVisualMedia: () -> Unit,
    onImportAudio: () -> Unit,
    onAddTextClick: () -> Unit,
    onAssetClick: (MediaAsset) -> Unit,
    onAssetDragStart: (MediaAsset, Offset) -> Unit = { _, _ -> },
    onAssetDragMove: (Offset) -> Unit = {},
    onAssetDragEnd: () -> Unit = {},
    onDeleteAssets: (Set<String>) -> Unit = {},
    onCreateFolder: (String) -> Unit = {},
    onCreateSubfolder: ((name: String, parentFolderId: String?) -> Unit)? = null,
    onDeleteFolder: (String) -> Unit = {},
    onDeleteSelection: ((assetIds: Set<String>, folderIds: Set<String>) -> Unit)? = null,
    onMoveAssetsToFolder: (Set<String>, String?) -> Unit = { _, _ -> },
    onClosePanel: (() -> Unit)? = null,
    isImportingMedia: Boolean = false,
    importProgressMessage: String? = null,
    linkedFolders: List<LinkedAssetFolder> = emptyList(),
    libraryEntries: List<DeviceLibraryEntry> = emptyList(),
    isRefreshingLibrary: Boolean = false,
    onBrowseLibraryFolder: (rootFolder: LinkedAssetFolder, docId: String?, folderPath: String) -> Unit = { _, _, _ -> },
    onLibraryEntryClick: (DeviceLibraryEntry) -> Unit = {},
    onLinkAssetFolderClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    var showDeviceLibrary by rememberSaveable { mutableStateOf(false) }
    var libraryNavStack by remember { mutableStateOf<List<LibraryBreadcrumbNode>>(emptyList()) }
    var librarySearchQuery by remember { mutableStateOf("") }
    var isGridView by rememberSaveable { mutableStateOf(false) }
    var activeFolderKey by rememberSaveable { mutableStateOf(FOLDER_ALL) }
    var expandedFolderIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isSelectionMode by rememberSaveable { mutableStateOf(false) }
    var checkedAssetIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var checkedFolderIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var createFolderParentId by remember { mutableStateOf<String?>(null) }
    var newFolderName by remember { mutableStateOf("") }
    var showMoveToFolderDialog by remember { mutableStateOf(false) }

    // Auto-refresh linked device folder contents whenever the Device Library pane opens or stack updates.
    LaunchedEffect(showDeviceLibrary, libraryNavStack, linkedFolders) {
        if (showDeviceLibrary) {
            val head = libraryNavStack.lastOrNull()
            if (head != null) {
                onBrowseLibraryFolder(head.rootFolder, head.docId, head.folderPath)
            } else {
                linkedFolders.firstOrNull()?.takeIf { it.autoRefreshOnOpen }?.let { root ->
                    onBrowseLibraryFolder(root, null, "")
                }
            }
        }
    }

    // Ensure activeFolderKey & checkedFolderIds stay valid if a folder is deleted
    LaunchedEffect(folders) {
        val folderIds = folders.map { it.id }.toSet()
        if (activeFolderKey != FOLDER_ALL && activeFolderKey != FOLDER_ROOT &&
            activeFolderKey !in folderIds
        ) {
            activeFolderKey = FOLDER_ALL
        }
        val prunedFolders = checkedFolderIds.intersect(folderIds)
        if (prunedFolders != checkedFolderIds) {
            checkedFolderIds = prunedFolders
        }
    }

    // Prune checked IDs that no longer exist
    LaunchedEffect(assets) {
        val existingIds = assets.map { it.id }.toSet()
        val pruned = checkedAssetIds.intersect(existingIds)
        if (pruned != checkedAssetIds) {
            checkedAssetIds = pruned
        }
    }

    val filteredAssets = remember(assets, filter, activeFolderKey) {
        assets.filter { asset ->
            val typeMatch = when (filter) {
                MediaFilter.ALL -> true
                MediaFilter.VIDEO -> asset.type == MediaType.VIDEO || asset.type == MediaType.IMAGE || asset.type == MediaType.SHAPE
                MediaFilter.TEXT -> asset.type == MediaType.TEXT || asset.type == MediaType.CAPTION
                MediaFilter.AUDIO -> asset.type == MediaType.AUDIO
            }
            val folderMatch = when (activeFolderKey) {
                FOLDER_ALL -> true
                FOLDER_ROOT -> asset.folderId == null
                else -> asset.folderId == activeFolderKey
            }
            typeMatch && folderMatch
        }
    }

    val currentProjectAssets = remember(filteredAssets) {
        filteredAssets.filter { !it.fromOtherProject }
    }
    val otherProjectAssets = remember(filteredAssets) {
        filteredAssets.filter { it.fromOtherProject }
    }

    val toggleCheck: (MediaAsset) -> Unit = { asset ->
        isSelectionMode = true
        checkedAssetIds = if (asset.id in checkedAssetIds) {
            checkedAssetIds - asset.id
        } else {
            checkedAssetIds + asset.id
        }
    }

    val toggleFolderCheck: (String) -> Unit = { folderId ->
        isSelectionMode = true
        checkedFolderIds = if (folderId in checkedFolderIds) {
            checkedFolderIds - folderId
        } else {
            checkedFolderIds + folderId
        }
    }

    Column(
        modifier = modifier
            .background(colors.panel)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        // Header Row: "Media"  All  Video  Text  Audio   [Grid/List]  (+)  [X]
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Media",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                    color = colors.textPrimary
                )
                FilterChipPill(
                    label = "All",
                    selected = filter == MediaFilter.ALL,
                    onClick = { onFilterChange(MediaFilter.ALL) },
                    testTag = "media_filter_all"
                )
                FilterChipPill(
                    label = "Video",
                    selected = filter == MediaFilter.VIDEO,
                    onClick = { onFilterChange(MediaFilter.VIDEO) },
                    testTag = "media_filter_video"
                )
                FilterChipPill(
                    label = "Text",
                    selected = filter == MediaFilter.TEXT,
                    onClick = { onFilterChange(MediaFilter.TEXT) },
                    testTag = "media_filter_text"
                )
                FilterChipPill(
                    label = "Audio",
                    selected = filter == MediaFilter.AUDIO,
                    onClick = { onFilterChange(MediaFilter.AUDIO) },
                    testTag = "media_filter_audio"
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // + Folder button directly beside Delete/Trash toggle
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(colors.card)
                        .border(0.6.dp, colors.accent.copy(alpha = 0.55f), RoundedCornerShape(7.dp))
                        .clickable {
                            createFolderParentId = activeFolderKey.takeIf { it != FOLDER_ALL && it != FOLDER_ROOT }
                            newFolderName = ""
                            showCreateFolderDialog = true
                        }
                        .testTag("media_bin_create_folder"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CreateNewFolder,
                        contentDescription = "New Folder",
                        tint = colors.accent,
                        modifier = Modifier.size(15.dp)
                    )
                }

                // Header Delete / Multi-Select Toggle (shows checkboxes on all files and folders)
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (isSelectionMode) colors.error.copy(alpha = 0.2f) else colors.card)
                        .border(
                            0.6.dp,
                            if (isSelectionMode) colors.error else colors.border,
                            RoundedCornerShape(7.dp)
                        )
                        .clickable {
                            if (isSelectionMode) {
                                isSelectionMode = false
                                checkedAssetIds = emptySet()
                                checkedFolderIds = emptySet()
                            } else {
                                isSelectionMode = true
                            }
                        }
                        .testTag("media_bin_select_toggle"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = if (isSelectionMode) "Exit delete selection" else "Select files and folders to delete",
                        tint = if (isSelectionMode) colors.error else colors.textPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                }

                // Grid / List View Toggle
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(colors.card)
                        .border(0.5.dp, colors.border, RoundedCornerShape(7.dp))
                        .clickable { isGridView = !isGridView }
                        .testTag("media_bin_view_toggle"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isGridView) Icons.AutoMirrored.Rounded.List else Icons.Rounded.GridView,
                        contentDescription = if (isGridView) "Switch to List View" else "Switch to Grid View",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(colors.accent)
                        .clickable(onClick = {
                            when (filter) {
                                MediaFilter.TEXT -> onAddTextClick()
                                MediaFilter.AUDIO -> onImportAudio()
                                else -> onImportVisualMedia()
                            }
                        })
                        .testTag("media_bin_add_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Import media",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                if (onClosePanel != null) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(colors.card)
                            .clickable(onClick = onClosePanel)
                            .testTag("media_bin_close_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close Media Bin",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Source Mode Toggle: Project Bin vs Linked Device Library
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colors.card)
                .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (!showDeviceLibrary) colors.accentContainer else Color.Transparent)
                    .clickable { showDeviceLibrary = false }
                    .padding(vertical = 5.dp)
                    .testTag("media_source_tab_project"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Project Bin (${assets.count { !it.fromOtherProject }})",
                    fontSize = 10.sp,
                    fontWeight = if (!showDeviceLibrary) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (!showDeviceLibrary) colors.accent else colors.textSecondary,
                    maxLines = 1
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (showDeviceLibrary) colors.accentContainer else Color.Transparent)
                    .clickable { showDeviceLibrary = true }
                    .padding(vertical = 5.dp)
                    .testTag("media_source_tab_library"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Device Library (${linkedFolders.size})",
                    fontSize = 10.sp,
                    fontWeight = if (showDeviceLibrary) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (showDeviceLibrary) colors.accent else colors.textSecondary,
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        if (showDeviceLibrary) {
            DeviceLibrarySubPane(
                linkedFolders = linkedFolders,
                libraryEntries = libraryEntries,
                navStack = libraryNavStack,
                filter = filter,
                searchQuery = librarySearchQuery,
                isRefreshing = isRefreshingLibrary,
                onSearchChange = { librarySearchQuery = it },
                onSelectRootFolder = { root ->
                    val node = LibraryBreadcrumbNode(root, null, root.displayName, root.displayName)
                    libraryNavStack = listOf(node)
                    onBrowseLibraryFolder(root, null, root.displayName)
                },
                onOpenSubfolder = { entry ->
                    val current = libraryNavStack.lastOrNull() ?: return@DeviceLibrarySubPane
                    val nextNode = LibraryBreadcrumbNode(current.rootFolder, entry.childDocId, entry.displayName, entry.folderPath)
                    libraryNavStack = libraryNavStack + nextNode
                    onBrowseLibraryFolder(current.rootFolder, entry.childDocId, entry.folderPath)
                },
                onBreadcrumbTap = { index ->
                    if (index < 0) {
                        libraryNavStack = emptyList()
                    } else {
                        val trimmed = libraryNavStack.take(index + 1)
                        libraryNavStack = trimmed
                        val tail = trimmed.last()
                        onBrowseLibraryFolder(tail.rootFolder, tail.docId, tail.folderPath)
                    }
                },
                onRefresh = {
                    val tail = libraryNavStack.lastOrNull()
                    if (tail != null) {
                        onBrowseLibraryFolder(tail.rootFolder, tail.docId, tail.folderPath)
                    }
                },
                onLinkFolderClick = onLinkAssetFolderClick,
                onEntryClick = onLibraryEntryClick,
                modifier = Modifier.weight(1f)
            )
            return@Column
        }

        // Folder Bar: All | Root | Custom Folders... | + Folder
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            FolderChip(
                label = "All Folders",
                selected = activeFolderKey == FOLDER_ALL,
                onClick = { activeFolderKey = FOLDER_ALL },
                testTag = "media_folder_all"
            )
            FolderChip(
                label = "Root",
                selected = activeFolderKey == FOLDER_ROOT,
                onClick = { activeFolderKey = FOLDER_ROOT },
                testTag = "media_folder_root"
            )
            folders.forEach { folder ->
                val isSel = activeFolderKey == folder.id
                val isFolderChecked = folder.id in checkedFolderIds
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            when {
                                isSelectionMode && isFolderChecked -> colors.error.copy(alpha = 0.22f)
                                isSel -> colors.accentContainer
                                else -> colors.card
                            }
                        )
                        .border(
                            0.7.dp,
                            when {
                                isSelectionMode && isFolderChecked -> colors.error
                                isSel -> colors.accent
                                else -> colors.borderSubtle
                            },
                            RoundedCornerShape(10.dp)
                        )
                        .clickable {
                            if (isSelectionMode) {
                                toggleFolderCheck(folder.id)
                            } else {
                                activeFolderKey = folder.id
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                        .testTag("media_folder_${folder.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isSelectionMode) {
                        Box(
                            modifier = Modifier
                                .size(13.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (isFolderChecked) colors.error else Color.Transparent)
                                .border(
                                    1.dp,
                                    if (isFolderChecked) colors.error else colors.textSecondary,
                                    RoundedCornerShape(3.dp)
                                )
                                .testTag("media_folder_checkbox_${folder.id}"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isFolderChecked) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Folder selected",
                                    tint = Color.White,
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = folder.name,
                            tint = if (isSel) colors.accent else colors.textSecondary,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    Text(
                        text = folder.name,
                        fontSize = 10.sp,
                        fontWeight = if (isSel || isFolderChecked) FontWeight.Medium else FontWeight.Normal,
                        color = when {
                            isSelectionMode && isFolderChecked -> colors.error
                            isSel -> colors.accent
                            else -> colors.textSecondary
                        },
                        maxLines = 1
                    )
                    if (isSel && !isSelectionMode) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Remove folder ${folder.name}",
                            tint = colors.error,
                            modifier = Modifier
                                .size(12.dp)
                                .clickable {
                                    activeFolderKey = FOLDER_ALL
                                    onDeleteFolder(folder.id)
                                }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        if (isSelectionMode) {
            val totalSelectedCount = checkedAssetIds.size + checkedFolderIds.size
            // Multi-select Management Bar (Delete, Move to Folder, Select All, Done)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.cardHigh)
                    .border(0.7.dp, colors.accent.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("media_bin_selection_bar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (checkedFolderIds.isEmpty()) {
                        "${checkedAssetIds.size} selected"
                    } else {
                        "${checkedAssetIds.size} file${if (checkedAssetIds.size == 1) "" else "s"} · ${checkedFolderIds.size} folder${if (checkedFolderIds.size == 1) "" else "s"}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val visibleIds = filteredAssets.map { it.id }.toSet()
                    val allFolderIds = folders.map { it.id }.toSet()
                    val allChecked = (visibleIds.isNotEmpty() || allFolderIds.isNotEmpty()) &&
                        visibleIds.all { it in checkedAssetIds } &&
                        allFolderIds.all { it in checkedFolderIds }
                    Text(
                        text = if (allChecked) "None" else "All",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textPrimary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.panel)
                            .clickable {
                                if (allChecked) {
                                    checkedAssetIds = emptySet()
                                    checkedFolderIds = emptySet()
                                } else {
                                    checkedAssetIds = visibleIds
                                    checkedFolderIds = allFolderIds
                                }
                            }
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                            .testTag("media_bin_select_all")
                    )
                    if (checkedAssetIds.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.panel)
                                .clickable { showMoveToFolderDialog = true }
                                .padding(horizontal = 7.dp, vertical = 4.dp)
                                .testTag("media_bin_move_selected"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
                                contentDescription = "Move to folder",
                                tint = colors.clipBlue,
                                modifier = Modifier.size(13.dp)
                            )
                            Text("Move", style = MaterialTheme.typography.labelSmall, color = colors.clipBlue)
                        }
                    }
                    if (totalSelectedCount > 0) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.error.copy(alpha = 0.16f))
                                .clickable {
                                    val assetsToDelete = checkedAssetIds
                                    val foldersToDelete = checkedFolderIds
                                    checkedAssetIds = emptySet()
                                    checkedFolderIds = emptySet()
                                    isSelectionMode = false
                                    if (onDeleteSelection != null) {
                                        onDeleteSelection(assetsToDelete, foldersToDelete)
                                    } else {
                                        if (assetsToDelete.isNotEmpty()) onDeleteAssets(assetsToDelete)
                                        foldersToDelete.forEach(onDeleteFolder)
                                    }
                                }
                                .padding(horizontal = 7.dp, vertical = 4.dp)
                                .testTag("media_bin_delete_selected"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete selected items",
                                tint = colors.error,
                                modifier = Modifier.size(13.dp)
                            )
                            Text("Delete", style = MaterialTheme.typography.labelSmall, color = colors.error)
                        }
                    }
                    Text(
                        text = "Done",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.accentContainer)
                            .clickable {
                                checkedAssetIds = emptySet()
                                checkedFolderIds = emptySet()
                                isSelectionMode = false
                            }
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                            .testTag("media_bin_selection_done")
                    )
                }
            }
        } else {
            Text(
                text = "${currentProjectAssets.size} item${if (currentProjectAssets.size == 1) "" else "s"} · Hold to select · Hold+drag to track",
                fontSize = 10.sp,
                fontWeight = FontWeight.Normal,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(5.dp))

        if (isImportingMedia) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.card)
                    .border(0.7.dp, colors.accent.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("media_bin_import_loader"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = importProgressMessage ?: "Importing files...",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                LinearProgressIndicator(
                    color = colors.accent,
                    trackColor = colors.panel,
                    modifier = Modifier.fillMaxWidth().height(3.dp)
                )
            }
        }

        if (isGridView) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 96.dp),
                contentPadding = PaddingValues(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(currentProjectAssets, key = { it.id }) { asset ->
                    MediaAssetCompactTile(
                        asset = asset,
                        isSelectionMode = isSelectionMode,
                        isChecked = asset.id in checkedAssetIds,
                        onClick = {
                            if (isSelectionMode) toggleCheck(asset) else onAssetClick(asset)
                        },
                        onLongHoldWithoutDrag = { toggleCheck(asset) },
                        onDragStart = { rootOffset -> onAssetDragStart(asset, rootOffset) },
                        onDragMove = onAssetDragMove,
                        onDragEnd = onAssetDragEnd
                    )
                }

                if (otherProjectAssets.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = "Other projects",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Normal,
                            color = colors.textMuted,
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                        )
                    }
                    items(otherProjectAssets, key = { "other_${it.id}" }) { asset ->
                        MediaAssetCompactTile(
                            asset = asset,
                            isSelectionMode = isSelectionMode,
                            isChecked = asset.id in checkedAssetIds,
                            onClick = {
                                if (isSelectionMode) toggleCheck(asset) else onAssetClick(asset)
                            },
                            onLongHoldWithoutDrag = { toggleCheck(asset) },
                            onDragStart = { rootOffset -> onAssetDragStart(asset, rootOffset) },
                            onDragMove = onAssetDragMove,
                            onDragEnd = onAssetDragEnd
                        )
                    }
                }
            }
        } else {
            val typeFilteredAll = remember(assets, filter) {
                assets.filter { asset ->
                    when (filter) {
                        MediaFilter.ALL -> true
                        MediaFilter.VIDEO -> asset.type == MediaType.VIDEO || asset.type == MediaType.IMAGE || asset.type == MediaType.SHAPE
                        MediaFilter.TEXT -> asset.type == MediaType.TEXT || asset.type == MediaType.CAPTION
                        MediaFilter.AUDIO -> asset.type == MediaType.AUDIO
                    }
                }
            }
            val treeRows = remember(folders, typeFilteredAll, expandedFolderIds, activeFolderKey) {
                val out = mutableListOf<MediaTreeRow>()
                val assetsByFolder = typeFilteredAll.groupBy { it.folderId }
                val foldersByParent = folders.groupBy { f ->
                    if (f.parentFolderId != null && folders.any { it.id == f.parentFolderId && it.id != f.id }) f.parentFolderId else null
                }
                fun countRecursive(folderId: String, visited: MutableSet<String>): Int {
                    if (!visited.add(folderId)) return 0
                    val own = assetsByFolder[folderId]?.size ?: 0
                    val kids = foldersByParent[folderId].orEmpty().sumOf { countRecursive(it.id, visited) }
                    return own + kids
                }
                fun appendFolder(folder: MediaFolder, depth: Int, visited: MutableSet<String>) {
                    if (!visited.add(folder.id)) return
                    val isExp = folder.id in expandedFolderIds
                    val itemCount = countRecursive(folder.id, mutableSetOf())
                    out.add(MediaTreeRow.FolderNode(folder, depth, isExp, itemCount))
                    if (isExp) {
                        foldersByParent[folder.id].orEmpty().forEach { sub ->
                            appendFolder(sub, depth + 1, visited)
                        }
                        assetsByFolder[folder.id].orEmpty().filter { !it.fromOtherProject }.forEach { a ->
                            out.add(MediaTreeRow.AssetNode(a, depth + 1))
                        }
                        assetsByFolder[folder.id].orEmpty().filter { it.fromOtherProject }.forEach { a ->
                            out.add(MediaTreeRow.AssetNode(a, depth + 1))
                        }
                    }
                }
                when (activeFolderKey) {
                    FOLDER_ALL -> {
                        foldersByParent[null].orEmpty().forEach { f ->
                            appendFolder(f, 0, mutableSetOf())
                        }
                        assetsByFolder[null].orEmpty().filter { !it.fromOtherProject }.forEach { a ->
                            out.add(MediaTreeRow.AssetNode(a, 0))
                        }
                        val otherRoot = assetsByFolder[null].orEmpty().filter { it.fromOtherProject }
                        if (otherRoot.isNotEmpty()) {
                            out.add(MediaTreeRow.SectionHeader("Other projects"))
                            otherRoot.forEach { a -> out.add(MediaTreeRow.AssetNode(a, 0)) }
                        }
                    }
                    FOLDER_ROOT -> {
                        assetsByFolder[null].orEmpty().filter { !it.fromOtherProject }.forEach { a ->
                            out.add(MediaTreeRow.AssetNode(a, 0))
                        }
                        val otherRoot = assetsByFolder[null].orEmpty().filter { it.fromOtherProject }
                        if (otherRoot.isNotEmpty()) {
                            out.add(MediaTreeRow.SectionHeader("Other projects"))
                            otherRoot.forEach { a -> out.add(MediaTreeRow.AssetNode(a, 0)) }
                        }
                    }
                    else -> {
                        foldersByParent[activeFolderKey].orEmpty().forEach { sub ->
                            appendFolder(sub, 0, mutableSetOf())
                        }
                        assetsByFolder[activeFolderKey].orEmpty().filter { !it.fromOtherProject }.forEach { a ->
                            out.add(MediaTreeRow.AssetNode(a, 0))
                        }
                        val otherInFolder = assetsByFolder[activeFolderKey].orEmpty().filter { it.fromOtherProject }
                        if (otherInFolder.isNotEmpty()) {
                            out.add(MediaTreeRow.SectionHeader("Other projects"))
                            otherInFolder.forEach { a -> out.add(MediaTreeRow.AssetNode(a, 0)) }
                        }
                    }
                }
                out
            }

            LazyColumn(
                contentPadding = PaddingValues(bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f).testTag("media_bin_tree_list")
            ) {
                items(treeRows, key = { row ->
                    when (row) {
                        is MediaTreeRow.FolderNode -> "folder_${row.folder.id}"
                        is MediaTreeRow.AssetNode -> "asset_${row.asset.id}"
                        is MediaTreeRow.SectionHeader -> "hdr_${row.title}"
                    }
                }) { row ->
                    when (row) {
                        is MediaTreeRow.SectionHeader -> {
                            Text(
                                text = row.title,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Normal,
                                color = colors.textMuted,
                                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                            )
                        }
                        is MediaTreeRow.FolderNode -> {
                            val folder = row.folder
                            val isChecked = folder.id in checkedFolderIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = (row.depth * 16).dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelectionMode && isChecked) colors.error.copy(alpha = 0.16f) else colors.cardHigh)
                                    .border(
                                        0.6.dp,
                                        if (isSelectionMode && isChecked) colors.error else colors.borderSubtle,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        if (isSelectionMode) {
                                            toggleFolderCheck(folder.id)
                                        } else {
                                            expandedFolderIds = if (row.isExpanded) expandedFolderIds - folder.id else expandedFolderIds + folder.id
                                        }
                                    }
                                    .padding(horizontal = 6.dp, vertical = 6.dp)
                                    .testTag("media_tree_folder_${folder.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (row.isExpanded) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                                    contentDescription = if (row.isExpanded) "Collapse ${folder.name}" else "Expand ${folder.name}",
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Icon(
                                    imageVector = if (row.isExpanded) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                                    contentDescription = folder.name,
                                    tint = colors.accent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = folder.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${row.itemCount}",
                                    fontSize = 10.sp,
                                    color = colors.textMuted
                                )
                                if (!isSelectionMode) {
                                    Icon(
                                        imageVector = Icons.Rounded.CreateNewFolder,
                                        contentDescription = "New subfolder inside ${folder.name}",
                                        tint = colors.textSecondary,
                                        modifier = Modifier
                                            .size(15.dp)
                                            .clickable {
                                                createFolderParentId = folder.id
                                                expandedFolderIds = expandedFolderIds + folder.id
                                                newFolderName = ""
                                                showCreateFolderDialog = true
                                            }
                                            .testTag("media_tree_add_sub_${folder.id}")
                                    )
                                }
                            }
                        }
                        is MediaTreeRow.AssetNode -> {
                            Box(modifier = Modifier.padding(start = (row.depth * 16).dp)) {
                                MediaAssetListRow(
                                    asset = row.asset,
                                    isSelectionMode = isSelectionMode,
                                    isChecked = row.asset.id in checkedAssetIds,
                                    onClick = {
                                        if (isSelectionMode) toggleCheck(row.asset) else onAssetClick(row.asset)
                                    },
                                    onLongHoldWithoutDrag = { toggleCheck(row.asset) },
                                    onDragStart = { rootOffset -> onAssetDragStart(row.asset, rootOffset) },
                                    onDragMove = onAssetDragMove,
                                    onDragEnd = onAssetDragEnd
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateFolderDialog) {
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            containerColor = colors.panel,
            title = { Text("New Media Folder", color = colors.textPrimary) },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    placeholder = { Text("Folder name (e.g. B-Roll, SFX)", color = colors.textMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.border,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("create_folder_name_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newFolderName.trim()
                        if (trimmed.isNotEmpty()) {
                            if (onCreateSubfolder != null) {
                                onCreateSubfolder(trimmed, createFolderParentId)
                            } else {
                                onCreateFolder(trimmed)
                            }
                            createFolderParentId = null
                            showCreateFolderDialog = false
                        }
                    },
                    enabled = newFolderName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.testTag("confirm_create_folder_button")
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolderDialog = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }

    if (showMoveToFolderDialog) {
        AlertDialog(
            onDismissRequest = { showMoveToFolderDialog = false },
            containerColor = colors.panel,
            title = { Text("Move ${checkedAssetIds.size} Item(s)", color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.card)
                            .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                            .clickable {
                                onMoveAssetsToFolder(checkedAssetIds, null)
                                showMoveToFolderDialog = false
                                checkedAssetIds = emptySet()
                                isSelectionMode = false
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("move_dest_root"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                        Text("Root (Unfiled)", style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                    }
                    folders.forEach { folder ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.card)
                                .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                                .clickable {
                                    onMoveAssetsToFolder(checkedAssetIds, folder.id)
                                    showMoveToFolderDialog = false
                                    checkedAssetIds = emptySet()
                                    isSelectionMode = false
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("move_dest_${folder.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Folder, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                            Text(folder.name, style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                        }
                    }
                }
            },
                confirmButton = {
                TextButton(onClick = { showMoveToFolderDialog = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun DeviceLibrarySubPane(
    linkedFolders: List<LinkedAssetFolder>,
    libraryEntries: List<DeviceLibraryEntry>,
    navStack: List<LibraryBreadcrumbNode>,
    filter: MediaFilter,
    searchQuery: String,
    isRefreshing: Boolean,
    onSearchChange: (String) -> Unit,
    onSelectRootFolder: (LinkedAssetFolder) -> Unit,
    onOpenSubfolder: (DeviceLibraryEntry) -> Unit,
    onBreadcrumbTap: (Int) -> Unit,
    onRefresh: () -> Unit,
    onLinkFolderClick: (() -> Unit)?,
    onEntryClick: (DeviceLibraryEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    val currentNode = navStack.lastOrNull()
    val filtered = remember(libraryEntries, filter, searchQuery) {
        DeviceAssetLibraryEngine.filterEntries(libraryEntries, filter, searchQuery)
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        // Breadcrumbs + Refresh / Link action
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FolderChip(
                label = "Linked Folders",
                selected = currentNode == null,
                onClick = { onBreadcrumbTap(-1) },
                testTag = "library_breadcrumb_roots"
            )
            navStack.forEachIndexed { idx, node ->
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = colors.textMuted,
                    modifier = Modifier.size(13.dp)
                )
                FolderChip(
                    label = node.label,
                    selected = idx == navStack.lastIndex,
                    onClick = { onBreadcrumbTap(idx) },
                    testTag = "library_breadcrumb_$idx"
                )
            }
            if (currentNode != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.card)
                        .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                        .clickable(onClick = onRefresh)
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                        .testTag("library_refresh_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh Folder",
                        tint = colors.accent,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            if (onLinkFolderClick != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.accentContainer)
                        .border(0.6.dp, colors.accent, RoundedCornerShape(8.dp))
                        .clickable(onClick = onLinkFolderClick)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                        .testTag("library_link_folder_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text("+ Link", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = colors.accent)
                }
            }
        }

        if (currentNode != null) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search in ${currentNode.label}…", fontSize = 11.sp, color = colors.textMuted) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(15.dp)) },
                singleLine = true,
                textStyle = MaterialTheme.typography.labelSmall.copy(color = colors.textPrimary),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.borderSubtle
                ),
                modifier = Modifier.fillMaxWidth().testTag("library_search_input")
            )
        }

        if (isRefreshing) {
            LinearProgressIndicator(
                color = colors.accent,
                trackColor = colors.card,
                modifier = Modifier.fillMaxWidth().height(2.dp)
            )
        }

        if (linkedFolders.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.card)
                    .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                    .padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = colors.accent, modifier = Modifier.size(28.dp))
                    Text(
                        text = "No device folders linked yet",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Link a folder of SFX, overlays, B-roll, or talking heads to browse subfolders right inside the bin.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    if (onLinkFolderClick != null) {
                        Button(
                            onClick = onLinkFolderClick,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = MaterialTheme.colorScheme.onPrimary),
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("library_empty_link_button")
                        ) {
                            Text("Link Device Folder")
                        }
                    }
                }
            }
        } else if (currentNode == null) {
            LazyColumn(
                modifier = Modifier.weight(1f).testTag("library_roots_list"),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items(linkedFolders, key = { it.id }) { root ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.card)
                            .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                            .clickable { onSelectRootFolder(root) }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("library_root_item_${root.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = root.displayName, tint = colors.accent, modifier = Modifier.size(18.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(root.displayName, style = MaterialTheme.typography.labelMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Tap to browse subfolders & media", style = MaterialTheme.typography.labelSmall, color = colors.textMuted, maxLines = 1)
                        }
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        } else if (filtered.isEmpty() && !isRefreshing) {
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text("No matching files or subfolders", style = MaterialTheme.typography.bodySmall, color = colors.textMuted)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).testTag("library_entries_list"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(filtered, key = { it.id }) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (entry.isDirectory) colors.cardHigh else colors.card)
                            .border(0.6.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                            .clickable {
                                if (entry.isDirectory) onOpenSubfolder(entry) else onEntryClick(entry)
                            }
                            .padding(horizontal = 9.dp, vertical = 7.dp)
                            .testTag("library_entry_${entry.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val icon = when {
                            entry.isDirectory -> Icons.Rounded.Folder
                            entry.mediaType == MediaType.AUDIO -> Icons.Rounded.AudioFile
                            entry.mediaType == MediaType.IMAGE -> Icons.Rounded.Image
                            else -> Icons.Rounded.VideoFile
                        }
                        val tint = when {
                            entry.isDirectory -> colors.accent
                            entry.mediaType == MediaType.AUDIO -> colors.audioGreen
                            else -> colors.clipBlue
                        }
                        Icon(icon, contentDescription = entry.displayName, tint = tint, modifier = Modifier.size(17.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (entry.isDirectory) "Folder · Tap to open" else "${entry.mediaType.name} · ${formatBytesHuman(entry.sizeBytes)} · Tap to import",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted,
                                maxLines = 1
                            )
                        }
                        Icon(
                            imageVector = if (entry.isDirectory) Icons.Rounded.ChevronRight else Icons.Rounded.Add,
                            contentDescription = if (entry.isDirectory) "Open folder" else "Add to timeline",
                            tint = colors.accent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChipPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val colors = LocalGradenColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.accent else colors.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else colors.textSecondary
        )
    }
}

@Composable
private fun FolderChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val colors = LocalGradenColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.accentContainer else colors.card)
            .border(0.6.dp, if (selected) colors.accent else colors.borderSubtle, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) colors.accent else colors.textSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun MediaAssetCompactTile(
    asset: MediaAsset,
    isSelectionMode: Boolean,
    isChecked: Boolean,
    onClick: () -> Unit,
    onLongHoldWithoutDrag: () -> Unit,
    onDragStart: (Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit
) {
    val colors = LocalGradenColors.current
    var tileRootTopLeft by remember { mutableStateOf(Offset.Zero) }
    val liveTopLeft by rememberUpdatedState(tileRootTopLeft)
    val liveAsset by rememberUpdatedState(asset)
    val liveOnClick by rememberUpdatedState(onClick)
    val liveOnLongHold by rememberUpdatedState(onLongHoldWithoutDrag)
    val liveOnDragStart by rememberUpdatedState(onDragStart)
    val liveOnDragMove by rememberUpdatedState(onDragMove)
    val liveOnDragEnd by rememberUpdatedState(onDragEnd)
    val gestureScope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(7.dp))
            .background(if (isChecked) colors.accentContainer.copy(alpha = 0.45f) else colors.card)
            .border(
                width = if (isChecked) 1.3.dp else 0.5.dp,
                color = if (isChecked) colors.accent else colors.borderSubtle,
                shape = RoundedCornerShape(7.dp)
            )
            .onGloballyPositioned { coords ->
                tileRootTopLeft = coords.positionInRoot()
            }
            .pointerInput(asset.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var longHeld = false
                    var dragStarted = false
                    var movedBeforeHold = false
                    var totalMove = 0f
                    var currentRootPos = liveTopLeft + down.position
                    val slop = viewConfiguration.touchSlop
                    val lpJob: Job = gestureScope.launch {
                        delay(380L)
                        if (!movedBeforeHold) {
                            longHeld = true
                        }
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            if (!change.pressed) {
                                if (dragStarted) {
                                    change.consume()
                                    liveOnDragEnd()
                                } else if (longHeld && !movedBeforeHold) {
                                    // Long press released WITHOUT drag -> toggle selection checkbox!
                                    change.consume()
                                    liveOnLongHold()
                                } else if (!movedBeforeHold) {
                                    // Clean tap
                                    change.consume()
                                    liveOnClick()
                                }
                                break
                            }
                            val delta = change.positionChange()
                            totalMove += delta.getDistance()
                            if (!longHeld) {
                                if (totalMove > slop) {
                                    movedBeforeHold = true
                                    lpJob.cancel()
                                }
                            } else {
                                if (!dragStarted && totalMove > slop) {
                                    dragStarted = true
                                    currentRootPos = liveTopLeft + change.position
                                    liveOnDragStart(currentRootPos)
                                }
                                if (dragStarted) {
                                    change.consume()
                                    currentRootPos += delta
                                    liveOnDragMove(currentRootPos)
                                }
                            }
                        }
                    } finally {
                        lpJob.cancel()
                        if (dragStarted) {
                            liveOnDragEnd()
                        }
                    }
                }
            }
            .testTag("media_asset_${asset.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.65f)
        ) {
            AssetThumbnailContent(asset = asset, iconSize = 18.dp)

            if (isSelectionMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp)
                        .size(18.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (isChecked) colors.accent else Color.Black.copy(alpha = 0.65f))
                        .border(1.dp, if (isChecked) colors.accent else Color.White, RoundedCornerShape(4.dp))
                        .testTag("media_asset_checkbox_${asset.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isChecked) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected ${asset.name}",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            if (asset.isAnimatedGif || com.example.engine.GifCodec.isGifSource(asset.uriString)) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(3.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(colors.accent.copy(alpha = 0.88f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = "GIF",
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = formatDurationShort(asset.durationMs),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Normal,
                    color = colors.textPrimary
                )
            }

            Icon(
                imageVector = Icons.Rounded.DragIndicator,
                contentDescription = "Drag ${liveAsset.name}",
                tint = Color.White.copy(alpha = 0.65f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(11.dp)
            )
        }

        Text(
            text = asset.name,
            fontSize = 10.sp,
            fontWeight = FontWeight.Normal,
            color = if (isChecked) colors.accent else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun MediaAssetListRow(
    asset: MediaAsset,
    isSelectionMode: Boolean,
    isChecked: Boolean,
    onClick: () -> Unit,
    onLongHoldWithoutDrag: () -> Unit,
    onDragStart: (Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit
) {
    val colors = LocalGradenColors.current
    var rowRootTopLeft by remember { mutableStateOf(Offset.Zero) }
    val liveTopLeft by rememberUpdatedState(rowRootTopLeft)
    val liveAsset by rememberUpdatedState(asset)
    val liveOnClick by rememberUpdatedState(onClick)
    val liveOnLongHold by rememberUpdatedState(onLongHoldWithoutDrag)
    val liveOnDragStart by rememberUpdatedState(onDragStart)
    val liveOnDragMove by rememberUpdatedState(onDragMove)
    val liveOnDragEnd by rememberUpdatedState(onDragEnd)
    val gestureScope = rememberCoroutineScope()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (isChecked) colors.accentContainer.copy(alpha = 0.45f) else colors.card)
            .border(
                width = if (isChecked) 1.3.dp else 0.5.dp,
                color = if (isChecked) colors.accent else colors.borderSubtle,
                shape = RoundedCornerShape(7.dp)
            )
            .onGloballyPositioned { coords ->
                rowRootTopLeft = coords.positionInRoot()
            }
            .pointerInput(asset.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var longHeld = false
                    var dragStarted = false
                    var movedBeforeHold = false
                    var totalMove = 0f
                    var currentRootPos = liveTopLeft + down.position
                    val slop = viewConfiguration.touchSlop
                    val lpJob: Job = gestureScope.launch {
                        delay(380L)
                        if (!movedBeforeHold) {
                            longHeld = true
                        }
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            if (!change.pressed) {
                                if (dragStarted) {
                                    change.consume()
                                    liveOnDragEnd()
                                } else if (longHeld && !movedBeforeHold) {
                                    change.consume()
                                    liveOnLongHold()
                                } else if (!movedBeforeHold) {
                                    change.consume()
                                    liveOnClick()
                                }
                                break
                            }
                            val delta = change.positionChange()
                            totalMove += delta.getDistance()
                            if (!longHeld) {
                                if (totalMove > slop) {
                                    movedBeforeHold = true
                                    lpJob.cancel()
                                }
                            } else {
                                if (!dragStarted && totalMove > slop) {
                                    dragStarted = true
                                    currentRootPos = liveTopLeft + change.position
                                    liveOnDragStart(currentRootPos)
                                }
                                if (dragStarted) {
                                    change.consume()
                                    currentRootPos += delta
                                    liveOnDragMove(currentRootPos)
                                }
                            }
                        }
                    } finally {
                        lpJob.cancel()
                        if (dragStarted) {
                            liveOnDragEnd()
                        }
                    }
                }
            }
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .testTag("media_asset_row_${asset.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (isSelectionMode) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (isChecked) colors.accent else colors.panel)
                    .border(1.dp, if (isChecked) colors.accent else colors.border, RoundedCornerShape(4.dp))
                    .testTag("media_asset_row_checkbox_${asset.id}"),
                contentAlignment = Alignment.Center
            ) {
                if (isChecked) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected ${asset.name}",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .width(50.dp)
                .height(34.dp)
                .clip(RoundedCornerShape(5.dp))
        ) {
            AssetThumbnailContent(asset = asset, iconSize = 15.dp)
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = asset.name,
                fontSize = 12.sp,
                fontWeight = FontWeight.Normal,
                color = if (isChecked) colors.accent else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val meta = when (asset.type) {
                MediaType.AUDIO -> "Audio · ${formatDurationShort(asset.durationMs)}"
                MediaType.TEXT, MediaType.CAPTION -> "Text · ${formatDurationShort(asset.durationMs)}"
                else -> "${formatDurationShort(asset.durationMs)} · ${asset.width}×${asset.height}"
            }
            Text(
                text = meta,
                fontSize = 10.sp,
                fontWeight = FontWeight.Normal,
                color = colors.textMuted,
                maxLines = 1
            )
        }

        Icon(
            imageVector = Icons.Rounded.DragIndicator,
            contentDescription = "Drag ${liveAsset.name}",
            tint = colors.textMuted,
            modifier = Modifier.size(14.dp)
        )
    }
}

@Composable
private fun AssetThumbnailContent(
    asset: MediaAsset,
    iconSize: androidx.compose.ui.unit.Dp
) {
    val colors = LocalGradenColors.current
    if (asset.thumbnailPath != null) {
        val bmp = remember(asset.thumbnailPath) { ThumbnailBitmapCache.getOrDecode(asset.thumbnailPath, 256) }
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = asset.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            return
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                when (asset.type) {
                    MediaType.AUDIO -> colors.audioGreenContainer
                    MediaType.TEXT, MediaType.CAPTION -> colors.cardHigh
                    else -> colors.cardHigh
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = when (asset.type) {
                MediaType.AUDIO -> Icons.Rounded.MusicNote
                MediaType.TEXT, MediaType.CAPTION -> Icons.Rounded.Title
                MediaType.IMAGE, MediaType.SHAPE -> Icons.Rounded.Image
                MediaType.OBJECT_3D -> Icons.Rounded.ViewInAr
                MediaType.CAMERA_3D -> Icons.Rounded.Videocam
                else -> Icons.Rounded.Add
            },
            contentDescription = asset.name,
            tint = if (asset.type == MediaType.AUDIO) colors.audioGreen else colors.textSecondary,
            modifier = Modifier.size(iconSize)
        )
    }
}
