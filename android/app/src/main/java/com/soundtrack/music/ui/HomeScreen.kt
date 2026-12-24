package com.soundtrack.music.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundtrack.music.data.model.DownloadEntry
import com.soundtrack.music.data.model.DownloadStatus
import com.soundtrack.music.data.model.SourceId
import com.soundtrack.music.data.model.Track
import com.soundtrack.music.ui.components.BrandMark
import com.soundtrack.music.ui.components.CoverArt
import com.soundtrack.music.ui.components.DownloadProgressRing
import com.soundtrack.music.ui.components.QualityBadge
import com.soundtrack.music.ui.components.SoftPill
import com.soundtrack.music.ui.components.SourceTag
import com.soundtrack.music.ui.components.sourceTint
import com.soundtrack.music.ui.theme.Bg
import com.soundtrack.music.ui.theme.BgWarm
import com.soundtrack.music.ui.theme.Coral
import com.soundtrack.music.ui.theme.Cream
import com.soundtrack.music.ui.theme.ErrorWarm
import com.soundtrack.music.ui.theme.Faint
import com.soundtrack.music.ui.theme.Gold
import com.soundtrack.music.ui.theme.GoldGradient
import com.soundtrack.music.ui.theme.GoldLight
import com.soundtrack.music.ui.theme.Muted
import com.soundtrack.music.ui.theme.OnGold
import com.soundtrack.music.ui.theme.Outline
import com.soundtrack.music.ui.theme.OutlineSoft
import com.soundtrack.music.ui.theme.Panel
import com.soundtrack.music.ui.theme.PanelElevated
import com.soundtrack.music.ui.theme.PanelHighest
import com.soundtrack.music.util.formatDurationSec

@Composable
fun HomeScreen(
    vm: MainViewModel,
    onOpenSheet: (AppSheet) -> Unit,
    modifier: Modifier = Modifier,
) {
    val search by vm.search.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val enabled by vm.enabledSources.collectAsStateWithLifecycle()
    val recent by vm.recentSearches.collectAsStateWithLifecycle()
    val player by vm.playerState.collectAsStateWithLifecycle()
    val downloadList by vm.downloadEntries.collectAsStateWithLifecycle()
    val trackList = search.allTracks
    val downloadMap = remember(downloadList) { downloadList.associateBy { it.track.id } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BgWarm, Bg, Bg))),
    ) {
        // Warm ambient light behind the header — the only decoration on this screen.
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 70.dp, y = (-90).dp)
                .size(320.dp)
                .background(Brush.radialGradient(listOf(Gold.copy(alpha = 0.13f), Color.Transparent))),
        )
        Box(
            Modifier
                .align(Alignment.TopStart)
                .offset(x = (-110).dp, y = 180.dp)
                .size(280.dp)
                .background(Brush.radialGradient(listOf(Coral.copy(alpha = 0.06f), Color.Transparent))),
        )

        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            HomeHeader(
                downloadActive = downloadList.count { it.isActive },
                onOpenHistory = { onOpenSheet(AppSheet.HISTORY) },
                onOpenDownloads = { onOpenSheet(AppSheet.DOWNLOADS) },
                onOpenSettings = { onOpenSheet(AppSheet.SETTINGS) },
            )
            SearchField(
                query = query,
                onQueryChange = vm::updateQuery,
                onSubmit = { vm.submitSearch() },
            )
            Spacer(Modifier.height(10.dp))
            SourceChipsRow(
                enabled = enabled,
                search = search,
                onToggle = vm::toggleSource,
            )

            if (!search.searched) {
                IdleContent(
                    recent = recent,
                    modifier = Modifier.weight(1f),
                    onSearch = { vm.submitSearch(it) },
                    onRemoveRecent = vm::removeRecent,
                )
            } else {
                if (trackList.isNotEmpty()) {
                    ResultsHeader(
                        count = trackList.size,
                        keyword = search.activeKeyword,
                        running = search.running,
                        onPlayAll = vm::playAll,
                    )
                }
                when {
                    trackList.isEmpty() && search.running -> SkeletonList(Modifier.weight(1f))
                    trackList.isEmpty() -> NoResultsContent(
                        keyword = search.activeKeyword,
                        sources = search.sources,
                        recent = recent,
                        modifier = Modifier.weight(1f),
                        onSearch = { vm.submitSearch(it) },
                    )
                    else -> LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 132.dp),
                    ) {
                        itemsIndexed(trackList, key = { _, t -> t.id }) { _, track ->
                            TrackRow(
                                track = track,
                                isCurrent = player.current?.id == track.id,
                                isPlaying = player.current?.id == track.id && player.isPlaying,
                                download = downloadMap[track.id],
                                onPlay = { vm.play(track) },
                                onDownload = {
                                    val d = downloadMap[track.id]
                                    if (d != null && (d.isActive || d.status == DownloadStatus.DONE)) {
                                        onOpenSheet(AppSheet.DOWNLOADS)
                                    } else {
                                        vm.download(track)
                                    }
                                },
                                onPlayNext = { vm.playback.addNext(track) },
                                onAddToQueue = { vm.playback.addToQueue(track) },
                            )
                        }
                        if (search.running) {
                            item(key = "searching-footer") {
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 18.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        color = Gold,
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("其余音源搜索中…", style = MaterialTheme.typography.labelMedium, color = Muted)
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
private fun HomeHeader(
    downloadActive: Int,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BrandMark()
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("声轨", style = MaterialTheme.typography.titleLarge, color = Cream)
            Text(
                "SOUNDTRACK",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 2.4.sp, fontSize = 9.sp),
                color = Faint,
            )
        }
        IconButton(onClick = onOpenHistory) {
            Icon(Icons.Rounded.History, contentDescription = "最近播放", tint = Muted)
        }
        Box(contentAlignment = Alignment.TopEnd) {
            IconButton(onClick = onOpenDownloads) {
                Icon(Icons.Rounded.Download, contentDescription = "下载", tint = Muted)
            }
            if (downloadActive > 0) {
                Box(
                    modifier = Modifier
                        .padding(top = 9.dp, end = 8.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Gold),
                )
            }
        }
        IconButton(onClick = onOpenSettings) {
            Icon(Icons.Rounded.Settings, contentDescription = "设置", tint = Muted)
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Cream),
        cursorBrush = SolidColor(Gold),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {
            focusManager.clearFocus()
            onSubmit()
        }),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .onFocusChanged { focused = it.isFocused },
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Panel)
                    .border(
                        width = 1.dp,
                        color = if (focused) Gold.copy(alpha = 0.55f) else OutlineSoft.copy(alpha = 0.75f),
                        shape = RoundedCornerShape(26.dp),
                    )
                    .padding(start = 16.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    tint = if (focused) Gold else Muted,
                    modifier = Modifier.size(21.dp),
                )
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            "搜歌曲、艺人、专辑",
                            style = MaterialTheme.typography.bodyLarge,
                            color = Faint,
                        )
                    }
                    inner()
                }
                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = { onQueryChange("") },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "清空", tint = Muted, modifier = Modifier.size(18.dp))
                    }
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (query.isBlank()) SolidColor(PanelHighest) else GoldGradient)
                        .clickable(enabled = query.isNotBlank()) {
                            focusManager.clearFocus()
                            onSubmit()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = "搜索",
                        tint = if (query.isBlank()) Faint else OnGold,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        },
    )
}

