package com.topentris.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.*
import com.topentris.game.*

@Composable
internal fun LcdResults(
    mode: GameMode, snap: GameSnapshot, place: Int?,
    restart: () -> Unit, records: () -> Unit, leave: () -> Unit,
) {
    val v = LocalVisuals.current
    val height = LocalConfiguration.current.screenHeightDp
    val compact = height < 740
    val spacing = if (height < 600) 4.dp else 8.dp
    Column(Modifier.fillMaxSize().background(v.background).verticalScroll(rememberScrollState())
        .padding(vertical = if (height < 600) 4.dp else 10.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing)) {
        LcdPanorama("Конец партии", mode.title)
        val survival = snap.survival
        val duration = survival?.let { formatMatchTime(it.elapsedMs.toLong(), precise = true) }
        Text(if (duration == null) "Счёт" else "Время выживания", color = v.muted, fontSize = 18.sp)
        Text(duration ?: formatScore(snap.score), color = v.text, fontSize = 36.sp)
        MatchSummary(snap, Modifier.padding(horizontal = 20.dp), compact)
        if (place != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PixelIcon(Glyph.CUP, v.accent)
                Text("Топ-5 · $place-е место", color = v.accent, fontSize = 21.sp)
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(if (height < 600) 6.dp else 10.dp)) {
            Plate("Заново", accent = true, centered = true, onClick = restart)
            if (compact) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Plate("Рекорды", Modifier.weight(1f), centered = true, onClick = records)
                    Plate("В меню", Modifier.weight(1f), centered = true, onClick = leave)
                }
            } else {
                Plate("Рекорды", centered = true, onClick = records)
                Plate("В меню", centered = true, onClick = leave)
            }
        }
    }
}
