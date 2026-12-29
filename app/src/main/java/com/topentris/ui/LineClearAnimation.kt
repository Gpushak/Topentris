package com.topentris.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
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
    val animate: Boolean = true,
) {
    private val visibleRows = clearedRows.filter { it.y in 0 until ROWS }
    private val removedRows = clearedRows.map { it.y }.toSet()
    private val sourceDistances = IntArray(ROWS)
    private val burst = if (prikolMode && animate) PrikolLineBurst(clearedRows.map { it.y }) else null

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
        if (!animate) return if (elapsed < CLEAR_DURATION_NS) 1f else 0f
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
                VisualStyle.SIMPLE -> splitClear(row, start, cell, if (animate) progress else 0f, visuals, tiles, animate)
                VisualStyle.OLIVE_LCD -> afterglow(row, start, cell, lcdClearStep(elapsed), visuals)
            }
        }
        burst?.draw(this, progress, origin, cell)
    }
}

// Leave a short interval for the intact line to light up before the cut starts.
private const val CUT_START = .12f
internal fun cutReach(progress: Float) = ((progress - CUT_START) / (1f - CUT_START)).coerceIn(0f, 1f)

internal fun cutTimeMs(column: Int): Float {
    val distance = kotlin.math.abs(column + .5f - COLS / 2f) / (COLS / 2f)
    return (CUT_START + (1f - CUT_START) * distance) * (CLEAR_DURATION_NS / 1_000_000f)
}

private fun DrawScope.splitClear(
    row: ClearedRow,
    start: Offset,
    cell: Float,
    progress: Float,
    visuals: Visuals,
    tiles: ImageBitmap?,
    animate: Boolean,
) {
    val half = COLS * cell / 2
    val mid = start.x + half
    val reach = half * cutReach(progress)
    val bottom = start.y + cell
    val edge = minOf(cell * .16f, half - reach)
    val flash = (1f - progress * 2.2f).coerceAtLeast(0f)
    val gold = visuals.accent
    val white = Color(0xFFFFF9DE)
    for (side in 0..1) {
        val left = if (side == 0) start.x else mid + reach
        val right = if (side == 0) mid - reach else mid + half
        clipRect(left, start.y, right, bottom) {
            row.pieces.forEachIndexed { col, piece ->
                val x = start.x + col * cell
                if (x >= right || x + cell <= left) return@forEachIndexed
                block(x, start.y, cell, piece, visuals, tiles)
            }
            if (animate) {
                drawRect(white, Offset(left, start.y), Size(right - left, cell), alpha = .42f * flash)
                val x = if (side == 0) right - edge else left
                drawRect(gold, Offset(x - edge, start.y), Size(edge * 3, cell), alpha = .65f)
                drawRect(white, Offset(x, start.y), Size(edge, cell))
            }
        }
    }
    if (reach <= 0f) return
    val fade = ((1f - progress) * 3f).coerceAtMost(1f)
    val glow = Brush.verticalGradient(
        0f to gold.copy(alpha = 0f), .5f to gold, 1f to gold.copy(alpha = 0f),
        startY = start.y, endY = bottom,
    )
    drawRect(glow, Offset(mid - reach, start.y), Size(2 * reach, cell), alpha = .62f * fade)
    drawRect(white, Offset(mid - reach, start.y + cell * .45f), Size(2 * reach, cell * .1f), alpha = fade)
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
