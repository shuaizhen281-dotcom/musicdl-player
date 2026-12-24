package com.soundtrack.music.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.Window
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.soundtrack.music.data.model.DownloadStatus
import com.soundtrack.music.data.model.LyricLine
import com.soundtrack.music.data.model.Track
import com.soundtrack.music.playback.PlaybackProgress
import com.soundtrack.music.playback.PlayerState
import com.soundtrack.music.ui.components.CoverArt
import com.soundtrack.music.ui.components.DownloadProgressRing
import com.soundtrack.music.ui.components.GoldPlayButton
import com.soundtrack.music.ui.components.QualityBadge
import com.soundtrack.music.ui.components.RoundIconButton
import com.soundtrack.music.ui.components.SoftPill
import com.soundtrack.music.ui.components.SourceTag
import com.soundtrack.music.ui.theme.Bg
import com.soundtrack.music.ui.theme.CoverGradient
import com.soundtrack.music.ui.theme.Cream
import com.soundtrack.music.ui.theme.Faint
import com.soundtrack.music.ui.theme.Gold
import com.soundtrack.music.ui.theme.GoldLight
import com.soundtrack.music.ui.theme.Muted
import com.soundtrack.music.ui.theme.OnGold
import com.soundtrack.music.ui.theme.Outline
import com.soundtrack.music.ui.theme.OutlineSoft
import com.soundtrack.music.ui.theme.Panel
import com.soundtrack.music.ui.theme.PanelElevated
import com.soundtrack.music.ui.theme.PanelHighest
import com.soundtrack.music.util.LyricParser
import com.soundtrack.music.util.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

private enum class StageTab { LYRICS, COVER, QUEUE }

