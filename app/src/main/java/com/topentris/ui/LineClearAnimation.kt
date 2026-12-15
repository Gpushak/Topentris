package com.topentris.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import com.topentris.game.COLS
import com.topentris.game.ClearedRow
import com.topentris.game.Piece
import com.topentris.game.ROWS
import com.topentris.game.VisualStyle

private const val CLEAR_DURATION_NS = 160_000_000L
private const val SETTLE_DURATION_NS = 55_000_000L
internal const val LINE_CLEAR_DURATION_NS = CLEAR_DURATION_NS + SETTLE_DURATION_NS

internal class LineClearAnimation(clearedRows: List<ClearedRow>, prikolMode: Boolean) {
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
                VisualStyle.LCD -> invert(start, cell, progress, visuals)
                VisualStyle.OLIVE_LCD -> afterglow(row, start, cell, progress, visuals)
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

private fun DrawScope.invert(start: Offset, cell: Float, progress: Float, visuals: Visuals) {
    if (progress < 0.38f) {
        drawRect(visuals.piece(Piece.T), start + Offset(0f, cell * 0.05f), Size(COLS * cell, cell * 0.9f))
        for (col in 0 until COLS) {
            val tile = start + Offset((col + 0.18f) * cell, cell * 0.18f)
            drawRect(Color(0xFFC9D59A), tile, Size(cell * 0.64f, cell * 0.64f))
            drawRect(
                visuals.accent,
                tile + Offset(cell * 0.1f, cell * 0.1f),
                Size(cell * 0.44f, cell * 0.44f),
                style = Stroke(cell * 0.033f),
            )
        }
    } else {
        val remaining = (1f - progress) / 0.62f
        drawLine(
            visuals.accent.copy(alpha = 0.38f * remaining),
            start + Offset(0f, cell * 0.5f),
            start + Offset(COLS * cell, cell * 0.5f),
            strokeWidth = cell * 0.065f,
        )
    }
}

private fun DrawScope.afterglow(
    row: ClearedRow,
    start: Offset,
    cell: Float,
    progress: Float,
    visuals: Visuals,
) {
    val opacity = when {
        progress < 0.38f -> 0.93f
        progress < 0.65f -> 0.55f
        progress < 0.86f -> 0.26f
        else -> 0.1f * (1f - progress) / 0.14f
    }
    row.pieces.forEachIndexed { col, piece ->
        val x = start.x + col * cell
        if (progress < 0.13f) {
            block(x, start.y, cell, piece, visuals, tiles = null)
        } else {
            val color = visuals.piece(piece)
            drawRect(
                color.copy(alpha = opacity),
                Offset(x + cell * 0.085f, start.y + cell * 0.085f),
                Size(cell * 0.83f, cell * 0.83f),
                style = Stroke(cell * 0.033f),
            )
            if (progress < 0.65f) {
                drawRect(
                    color.copy(alpha = opacity * 0.45f),
                    Offset(x + cell * 0.23f, start.y + cell * 0.23f),
                    Size(cell * 0.54f, cell * 0.54f),
                    style = Stroke(cell * 0.033f),
                )
            }
        }
    }
}
