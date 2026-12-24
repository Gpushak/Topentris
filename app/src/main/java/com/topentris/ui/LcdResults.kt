package com.topentris.ui

import android.animation.ValueAnimator
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import com.topentris.game.*
import kotlinx.coroutines.delay

@Composable
internal fun LcdFill(motion: LcdMotion, done: () -> Unit) {
    LaunchedEffect(Unit) {
        if (ValueAnimator.areAnimatorsEnabled()) {
            for (row in 4..ROWS step 4) {
                motion.fillRows = row
                delay(LCD_FRAME_MS)
            }
            delay(LCD_FRAME_MS)
        }
        done()
    }
    Box(Modifier.fillMaxSize().clickable(onClickLabel = "Пропустить анимацию", onClick = done))
}

@Composable
internal fun LcdResults(
    mode: GameMode, snap: GameSnapshot, place: Int?,
    restart: () -> Unit, records: () -> Unit, leave: () -> Unit, filling: Boolean,
) {
    val v = LocalVisuals.current
    // The fill plays behind the score. All result actions are available immediately.
    val background = if (filling) v.background.copy(alpha = .68f) else v.background
    Column(Modifier.fillMaxSize().background(background).verticalScroll(rememberScrollState())
        .padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LcdPanorama("Конец партии", mode.title)
        val survival = snap.survival
        val duration = survival?.let { formatSurvivalTime(it.elapsedMs.toLong(), precise = true) }
        Text(if (duration == null) "Счёт" else "Время выживания", color = v.muted, fontSize = 18.sp)
        Text(duration ?: formatScore(snap.score), color = v.text, fontSize = 36.sp)
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (duration != null) ResultValue("Счёт", formatScore(snap.score))
            else ResultValue("Уровень", snap.level.toString())
            ResultValue("Линии", snap.lines.toString())
        }
        if (place != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PixelIcon(Glyph.CUP, v.accent)
                Text("Топ-5 · $place-е место", color = v.accent, fontSize = 21.sp)
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Plate("Заново", accent = true, centered = true, onClick = restart)
            Plate("Рекорды", centered = true, onClick = records)
            Plate("В меню", centered = true, onClick = leave)
        }
    }
}

@Composable
private fun RowScope.ResultValue(title: String, value: String) {
    val v = LocalVisuals.current
    Column(Modifier.weight(1f).background(v.field).border(1.dp, v.edge).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, fontSize = 16.sp, color = v.muted)
        Text(value, fontSize = 22.sp, color = v.text)
    }
}
