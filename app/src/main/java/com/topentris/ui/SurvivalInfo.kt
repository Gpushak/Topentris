package com.topentris.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.topentris.game.COLS
import com.topentris.game.Cell
import com.topentris.game.GameMode
import com.topentris.game.Piece
import com.topentris.game.SURVIVAL_FALL_MS
import com.topentris.game.SURVIVAL_FIRST_WAVE_MS
import com.topentris.game.SURVIVAL_FLASH_MS
import com.topentris.game.SURVIVAL_INTERVAL_REDUCTION_MS
import com.topentris.game.SURVIVAL_INTERVAL_STEP_MS
import com.topentris.game.SURVIVAL_MIN_WAVE_INTERVAL_MS
import com.topentris.game.SURVIVAL_RISE_MS
import com.topentris.game.SURVIVAL_ROW_LIMIT_STEP_MS
import com.topentris.game.SurvivalProgress
import com.topentris.game.survivalFlashStrength
import kotlinx.coroutines.delay

private const val DEMO_ROWS = 7
private const val DEMO_GAP = 5
private const val DEMO_WAVE_ROWS = 2
private const val DEMO_DROP_MS = 320f
private const val DEMO_CLEAR_MS = 170f
private val demoWaveAt = (SURVIVAL_FLASH_MS * 2).toFloat()
private val demoDropAt = demoWaveAt + SURVIVAL_FLASH_MS.toFloat() + 320f
private val demoClearAt = demoDropAt + DEMO_DROP_MS
private val demoEndAt = demoClearAt + DEMO_CLEAR_MS
private val demoStack = listOf(Cell(1, 4), Cell(1, 5), Cell(1, 6), Cell(2, 6))

private enum class DemoPhase(val caption: String) {
    READY("Шкала слева высотой в две клетки. В ближайшей волне два ряда."),
    WARNING("Дно мигает. Скоро поднимется волна."),
    RISING("На третьей вспышке поднимаются два ряда с общим зазором."),
    CLEARING("Заполни зазор, чтобы убрать две линии сразу."),
    DONE("Две линии очищены. В следующей волне на ряд меньше."),
}

private fun demoPhase(elapsedMs: Float): DemoPhase = when {
    elapsedMs < 0f -> DemoPhase.READY
    elapsedMs < demoWaveAt -> DemoPhase.WARNING
    elapsedMs < demoDropAt -> DemoPhase.RISING
    elapsedMs < demoEndAt -> DemoPhase.CLEARING
    else -> DemoPhase.DONE
}

@Composable
internal fun SurvivalInfoDialog(onDismiss: () -> Unit) {
    val visuals = LocalVisuals.current
    val reductionSeconds = (SURVIVAL_INTERVAL_REDUCTION_MS / 1000.0).toString().replace('.', ',')
    val intervalStep = if (SURVIVAL_INTERVAL_STEP_MS == 60_000) {
        "каждую минуту"
    } else {
        "каждые ${SURVIVAL_INTERVAL_STEP_MS / 60_000} мин"
    }
    val rowIntervalMinutes = SURVIVAL_ROW_LIMIT_STEP_MS / 60_000
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(GameMode.SURVIVAL.title, fontFamily = visuals.displayFont) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Text(
                    "Продержись как можно дольше, пока снизу поднимаются серые ряды.",
                    color = visuals.muted,
                )
                SurvivalDemo()
                SurvivalInfoRule(
                    "Волны становятся чаще и крупнее",
                    "Первая волна через ${SURVIVAL_FIRST_WAVE_MS / 1000} с. Интервал сокращается " +
                        "на $reductionSeconds с $intervalStep, до ${SURVIVAL_MIN_WAVE_INTERVAL_MS / 1000} с. " +
                        "Каждые $rowIntervalMinutes минуты максимум растёт на ряд.",
                )
                HorizontalDivider(color = visuals.edge)
                SurvivalInfoRule(
                    "Очищай линии, чтобы выиграть время",
                    "Каждая очищенная линия добавляет 0,5 с к таймеру волны. " +
                        "Две, три и четыре линии отменяют 1, 2 и 3 ряда ближайшей волны. " +
                        "T-spin с очисткой даёт ещё одну отмену. Если отменить все ряды, волна будет пропущена.",
                )
                HorizontalDivider(color = visuals.edge)
                SurvivalInfoRule(
                    "Соревнуйся на время",
                    "В топ-5 важнее время выживания. При равном времени решают очки.",
                )
                HorizontalDivider(color = visuals.edge)
                Text(
                    "«Авторские» правила · Падение ${formatZenTempo(SURVIVAL_FALL_MS)}",
                    fontSize = 12.sp,
                    color = visuals.muted,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть", color = visuals.accent) } },
        containerColor = visuals.panel,
        titleContentColor = visuals.text,
        textContentColor = visuals.text,
    )
}

