package com.soundtrack.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundtrack.music.playback.PlaybackProgress
import com.soundtrack.music.playback.PlayerState
import com.soundtrack.music.ui.components.CoverArt
import com.soundtrack.music.ui.components.SourceTag
import com.soundtrack.music.ui.theme.Bg
import com.soundtrack.music.ui.theme.Cream
import com.soundtrack.music.ui.theme.Gold
import com.soundtrack.music.ui.theme.GoldGradientHorizontal
import com.soundtrack.music.ui.theme.GoldLight
import com.soundtrack.music.ui.theme.Muted
import com.soundtrack.music.ui.theme.Outline
import com.soundtrack.music.ui.theme.OutlineSoft
import com.soundtrack.music.ui.theme.PanelElevated
import kotlinx.coroutines.flow.StateFlow

/**
 * Compact bottom bar. [state] carries no position data, so this composable only recomposes on
 * track/play-state changes; [MiniProgressLine] is the single leaf that follows [progress].
 */
@Composable
fun MiniPlayer(
    state: PlayerState,
    progress: StateFlow<PlaybackProgress>,
    onExpand: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = state.current ?: return

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(12.dp, RoundedCornerShape(22.dp), ambientColor = Color(0xFF0C3A30).copy(alpha = 0.10f), spotColor = Color(0xFF0C3A30).copy(alpha = 0.16f))
            .clip(RoundedCornerShape(22.dp))
            .background(PanelElevated)
            .border(1.dp, OutlineSoft.copy(alpha = 0.85f), RoundedCornerShape(22.dp))
            .clickable(onClick = onExpand),
    ) {
        Column {
            MiniProgressLine(progress)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    CoverArt(url = current.coverUrl, size = 46.dp, corner = 12.dp)
                    if (state.isResolving || state.isBuffering) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Bg.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(17.dp),
                                color = GoldLight,
                                strokeWidth = 2.dp,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = current.songName,
                        style = MaterialTheme.typography.titleMedium,
                        color = Cream,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SourceTag(current.source)
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = current.singers,
                            style = MaterialTheme.typography.labelSmall,
                            color = Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                IconButton(onClick = onToggle, modifier = Modifier.size(48.dp)) {
                    if (state.isResolving) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Gold, strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (state.isPlaying) "暂停" else "播放",
                            tint = Cream,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                IconButton(onClick = onNext, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "下一首",
                        tint = Muted,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniProgressLine(progress: StateFlow<PlaybackProgress>) {
    val p by progress.collectAsStateWithLifecycle()
    val fraction = if (p.durationMs > 0) (p.positionMs.toFloat() / p.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    Box(
        Modifier
            .fillMaxWidth()
            .height(2.dp)
            .background(Outline),
    ) {
        if (fraction > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(2.dp)
                    .background(GoldGradientHorizontal),
            )
        }
    }
}
