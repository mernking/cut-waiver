package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.example.model.MediaType
import com.example.ui.theme.LocalGradenColors

@Composable
fun MediaBinPanel(
    assets: List<MediaAsset>,
    filter: MediaFilter,
    onFilterChange: (MediaFilter) -> Unit,
    onImportVisualMedia: () -> Unit,
    onImportAudio: () -> Unit,
    onAddTextClick: () -> Unit,
    onAssetClick: (MediaAsset) -> Unit,
    onAssetDragStart: (MediaAsset, Offset) -> Unit = { _, _ -> },
    onAssetDragMove: (Offset) -> Unit = {},
    onAssetDragEnd: () -> Unit = {},
    onClosePanel: (() -> Unit)? = null,
    isImportingMedia: Boolean = false,
    importProgressMessage: String? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    var isGridView by rememberSaveable { mutableStateOf(true) }

    val filteredAssets = remember(assets, filter) {
        assets.filter { asset ->
            when (filter) {
                MediaFilter.ALL -> true
                MediaFilter.VIDEO -> asset.type == MediaType.VIDEO || asset.type == MediaType.IMAGE || asset.type == MediaType.SHAPE
                MediaFilter.TEXT -> asset.type == MediaType.TEXT || asset.type == MediaType.CAPTION
                MediaFilter.AUDIO -> asset.type == MediaType.AUDIO
            }
        }
    }

    val currentProjectAssets = remember(filteredAssets) {
        filteredAssets.filter { !it.fromOtherProject }
    }
    val otherProjectAssets = remember(filteredAssets) {
        filteredAssets.filter { it.fromOtherProject }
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
                // Grid / List View Toggle
                Box(
                    modifier = Modifier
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

        // Subtle Count + Quick Audio import strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${currentProjectAssets.size} item${if (currentProjectAssets.size == 1) "" else "s"} · Hold & drag to track",
                fontSize = 10.sp,
                fontWeight = FontWeight.Normal,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onImportAudio)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
                    .testTag("media_bin_import_audio")
            ) {
                Icon(
                    imageVector = Icons.Rounded.AudioFile,
                    contentDescription = "Import audio",
                    tint = colors.audioGreen,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = "+Audio",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Normal,
                    color = colors.audioGreen
                )
            }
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
            // Compact Adaptive Grid View (smaller, lighter tiles)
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
                        onClick = { onAssetClick(asset) },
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
                            onClick = { onAssetClick(asset) },
                            onDragStart = { rootOffset -> onAssetDragStart(asset, rootOffset) },
                            onDragMove = onAssetDragMove,
                            onDragEnd = onAssetDragEnd
                        )
                    }
                }
            }
        } else {
            // Compact List View (lightweight rows with thumb + title + metadata)
            LazyColumn(
                contentPadding = PaddingValues(bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(currentProjectAssets, key = { it.id }) { asset ->
                    MediaAssetListRow(
                        asset = asset,
                        onClick = { onAssetClick(asset) },
                        onDragStart = { rootOffset -> onAssetDragStart(asset, rootOffset) },
                        onDragMove = onAssetDragMove,
                        onDragEnd = onAssetDragEnd
                    )
                }

                if (otherProjectAssets.isNotEmpty()) {
                    item {
                        Text(
                            text = "Other projects",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Normal,
                            color = colors.textMuted,
                            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                        )
                    }
                    items(otherProjectAssets, key = { "other_${it.id}" }) { asset ->
                        MediaAssetListRow(
                            asset = asset,
                            onClick = { onAssetClick(asset) },
                            onDragStart = { rootOffset -> onAssetDragStart(asset, rootOffset) },
                            onDragMove = onAssetDragMove,
                            onDragEnd = onAssetDragEnd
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
private fun MediaAssetCompactTile(
    asset: MediaAsset,
    onClick: () -> Unit,
    onDragStart: (Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit
) {
    val colors = LocalGradenColors.current
    var tileRootTopLeft by remember { mutableStateOf(Offset.Zero) }
    val liveTopLeft by rememberUpdatedState(tileRootTopLeft)
    val liveAsset by rememberUpdatedState(asset)
    val liveOnDragStart by rememberUpdatedState(onDragStart)
    val liveOnDragMove by rememberUpdatedState(onDragMove)
    val liveOnDragEnd by rememberUpdatedState(onDragEnd)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(7.dp))
            .background(colors.card)
            .border(0.5.dp, colors.borderSubtle, RoundedCornerShape(7.dp))
            .onGloballyPositioned { coords ->
                tileRootTopLeft = coords.positionInRoot()
            }
            .clickable(onClick = onClick)
            .pointerInput(asset.id) {
                var currentRootPos = Offset.Zero
                detectDragGesturesAfterLongPress(
                    onDragStart = { localOffset ->
                        currentRootPos = liveTopLeft + localOffset
                        liveOnDragStart(currentRootPos)
                    },
                    onDragCancel = { liveOnDragEnd() },
                    onDragEnd = { liveOnDragEnd() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        currentRootPos += dragAmount
                        liveOnDragMove(currentRootPos)
                    }
                )
            }
            .testTag("media_asset_${asset.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.65f)
        ) {
            AssetThumbnailContent(asset = asset, iconSize = 18.dp)

            // Compact duration tag in bottom-right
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

            // Subtle drag grip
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
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun MediaAssetListRow(
    asset: MediaAsset,
    onClick: () -> Unit,
    onDragStart: (Offset) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit
) {
    val colors = LocalGradenColors.current
    var rowRootTopLeft by remember { mutableStateOf(Offset.Zero) }
    val liveTopLeft by rememberUpdatedState(rowRootTopLeft)
    val liveAsset by rememberUpdatedState(asset)
    val liveOnDragStart by rememberUpdatedState(onDragStart)
    val liveOnDragMove by rememberUpdatedState(onDragMove)
    val liveOnDragEnd by rememberUpdatedState(onDragEnd)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(colors.card)
            .border(0.5.dp, colors.borderSubtle, RoundedCornerShape(7.dp))
            .onGloballyPositioned { coords ->
                rowRootTopLeft = coords.positionInRoot()
            }
            .clickable(onClick = onClick)
            .pointerInput(asset.id) {
                var currentRootPos = Offset.Zero
                detectDragGesturesAfterLongPress(
                    onDragStart = { localOffset ->
                        currentRootPos = liveTopLeft + localOffset
                        liveOnDragStart(currentRootPos)
                    },
                    onDragCancel = { liveOnDragEnd() },
                    onDragEnd = { liveOnDragEnd() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        currentRootPos += dragAmount
                        liveOnDragMove(currentRootPos)
                    }
                )
            }
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .testTag("media_asset_row_${asset.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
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
                color = colors.textPrimary,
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
        val bmp = remember(asset.thumbnailPath) { BitmapFactory.decodeFile(asset.thumbnailPath) }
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
                else -> Icons.Rounded.Add
            },
            contentDescription = asset.name,
            tint = if (asset.type == MediaType.AUDIO) colors.audioGreen else colors.textSecondary,
            modifier = Modifier.size(iconSize)
        )
    }
}
