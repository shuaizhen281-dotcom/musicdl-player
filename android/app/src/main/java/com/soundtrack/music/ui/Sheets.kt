package com.soundtrack.music.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundtrack.music.BuildConfig
import com.soundtrack.music.CrashLogger
import com.soundtrack.music.data.model.DownloadEntry
import com.soundtrack.music.data.model.DownloadStatus
import com.soundtrack.music.data.model.HistoryEntry
import com.soundtrack.music.data.model.SourceId
import com.soundtrack.music.data.model.Track
import com.soundtrack.music.playback.PlayerState
import com.soundtrack.music.ui.components.CoverArt
import com.soundtrack.music.ui.components.QualityBadge
import com.soundtrack.music.ui.components.RoundIconButton
import com.soundtrack.music.ui.components.SoftPill
import com.soundtrack.music.ui.components.SourceTag
import com.soundtrack.music.ui.components.sourceTint
import com.soundtrack.music.ui.theme.Cream
import com.soundtrack.music.ui.theme.ErrorWarm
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
import com.soundtrack.music.util.formatBytes
import com.soundtrack.music.util.formatDurationSec
import com.soundtrack.music.util.formatRelativeTime
import com.soundtrack.music.util.formatSpeed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetScaffold(
    onDismiss: () -> Unit,
    heightFraction: Float,
    content: @Composable () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Panel,
        contentColor = Cream,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        tonalElevation = 0.dp,
        dragHandle = { BottomSheetDefaults.DragHandle(color = OutlineSoft, width = 36.dp, height = 4.dp) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(heightFraction)
                .padding(horizontal = 16.dp),
        ) { content() }
    }
}

@Composable
private fun SheetHeader(
    title: String,
    subtitle: String,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = Cream)
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Faint)
            }
        }
        if (trailing != null) trailing()
    }
}

@Composable
private fun EmptyHint(title: String, subtitle: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Muted)
            Spacer(Modifier.height(6.dp))
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Faint, textAlign = TextAlign.Center)
        }
    }
}

// ---------------------------------------------------------------- Queue

