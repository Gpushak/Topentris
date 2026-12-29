package com.topentris.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import com.topentris.game.COLS
import com.topentris.game.ClearedRow
import com.topentris.game.GameSnapshot
import com.topentris.game.Piece
import com.topentris.game.ROWS
import kotlin.math.min
import kotlin.random.Random

// Advance on the play clock only. The particles can outlive the cut without delaying the next piece.
internal class MonolithEffects(private val measurer: TextMeasurer) {
    private var burst by mutableStateOf<MonolithBurst?>(null)
    private var gain by mutableStateOf<MonolithGain?>(null)

    fun clear(rows: List<ClearedRow>) {
        burst = MonolithBurst(rows)
        gain?.retire()
    }

    fun award(snap: GameSnapshot, animate: Boolean) {
        gain = MonolithGain(snap, animate)
    }

    fun advance(ms: Float) {
        burst?.let {
            it.age += ms
            if (it.age >= it.duration) burst = null
        }
        gain?.let {
            it.age += ms
            if (it.age >= it.expiresAt) gain = null
        }
    }

    fun draw(scope: DrawScope, origin: Offset, cell: Float, visuals: Visuals, tiles: ImageBitmap?, popups: Boolean) {
        burst?.draw(scope, origin, cell, visuals, tiles)
        if (popups) gain?.draw(scope, origin, cell, visuals, measurer)
    }
}

internal class MonolithBurst(rows: List<ClearedRow>) {
    var age by mutableFloatStateOf(0f)
    private class Chip(
        val column: Int, val row: Int, val piece: Piece, val star: Boolean,
        val life: Float, val drift: Float, val height: Float, val side: Float, val turn: Float,
    ) {
        val delay = cutTimeMs(column)
    }

    // Generate trajectories once in cell coordinates. Each departing tile sheds a smaller bevelled
    // fragment and a glint, with a stronger upward kick for a four-line clear.
    private val chips = buildList {
        val random = Random(rows.hashCode())
        val power = if (rows.size >= 4) 1.35f else 1f
        for (row in rows) {
            if (row.y !in 0 until ROWS) continue
            row.pieces.forEachIndexed { col, piece ->
                val direction = if (col < COLS / 2) -1f else 1f
                repeat(2) { index ->
                    val star = index == 1
                    add(Chip(col, row.y, piece, star,
                        life = 340f + random.nextFloat() * 220f,
                        drift = (random.nextFloat() * 2.5f - .7f) * direction,
                        height = (.55f + random.nextFloat() * 1.9f) * power,
                        side = (if (star) .10f else .18f) + random.nextFloat() * .13f,
                        turn = direction * (80f + random.nextFloat() * 220f)))
                }
            }
        }
    }
    val duration = chips.maxOfOrNull { it.delay + it.life } ?: 0f

    fun draw(scope: DrawScope, origin: Offset, cell: Float, visuals: Visuals, tiles: ImageBitmap?) = with(scope) {
        val elapsed = age
        for (chip in chips) {
            val t = (elapsed - chip.delay) / chip.life
            if (t < 0f || t >= 1f) continue
            val at = origin + Offset(
                (chip.column + .5f + chip.drift * t) * cell,
                (chip.row + .5f - 4f * chip.height * t * (1f - t) + t * t) * cell,
            )
            val alpha = ((1f - t) * 2f).coerceAtMost(1f)
            val side = cell * chip.side * (1f - .65f * t)
            if (chip.star) {
                monolithStar(at, side, if (chip.column % 2 == 0) visuals.accent else Color.White, alpha)
            } else if (tiles != null && side >= 1f) {
                rotate(t * chip.turn, at) {
                    monolithTile(tiles, chip.piece.ordinal, at.x - side / 2, at.y - side / 2, side, alpha)
                }
            }
        }
    }
}

