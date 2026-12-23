package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.ui.res.painterResource
import com.example.R
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.ThumbnailBitmapCache
import com.example.model.GradenProject
import com.example.model.MediaType
import com.example.ui.theme.LocalGradenColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

/**
 * Loads the primary preview thumbnail bitmap for a project off the main thread.
 */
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

/**
 * Hero card for the most recent project, always rendered with a strict 16:9 stage.
 * - On compact screens (< 600.dp), displays a cinematic full-bleed 16:9 card with gradient scrim overlay.
 * - On medium/expanded screens (>= 600.dp), splits horizontally: 16:9 preview left + editorial panel right.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FeaturedProjectCard(
    project: GradenProject,
    useSplitLayout: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    val thumbBitmap = rememberProjectThumbnail(project)

    val cardShape = RoundedCornerShape(22.dp)
    if (useSplitLayout) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(
                    Brush.linearGradient(
                        listOf(colors.card, colors.panel)
                    )
                )
                .border(1.dp, colors.accent.copy(alpha = 0.32f), cardShape)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                )
                .padding(14.dp)
                .testTag("home_project_card_${project.id}"),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FeaturedStage16x9(
                project = project,
                thumbBitmap = thumbBitmap,
                showOverlayTitle = false,
                modifier = Modifier
                    .weight(1.45f)
                    .aspectRatio(16f / 9f)
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LatestBadgeChip()

                Text(
                    text = project.name,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MetaPill(text = project.aspectLabel)
                    MetaPill(text = "${project.fps} fps")
                    MetaPill(text = "${project.clips.size} clip${if (project.clips.size == 1) "" else "s"}")
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Edited ${formatRelativeTimeLabel(project.updatedAtMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(colors.accent, colors.accentPressed)
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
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
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimary,
                        maxLines = 1
                    )
                }
            }
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(cardShape)
                .border(1.dp, colors.accent.copy(alpha = 0.35f), cardShape)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                )
                .testTag("home_project_card_${project.id}")
        ) {
            FeaturedStage16x9(
                project = project,
                thumbBitmap = thumbBitmap,
                showOverlayTitle = true,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun FeaturedStage16x9(
    project: GradenProject,
    thumbBitmap: Bitmap?,
    showOverlayTitle: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    val projAspect = (project.width.coerceAtLeast(1).toFloat() / project.height.coerceAtLeast(1).toFloat())
        .coerceIn(0.45f, 2.35f)
    val isWideEnoughToFill = abs(projAspect - (16f / 9f)) < 0.25f

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF0A0A0F), Color(0xFF151520))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        if (thumbBitmap != null) {
            val img = remember(thumbBitmap) { thumbBitmap.asImageBitmap() }
            if (isWideEnoughToFill) {
                Image(
                    bitmap = img,
                    contentDescription = project.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Ambient dimmed backdrop behind portrait/square hero projects inside the 16:9 stage
                Image(
                    bitmap = img,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(0.28f)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.35f))
                )
                Box(
                    modifier = Modifier
                        .fillMaxHeight(0.88f)
                        .aspectRatio(projAspect, matchHeightConstraintsFirst = true)
                        .clip(RoundedCornerShape(10.dp))
                        .border(0.8.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(10.dp))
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
                        Brush.radialGradient(
                            listOf(
                                colors.accentContainer.copy(alpha = 0.85f),
                                colors.panel
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_cut_weaver_logo),
                    contentDescription = project.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .alpha(0.92f)
                )
            }
        }

        // Top badges row
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showOverlayTitle) {
                LatestBadgeChip()
            } else {
                OverlayBadge(text = project.aspectLabel)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (showOverlayTitle) {
                    OverlayBadge(text = project.aspectLabel)
                }
                OverlayBadge(text = formatHomeDuration(project.totalDurationMs))
            }
        }

        if (showOverlayTitle) {
            // Smooth bottom scrim so title & metadata remain crisp over any frame
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.56f)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.62f),
                                Color.Black.copy(alpha = 0.88f)
                            )
                        )
                    )
            )

            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${formatRelativeTimeLabel(project.updatedAtMs)} · ${project.clips.size} clip${if (project.clips.size == 1) "" else "s"} · ${project.fps} fps",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(colors.accent)
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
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
    }
}

/**
 * Compact grid card for secondary recent projects below the 16:9 featured card.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecentProjectCard(
    project: GradenProject,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    val thumbBitmap = rememberProjectThumbnail(project)
    val projAspect = (project.width.coerceAtLeast(1).toFloat() / project.height.coerceAtLeast(1).toFloat())
        .coerceIn(0.45f, 2.2f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.panel)
            .border(0.8.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(bottom = 10.dp)
            .testTag("home_project_card_${project.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.38f)
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(Color(0xFF07070A)),
            contentAlignment = Alignment.Center
        ) {
            if (thumbBitmap != null) {
                val img = remember(thumbBitmap) { thumbBitmap.asImageBitmap() }
                if (abs(projAspect - 1.38f) < 0.45f) {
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
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(0.24f)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxHeight(0.88f)
                            .aspectRatio(projAspect, matchHeightConstraintsFirst = true)
                            .clip(RoundedCornerShape(7.dp))
                            .border(0.7.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(7.dp))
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
                Image(
                    painter = painterResource(id = R.drawable.ic_cut_weaver_logo),
                    contentDescription = project.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .alpha(0.88f)
                )
            }

            // Subtle top-left aspect pill
            OverlayBadge(
                text = project.aspectLabel,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(7.dp)
            )

            // Bottom-right duration pill
            OverlayBadge(
                text = formatHomeDuration(project.totalDurationMs),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(7.dp)
            )
        }

        Column(
            modifier = Modifier.padding(horizontal = 10.dp),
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
    }
}

@Composable
private fun LatestBadgeChip(modifier: Modifier = Modifier) {
    val colors = LocalGradenColors.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(colors.accent.copy(alpha = 0.92f))
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = "LATEST",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onPrimary
        )
    }
}

@Composable
private fun OverlayBadge(
    text: String,
    modifier: Modifier = Modifier
) {
    val colors = LocalGradenColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(Color.Black.copy(alpha = 0.72f))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textPrimary
        )
    }
}

@Composable
private fun MetaPill(text: String) {
    val colors = LocalGradenColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colors.cardHigh)
            .border(0.7.dp, colors.border, RoundedCornerShape(8.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = colors.textSecondary,
            maxLines = 1
        )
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
