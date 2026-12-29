package com.topentris.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.topentris.R
import com.topentris.audio.Soundtrack
import kotlinx.coroutines.delay

@Composable
internal fun MusicPlayer(soundtrack: Soundtrack, compact: Boolean = false) {
    val visuals = LocalVisuals.current
    val shape = if (visuals.simple) CircleShape else RoundedCornerShape(if (visuals.digital) 24.dp else visuals.plateRadius)
    var playback by remember(soundtrack) { mutableStateOf(soundtrack.playback()) }
    LaunchedEffect(soundtrack) {
        while (true) {
            playback = soundtrack.playback()
            delay(200)
        }
    }
    val track = playback.track
    val duration = playback.durationMs
    var seekPreview by remember(track, duration) { mutableStateOf<Float?>(null) }
    val position = seekPreview?.toInt() ?: playback.positionMs
    val canSeek = track != null && duration > 0
    val secondary = IconButtonDefaults.filledIconButtonColors(
        containerColor = if (visuals.digital || visuals.simple) Color.Transparent else visuals.key,
        contentColor = visuals.keyText,
    )
    val heading: @Composable (Modifier) -> Unit = { modifier ->
        val title = when {
            track != null -> trackTitle(track)
            playback.enabled -> "Нет доступных треков"
            else -> "Музыка выключена"
        }
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            if (visuals.simple) {
                Canvas(Modifier.padding(end = 9.dp).size(18.dp)) {
                    val bar = size.width / 4
                    listOf(.4f, .9f, .6f, .3f).forEachIndexed { index, level ->
                        val h = bar * if (playback.playing) level * 1.7f else .16f
                        val x = (index + .5f) * bar
                        drawLine(visuals.accent, Offset(x, center.y - h), Offset(x, center.y + h), bar * .6f, StrokeCap.Round)
                    }
                }
            }
            Text(
                title,
                modifier = Modifier.weight(1f),
                color = visuals.text,
                fontFamily = visuals.displayFont,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (visuals.lcd) MiniMeter(playback.playing)
        }
    }
    val seek: @Composable (Modifier) -> Unit = { modifier ->
        ThemedSlider(
            value = position.toFloat(),
            onValueChange = { seekPreview = it },
            onValueChangeFinished = {
                if (track != null) soundtrack.seek(track, seekPreview?.toInt() ?: playback.positionMs)
                seekPreview = null
                playback = soundtrack.playback()
            },
            modifier = modifier.semantics { contentDescription = "Позиция трека" },
            enabled = canSeek,
            valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
        )
    }
    val controls: @Composable () -> Unit = {
        Row(
            if (visuals.simple) Modifier else Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(if (visuals.simple) 0.dp else 8.dp, Alignment.CenterHorizontally),
        ) {
            FilledIconButton(
                onClick = {
                    if (track != null) soundtrack.previous(track)
                    playback = soundtrack.playback()
                },
                enabled = canSeek,
                shape = shape,
                colors = secondary,
            ) {
                PlayerIcon(R.drawable.ic_track_previous, "Предыдущий трек")
            }
            FilledIconButton(
                onClick = {
                    soundtrack.togglePlayback()
                    playback = soundtrack.playback()
                },
                enabled = track != null,
                shape = shape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = visuals.accent,
                    contentColor = visuals.onAccent,
                ),
            ) {
                val icon = if (playback.playing) R.drawable.ic_track_pause else R.drawable.ic_track_play
                PlayerIcon(icon, if (playback.playing) "Пауза музыки" else "Воспроизвести музыку")
            }
            FilledIconButton(
                onClick = {
                    soundtrack.skip()
                    playback = soundtrack.playback()
                },
                enabled = playback.canSkip,
                shape = shape,
                colors = secondary,
            ) {
                PlayerIcon(R.drawable.ic_track_next, "Следующий трек")
            }
        }
    }
    @Composable fun time(ms: Int) {
        Text(if (canSeek) trackTime(ms) else "–:––", color = visuals.muted, fontFamily = visuals.displayFont, fontSize = 12.sp)
    }
    if (visuals.simple) {
        BoxWithConstraints(Modifier.fillMaxWidth().monolithPanel().padding(horizontal = 12.dp, vertical = 6.dp)) {
            // Allow 48 dp per button and keep enough space for the title at larger font scales.
            val stacked = maxWidth < 144.dp + 112.dp * LocalDensity.current.fontScale
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    heading(Modifier.weight(1f))
                    if (!stacked) controls()
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    time(position)
                    seek(Modifier.weight(1f))
                    time(duration)
                }
                if (stacked) controls()
            }
        }
    } else {
        Column(
            if (compact) Modifier.fillMaxWidth()
            else Modifier.fillMaxWidth().then(if (visuals.digital) Modifier.voidGlass(panel = true)
                else Modifier.background(visuals.panel, shape).border(1.dp, visuals.edge, shape))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            heading(Modifier)
            seek(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                time(position)
                time(duration)
            }
            controls()
        }
    }
}

internal fun trackTitle(asset: String): String {
    val filename = asset.substringAfterLast('/').substringBeforeLast('.')
    if (asset.startsWith("packs/") || asset.startsWith("prikol/") || asset.startsWith("techno/")) return filename
    return filename.replace(Regex("^\\d+-"), "").replace("-s-", "'s-").replace('-', ' ')
        .replaceFirstChar { it.titlecase() }
}

private fun trackTime(ms: Int): String {
    val seconds = ms / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}