@Composable
fun QueueSheet(vm: MainViewModel, onDismiss: () -> Unit) {
    val state by vm.playerState.collectAsStateWithLifecycle()
    SheetScaffold(onDismiss = onDismiss, heightFraction = 0.78f) {
        SheetHeader(
            title = "播放队列",
            subtitle = if (state.queue.isEmpty()) "队列是空的" else "${state.queue.size} 首 · 点歌名直接切歌",
            trailing = {
                if (state.queue.isNotEmpty()) {
                    TextButton(onClick = { vm.playback.playQueue() }) {
                        Text("从头播放", style = MaterialTheme.typography.labelLarge, color = GoldLight)
                    }
                }
            },
        )
        if (state.queue.isEmpty()) {
            EmptyHint("队列里还没有歌", "在搜索结果里点一首歌，或长按加入队列")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                itemsIndexed(state.queue, key = { _, t -> t.id }) { index, track ->
                    val current = index == state.queueIndex
                    val isNext = index == state.queueIndex + 1
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (current) Gold.copy(alpha = 0.08f) else Color.Transparent)
                            .clickable {
                                if (current) {
                                    onDismiss()
                                } else {
                                    vm.playback.playQueueIndex(index)
                                    onDismiss()
                                }
                            }
                            .padding(start = 8.dp, end = 2.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (current) {
                            Box(Modifier.width(22.dp), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.GraphicEq, contentDescription = "正在播放", tint = Gold, modifier = Modifier.size(17.dp))
                            }
                        } else {
                            Text(
                                text = "${index + 1}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = Faint,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(22.dp),
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        CoverArt(url = track.coverUrl, size = 44.dp, corner = 11.dp)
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
                            if (!isNext) {
                                IconButton(
                                    onClick = { vm.playback.addNext(track) },
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "下一首播放", tint = Muted, modifier = Modifier.size(20.dp))
                                }
                            } else {
                                Text("下一首", style = MaterialTheme.typography.labelSmall, color = Gold.copy(alpha = 0.8f), modifier = Modifier.padding(horizontal = 6.dp))
                            }
                            IconButton(
                                onClick = { vm.playback.removeFromQueue(index) },
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "移出队列", tint = Faint, modifier = Modifier.size(18.dp))
                            }
                        } else {
                            Spacer(Modifier.width(46.dp))
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- History

@Composable
fun HistorySheet(vm: MainViewModel, onDismiss: () -> Unit) {
    val history by vm.history.collectAsStateWithLifecycle()
    SheetScaffold(onDismiss = onDismiss, heightFraction = 0.78f) {
        SheetHeader(
            title = "最近播放",
            subtitle = if (history.isEmpty()) "还没有播放记录" else "${history.size} 条 · 长按列表里的歌也可删除",
            trailing = {
                if (history.isNotEmpty()) {
                    TextButton(onClick = { vm.clearHistory() }) {
                        Text("清空", style = MaterialTheme.typography.labelLarge, color = Muted)
                    }
                }
            },
        )
        if (history.isEmpty()) {
            EmptyHint("还没有播放记录", "点一首歌，或在搜索页播放全部")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                itemsIndexed(history, key = { _, e -> e.track.id }) { _, entry ->
                    HistoryRow(
                        entry = entry,
                        onPlay = {
                            vm.playFromHistory(entry)
                            onDismiss()
                        },
                        onDelete = { vm.removeHistory(entry.track.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(
    entry: HistoryEntry,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
) {
    val track = entry.track
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onPlay)
            .padding(start = 6.dp, end = 2.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(url = track.coverUrl, size = 46.dp, corner = 12.dp)
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = track.songName,
                    style = MaterialTheme.typography.titleMedium,
                    color = Cream,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (track.qualityHint != null) {
                    Spacer(Modifier.width(6.dp))
                    QualityBadge(track.qualityHint)
                }
            }
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SourceTag(track.source)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "${track.singers} · ${formatRelativeTime(entry.playedAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(44.dp)) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除记录", tint = Faint, modifier = Modifier.size(19.dp))
        }
    }
}

// ---------------------------------------------------------------- Downloads

@Composable
fun DownloadsSheet(vm: MainViewModel, onDismiss: () -> Unit) {
    val entries by vm.downloadEntries.collectAsStateWithLifecycle()
    val active = entries.count { it.isActive }
    SheetScaffold(onDismiss = onDismiss, heightFraction = 0.82f) {
        SheetHeader(
            title = "下载",
            subtitle = if (active > 0) "$active 个进行中 · 保存到 音乐/声轨" else "保存到 音乐/声轨",
        )
        if (entries.isEmpty()) {
            EmptyHint("还没有下载任务", "在搜索结果或播放页点 ↓，就能存到手机里离线听")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(entries, key = { it.track.id }) { entry ->
                    DownloadCard(
                        entry = entry,
                        onCancel = { vm.cancelDownload(entry.track.id) },
                        onRetry = { vm.retryDownload(entry.track.id) },
                        onRemove = { vm.removeDownload(entry.track.id) },
                        onPlay = {
                            vm.playDownloaded(entry)
                            onDismiss()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadCard(
    entry: DownloadEntry,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    onPlay: () -> Unit,
) {
    val track = entry.track
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(PanelElevated)
            .border(1.dp, Outline.copy(alpha = 0.8f), RoundedCornerShape(18.dp))
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoverArt(url = track.coverUrl, size = 46.dp, corner = 12.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = track.songName,
                    style = MaterialTheme.typography.titleMedium,
                    color = Cream,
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
            when (entry.status) {
                DownloadStatus.QUEUED, DownloadStatus.RUNNING -> RoundIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "取消下载",
                    onClick = onCancel,
                    tint = Muted,
                    iconSize = 19.dp,
                    modifier = Modifier.size(44.dp),
                )
                else -> RoundIconButton(
                    icon = Icons.Rounded.DeleteOutline,
                    contentDescription = "移除记录",
                    onClick = onRemove,
                    tint = Faint,
                    iconSize = 19.dp,
                    modifier = Modifier.size(44.dp),
                )
            }
        }
        when (entry.status) {
            DownloadStatus.QUEUED, DownloadStatus.RUNNING -> {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { entry.progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = Gold,
                    trackColor = OutlineSoft,
                )
                Spacer(Modifier.height(7.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = when {
                            entry.status == DownloadStatus.QUEUED -> "排队中…"
                            entry.total > 0 -> "${formatBytes(entry.downloaded)} / ${formatBytes(entry.total)} · ${(entry.progress * 100).toInt()}%"
                            else -> "${formatBytes(entry.downloaded)} · ${(entry.progress * 100).toInt()}%"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = Muted,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = formatSpeed(entry.speed),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = Gold,
                    )
                }
            }
            DownloadStatus.DONE -> {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "已保存 · ${entry.savedPath.ifBlank { entry.fileName }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Muted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${entry.ext.uppercase().ifBlank { "AUDIO" }} · ${formatBytes(entry.downloaded)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = Faint,
                        )
                    }
                    TextButton(
                        onClick = onPlay,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Gold, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("播放", style = MaterialTheme.typography.labelLarge, color = GoldLight)
                    }
                }
            }
            DownloadStatus.FAILED, DownloadStatus.CANCELED -> {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = entry.error ?: "下载失败",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (entry.status == DownloadStatus.FAILED) ErrorWarm else Muted,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = onRetry,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text("重试", style = MaterialTheme.typography.labelLarge, color = GoldLight)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Settings

@Composable
fun SettingsSheet(vm: MainViewModel, onDismiss: () -> Unit) {
    val enabled by vm.enabledSources.collectAsStateWithLifecycle()
    val lossless by vm.preferLossless.collectAsStateWithLifecycle()
    val recent by vm.recentSearches.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val immersive by vm.immersivePlayer.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var crash by remember { mutableStateOf(CrashLogger.lastCrash(context)) }
    var copied by remember { mutableStateOf(false) }
    SheetScaffold(onDismiss = onDismiss, heightFraction = 0.88f) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 2.dp),
        ) {
            SheetHeader(title = "设置", subtitle = "音源、下载与本地数据")
            SectionLabel("音源")
            for (source in SourceId.entries) {
                SettingSwitchRow(
                    title = source.label,
                    subtitle = source.description,
                    tag = source,
                    checked = source in enabled,
                    onCheckedChange = { vm.setSourceEnabled(source, it) },
                )
            }
            Hint("关闭全部音源后将无法搜索；可以在首页直接点音源芯片快速开关。")

            Spacer(Modifier.height(16.dp))
            SectionLabel("下载音质偏好")
            SelectableOption(
                title = "无损优先",
                subtitle = "先尝试 FLAC / 高码率；拿不到时自动回退到可用的 MP3",
                selected = lossless,
                onClick = { vm.setPreferLossless(true) },
            )
            SelectableOption(
                title = "标准 MP3",
                subtitle = "解析更快、文件更小，适合省流量",
                selected = !lossless,
                onClick = { vm.setPreferLossless(false) },
            )

            Spacer(Modifier.height(16.dp))
            SectionLabel("外观")
            SettingSwitchRow(
                title = "播放页隐藏状态栏",
                subtitle = "打开播放页时自动隐藏系统状态栏；页内右上角按钮可随时显示或隐藏，从屏幕顶部下滑可临时唤出",
                tag = null,
                checked = immersive,
                onCheckedChange = { vm.setImmersivePlayer(it) },
            )

            Spacer(Modifier.height(16.dp))
            SectionLabel("本地数据")
            ActionRow(
                title = "清空最近搜索",
                meta = if (recent.isEmpty()) "暂无记录" else "${recent.size} 条",
                enabled = recent.isNotEmpty(),
                onClick = { vm.clearRecent() },
            )
            ActionRow(
                title = "清空播放历史",
                meta = if (history.isEmpty()) "暂无记录" else "${history.size} 条",
                enabled = history.isNotEmpty(),
                onClick = { vm.clearHistory() },
            )

            val crashText = crash
            if (crashText != null) {
                Spacer(Modifier.height(14.dp))
                SectionLabel("诊断")
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(PanelElevated)
                        .border(1.dp, Outline, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                ) {
                    Text("上次崩溃日志", style = MaterialTheme.typography.titleSmall, color = Cream)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "如果再次闪退，把这段日志复制发给开发者即可定位；也可用 adb logcat 查看。",
                        style = MaterialTheme.typography.labelSmall,
                        color = Faint,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = crashText.take(1400),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            lineHeight = 15.sp,
                        ),
                        color = Muted,
                        maxLines = 14,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoftPill(
                            text = if (copied) "已复制" else "复制日志",
                            onClick = {
                                runCatching {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("soundtrack-crash", crashText))
                                    copied = true
                                }
                            },
                            selected = true,
                        )
                        SoftPill(
                            text = "清除日志",
                            onClick = {
                                CrashLogger.clear(context)
                                crash = null
                                copied = false
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            HorizontalDivider(color = Outline)
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("声轨 · Soundtrack", style = MaterialTheme.typography.titleSmall, color = Cream)
                Spacer(Modifier.width(8.dp))
                Text(BuildConfig.VERSION_NAME, style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = Faint)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "独立 Android 版 · 四个音源原生解析，无需连接电脑",
                style = MaterialTheme.typography.labelSmall,
                color = Muted,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "仅供学习研究，未登录可得的音质为准。请支持正版音乐。",
                style = MaterialTheme.typography.labelSmall,
                color = Faint,
            )
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = Faint,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 6.dp),
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = Faint,
        modifier = Modifier.padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 2.dp),
    )
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    tag: SourceId?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (checked) (tag?.let { sourceTint(it) } ?: Gold) else Outline),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Cream)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Muted)
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = OnGold,
                checkedTrackColor = Gold,
                checkedBorderColor = Gold,
                uncheckedThumbColor = Muted,
                uncheckedTrackColor = PanelHighest,
                uncheckedBorderColor = OutlineSoft,
            ),
        )
    }
}

@Composable
private fun SelectableOption(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Gold.copy(alpha = 0.07f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(start = 2.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = Gold,
                unselectedColor = Faint,
            ),
        )
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = if (selected) GoldLight else Cream)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Muted)
        }
    }
}

@Composable
private fun ActionRow(
    title: String,
    meta: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = if (enabled) Cream else Faint,
            modifier = Modifier.weight(1f),
        )
        Text(meta, style = MaterialTheme.typography.labelSmall, color = Faint)
    }
}

/** Kept for [QueueSheet]/[PlayerState] previews and to make the track type explicit. */
@Suppress("unused")
private fun queueTitle(state: PlayerState, track: Track): String = track.songName.ifBlank { state.current?.songName.orEmpty() }
