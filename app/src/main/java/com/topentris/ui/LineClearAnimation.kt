package com.topentris.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import kotlin.math.round
import com.topentris.game.COLS
import com.topentris.game.ClearedRow
import com.topentris.game.ROWS
import com.topentris.game.VisualStyle

internal const val CLEAR_DURATION_NS = 160_000_000L
private const val SETTLE_DURATION_NS = 55_000_000L
internal const val LINE_CLEAR_DURATION_NS = CLEAR_DURATION_NS + SETTLE_DURATION_NS

private const val LCD_STEP_NS = CLEAR_DURATION_NS / 2
internal fun lcdClearStep(elapsed: Long) = (elapsed / LCD_STEP_NS).toInt()

// The inner four columns flash first, followed by three on each side.
internal fun lcdColumnStep(column: Int) = if (column in COLS / 2 - 2 until COLS / 2 + 2) 0 else 1

internal class LineClearAnimation(
    clearedRows: List<ClearedRow>,
    prikolMode: Boolean,
) {
    private val visibleRows = clearedRows.filter { it.y in 0 until ROWS }
    private val removedRows = clearedRows.map { it.y }.toSet()
    private val sourceDistances = IntArray(ROWS)
    private val burst = if (prikolMode) PrikolLineBurst(clearedRows.map { it.y }) else null

    init {
        // The engine has already compacted the grid. Walk back to the original rows for drawing,
        // including rows that entered the visible field from the spawn buffer.
        var source = ROWS - 1
        for (destination in ROWS - 1 downTo 0) {
            while (source in removedRows) source--
            sourceDistances[destination] = destination - source
            source--
        }
    }

    fun visibleTop(elapsed: Long): Int? =
        if (elapsed < CLEAR_DURATION_NS) visibleRows.minOfOrNull { it.y } else null

    fun sourceDistance(destination: Int): Int = sourceDistances[destination]

    fun remainingFall(elapsed: Long): Float {
        val settle = ((elapsed - CLEAR_DURATION_NS).toFloat() / SETTLE_DURATION_NS).coerceIn(0f, 1f)
        val remaining = 1f - settle
        return remaining * remaining
    }

    fun draw(
        scope: DrawScope,
        elapsed: Long,
        origin: Offset,
        cell: Float,
        visuals: Visuals,
        tiles: ImageBitmap?,
    ) = with(scope) {
        if (elapsed >= CLEAR_DURATION_NS) return@with
        val progress = (elapsed.toFloat() / CLEAR_DURATION_NS).coerceIn(0f, 1f)
        for (row in visibleRows) {
            val start = origin + Offset(0f, row.y * cell)
            when (visuals.style) {
                VisualStyle.DIGITAL_VOID -> whiteClear(row, start, cell, progress, visuals)
                VisualStyle.SIMPLE -> squeeze(row, start, cell, progress, visuals)
                VisualStyle.NEON -> pulse(row, start, cell, progress, visuals, tiles)
                VisualStyle.OLIVE_LCD -> afterglow(row, start, cell, lcdClearStep(elapsed), visuals)
            }
        }
        burst?.draw(this, progress, origin, cell)
    }
}

private fun DrawScope.squeeze(row: ClearedRow, start: Offset, cell: Float, progress: Float, visuals: Visuals) {
    val remaining = 1f - progress
    val height = (remaining * remaining).coerceAtLeast(0.045f)
    val center = start + Offset(0f, cell * 0.5f)
    val opacity = (remaining * 5f).coerceAtMost(1f)
    scale(1f, height, pivot = center) {
        row.pieces.forEachIndexed { col, piece ->
            block(start.x + col * cell, start.y, cell, piece, visuals, tiles = null, opacity = opacity)
        }
    }
    drawLine(
        Color(0xFFFFF2BF).copy(alpha = 0.55f * remaining),
        center + Offset(cell * 0.04f, 0f),
        center + Offset(cell * (COLS - 0.04f), 0f),
        strokeWidth = cell * 0.06f,
    )
}

private fun DrawScope.pulse(
    row: ClearedRow,
    start: Offset,
    cell: Float,
    progress: Float,
    visuals: Visuals,
    tiles: ImageBitmap?,
) {
    val head = (COLS + 1.16f) * progress - 0.25f
    row.pieces.forEachIndexed { col, piece ->
        if (col + 0.5f > head) block(start.x + col * cell, start.y, cell, piece, visuals, tiles)
    }
    val centerY = start.y + cell * 0.5f
    val left = start.x + cell * (head - 2.8f)
    val right = start.x + cell * (head + 0.23f)
    val opacity = ((1f - progress) * 6f).coerceAtMost(1f)
    drawRect(
        brush = Brush.horizontalGradient(
            0f to visuals.drop.copy(alpha = 0f),
            0.70f to visuals.drop.copy(alpha = 0.44f),
            0.92f to visuals.accent.copy(alpha = 0.8f),
            1f to visuals.accent.copy(alpha = 0f),
            startX = left,
            endX = right,
        ),
        topLeft = Offset(left, centerY - cell * 0.25f),
        size = Size(right - left, cell * 0.5f),
        alpha = opacity,
    )
    drawRect(
        Color(0xFFECFFFF).copy(alpha = opacity),
        Offset(start.x + cell * (head - 0.23f), centerY - cell * 0.05f),
        Size(cell * 0.42f, cell * 0.1f),
    )
}

private fun DrawScope.afterglow(
    row: ClearedRow,
    start: Offset,
    cell: Float,
    phase: Int,
    visuals: Visuals,
) {
    row.pieces.forEachIndexed { col, piece ->
        val age = phase - lcdColumnStep(col)
        val x = start.x + col * cell
        if (age < 0) {
            block(x, start.y, cell, piece, visuals, null)
        } else if (age == 0) {
            val height = round(cell * 11 / 30)
            val width = round(cell * .9f)
            drawRect(visuals.text, Offset(round(x + (cell-width)/2), round(start.y + (cell-height)/2)),
                Size(width, height))
        }
    }
}