@Composable
private fun SourceChipsRow(
    enabled: Set<SourceId>,
    search: SearchUiState,
    onToggle: (SourceId) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (source in SourceId.entries) {
            val active = source in enabled
            val state = search.sources[source]
            val loading = active && state?.loading == true
            val failed = active && state?.error != null
            val done = active && state?.done == true
            val tint = sourceTint(source)
            Box(
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable { onToggle(source) },
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (active) tint.copy(alpha = 0.11f) else Panel)
                        .border(
                            1.dp,
                            if (active) tint.copy(alpha = 0.5f) else OutlineSoft.copy(alpha = 0.7f),
                            RoundedCornerShape(18.dp),
                        )
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    when {
                        !active -> Icon(
                            Icons.Rounded.Add,
                            contentDescription = null,
                            tint = Faint,
                            modifier = Modifier.size(13.dp),
                        )
                        loading -> CircularProgressIndicator(
                            modifier = Modifier.size(11.dp),
                            color = tint,
                            strokeWidth = 1.6.dp,
                        )
                        failed -> Box(
                            Modifier.size(6.dp).clip(CircleShape).background(ErrorWarm),
                        )
                        else -> Box(
                            Modifier.size(6.dp).clip(CircleShape).background(if (done) tint else Faint),
                        )
                    }
                    Text(
                        text = if (active) source.label else "+ ${source.label}",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (active) Cream else Muted,
                    )
                    if (active && done) {
                        Text(
                            text = if (failed) "×" else state?.count?.toString().orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (failed) ErrorWarm else Muted,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IdleContent(
    recent: List<String>,
    onSearch: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(56.dp))
        Box(
            modifier = Modifier
                .size(108.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(Gold.copy(alpha = 0.18f), PanelElevated)))
                .border(1.dp, Gold.copy(alpha = 0.22f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(PanelHighest)
                    .border(1.dp, OutlineSoft, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = Gold,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
        Spacer(Modifier.height(22.dp))
        Text("搜一首歌", style = MaterialTheme.typography.headlineSmall, color = Cream)
        Spacer(Modifier.height(6.dp))
        Text(
            "四个音源同时找，点一下就能听",
            style = MaterialTheme.typography.bodyMedium,
            color = Muted,
        )
        if (recent.isNotEmpty()) {
            Spacer(Modifier.height(30.dp))
            Text(
                "最近搜索",
                style = MaterialTheme.typography.labelMedium,
                color = Faint,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                recent.forEach { kw ->
                    SoftPill(
                        text = kw,
                        onClick = { onSearch(kw) },
                        onLongClick = { onRemoveRecent(kw) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "长按可移除记录",
                style = MaterialTheme.typography.labelSmall,
                color = Faint,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun ResultsHeader(
    count: Int,
    keyword: String,
    running: Boolean,
    onPlayAll: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = if (running) "正在搜索 · 已找到 $count 首" else "搜索结果 · $count 首",
                style = MaterialTheme.typography.labelMedium,
                color = Faint,
            )
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .clickable(onClick = onPlayAll)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Gold, modifier = Modifier.size(18.dp))
            Text("播放全部", style = MaterialTheme.typography.labelLarge, color = GoldLight)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    download: DownloadEntry?,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(18.dp))
            .then(
                if (isCurrent) Modifier.background(Gold.copy(alpha = 0.065f)) else Modifier,
            )
            .combinedClickable(onClick = onPlay, onLongClick = { menuOpen = true }),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                CoverArt(url = track.coverUrl, size = 52.dp, corner = 14.dp)
                if (isCurrent && isPlaying) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(3.dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(Bg.copy(alpha = 0.85f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.GraphicEq,
                            contentDescription = "正在播放",
                            tint = Gold,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = track.songName,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isCurrent) GoldLight else Cream,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (track.qualityHint != null) {
                        Spacer(Modifier.width(6.dp))
                        QualityBadge(track.qualityHint)
                    }
                }
                Spacer(Modifier.height(4.dp))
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
                        modifier = Modifier.weight(1f),
                    )
                    if (track.durationSec > 0) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = formatDurationSec(track.durationSec),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = Faint,
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDownload),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    download == null -> Icon(
                        Icons.Rounded.Download,
                        contentDescription = "下载",
                        tint = Muted,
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
                        size = 22.dp,
                        color = Gold,
                        trackColor = Outline,
                    )
                    else -> Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = "重新下载",
                        tint = Muted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            modifier = Modifier.background(PanelElevated),
            shape = RoundedCornerShape(16.dp),
            containerColor = PanelElevated,
        ) {
            DropdownMenuItem(
                text = { Text("下一首播放", color = Cream) },
                onClick = {
                    menuOpen = false
                    onPlayNext()
                },
                leadingIcon = { Icon(Icons.Rounded.PlayArrow, null, tint = Gold) },
            )
            DropdownMenuItem(
                text = { Text("加入播放队列", color = Cream) },
                onClick = {
                    menuOpen = false
                    onAddToQueue()
                },
                leadingIcon = { Icon(Icons.Rounded.GraphicEq, null, tint = Gold) },
            )
            DropdownMenuItem(
                text = { Text(if (download?.status == DownloadStatus.DONE) "查看下载" else "下载到手机", color = Cream) },
                onClick = {
                    menuOpen = false
                    onDownload()
                },
                leadingIcon = { Icon(Icons.Rounded.Download, null, tint = Gold) },
            )
        }
    }
}

@Composable
private fun SkeletonList(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(animation = tween(750), repeatMode = RepeatMode.Reverse),
        label = "skeletonAlpha",
    )
    Column(modifier.fillMaxWidth().padding(top = 16.dp)) {
        repeat(6) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(OutlineSoft.copy(alpha = alpha * 0.85f)),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.62f)
                            .height(13.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(OutlineSoft.copy(alpha = alpha * 0.85f)),
                    )
                    Spacer(Modifier.height(9.dp))
                    Box(
                        Modifier
                            .fillMaxWidth(0.42f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(OutlineSoft.copy(alpha = alpha * 0.65f)),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoResultsContent(
    keyword: String,
    sources: Map<SourceId, SourceUiState>,
    recent: List<String>,
    onSearch: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val errors = sources.filter { it.value.error != null }.map { "${it.key.label}：${it.value.error}" }
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(48.dp))
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(PanelElevated)
                .border(1.dp, OutlineSoft, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = Faint, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text("没有找到「$keyword」", style = MaterialTheme.typography.titleLarge, color = Cream)
        Spacer(Modifier.height(6.dp))
        Text(
            "换个关键词，或点上方音源开启更多来源",
            style = MaterialTheme.typography.bodyMedium,
            color = Muted,
        )
        if (errors.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                errors.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = Faint,
            )
        }
        if (recent.isNotEmpty()) {
            Spacer(Modifier.height(26.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                recent.take(6).forEach { kw ->
                    SoftPill(text = kw, onClick = { onSearch(kw) })
                }
            }
        }
    }
}