/**
 * Full player. Layout: compact track header on top, a stage that takes all remaining height
 * (lyrics by default, cover, or queue), then the seek bar and transport controls. Position updates
 * flow only into the progress bar and lyric pane, never into this whole sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingSheet(
    vm: MainViewModel,
    onDismiss: () -> Unit,
) {
    val state by vm.playerState.collectAsStateWithLifecycle()
    val lyrics by vm.lyrics.collectAsStateWithLifecycle()
    val downloads by vm.downloadEntries.collectAsStateWithLifecycle()
    val current = state.current

    LaunchedEffect(current?.id) {
        current?.let { vm.loadLyrics(it) }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Bg,
        contentColor = Cream,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        tonalElevation = 0.dp,
        dragHandle = { BottomSheetDefaults.DragHandle(color = OutlineSoft, width = 36.dp, height = 4.dp) },
    ) {
        if (current == null) {
            Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                Text("还没有正在播放的歌曲", style = MaterialTheme.typography.bodyMedium, color = Muted)
            }
            return@ModalBottomSheet
        }
        var tab by remember(current.id) { mutableStateOf(StageTab.LYRICS) }
        val download = downloads.firstOrNull { it.track.id == current.id }
        val immersive by vm.immersivePlayer.collectAsStateWithLifecycle()
        ImmersiveStatusBar(enabled = immersive)

        Box(Modifier.fillMaxWidth().fillMaxHeight(if (immersive) 0.97f else 0.94f)) {
            // Blurred artwork glow behind everything (no-op blur below Android 12, still tinted).
            if (current.coverUrl.isNotBlank()) {
                AsyncImage(
                    model = current.coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().blur(56.dp).alpha(0.32f),
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Bg.copy(alpha = 0.52f), Bg.copy(alpha = 0.86f), Bg),
                        ),
                    ),
            )
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("正在播放", style = MaterialTheme.typography.labelMedium, color = Faint)
                    Spacer(Modifier.weight(1f))
                    if (state.queue.isNotEmpty()) {
                        Text(
                            text = "${(state.queueIndex + 1).coerceAtLeast(1)} / ${state.queue.size}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = Faint,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    // Toggles the system status bar for the player; persisted and mirrored in Settings.
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Panel.copy(alpha = 0.66f))
                            .border(1.dp, if (immersive) Gold.copy(alpha = 0.4f) else Outline.copy(alpha = 0.9f), CircleShape)
                            .clickable { vm.setImmersivePlayer(!immersive) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (immersive) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                            contentDescription = if (immersive) "显示状态栏" else "隐藏状态栏",
                            tint = if (immersive) GoldLight else Muted,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))

                TrackHeader(
                    track = current,
                    quality = state.resolvedQuality ?: current.qualityHint,
                    download = download,
                    onDownload = { vm.download(current) },
                )
                Spacer(Modifier.height(12.dp))

                StageTabs(
                    selected = tab,
                    queueCount = state.queue.size,
                    onSelect = { tab = it },
                )
                Spacer(Modifier.height(6.dp))

                Box(Modifier.fillMaxWidth().weight(1f)) {
                    when (tab) {
                        StageTab.LYRICS -> LyricsStage(
                            lyrics = lyrics,
                            trackId = current.id,
                            progress = vm.progress,
                            onSeek = { vm.playback.seekTo(it) },
                            onRetry = { vm.loadLyrics(current, force = true) },
                        )
                        StageTab.COVER -> CoverStage(
                            track = current,
                            onClick = { tab = StageTab.LYRICS },
                        )
                        StageTab.QUEUE -> QueueStage(
                            state = state,
                            onPick = { vm.playback.playQueueIndex(it) },
                            onRemove = { vm.playback.removeFromQueue(it) },
                        )
                    }
                }

                ProgressSection(
                    progressFlow = vm.progress,
                    current = current,
                    onSeek = { vm.playback.seekTo(it) },
                )
                TransportRow(
                    state = state,
                    onShuffle = { vm.playback.toggleShuffle() },
                    onPrevious = { vm.playback.previous() },
                    onToggle = { vm.playback.toggle() },
                    onNext = { vm.playback.next() },
                    onRepeat = { vm.playback.cycleRepeat() },
                )
                StatusLine(state)
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

// ---------------------------------------------------------------- header & tabs

@Composable
private fun TrackHeader(
    track: Track,
    quality: String?,
    download: com.soundtrack.music.data.model.DownloadEntry?,
    onDownload: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = track.songName,
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 21.sp, lineHeight = 27.sp),
                color = Cream,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SourceTag(track.source)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = buildString {
                        append(track.singers)
                        if (track.album.isNotBlank()) append(" · ").append(track.album)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (!quality.isNullOrBlank()) {
                    Spacer(Modifier.width(6.dp))
                    QualityBadge(quality)
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(PanelElevated.copy(alpha = 0.78f))
                .border(1.dp, Outline.copy(alpha = 0.9f), CircleShape)
                .clickable(onClick = onDownload),
            contentAlignment = Alignment.Center,
        ) {
            when {
                download == null -> Icon(
                    Icons.Rounded.Download,
                    contentDescription = "下载",
                    tint = GoldLight,
                    modifier = Modifier.size(21.dp),
                )
                download.status == DownloadStatus.DONE -> Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = "已下载",
                    tint = Gold,
                    modifier = Modifier.size(21.dp),
                )
                download.isActive -> DownloadProgressRing(
                    progress = download.progress,
                    size = 21.dp,
                    color = Gold,
                    trackColor = Outline,
                )
                else -> Icon(
                    Icons.Rounded.Download,
                    contentDescription = "重新下载",
                    tint = Muted,
                    modifier = Modifier.size(21.dp),
                )
            }
        }
    }
}

@Composable
private fun StageTabs(
    selected: StageTab,
    queueCount: Int,
    onSelect: (StageTab) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(Panel.copy(alpha = 0.72f))
            .border(1.dp, Outline.copy(alpha = 0.9f), RoundedCornerShape(15.dp))
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TabItem("歌词", selected == StageTab.LYRICS, Modifier.weight(1f)) { onSelect(StageTab.LYRICS) }
        TabItem("封面", selected == StageTab.COVER, Modifier.weight(1f)) { onSelect(StageTab.COVER) }
        TabItem(
            text = if (queueCount > 0) "队列 · $queueCount" else "队列",
            selected = selected == StageTab.QUEUE,
            modifier = Modifier.weight(1f),
        ) { onSelect(StageTab.QUEUE) }
    }
}

@Composable
private fun TabItem(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) PanelHighest else Color.Transparent)
            .then(if (selected) Modifier.border(1.dp, Gold.copy(alpha = 0.38f), RoundedCornerShape(12.dp)) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
            color = if (selected) GoldLight else Muted,
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------- cover stage

@Composable
private fun CoverStage(track: Track, onClick: () -> Unit) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        val side = minOf(maxWidth, maxHeight).coerceAtMost(360.dp)
        Box(
            modifier = Modifier
                .size(side)
                .aspectRatio(1f)
                .shadow(24.dp, RoundedCornerShape(28.dp), ambientColor = Color(0xFF0C3A30).copy(alpha = 0.16f), spotColor = Color(0xFF0C3A30).copy(alpha = 0.22f))
                .clip(RoundedCornerShape(28.dp))
                .background(CoverGradient)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (track.coverUrl.isNotBlank()) {
                AsyncImage(
                    model = track.coverUrl,
                    contentDescription = "专辑封面",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = Gold.copy(alpha = 0.55f),
                    modifier = Modifier.size(side * 0.3f),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- lyrics stage

@Composable
private fun LyricsStage(
    lyrics: LyricUiState,
    trackId: String,
    progress: StateFlow<PlaybackProgress>,
    onSeek: (Long) -> Unit,
    onRetry: () -> Unit,
) {
    val matches = lyrics.trackId == trackId
    val loading = !matches || lyrics.loading
    val lines = if (matches) lyrics.lines else emptyList()

    when {
        loading -> LyricsSkeleton()
        lines.isEmpty() -> LyricsEmpty(onRetry)
        else -> {
            val prog by progress.collectAsStateWithLifecycle()
            val positionMs = if (prog.trackId == trackId) prog.positionMs else 0L
            val hasTimed = remember(lines) { lines.any { it.timeMs >= 0 } }
            val currentIndex = remember(lines, positionMs) { LyricParser.currentIndex(lines, positionMs) }
            LyricsList(
                lines = lines,
                currentIndex = currentIndex,
                hasTimed = hasTimed,
                trackId = trackId,
                onSeek = onSeek,
            )
        }
    }
}

@Composable
private fun LyricsList(
    lines: List<LyricLine>,
    currentIndex: Int,
    hasTimed: Boolean,
    trackId: String,
    onSeek: (Long) -> Unit,
) {
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    var follow by remember(trackId) { mutableStateOf(true) }
    val dragging by listState.interactionSource.collectIsDraggedAsState()

    // Pause auto-follow while the user browses; resume 5 s after they let go.
    LaunchedEffect(dragging) {
        if (dragging) follow = false
    }
    LaunchedEffect(follow, dragging, currentIndex) {
        if (!follow && !dragging) {
            delay(5000)
            follow = true
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewportPx = constraints.maxHeight.toFloat()
        val edgeSpace = with(density) { (viewportPx * 0.38f).toDp() }

        LaunchedEffect(currentIndex, follow, hasTimed, lines) {
            if (follow && hasTimed && currentIndex >= 0) {
                val target = currentIndex + 1 // +1 for the top spacer item
                val visible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == target }
                val itemHeight = visible?.size?.toFloat() ?: with(density) { 62.dp.toPx() }
                // Negative offset places the item below the viewport top, i.e. vertically centred.
                val offset = -((viewportPx - itemHeight) / 2f).toInt()
                listState.animateScrollToItem(target, offset)
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item(key = "top-space") { Spacer(Modifier.height(edgeSpace)) }
            itemsIndexed(lines, key = { index, _ -> "lyric-$index" }) { index, line ->
                LyricLineRow(
                    line = line,
                    isActive = hasTimed && index == currentIndex,
                    isPast = hasTimed && index < currentIndex,
                    onClick = {
                        follow = true
                        if (line.timeMs >= 0) onSeek(line.timeMs)
                    },
                )
            }
            item(key = "bottom-space") { Spacer(Modifier.height(edgeSpace)) }
        }

        // Fades so lines dissolve into the header and the seek bar instead of hard-clipping.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(30.dp)
                .background(Brush.verticalGradient(listOf(Bg.copy(alpha = 0.94f), Color.Transparent))),
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(40.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Bg.copy(alpha = 0.96f)))),
        )

        if (!follow && hasTimed) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(PanelHighest.copy(alpha = 0.95f))
                    .border(1.dp, Gold.copy(alpha = 0.42f), RoundedCornerShape(18.dp))
                    .clickable { follow = true }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = Gold, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
                Text("回到当前", style = MaterialTheme.typography.labelMedium, color = GoldLight)
            }
        }
    }
}

@Composable
private fun LyricLineRow(
    line: LyricLine,
    isActive: Boolean,
    isPast: Boolean,
    onClick: () -> Unit,
) {
    val color by animateColorAsState(
        targetValue = when {
            isActive -> GoldLight
            isPast -> Muted.copy(alpha = 0.36f)
            else -> Muted.copy(alpha = 0.80f)
        },
        animationSpec = tween(durationMillis = 300),
        label = "lyricColor",
    )
    val primary = remember(line.text) { line.text.substringBefore('\n') }
    val secondary = remember(line.text) { line.text.substringAfter('\n', "").takeIf { it.isNotBlank() } }

    val text = remember(primary, secondary, isActive, color) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = color)) { append(primary) }
            if (secondary != null) {
                append("\n")
                withStyle(
                    SpanStyle(
                        color = color.copy(alpha = color.alpha * 0.78f),
                        fontSize = if (isActive) 14.5.sp else 13.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.2.sp,
                    ),
                ) { append(secondary) }
            }
        }
    }
    val style = if (isActive) {
        MaterialTheme.typography.titleLarge.copy(
            fontSize = 19.5.sp,
            lineHeight = 29.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.1.sp,
            shadow = Shadow(
                color = Gold.copy(alpha = 0.28f),
                offset = Offset.Zero,
                blurRadius = 12f,
            ),
        )
    } else {
        MaterialTheme.typography.bodyLarge.copy(
            fontSize = 15.5.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Normal,
        )
    }
    val interaction = remember { MutableInteractionSource() }
    Text(
        text = text,
        style = style,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = line.timeMs >= 0,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = if (isActive) 10.dp else 8.dp),
    )
}

@Composable
private fun LyricsSkeleton() {
    val transition = rememberInfiniteTransition(label = "lyricsSkeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.22f,
        targetValue = 0.6f,
        animationSpec = infiniteRepeatable(animation = tween(820), repeatMode = RepeatMode.Reverse),
        label = "lyricsSkeletonAlpha",
    )
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val widths = listOf(0.50f, 0.72f, 0.62f, 0.84f, 0.56f, 0.68f)
        widths.forEachIndexed { index, fraction ->
            val active = index == 2
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(if (active) 18.dp else 13.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Muted.copy(alpha = alpha * 0.55f)),
            )
            Spacer(Modifier.height(if (active) 22.dp else 16.dp))
        }
    }
}

@Composable
private fun LyricsEmpty(onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(PanelElevated.copy(alpha = 0.85f))
                .border(1.dp, OutlineSoft, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Lyrics, contentDescription = null, tint = Faint, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text("暂无歌词", style = MaterialTheme.typography.titleMedium, color = Muted)
        Spacer(Modifier.height(5.dp))
        Text("这个音源暂时没有提供歌词", style = MaterialTheme.typography.labelSmall, color = Faint)
        Spacer(Modifier.height(16.dp))
        SoftPill(
            text = "重新加载",
            onClick = onRetry,
            selected = true,
            leading = { Icon(Icons.Rounded.Refresh, contentDescription = null, tint = GoldLight, modifier = Modifier.size(15.dp)) },
        )
    }
}

// ---------------------------------------------------------------- queue stage

@Composable
private fun QueueStage(
    state: PlayerState,
    onPick: (Int) -> Unit,
    onRemove: (Int) -> Unit,
) {
    if (state.queue.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("播放队列是空的", style = MaterialTheme.typography.bodyMedium, color = Muted)
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(state.queue, key = { _, t -> t.id }) { index, track ->
            val current = index == state.queueIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (current) Gold.copy(alpha = 0.09f) else Color.Transparent)
                    .clickable { onPick(index) }
                    .padding(start = 8.dp, end = 2.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (current) {
                    Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = "正在播放", tint = Gold, modifier = Modifier.size(17.dp))
                    }
                } else {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = Faint,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(24.dp),
                    )
                }
                Spacer(Modifier.width(6.dp))
                CoverArt(url = track.coverUrl, size = 42.dp, corner = 11.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = track.songName,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (current) GoldLight else Cream,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${track.singers} · ${track.source.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!current) {
                    IconButton(onClick = { onRemove(index) }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "移出队列", tint = Faint, modifier = Modifier.size(18.dp))
                    }
                } else {
                    Spacer(Modifier.width(40.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- progress, transport, status

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProgressSection(
    progressFlow: StateFlow<PlaybackProgress>,
    current: Track,
    onSeek: (Long) -> Unit,
) {
    val prog by progressFlow.collectAsStateWithLifecycle()
    val mine = prog.trackId == current.id
    val durationMs = ((if (mine) prog.durationMs else 0L).takeIf { it > 0 } ?: (current.durationSec * 1000L)).coerceAtLeast(0L)
    val positionMs = if (mine) prog.positionMs else 0L
    var dragValue by remember(current.id) { mutableStateOf<Float?>(null) }
    val range = durationMs.coerceAtLeast(1L).toFloat()
    val sliderValue = (dragValue ?: positionMs.toFloat()).coerceIn(0f, range)
    val shownPosition = dragValue?.toLong() ?: positionMs

    Slider(
        value = sliderValue,
        onValueChange = { dragValue = it },
        onValueChangeFinished = {
            dragValue?.let { onSeek(it.toLong()) }
            dragValue = null
        },
        valueRange = 0f..range,
        enabled = durationMs > 0,
        colors = SliderDefaults.colors(
            thumbColor = GoldLight,
            activeTrackColor = Gold,
            inactiveTrackColor = OutlineSoft,
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent,
        ),
        thumb = {
            Box(
                Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(GoldLight)
                    .border(2.5.dp, Color.White, CircleShape),
            )
        },
        modifier = Modifier.fillMaxWidth(),
    )
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Text(
            text = if (shownPosition <= 0L) "0:00" else formatDuration(shownPosition),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = Muted,
            modifier = Modifier.width(52.dp),
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = if (durationMs > 0) formatDuration(durationMs) else "--:--",
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = Faint,
            textAlign = TextAlign.End,
            modifier = Modifier.width(52.dp),
        )
    }
}

@Composable
private fun TransportRow(
    state: PlayerState,
    onShuffle: () -> Unit,
    onPrevious: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onRepeat: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        RoundIconButton(
            icon = Icons.Rounded.Shuffle,
            contentDescription = "随机播放",
            onClick = onShuffle,
            active = state.shuffle,
            tint = Muted,
            iconSize = 22.dp,
        )
        RoundIconButton(
            icon = Icons.Rounded.SkipPrevious,
            contentDescription = "上一首",
            onClick = onPrevious,
            tint = Cream,
            iconSize = 32.dp,
        )
        GoldPlayButton(
            playing = state.isPlaying,
            loading = state.isResolving || state.isBuffering,
            size = 66.dp,
            onClick = onToggle,
        )
        RoundIconButton(
            icon = Icons.Rounded.SkipNext,
            contentDescription = "下一首",
            onClick = onNext,
            tint = Cream,
            iconSize = 32.dp,
        )
        RoundIconButton(
            icon = if (state.repeatMode == 2) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
            contentDescription = "循环模式",
            onClick = onRepeat,
            active = state.repeatMode > 0,
            tint = Muted,
            iconSize = 22.dp,
        )
    }
}

/**
 * Hides / restores the system status bar on the window that actually hosts the player.
 * ModalBottomSheet lives in its own dialog window, so that window (found through
 * [DialogWindowProvider]) is the one controlling the status bar while the sheet is open.
 */
