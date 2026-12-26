package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ExportedVideoRecord
import com.example.data.HtmlClipItem
import com.example.data.RenderProgressState
import com.example.data.RenderResolution
import com.example.data.StitchMode
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioEmeraldContainer
import com.example.ui.theme.TurboAmber
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun StudioScreen(
    uiState: StudioUiState,
    renderState: RenderProgressState,
    onPickHtmlFiles: () -> Unit,
    onLoadMultiPartDemo: () -> Unit,
    onLoadAudioDemo: () -> Unit,
    onClearQueue: () -> Unit,
    onMoveClipUp: (Int) -> Unit,
    onMoveClipDown: (Int) -> Unit,
    onDeleteClip: (String) -> Unit,
    onPreviewClip: (HtmlClipItem) -> Unit,
    onEditDuration: (HtmlClipItem) -> Unit,
    onDismissDurationEditor: () -> Unit,
    onSaveDuration: (String, Double) -> Unit,
    onPickClipAudio: (String) -> Unit,
    onRemoveClipAudio: (String) -> Unit,
    onPickMasterAudio: () -> Unit,
    onClearMasterAudio: () -> Unit,
    onSelectResolution: (RenderResolution) -> Unit,
    onSelectFps: (Int) -> Unit,
    onSelectStitchMode: (StitchMode) -> Unit,
    onStartRender: () -> Unit,
    onCancelRender: () -> Unit,
    onDismissRenderBanner: () -> Unit,
    onPlayExport: (ExportedVideoRecord) -> Unit,
    onShareExport: (ExportedVideoRecord) -> Unit,
    modifier: Modifier = Modifier
) {
    val isBusy = renderState is RenderProgressState.Preparing ||
        renderState is RenderProgressState.Rendering

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 700.dp)
        ) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "studio_header") {
                    StudioHeroHeader(
                        clipCount = uiState.clips.size,
                        totalDurationSec = uiState.totalDurationSec,
                        onPickHtmlFiles = onPickHtmlFiles,
                        onLoadMultiPartDemo = onLoadMultiPartDemo,
                        onLoadAudioDemo = onLoadAudioDemo,
                        isImporting = uiState.isImporting,
                        isBusy = isBusy
                    )
                }

                // Live Render Telemetry / Completion / Error Deck
                if (renderState !is RenderProgressState.Idle) {
                    item(key = "render_telemetry") {
                        RenderTelemetryCard(
                            renderState = renderState,
                            onCancelRender = onCancelRender,
                            onDismissBanner = onDismissRenderBanner,
                            onPlayExport = onPlayExport,
                            onShareExport = onShareExport
                        )
                    }
                }

                // Queue Header or Empty State
                if (uiState.clips.isEmpty()) {
                    item(key = "empty_state") {
                        EmptyQueueCard(
                            onPickHtmlFiles = onPickHtmlFiles,
                            onLoadMultiPartDemo = onLoadMultiPartDemo
                        )
                    }
                } else {
                    item(key = "queue_section_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Layers,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "${stringResource(R.string.section_queue)} (${uiState.clips.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            }
                            TextButton(
                                onClick = onClearQueue,
                                enabled = !isBusy,
                                modifier = Modifier.testTag("clear_queue_button")
                            ) {
                                Text(stringResource(R.string.action_clear_queue))
                            }
                        }
                    }

                    itemsIndexed(
                        items = uiState.clips,
                        key = { _, clip -> clip.id }
                    ) { index, clip ->
                        ClipQueueCard(
                            index = index,
                            totalCount = uiState.clips.size,
                            clip = clip,
                            isBusy = isBusy,
                            onMoveUp = { onMoveClipUp(index) },
                            onMoveDown = { onMoveClipDown(index) },
                            onDelete = { onDeleteClip(clip.id) },
                            onPreview = { onPreviewClip(clip) },
                            onEditDuration = { onEditDuration(clip) },
                            onPickAudio = { onPickClipAudio(clip.id) },
                            onRemoveCustomAudio = { onRemoveClipAudio(clip.id) }
                        )
                    }

                    // Render & Stitch Settings Card
                    item(key = "render_settings_panel") {
                        RenderProfilePanel(
                            uiState = uiState,
                            isBusy = isBusy,
                            onSelectStitchMode = onSelectStitchMode,
                            onSelectResolution = onSelectResolution,
                            onSelectFps = onSelectFps,
                            onPickMasterAudio = onPickMasterAudio,
                            onClearMasterAudio = onClearMasterAudio
                        )
                    }
                }

                item(key = "bottom_spacer") {
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            // Sticky Bottom Primary Render CTA Bar
            AnimatedVisibility(visible = uiState.clips.isNotEmpty()) {
                StickyRenderActionBar(
                    clipCount = uiState.clips.size,
                    totalDurationSec = uiState.totalDurationSec,
                    stitchMode = uiState.config.stitchMode,
                    resolution = uiState.config.resolution,
                    fps = uiState.config.fps,
                    isBusy = isBusy,
                    onStartRender = onStartRender,
                    onCancelRender = onCancelRender
                )
            }
        }
    }

    // Duration Edit Dialog
    uiState.editingDurationClip?.let { clip ->
        DurationEditDialog(
            clip = clip,
            onDismiss = onDismissDurationEditor,
            onSave = { newSec -> onSaveDuration(clip.id, newSec) }
        )
    }
}

