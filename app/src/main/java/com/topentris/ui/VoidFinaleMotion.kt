package com.topentris.ui

import androidx.compose.ui.geometry.Offset
import com.topentris.game.COLS
import com.topentris.game.GameEngine
import com.topentris.game.GameSnapshot
import com.topentris.game.Piece
import com.topentris.game.ROWS
import kotlin.math.*

internal fun finaleEase(value: Float): Float {
    val q = value.coerceIn(0f, 1f)
    return q * q * (3 - 2 * q)
}

// Positions are in cells. Time zero is the rupture or the birth of the black hole.
internal class VoidFinaleMotion(snap: GameSnapshot, rise: GameEngine.FatalRise?) {
    val breach = rise != null
    private val board = FinaleBoard(snap, rise)
    private val rows = board.rows
    val mouth = board.mouth
    val tiles = buildList {
        board.forEachTile { x, y, type, headroom -> add(Tile(x, y, type, headroom)) }
        if (breach) sortBy { it.depth }
    }
    val lead = if (breach) .57f else .38f
    val lastExit = tiles.maxOfOrNull { it.end } ?: 0f
    val duration = lead + if (breach) lastExit + .72f else 3.88f

    inner class Tile(col: Int, row: Int, val type: Piece, private val headroom: Int = rows) {
        private val id = row * COLS + col
        private fun noise(n: Int) = (abs(sin((id * 100 + n) * 391.17 + 87.77) * 18413) % 1).toFloat()
        private val x = col + .5f
        private val y = row + .5f
        private val dx = x - (if (breach) mouth else COLS / 2f)
        private val dy = y - ROWS / 2f
        private val radius = hypot(dx, dy)
        private val distance = hypot((row - rows + 1).coerceAtLeast(0).toFloat(), dx * 1.24f)
        private val first = breach && row == board.peak / COLS + board.inserted && col == board.peak % COLS
        private val start = when {
            first -> 0f
            breach -> .042f * distance + .055f * abs(dx) + .14f * noise(2)
            else -> .068f * radius + .35f * noise(2)
        }
        val end = when {
            first -> .13f
            breach -> max(start + .13f, .073f + .097f * distance + .051f * abs(dx) + .19f * noise(7))
            else -> start + 1.04f + .078f * radius + .20f * noise(2)
        }
        private val lane = (.184f * dx + .52f * (noise(4) - .5f)).coerceIn(-1.12f, 1.12f)
        private val bend = (noise(3) - .5f) * 1.3f
        private val spin = 2 * noise(5) - 1
        private val vx = (noise(9) - .5f) * 25 + dx * 1.3f
        private val vy = 15 + noise(10) * 15
        val depth = noise(8)

        // Reuse the same pose for the current frame and the trailing sample.
        var angle = 0f
            private set
        var scale = 1f
            private set
        var progress = 0f
            private set

        fun position(t: Float): Offset {
            val q = ((t - start) / (end - start)).coerceIn(0f, 1f)
            progress = q
            if (!breach) {
                if (q == 0f) {
                    angle = 0f
                    scale = 1f
                    return Offset(dx, dy)
                }
                angle = (7.9f + spin * .84f) * q.pow(2.58f)
                val shrink = (1 - q.pow(2.65f)) * (1 - .09f * finaleEase(q / .42f))
                val h = dy * (1 - .58f * finaleEase((q - .03f) / .58f))
                val raw = (dx * cos(angle) - h * sin(angle)) * shrink
                val limit = 1.28f + .25f * q
                val bounded = if (abs(raw) <= 3.1f) raw else
                    sign(raw) * (3.1f + limit * tanh((abs(raw) - 3.1f) / limit))
                val py = (dx * sin(angle) + h * cos(angle)) * shrink
                angle += spin * q * 3.65f
                scale = 1 - .73f * q.pow(1.45f)
                return Offset(dx + (bounded - dx) * finaleEase(q / .13f), py)
            }
            val out = max(0f, t - end)
            val pull = q * q * (.35f + .65f * q)
            val loose = finaleEase(q * 2.9f)
            // Keep even the highest cells inside until they reach the opening.
            val lift = rows * finaleEase((t + .23f) / .46f)
            val height = max(.5f, y - min(lift, headroom.toFloat()))
            val py = height * (1 - pull) - out * vy
            val throat = 1 - finaleEase(py / 6)
            val inward = pull + (1 - pull) * throat * loose * .66f
            val sway = sin(q * PI.toFloat()) * loose * (bend + .36f * sin(8 * t + y * .55f))
            val px = x + (lane - dx) * inward + sway + vx * out * finaleEase(out / .112f)
            angle = spin * 3 * (q * q * .75f + out * 2.5f)
            scale = (1 - loose * (.16f + throat * .32f + .10f * depth)) *
                (1 + out * (depth * 2.7f - .65f))
            val margin = scale * (.5f + .27f * loose)
            return Offset(if (py <= 0) px else px.coerceIn(margin, COLS - margin), py)
        }
    }
}