internal class MonolithGain(snap: GameSnapshot, private val animate: Boolean) {
    val text = "+${formatScore(snap.popupPoints)}"
    private val lines = snap.clearedLines
    val title = when (lines) {
        0, 1 -> null
        2, 3 -> "$lines ЛИНИИ"
        else -> "ТЕТРИС!"
    }
    val duration = if (lines >= 4) 1260f else 1000f
    var expiresAt = duration
        private set
    var age by mutableFloatStateOf(0f)
    private val stackTop = snap.cells.indexOfFirst { it != null }.let { if (it < 0) ROWS else it / COLS }
    // Keep the spawn area clear. Near the ceiling, put the score below the landing projection.
    private val anchor = run {
        val landing = snap.ghost.maxOfOrNull { it.y }
        val above = min(snap.popupRow, stackTop) - if (title == null) 1.5f else 2.1f
        if (landing != null && landing < 8) maxOf(8f, landing + 4f) else above.coerceIn(6.25f, 17.5f)
    }
    val centerRow: Float get() {
        if (!animate) return anchor
        val remaining = (1f - age / duration).coerceIn(0f, 1f)
        return anchor - 1.35f * (1f - remaining * remaining)
    }
    val alpha: Float get() = if (!animate) 1f else
        min((duration - age) / 280f, (expiresAt - age) / 190f).coerceIn(0f, 1f)
    val zoom: Float get() = when {
        !animate -> 1f
        age < 125f -> {
            val remaining = 1f - age / 125f
            1.1f - .55f * remaining * remaining
        }
        age < 235f -> 1f + .1f * (235f - age) / 110f
        else -> 1f
    }

    // Fade the previous award during the next cut. Never stack numbers or recompute the score.
    fun retire() { expiresAt = min(duration, age + 190f) }

    fun draw(scope: DrawScope, origin: Offset, cell: Float, v: Visuals, measurer: TextMeasurer) = with(scope) {
        val center = origin + Offset(COLS * cell / 2, centerRow * cell)
        val large = lines >= 4
        val tint = when (lines) {
            2 -> Color(0xFF72E6FF)
            3 -> Color(0xFFCFACFF)
            else -> v.accent
        }
        fun layout(value: String, height: Float) = measurer.measure(
            value, TextStyle(fontFamily = v.logoFont, fontWeight = FontWeight.Bold, fontSize = (cell * height).toSp()),
            softWrap = false, maxLines = 1,
        )
        val number = layout(text, if (large) 1.42f else 1.15f)
        val caption = title?.let { layout(it, if (large) .74f else .59f) }
        val width = maxOf(number.size.width, caption?.size?.width ?: 0).toFloat().coerceAtLeast(1f)
        val fit = min(1f, cell * 7f / width)
        val ink = Color(0xFF080D21)
        val outline = Stroke(width = cell * .135f, join = StrokeJoin.Round)
        fun stamp(layout: TextLayoutResult, y: Float, color: Color, shade: Color) {
            val at = Offset(center.x - layout.size.width / 2f, y - layout.size.height / 2f)
            val depth = at + Offset(0f, cell * .09f)
            drawText(layout, ink, depth, alpha = alpha, drawStyle = outline)
            drawText(layout, ink, at, alpha = alpha, drawStyle = outline)
            drawText(layout, shade, depth, alpha = alpha, drawStyle = Fill)
            drawText(layout, color, at, alpha = alpha, drawStyle = Fill)
        }
        scale(zoom * fit, pivot = center) {
            if (caption != null) {
                stamp(caption, center.y - cell * (if (large) .8f else .66f), tint, ink)
            }
            val y = center.y + if (caption == null) 0f else cell * .37f
            stamp(number, y, if (large) Color(0xFFFFE281) else Color.White,
                if (large) Color(0xFFE78219) else Color(0xFF6D8BC7))
            if (animate) {
                val sparkle = (1f - age / 680f).coerceAtLeast(0f)
                if (sparkle > 0f) for (side in -1..1 step 2) {
                    val x = center.x + side * (width / 2 + cell * (.85f - sparkle * .46f))
                    monolithStar(Offset(x, y - side * .21f * cell), cell * .35f * sparkle, tint, alpha)
                }
            }
        }
    }
}