@Composable
private fun ImmersiveStatusBar(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(enabled, view) {
        val window = findHostWindow(view)
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        if (controller != null) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            runCatching {
                if (enabled) {
                    controller.hide(WindowInsetsCompat.Type.statusBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.statusBars())
                }
            }
        }
        onDispose {
            // Leaving the player always brings the status bar back.
            runCatching { controller?.show(WindowInsetsCompat.Type.statusBars()) }
        }
    }
}

private fun findHostWindow(view: View): Window? {
    var node: Any? = view
    while (node is View) {
        if (node is DialogWindowProvider) return node.window
        node = node.parent
    }
    var context: Context? = view.context
    while (context is ContextWrapper) {
        if (context is Activity) return context.window
        context = context.baseContext
    }
    return null
}

@Composable
private fun StatusLine(state: PlayerState) {
    val ext = state.resolvedExt?.uppercase(Locale.US).orEmpty()
    val text = when {
        state.isResolving -> "正在解析播放地址…"
        state.error != null -> state.error.orEmpty()
        state.isBuffering -> "正在缓冲…"
        state.isLocal -> "正在播放已下载文件"
        state.resolvedQuality == "SQ" -> "无损音质 · ${ext.ifEmpty { "FLAC" }}"
        state.resolvedQuality == "HQ" -> "高品音质 · ${ext.ifEmpty { "MP3" }}"
        else -> ""
    }
    Text(
        text = text.ifEmpty { " " },
        style = MaterialTheme.typography.labelSmall,
        color = if (state.error != null) MaterialTheme.colorScheme.error else Faint,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 2.dp),
    )
}
