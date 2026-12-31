package com.topentris.ui

import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import com.topentris.game.COLS
import com.topentris.game.Piece
import com.topentris.game.ROWS
import kotlin.math.*

private const val WIDTH = COLS.toFloat()
private const val HEIGHT = ROWS.toFloat()
private const val DEG = 57.29578f
private const val RISE = .31f
private const val OPEN = 1.19f
private const val FLIP = .59f
private val seam = intArrayOf(5, 5, 4, 4, 5, 6, 6, 5, 5, 4, 4, 4, 5, 6, 6, 5, 4, 4, 5, 5, 5)

private fun noise(seed: Int) = (abs(sin(seed * 61.719 + 41.83) * 79801.75) % 1).toFloat()
private fun easeOut(t: Float): Float {
    val left = 1f - t.coerceIn(0f, 1f)
    return 1f - left * left * left
}

// Cell coordinates and seconds. Choose the half and the release time once,
// using the row after the lift so no tile can jump across the opening seam.
internal class MonolithFinaleMotion(board: FinaleBoard) {
    val rows = board.rows
    val split = rows > 0
    val tiles = buildList {
        board.forEachTile { x, y, piece, headroom ->
            add(Tile(x, y, piece, min(rows, headroom)))
        }
    }

    fun lift(t: Float) = rows * finaleEase((t - RISE) / .34f)

    class Tile(col: Int, row: Int, val piece: Piece, private val travel: Int) {
        val id = row * COLS + col
        val x = col + .5f
        val y = row + .5f
        val raised = y - travel
        private val gap = x - seam[(row - travel).coerceIn(0, ROWS - 1)]
        val side = if (gap < 0) -1 else 1
        val release = .25f + abs(gap) * .078f + raised * .026f + noise(id + 23) * .31f
        val vx = -side * (3 + noise(id + 63) * 6)
        val vy = -3.1f - noise(id) * 6
        val spin = (noise(id + 81) - .5f) * 12
        val flipAt = FLIP + row * .096f + abs(x - 4.5f) * .063f

        fun lifted(distance: Float) = y - min(distance, travel.toFloat())
    }
}

