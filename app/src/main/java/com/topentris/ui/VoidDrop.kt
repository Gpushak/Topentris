package com.topentris.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.topentris.game.Cell

internal const val DROP_TRAIL_MS = 240f

/** One continuous gradient, clipped to the area swept above each column of the piece. */
internal class VoidDrop(cells: List<Cell>, private val distance: Int) {
    val heads = cells.groupBy { it.x }.values.map { column -> column.minBy { it.y } }
    private val left = heads.minOf { it.x }
    private val right = heads.maxOf { it.x }
    private val top = heads.minOf { it.y } - distance
    private val bottom = heads.maxOf { it.y }
    var age by mutableFloatStateOf(0f)
    val expired get() = age >= DROP_TRAIL_MS
    val opacity: Float get() {
        val remaining = (1f - age / DROP_TRAIL_MS).coerceIn(0f, 1f)
        return .54f * remaining * remaining
    }

    fun draw(scope: DrawScope, origin: Offset, cell: Float) = with(scope) {
        val gradient = Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0f),
            .55f to Color.White.copy(alpha = .29f),
            1f to Color.White,
            startY = origin.y + top * cell,
            endY = origin.y + bottom * cell,
        )
        for (head in heads) {
            val inset = if (head.x == left) .035f else 0f
            val endInset = if (head.x == right) .035f else 0f
            drawRect(
                gradient,
                origin + Offset((head.x + inset) * cell, (head.y - distance + .035f) * cell),
                Size((1f - inset - endInset) * cell, distance * cell),
                alpha = opacity,
            )
        }
    }
}
