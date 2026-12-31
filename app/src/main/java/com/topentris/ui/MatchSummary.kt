package com.topentris.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.topentris.game.GameSnapshot
import kotlin.math.roundToInt

@Composable
internal fun MatchSummary(snap: GameSnapshot, modifier: Modifier = Modifier, compact: Boolean = false) {
    val v = LocalVisuals.current
    val stats = snap.stats
    val survival = snap.survival != null
    val time = formatMatchTime(snap.elapsedMs, precise = survival)
    val pace = if (snap.elapsedMs == 0L || (survival && stats.partial)) "—"
        else (stats.pieces * 60_000.0 / snap.elapsedMs).roundToInt().toString()
    val rows = listOf(
        if (v.lcd && survival) "Счёт" to formatScore(snap.score) else "Время" to time,
        "Уровень" to snap.level.toString(),
        "Фигуры" to stats.pieces.toString(),
        "Линии" to snap.lines.toString(),
        "Фигур/мин" to pace,
        "Лучшая серия" to stats.bestStreak.toString(),
        "Тетрисы" to stats.tetrises.toString(),
        "Т-спины" to stats.tSpins.toString(),
    )
    Column(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().background(v.field, RoundedCornerShape(if (v.lcd) 0.dp else 10.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp)) {
            rows.chunked(2).forEachIndexed { index, pair ->
                if (index > 0) Spacer(Modifier.fillMaxWidth().height(1.dp).background(v.edge.copy(alpha = .52f)))
                Row(Modifier.fillMaxWidth().padding(vertical = if (compact) 3.dp else 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 16.dp else 0.dp)) {
                    for ((label, value) in pair) {
                        if (compact) {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Text(label, Modifier.weight(1f), color = v.muted, fontSize = 14.sp, lineHeight = 16.sp)
                                Text(value, color = v.text, fontSize = 17.sp, lineHeight = 18.sp)
                            }
                        } else Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(label, color = v.muted, fontSize = if (v.lcd) 15.sp else 12.sp,
                                lineHeight = 16.sp, textAlign = TextAlign.Center)
                            Text(value, color = v.text, fontSize = if (v.lcd) 19.sp else 16.sp,
                                lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        if (stats.partial) {
            Text("Новые показатели считаются с момента продолжения партии.",
                Modifier.fillMaxWidth().padding(top = 6.dp), textAlign = TextAlign.Center,
                color = v.muted, fontSize = 12.sp, lineHeight = 15.sp)
        }
    }
}