internal class MonolithFinale(
    board: FinaleBoard, private val v: Visuals, private val atlas: ImageBitmap, prikol: Boolean,
) {
    private val motion = MonolithFinaleMotion(board)
    private val survival = board.snap.survival != null
    val duration = 3.8f
    val riseCue = if (motion.split) RISE else null
    private val field = if (prikol) Color(0xFF301034) else v.field
    private val grid = if (prikol) Color(0xFF6C2769) else v.grid
    private val rim = Brush.verticalGradient(
        listOf(Color(0xFF4B6396), Color(0xFF283D68), Color(0xFF425989)), 0f, HEIGHT,
    )
    private val gold = v.accent
    private val halo = Brush.radialGradient(listOf(gold, gold.copy(alpha = 0f)), Offset.Zero, 1f)
    private val pressure = Brush.verticalGradient(listOf(gold.copy(alpha = 0f), gold), HEIGHT - 2, HEIGHT)
    private val halves = if (motion.split) listOf(half(-1), half(1)) else emptyList()

    private fun half(side: Int) = Path().apply {
        val outer = if (side < 0) -1f else WIDTH + 1
        moveTo(outer, -1f)
        lineTo(seam.first().toFloat(), -1f)
        for (row in 0 until ROWS) {
            lineTo(seam[row].toFloat(), row.toFloat())
            lineTo(seam[row].toFloat(), row + 1f)
        }
        lineTo(seam.last().toFloat(), HEIGHT + 1)
        lineTo(outer, HEIGHT + 1)
        close()
    }

    fun draw(scope: DrawScope, bounds: Rect, time: Float) = with(scope) {
        val start = fieldMetrics(bounds.width, bounds.height, survival)
        val zoom = if (bounds.isEmpty) 1f else finaleEase(time / .43f)
        val target = min(size.width / 16.28f, size.height / 25.76f)
        val cell = start.cell + (target - start.cell) * zoom
        if (cell <= 0f) return@with
        val at = lerp(bounds.center, center, zoom)
        withTransform({
            translate(at.x, at.y)
            scale(cell, cell, Offset.Zero)
            translate(-WIDTH / 2, -HEIGHT / 2)
            fun shake(age: Float, speed: Float) {
                if (age < 0f || age > .31f) return
                val amplitude = .135f * (1 - finaleEase(age / .31f))
                translate(amplitude * cos(speed * age), amplitude * sin(speed * age * 1.5f))
            }
            shake(time - if (motion.split) .57f else FLIP, 65f)
            if (motion.split) shake(time - 1.25f, 49f)
        }) {
            if (motion.split) split(time) else domino(time)
        }
    }

    private fun DrawScope.well(alpha: Float = 1f) {
        if (alpha <= 0f) return
        drawRoundRect(rim, Offset(-.16f, -.16f), Size(WIDTH + .32f, HEIGHT + .32f), CornerRadius(.21f), alpha)
        drawRect(field, Offset.Zero, Size(WIDTH, HEIGHT), alpha)
        for (j in 1 until ROWS) drawLine(grid, Offset(0f, j.toFloat()), Offset(WIDTH, j.toFloat()), .027f, alpha = alpha)
        for (i in 1 until COLS) drawLine(grid, Offset(i.toFloat(), 0f), Offset(i.toFloat(), HEIGHT), .027f, alpha = alpha)
    }

    private fun DrawScope.tile(x: Float, y: Float, p: Piece, size: Float = 1f, hot: Float = 0f, alpha: Float = 1f) {
        if (size < .008f || alpha <= 0f) return
        monolithTile(atlas, p.ordinal, x - size / 2, y - size / 2, size, alpha)
        if (hot > 0f) drawRect(Color(0xFFFFFCEA), Offset(x - .49f * size, y - .49f * size),
            Size(.98f * size, .98f * size), alpha = hot * alpha)
    }

    private fun DrawScope.glow(x: Float, y: Float, radius: Float, alpha: Float) {
        if (alpha <= 0f) return
        withTransform({ translate(x, y); scale(radius, radius, Offset.Zero) }) {
            drawCircle(halo, 1f, Offset.Zero, alpha)
        }
    }

    private fun DrawScope.split(time: Float) {
        val impact = time - .57f
        val open = max(0f, time - OPEN)
        if (open == 0f) {
            well()
            val lift = motion.lift(time)
            clipRect(0f, 0f, WIDTH, HEIGHT) {
                for (block in motion.tiles) {
                    val y = block.lifted(lift)
                    if (y > -.5f && y < HEIGHT + .5f)
                        tile(block.x, y, block.piece, hot = if (block.y > HEIGHT) .26f else 0f)
                }
            }
            val warning = (.82f + .18f * sin(25 * time)) * (1 - finaleEase((time - .48f) / .24f))
            if (warning > 0f) drawSurvivalScale(0f, HEIGHT, 1f, motion.rows, motion.rows, v, 0f, warning)
            val pulse = finaleEase((time - .27f) / .27f) * (1 - finaleEase((time - .62f) / .49f))
            drawRect(pressure, Offset(0f, HEIGHT - 2), Size(WIDTH, 2f), .43f * pulse)
            drawRect(gold, Offset(0f, HEIGHT - .08f), Size(WIDTH, .19f), pulse)
            if (impact > 0) fracture(impact, open)
        } else {
            val drop = max(0f, open - .76f)
            val shift = .29f * finaleEase(open / .79f) + 1.72f * drop
            val angle = .221f * easeOut(open / .94f) + drop * .26f
            for (index in halves.indices) {
                val side = 2 * index - 1
                withTransform({
                    translate(side * shift, drop * drop * 5.9f)
                    rotate(side * angle * DEG, Offset(WIDTH / 2, HEIGHT))
                }) {
                    clipPath(halves[index]) { well() }
                    for (block in motion.tiles) {
                        if (block.raised < 0 || block.side != side) continue
                        val age = open - block.release
                        if (age <= 0) tile(block.x, block.raised, block.piece,
                            hot = if (block.y > HEIGHT) .26f else 0f)
                        else spill(block, age)
                    }
                    fracture(impact, open)
                }
            }
            burst(5f, 0f, open, 28, 35, 1.2f)
        }
        for (i in 0..4) burst(5f, 19f - 4 * i, impact - .098f * i - .03f, 27 + i, 10, .48f)
    }

    private fun DrawScope.fracture(impact: Float, open: Float) {
        val alpha = 1 - finaleEase((open - .25f) / .73f)
        if (alpha <= 0f) return
        val tip = HEIGHT * (1 - finaleEase(impact / .67f))
        for (row in 0 until ROWS) {
            if (row + 1 < tip) continue
            val x = seam[row].toFloat()
            val start = Offset(x, max(tip, row.toFloat()))
            val end = Offset(x, row + 1f)
            drawLine(gold, start, end, .22f, alpha = alpha * .52f)
            drawLine(Color.White, start, end, .075f, alpha = alpha)
            drawLine(gold, end, Offset(seam[row + 1].toFloat(), row + 1f), .16f, alpha = alpha)
        }
        val x = seam[tip.toInt()].toFloat()
        glow(x, tip, 2f, .45f * alpha)
        monolithStar(Offset(x, tip), .7f, Color.White, alpha)
    }

    private fun DrawScope.spill(block: MonolithFinaleMotion.Tile, age: Float) {
        val alpha = 1 - finaleEase((age - .83f) / .59f)
        if (alpha <= 0) return
        val x = block.x + age * block.vx
        val y = block.raised + age * (block.vy + age * 15)
        val k = 1 - .43f * finaleEase((age - .37f) / .94f)
        rotate(age * block.spin * DEG, Offset(x, y)) {
            tile(x, y, block.piece, k, .32f * (1 - finaleEase(age / .18f)), alpha)
        }
        if (block.id % 3 == 0) monolithStar(Offset(x + .5f, y - .48f), .18f, gold, 1 - finaleEase(age / .72f))
    }

    private fun DrawScope.domino(time: Float) {
        val u = time - FLIP
        well(1 - finaleEase((u - 2.24f) / .72f))
        val warning = finaleEase((time - .18f) / .18f) * (1 - finaleEase((time - .65f) / .31f))
        if (warning > 0f) {
            glow(4.5f, 0f, 3.8f, warning * .4f)
            drawRect(gold, Offset(-.1f, -.14f), Size(10.2f, .15f), warning)
            for (col in 3..5) {
                drawRect(Color(0xFFFFF5C8), Offset(col + .04f, .06f), Size(.92f, .30f), .8f * warning)
                drawRect(Color(0xFF753E5A), Offset(col + .1f, .11f), Size(.8f, .2f), .8f * warning)
            }
        }
        for (block in motion.tiles) {
            val age = time - block.flipAt
            if (age <= 0f) tile(block.x, block.y, block.piece, hot = .35f * finaleEase((age + .16f) / .16f))
            else if (age < .82f) flip(block, age)
        }
        if (u < 0) return
        for (i in 0 until COLS) {
            val y = (u - abs(i - 4) * .063f) / .096f
            val a = finaleEase((y + 1) / 2) * (1 - finaleEase((y - 19) / 3))
            glow(i + .5f, y + .55f, 1.52f, .28f * a)
            if (i % 3 == 0) monolithStar(Offset(i + .5f, y + .52f), .26f, Color.White, a)
        }
        burst(4.5f, .3f, u, 9, 21, .9f)
        burst(5f, 19.75f, u - 2.29f, 13, 36, 1.65f)
    }

    // Project the front and top faces as the tile tips over its bottom edge.
    private fun DrawScope.flip(block: MonolithFinaleMotion.Tile, age: Float) {
        val progress = min(1f, age / .48f)
        val angle = progress * PI.toFloat() * .98f
        val fold = cos(angle)
        val z = sin(angle)
        val dx = block.x - 4.5f
        val fall = max(age - .44f, 0f)
        val x = block.x + dx * finaleEase(age / .94f) * .22f
        val y = block.y + .5f - .5f * fold + fall * fall * 9
        val w = (1 + .22f * z) * (1 - finaleEase((age - .3f) / .52f))
        if (w > .008f) withTransform({
            translate(x, y)
            rotate(dx * .054f * progress * DEG, Offset.Zero)
        }) {
            val depth = .38f * z * w
            val top = Offset(-.49f * w, -.49f * w * abs(fold) - depth)
            val shade = lerp(v.piece(block.piece), Color(0xFF050B20), .38f)
            drawRect(shade, top, Size(.98f * w, depth + .03f))
            if (abs(fold) > .004f) scale(1f, fold, Offset.Zero) {
                tile(0f, 0f, block.piece, w, .35f * (1 - progress))
            }
        }
        val k = (age - .25f) / .51f
        if (k <= 0f || k >= 1f) return
        val a = noise(block.id) * (2 * PI.toFloat())
        val star = Offset(block.x + cos(a) * k * 1.4f, block.y + 1 + sin(a) * k - k * .62f + k * k * 3)
        monolithStar(star, .22f * (1 - k), if (block.id % 2 == 0) Color.White else gold)
        val chip = Offset(block.x - cos(a) * k * 1.7f, block.y + 1 - sin(a) * k + k * k * 1.3f)
        rotate(k * a * DEG, chip) { tile(chip.x, chip.y, block.piece, .29f * (1 - k)) }
    }

    private fun DrawScope.burst(x: Float, y: Float, age: Float, seed: Int, count: Int, power: Float) {
        if (age < 0f || age > 1.15f) return
        val flash = max(0f, 1 - age / .35f)
        glow(x, y, 3 * power, .6f * flash)
        if (flash > 0) monolithStar(Offset(x, y), 1.1f * power * flash, Color.White, flash)
        for (j in 0 until count) {
            val id = seed * 139 + j
            val u = age / (.42f + noise(id + 8) * .73f)
            if (u >= 1) continue
            val a = noise(id + 2) * 2 * PI.toFloat()
            val r = (.6f + noise(id + 5) * 3.35f) * power * easeOut(u * .75f)
            val at = Offset(x + r * cos(a), y + r * sin(a) + u * u * 2.15f - 1.24f * u)
            val s = (.09f + .24f * noise(id + 41)) * (1 - u * .65f)
            rotate(a * u * DEG, at) {
                if (j % 3 != 0) monolithStar(at, s, gold, 1 - u * u)
                else tile(at.x, at.y, Piece.playable[j % Piece.playable.size], s * 1.3f, alpha = 1 - u * u)
            }
        }
    }
}