@Composable
private fun StudioHeroHeader(
    clipCount: Int,
    totalDurationSec: Double,
    onPickHtmlFiles: () -> Unit,
    onLoadMultiPartDemo: () -> Unit,
    onLoadAudioDemo: () -> Unit,
    isImporting: Boolean,
    isBusy: Boolean
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            MaterialTheme.colorScheme.surface,
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
                        )
                    )
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier
                                    .padding(5.dp)
                                    .size(16.dp)
                            )
                        }
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.studio_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (clipCount > 0) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                text = "$clipCount পার্ট",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = formatDuration(totalDurationSec),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }

            // Primary multi-file HTML upload button
            Button(
                onClick = onPickHtmlFiles,
                enabled = !isBusy && !isImporting,
                shape = MaterialTheme.shapes.medium,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("add_html_files_button")
            ) {
                if (isImporting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.action_add_html),
                    style = MaterialTheme.typography.labelLarge
                )
            }

            // Quick 1-tap sample demos bundled from user's HTML templates
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onLoadMultiPartDemo,
                    enabled = !isBusy && !isImporting,
                    shape = MaterialTheme.shapes.small,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("load_multipart_demo_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Layers,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_load_demo),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FilledTonalButton(
                    onClick = onLoadAudioDemo,
                    enabled = !isBusy && !isImporting,
                    shape = MaterialTheme.shapes.small,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("load_audio_demo_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_load_audio_demo),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun RenderTelemetryCard(
    renderState: RenderProgressState,
    onCancelRender: () -> Unit,
    onDismissBanner: () -> Unit,
    onPlayExport: (ExportedVideoRecord) -> Unit,
    onShareExport: (ExportedVideoRecord) -> Unit
) {
    when (renderState) {
        is RenderProgressState.Idle -> Unit

        is RenderProgressState.Preparing -> {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("render_preparing_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(26.dp),
                        strokeWidth = 3.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = renderState.message,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.render_bg_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onCancelRender,
                        modifier = Modifier.testTag("cancel_preparing_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.action_cancel_render)
                        )
                    }
                }
            }
        }

        is RenderProgressState.Rendering -> {
            val pct = (renderState.progressFraction * 100f).roundToInt()
            val speedStr = String.format(Locale.US, "%.1fx দ্রুত", renderState.speedMultiplier)
            val elapsedSec = renderState.elapsedMs / 1000.0

            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.75f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("render_progress_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = renderState.phase,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = "পার্ট ${renderState.currentClipIndex + 1}/${renderState.totalClips}: ${renderState.currentClipName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Speed,
                                    contentDescription = null,
                                    tint = TurboAmber,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = speedStr,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TurboAmber,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Live preview frame thumbnail
                        Box(
                            modifier = Modifier
                                .width(116.dp)
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.background),
                            contentAlignment = Alignment.Center
                        ) {
                            val bmp = renderState.previewFrame
                            if (bmp != null && !bmp.isRecycled) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Live frame preview",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.MovieCreation,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "$pct%",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontFamily = MonoFontFamily,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${renderState.renderedFrames}/${renderState.totalFrames} ফ্রেম",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            LinearProgressIndicator(
                                progress = { renderState.progressFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = MaterialTheme.colorScheme.secondary,
                                trackColor = MaterialTheme.colorScheme.surface
                            )

                            Text(
                                text = "ব্যয়িত সময়: ${String.format(Locale.US, "%.1fs", elapsedSec)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.render_bg_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = onCancelRender,
                            modifier = Modifier.testTag("cancel_render_card_button")
                        ) {
                            Text(stringResource(R.string.action_cancel_render))
                        }
                    }
                }
            }
        }

        is RenderProgressState.Completed -> {
            val renderSec = renderState.totalRenderMs / 1000.0
            val speedStr = String.format(Locale.US, "%.1fx দ্রুত", renderState.speedMultiplier)
            val firstVideo = renderState.outputs.firstOrNull()

            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = StudioEmeraldContainer),
                border = BorderStroke(1.dp, StudioEmerald.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("render_completed_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = StudioEmerald
                            )
                            Text(
                                text = stringResource(R.string.render_complete_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(
                            onClick = onDismissBanner,
                            modifier = Modifier.testTag("dismiss_complete_banner_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.action_close)
                            )
                        }
                    }

                    Text(
                        text = "${formatDuration(renderState.totalVideoDurationSec)} ভিডিও তৈরি হয়েছে মাত্র ${String.format(Locale.US, "%.1fs", renderSec)}-এ ($speedStr) • Movies/HTML2MP4-এ অটো-সেভ সম্পন্ন",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f)
                    )

                    if (firstVideo != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = { onPlayExport(firstVideo) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = StudioEmerald,
                                    contentColor = MaterialTheme.colorScheme.background
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("play_completed_video_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.action_play_video))
                            }

                            OutlinedButton(
                                onClick = { onShareExport(firstVideo) },
                                border = BorderStroke(1.dp, StudioEmerald.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("share_completed_video_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.action_share_video))
                            }
                        }
                    }
                }
            }
        }

        is RenderProgressState.Error -> {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("render_error_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.render_error_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = renderState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                        )
                    }
                    IconButton(
                        onClick = onDismissBanner,
                        modifier = Modifier.testTag("dismiss_error_banner_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.action_close)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyQueueCard(
    onPickHtmlFiles: () -> Unit,
    onLoadMultiPartDemo: () -> Unit
) {
    OutlinedCard(
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = CircleShape,
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.VideoFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
            Text(
                text = stringResource(R.string.empty_queue_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.empty_queue_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Button(
                    onClick = onPickHtmlFiles,
                    modifier = Modifier.testTag("empty_add_html_button")
                ) {
                    Text(stringResource(R.string.action_add_html))
                }
                OutlinedButton(
                    onClick = onLoadMultiPartDemo,
                    modifier = Modifier.testTag("empty_demo_button")
                ) {
                    Text("ডেমো ট্রাই করুন")
                }
            }
        }
    }
}

@Composable
private fun ClipQueueCard(
    index: Int,
    totalCount: Int,
    clip: HtmlClipItem,
    isBusy: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
    onPreview: () -> Unit,
    onEditDuration: () -> Unit,
    onPickAudio: () -> Unit,
    onRemoveCustomAudio: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("clip_item_card_$index")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Sequence Order Badge (#1, #2...)
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "#${index + 1}",
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = MonoFontFamily,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = clip.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SmallMetaBadge(
                            text = if (clip.isWebGL) stringResource(R.string.label_engine_3d) else stringResource(R.string.label_engine_2d),
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        val audioLabel = when {
                            clip.customAudioName != null -> clip.customAudioName
                            clip.hasEmbeddedAudio -> stringResource(R.string.label_embedded_audio)
                            else -> stringResource(R.string.label_silent_clip)
                        }
                        SmallMetaBadge(
                            text = audioLabel,
                            containerColor = if (clip.hasAnyAudio) StudioEmeraldContainer else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (clip.hasAnyAudio) StudioEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Live Preview button (48dp touch target)
                FilledTonalIconButton(
                    onClick = onPreview,
                    modifier = Modifier.testTag("preview_clip_button_$index")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Visibility,
                        contentDescription = stringResource(R.string.action_preview),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Action Strip: Duration Edit, Audio Attach, Reorder Up/Down, Delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onEditDuration,
                        enabled = !isBusy,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("edit_duration_button_$index")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = formatDuration(clip.durationSec),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }

                    OutlinedButton(
                        onClick = if (clip.customAudioPath != null) onRemoveCustomAudio else onPickAudio,
                        enabled = !isBusy,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("clip_audio_button_$index")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Audiotrack,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (clip.customAudioPath != null) {
                                stringResource(R.string.action_remove_audio)
                            } else {
                                stringResource(R.string.action_attach_audio)
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (totalCount > 1) {
                        IconButton(
                            onClick = onMoveUp,
                            enabled = !isBusy && index > 0,
                            modifier = Modifier.testTag("move_up_clip_button_$index")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ArrowUpward,
                                contentDescription = stringResource(R.string.action_move_up),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onMoveDown,
                            enabled = !isBusy && index < totalCount - 1,
                            modifier = Modifier.testTag("move_down_clip_button_$index")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ArrowDownward,
                                contentDescription = stringResource(R.string.action_move_down),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onDelete,
                        enabled = !isBusy,
                        modifier = Modifier.testTag("delete_clip_button_$index")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = stringResource(R.string.action_delete_clip),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RenderProfilePanel(
    uiState: StudioUiState,
    isBusy: Boolean,
    onSelectStitchMode: (StitchMode) -> Unit,
    onSelectResolution: (RenderResolution) -> Unit,
    onSelectFps: (Int) -> Unit,
    onPickMasterAudio: () -> Unit,
    onClearMasterAudio: () -> Unit
) {
    val config = uiState.config
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Output Stitch Mode (Multi-file sequential merge vs separate)
            if (uiState.clips.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.section_output_mode),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = config.stitchMode == StitchMode.MERGE_SINGLE,
                            onClick = { onSelectStitchMode(StitchMode.MERGE_SINGLE) },
                            enabled = !isBusy,
                            label = {
                                Text(
                                    text = stringResource(R.string.mode_merge_single),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("stitch_mode_merge_chip")
                        )
                        FilterChip(
                            selected = config.stitchMode == StitchMode.SEPARATE_FILES,
                            onClick = { onSelectStitchMode(StitchMode.SEPARATE_FILES) },
                            enabled = !isBusy,
                            label = {
                                Text(
                                    text = stringResource(R.string.mode_separate_files),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("stitch_mode_separate_chip")
                        )
                    }
                }
            }

            // Quality & Speed Presets
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.section_render_profile),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RenderResolution.entries.forEach { res ->
                        FilterChip(
                            selected = config.resolution == res,
                            onClick = { onSelectResolution(res) },
                            enabled = !isBusy,
                            label = {
                                Text(
                                    text = res.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("resolution_chip_${res.id}")
                        )
                    }
                }
            }

            // FPS Selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.label_fps),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(24 to "24 FPS দ্রুত", 30 to "30 FPS স্মুথ", 60 to "60 FPS").forEach { (fps, label) ->
                        FilterChip(
                            selected = config.fps == fps,
                            onClick = { onSelectFps(fps) },
                            enabled = !isBusy,
                            label = {
                                Text(
                                    text = label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("fps_chip_$fps")
                        )
                    }
                }
            }

            // Optional Master Audio Track across entire output
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.label_master_audio),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = config.masterAudioName ?: stringResource(R.string.label_no_master_audio),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                if (config.masterAudioPath != null) {
                    OutlinedButton(
                        onClick = onClearMasterAudio,
                        enabled = !isBusy,
                        modifier = Modifier.testTag("clear_master_audio_button")
                    ) {
                        Text(stringResource(R.string.action_remove_audio))
                    }
                } else {
                    FilledTonalButton(
                        onClick = onPickMasterAudio,
                        enabled = !isBusy,
                        modifier = Modifier.testTag("pick_master_audio_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MusicNote,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_attach_audio))
                    }
                }
            }
        }
    }
}

@Composable
private fun StickyRenderActionBar(
    clipCount: Int,
    totalDurationSec: Double,
    stitchMode: StitchMode,
    resolution: RenderResolution,
    fps: Int,
    isBusy: Boolean,
    onStartRender: () -> Unit,
    onCancelRender: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${resolution.width}×${resolution.height} • ${fps}fps",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = "মোট ${formatDuration(totalDurationSec)} • অটো-সেভ গ্যালারি",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isBusy) {
                OutlinedButton(
                    onClick = onCancelRender,
                    modifier = Modifier.testTag("sticky_cancel_render_button")
                ) {
                    Text(stringResource(R.string.action_cancel_render))
                }
            } else {
                val ctaLabel = when {
                    clipCount > 1 && stitchMode == StitchMode.MERGE_SINGLE ->
                        stringResource(R.string.action_render_merged)
                    clipCount > 1 && stitchMode == StitchMode.SEPARATE_FILES ->
                        stringResource(R.string.action_render_separate)
                    else ->
                        stringResource(R.string.action_render_single)
                }
                Button(
                    onClick = onStartRender,
                    shape = MaterialTheme.shapes.medium,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                    modifier = Modifier.testTag("start_render_mp4_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.MovieCreation,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = ctaLabel,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun SmallMetaBadge(
    text: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun DurationEditDialog(
    clip: HtmlClipItem,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit
) {
    var input by remember(clip.id) {
        mutableStateOf(String.format(Locale.US, "%.1f", clip.durationSec))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_duration_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = clip.displayName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text(stringResource(R.string.dialog_duration_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("duration_seconds_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = input.trim().toDoubleOrNull()
                    if (parsed != null && parsed > 0.0) {
                        onSave(parsed)
                    }
                },
                modifier = Modifier.testTag("save_duration_button")
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_duration_button")
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

fun formatDuration(seconds: Double): String {
    val totalSec = seconds.roundToInt().coerceAtLeast(0)
    val mins = totalSec / 60
    val secs = totalSec % 60
    return if (mins > 0) {
        String.format(Locale.US, "%dm %02ds", mins, secs)
    } else {
        String.format(Locale.US, "%.1fs", seconds)
    }
}
