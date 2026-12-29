package com.topentris.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.topentris.data.Records
import com.topentris.data.SettingsRepository
import com.topentris.game.GameMode
import com.topentris.game.Preset
import java.math.BigDecimal

@Composable
fun RecordsScreen(
    mode: GameMode,
    repository: SettingsRepository,
    recent: Int? = null,
    recentPreset: Preset? = null,
    recentPrikol: Boolean = false,
    onBack: () -> Unit,
) {
    val visuals = LocalVisuals.current
    val records by repository.records.collectAsState(initial = Records())
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        val title = if (mode != GameMode.FREE) "Рекорды · ${mode.title}" else "Рекорды"
        if (visuals.lcd) LcdPanorama("Рекорды", mode.title)
        else ScreenTitle(title)
        val subtitle = if (mode != GameMode.FREE) "Топ-5" else "Топ-5 по пресетам и режиму"
        if ((visuals.lcd || visuals.digital) && mode == GameMode.SURVIVAL)
            Text("Сначала время, затем очки", color = visuals.muted)
        Text(subtitle, color = visuals.muted, fontSize = 14.sp)
        Spacer(Modifier.height(18.dp))
        Column(Modifier.fillMaxWidth().voidGlass(panel = true).then(if (visuals.simple) Modifier.monolithPanel().padding(10.dp)
            else if (visuals.digital) Modifier.padding(12.dp) else Modifier)) {
            if (mode == GameMode.ZEN) {
                if (records.zen.isEmpty()) {
                    Text("Пока пусто", color = visuals.muted, fontSize = 14.sp)
                }
                records.zen.forEachIndexed { index, record ->
                    RecordRow(index + 1, record.score, formatZenTempo(record.fallMs), recent == index+1)
                }
            } else if (mode == GameMode.BLITZ) {
                if (records.blitz.isEmpty()) {
                    Text("Пока пусто", color = visuals.muted, fontSize = 14.sp)
                }
                records.blitz.forEachIndexed { index, record ->
                    RecordRow(index + 1, record.score, formatBlitzSpeed(record.speed), recent == index+1)
                }
            } else if (mode == GameMode.SURVIVAL) {
                if (records.survival.isEmpty()) {
                    Text("Пока пусто", color = visuals.muted, fontSize = 14.sp)
                }
                records.survival.forEachIndexed { index, record ->
                    RecordRow(index + 1, record.score, formatSurvivalTime(record.elapsedMs, precise = true), recent == index+1)
                }
                if (records.legacySurvival.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    RecordGroup("Прежние рекорды по очкам", records.legacySurvival)
                }
            } else {
                Preset.entries.forEach { preset ->
                    RecordGroup(presetTitle(preset), records.byPreset[preset].orEmpty(),
                        recent.takeIf { !recentPrikol && recentPreset == preset })
                }
                RecordGroup(PrikolModeTitle, records.prikol, recent.takeIf { recentPrikol })
            }
        }
        Spacer(Modifier.height(20.dp))
        BackPlate(onBack)
    }
}

@Composable
private fun RecordGroup(title: String, scores: List<Int>, recent: Int? = null) {
    val visuals = LocalVisuals.current
    Text(
        title,
        fontFamily = if (visuals.simple) visuals.displayFont else null,
        color = visuals.accent,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp, bottom = 6.dp),
    )
    if (scores.isEmpty()) {
        Text("Пока пусто", color = visuals.muted, fontSize = 14.sp)
        return
    }
    scores.forEachIndexed { index, score -> RecordRow(index + 1, score, highlight = recent == index+1) }
}

@Composable
private fun RecordRow(place: Int, score: Int, detail: String? = null, highlight: Boolean = false) {
    val visuals = LocalVisuals.current
    if (visuals.lcd) {
        val ink = if (highlight) visuals.onAccent else visuals.text
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)
            .background(if (highlight) visuals.accent else visuals.key)
            .border(1.dp, visuals.edge).padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(place.toString(), color = ink)
            if (place == 1) PixelIcon(Glyph.CUP, ink)
            if (highlight) PixelIcon(Glyph.RIGHT, ink)
            if (detail != null) Text(detail, color = ink, fontSize = 15.sp)
            Text(formatScore(score), Modifier.weight(1f), color = ink, fontSize = 17.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().then(if (visuals.digital && highlight) Modifier.background(visuals.keyPressed) else Modifier).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(place.toString(), color = visuals.muted, fontFamily = FontFamily.Monospace)
        if (detail != null) Text(detail, color = visuals.muted, fontSize = 14.sp)
        Spacer(Modifier.weight(1f))
        Text(formatScore(score), color = if (visuals.simple) visuals.accent else visuals.text, fontFamily = visuals.scoreFont, fontSize = 16.sp)
    }
}

internal fun formatBlitzSpeed(speed: Int): String = "×$speed"

internal fun blitzSpeedHint(speed: Int): String {
    val times = if (speed in 2..4) "раза" else "раз"
    return "Уровень растёт в $speed $times быстрее, чем в классическом. " +
        "Очки считаются по уровню и поэтому тоже растут быстрее."
}

internal fun formatZenTempo(fallMs: Int): String =
    BigDecimal.valueOf(fallMs.toLong(), 3).stripTrailingZeros().toPlainString().replace('.', ',') + " с/клетку"

internal fun formatSurvivalTime(ms: Long, precise: Boolean = false): String {
    val minutes = (ms / 60_000).toString().padStart(2, '0')
    val seconds = (ms / 1_000 % 60).toString().padStart(2, '0')
    val fraction = (ms % 1_000).toString().padStart(3, '0')
    return if (precise) "$minutes:$seconds.$fraction" else "$minutes:$seconds"
}