@Composable
private fun SurvivalInfoRule(title: String, body: String) {
    val visuals = LocalVisuals.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, color = visuals.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Text(body, color = visuals.muted, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun SurvivalDemo() {
    val visuals = LocalVisuals.current
    val tiles = pieceTiles(visuals)
    val timeline = remember { Animatable(-1f) }
    var replay by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var animate by remember { mutableStateOf(true) }
    val phase by remember { derivedStateOf { demoPhase(timeline.value) } }

    LaunchedEffect(replay) {
        if (replay == 0) return@LaunchedEffect
        try {
            animate = ValueAnimator.areAnimatorsEnabled()
            timeline.snapTo(0f)
            if (animate) {
                val end = if (visuals.digital) demoEndAt + FLOW_FILL_MS.toFloat() else demoEndAt
                timeline.animateTo(end, tween(end.toInt(), easing = LinearEasing))
            } else {
                delay(650)
                timeline.snapTo(demoWaveAt)
                delay(650)
                timeline.snapTo(demoDropAt)
                delay(650)
                timeline.snapTo(demoEndAt)
            }
        } finally {
            playing = false
        }
    }

    val shape = RoundedCornerShape(visuals.plateRadius)
    Column(
        Modifier.fillMaxWidth().background(visuals.background, shape).border(1.dp, visuals.edge, shape).padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.widthIn(max = 240.dp).fillMaxWidth().aspectRatio(1.6f)) {
            drawSurvivalDemo(timeline.value, animate, visuals, tiles)
        }
        Text(
            phase.caption,
            modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp).semantics {
                liveRegion = LiveRegionMode.Polite
            },
            color = if (phase == DemoPhase.DONE && !visuals.lcd) visuals.accent else visuals.text,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            textAlign = TextAlign.Center,
        )
        Button(
            onClick = {
                playing = true
                replay += 1
            },
            enabled = !playing,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(visuals.plateRadius),
            colors = ButtonDefaults.buttonColors(
                containerColor = visuals.accent,
                contentColor = visuals.onAccent,
                disabledContainerColor = lerp(visuals.panel, visuals.accent, 0.35f),
                disabledContentColor = visuals.text,
            ),
        ) {
            Text(
                when {
                    playing -> "Идёт показ"
                    phase == DemoPhase.DONE -> "Повторить пример"
                    else -> "Посмотреть пример"
                },
                fontFamily = visuals.displayFont,
            )
        }
    }
}

