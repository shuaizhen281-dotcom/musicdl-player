package com.soundtrack.music.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.soundtrack.music.data.model.SourceId
import com.soundtrack.music.ui.theme.Coral
import com.soundtrack.music.ui.theme.CoverGradient
import com.soundtrack.music.ui.theme.Cream
import com.soundtrack.music.ui.theme.Faint
import com.soundtrack.music.ui.theme.Gold
import com.soundtrack.music.ui.theme.GoldDeep
import com.soundtrack.music.ui.theme.GoldGradient
import com.soundtrack.music.ui.theme.GoldLight
import com.soundtrack.music.ui.theme.Honey
import com.soundtrack.music.ui.theme.Muted
import com.soundtrack.music.ui.theme.OutlineSoft
import com.soundtrack.music.ui.theme.OnGold
import com.soundtrack.music.ui.theme.Panel
import com.soundtrack.music.ui.theme.PanelElevated
import com.soundtrack.music.ui.theme.Sky

fun sourceTint(id: SourceId): Color = when (id) {
    SourceId.MIGU -> GoldLight
    SourceId.KUWO -> Coral
    SourceId.NETEASE -> Sky
    SourceId.QQ -> Honey
}

@Composable
fun BrandMark(modifier: Modifier = Modifier, size: Dp = 32.dp) {
    val heights = listOf(0.42f, 0.92f, 0.66f, 0.3f)
    val colors = listOf(GoldLight, Gold, GoldDeep, Coral)
    Row(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(PanelElevated)
            .border(1.dp, OutlineSoft.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        heights.forEachIndexed { index, h ->
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight(h)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors[index]),
            )
        }
    }
}

@Composable
fun CoverArt(
    url: String,
    size: Dp,
    corner: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(CoverGradient),
        contentAlignment = Alignment.Center,
    ) {
        if (url.isNotBlank()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = Faint,
                modifier = Modifier.size(size * 0.42f),
            )
        }
    }
}

@Composable
fun SourceTag(source: SourceId, modifier: Modifier = Modifier) {
    val tint = sourceTint(source)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(tint.copy(alpha = 0.13f))
            .padding(horizontal = 5.dp, vertical = 1.5.dp),
    ) {
        Text(
            text = source.label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.2.sp,
            ),
            color = tint,
        )
    }
}

@Composable
fun QualityBadge(label: String?, modifier: Modifier = Modifier) {
    if (label.isNullOrBlank()) return
    val sq = label == "SQ"
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (sq) GoldLight else Color.Transparent)
            .then(if (sq) Modifier else Modifier.border(1.dp, OutlineSoft, RoundedCornerShape(5.dp)))
            .padding(horizontal = 5.dp, vertical = 1.5.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
            ),
            color = if (sq) OnGold else Muted,
        )
    }
}

/** Circular icon button with a 48dp touch target and optional active tint. */
@Composable
fun RoundIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Cream,
    active: Boolean = false,
    iconSize: Dp = 24.dp,
    background: Color = Color.Transparent,
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .then(if (background != Color.Transparent) Modifier.background(background) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) GoldLight else tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun GoldPlayButton(
    playing: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 68.dp,
    loading: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, label = "goldPlayScale")
    Box(
        modifier = modifier
            .size(size)
            .scale(scale)
            .clip(CircleShape)
            .background(GoldGradient)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(size * 0.38f),
                color = OnGold,
                strokeWidth = 2.5.dp,
            )
        } else {
            Icon(
                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (playing) "暂停" else "播放",
                tint = OnGold,
                modifier = Modifier.size(size * 0.52f),
            )
        }
    }
}

/** Soft pill used for recent keywords and small actions. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun SoftPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val shaped = modifier
        .clip(RoundedCornerShape(20.dp))
        .background(if (selected) Gold.copy(alpha = 0.14f) else Panel)
        .border(1.dp, if (selected) GoldLight.copy(alpha = 0.45f) else OutlineSoft.copy(alpha = 0.85f), RoundedCornerShape(20.dp))
    val clickModifier = if (onLongClick != null) {
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    } else {
        Modifier.clickable(onClick = onClick)
    }
    Row(
        modifier = shaped.then(clickModifier).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (leading != null) leading()
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Cream else Muted,
            maxLines = 1,
        )
    }
}

@Composable
fun DownloadProgressRing(
    progress: Float,
    size: Dp,
    color: Color,
    trackColor: Color,
) {
    CircularProgressIndicator(
        progress = { progress.coerceIn(0f, 1f) },
        modifier = Modifier.size(size),
        color = color,
        trackColor = trackColor,
        strokeWidth = 2.dp,
    )
}
