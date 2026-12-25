package com.topentris.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
    val shape = RoundedCornerShape(if (visuals.digital) 24.dp else visuals.plateRadius)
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
        containerColor = if (visuals.digital) androidx.compose.ui.graphics.Color.Transparent else visuals.key,
        contentColor = visuals.keyText,
    )
    Column(
        if (compact) Modifier.fillMaxWidth()
        else Modifier.fillMaxWidth().then(if (visuals.digital) Modifier.voidGlass(panel = true)
            else Modifier.background(visuals.panel, shape).border(1.dp, visuals.edge, shape))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        val title = when {
            track != null -> trackTitle(track)
            playback.enabled -> "Нет доступных треков"
            else -> "Музыка выключена"
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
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
        ThemedSlider(
            value = position.toFloat(),
            onValueChange = { seekPreview = it },
            onValueChangeFinished = {
                if (track != null) soundtrack.seek(track, seekPreview?.toInt() ?: playback.positionMs)
                seekPreview = null
                playback = soundtrack.playback()
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Позиция трека" },
            enabled = canSeek,
            valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (canSeek) trackTime(position) else "–:––", color = visuals.muted, fontFamily = visuals.displayFont, fontSize = 12.sp)
            Text(if (canSeek) trackTime(duration) else "–:––", color = visuals.muted, fontFamily = visuals.displayFont, fontSize = 12.sp)
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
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