private fun DrawScope.drawSurvivalDemo(
    elapsedMs: Float,
    animate: Boolean,
    visuals: Visuals,
    tiles: ImageBitmap?,
) {
    val phase = demoPhase(elapsedMs)
    val cell = minOf(size.width / (COLS + 1.6f), size.height / DEMO_ROWS)
    if (cell <= 1f) return
    val dimensions = Size(cell * COLS, cell * DEMO_ROWS)
    val origin = Offset((size.width - dimensions.width) / 2, (size.height - dimensions.height) / 2)
    val bottom = origin.y + dimensions.height
    val edgeRadius = CornerRadius(3.dp.toPx())
    drawRoundRect(visuals.field, origin, dimensions, edgeRadius)
    for (column in 0..COLS) {
        val x = origin.x + column * cell
        drawLine(visuals.grid, Offset(x, origin.y), Offset(x, bottom))
    }
    for (row in 0..DEMO_ROWS) {
        val y = origin.y + row * cell
        drawLine(visuals.grid, Offset(origin.x, y), Offset(origin.x + dimensions.width, y))
    }
    drawRoundRect(visuals.edge, origin, dimensions, edgeRadius, style = Stroke(1.dp.toPx()))

    val waveVisible = phase == DemoPhase.RISING || phase == DemoPhase.CLEARING
    val timeSinceRise = (elapsedMs - demoWaveAt).toDouble()
    val riseProgress = (timeSinceRise / SURVIVAL_RISE_MS).coerceIn(0.0, 1.0).toFloat()
    val riseOffset = if (waveVisible) {
        val remaining = if (animate) 1f - riseProgress else 0f
        DEMO_WAVE_ROWS * remaining * remaining
    } else {
        0f
    }
    val clearProgress = ((elapsedMs - demoClearAt) / DEMO_CLEAR_MS).coerceIn(0f, 1f)
    clipRect(origin.x, origin.y, origin.x + dimensions.width, bottom) {
        for ((column, row) in demoStack) {
            val y = row - (if (waveVisible) DEMO_WAVE_ROWS else 0) + riseOffset
            block(origin.x + column * cell, origin.y + y * cell, cell, Piece.J, visuals, tiles)
        }
        if (waveVisible) {
            for (row in DEMO_ROWS - DEMO_WAVE_ROWS until DEMO_ROWS) {
                for (column in 0 until COLS) {
                    if (column == DEMO_GAP) continue
                    block(
                        origin.x + column * cell, origin.y + (row + riseOffset) * cell, cell,
                        Piece.GARBAGE, visuals, tiles, opacity = 1f - 0.75f * clearProgress,
                    )
                }
            }
        }

        if (phase == DemoPhase.CLEARING) {
            val dropProgress = ((elapsedMs - demoDropAt) / DEMO_DROP_MS).coerceIn(0f, 1f)
            val drop = (DEMO_ROWS - 4) * if (animate) dropProgress * dropProgress else 1f
            for (row in 0 until 4) {
                val opacity = if (row >= 2) 1f - 0.75f * clearProgress else 1f
                block(origin.x + DEMO_GAP * cell, origin.y + (row + drop) * cell, cell,
                    Piece.I, visuals, tiles, active = true, opacity = opacity)
            }
        } else if (phase == DemoPhase.DONE) {
            for (row in DEMO_ROWS - DEMO_WAVE_ROWS until DEMO_ROWS) {
                block(origin.x + DEMO_GAP * cell, origin.y + row * cell, cell, Piece.I, visuals, tiles)
            }
        }
    }

    if (phase == DemoPhase.WARNING || phase == DemoPhase.RISING) {
        val progress = SurvivalProgress(elapsedMs = elapsedMs.toDouble(), waveAtMs = demoWaveAt.toDouble(), waveRows = 2)
        val strength = survivalFlashStrength(progress, timeSinceRise, animate)
        if (strength > 0f) drawSurvivalGlow(origin, dimensions, cell, visuals, strength)
    }
    val pending = if (phase == DemoPhase.DONE) 1 else 2
    val flowRows = when {
        !animate || !visuals.digital || elapsedMs < demoWaveAt -> pending.toFloat()
        phase == DemoPhase.DONE -> flowHeight(2f, 1f, (elapsedMs - demoEndAt).toDouble(), raised = false)
        else -> flowHeight(2f, 2f, timeSinceRise, raised = true)
    }
    drawSurvivalScale(origin.x, bottom, cell, 3, pending, visuals, flowRows)
}
