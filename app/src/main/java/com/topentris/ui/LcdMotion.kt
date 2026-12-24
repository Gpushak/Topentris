package com.topentris.ui

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import com.topentris.game.*
import kotlin.math.*

internal fun dropOffsets(distance: Int): List<Int> {
    val count = ((distance + 1) / 2).coerceIn(0, 5)
    return List(count) { ((it + 1f) * distance / count).roundToInt() }
}

internal const val LCD_FRAME_MS = 125L

internal class LcdMotion(val city: ImageBitmap, private val salute: LcdSalute) {
    var fillRows by mutableIntStateOf(0)
    var frozen = LcdPulse()
    private val trails = LcdTrails()

    fun advance(ms: Float) {
        salute.advance(ms)
        trails.advance(ms)
    }

    fun step(before: GameSnapshot, after: GameSnapshot, distance: Int, placement: List<Cell>) {
        if (after.clearedLines == 4) salute.launch()
        trails.step(before, after, distance, placement)
    }

    fun draw(scope: DrawScope, origin: Offset, cell: Float, v: Visuals) = with(scope) {
        clipRect(origin.x, origin.y, origin.x + cell * COLS, origin.y + cell * ROWS) {
            trails.draw(this, origin, cell, v)
            salute.draw(this, origin, cell)
        }
    }
}

internal class LcdTrails {
    private var clock by mutableFloatStateOf(0f)
    private data class Echo(val cells: List<Cell>, val piece: Piece, val start: Float, val alpha: Float, val drop: Boolean = false)
    private val echoes = mutableListOf<Echo>()

    val count get() = echoes.size

    fun advance(ms: Float) {
        if (echoes.isEmpty()) return
        clock += ms
        echoes.removeAll { clock - it.start >= if (it.drop) DROP_TRAIL_MS else LCD_FRAME_MS.toFloat() }
    }

    fun step(before: GameSnapshot, after: GameSnapshot, distance: Int, placement: List<Cell>) {
        // A rise stays in the snapshot until the next wave. Only suppress movement on the rise itself.
        if (before.survivalRise != after.survivalRise) {
            echoes.clear()
            return
        }
        if (after.clearedRowContents.isNotEmpty()) {
            echoes.removeAll { echo -> echo.cells.any { cell -> after.clearedRowContents.any { it.y == cell.y } } }
        }
        val piece = before.activeType ?: return
        if (distance > 0 && placement.isNotEmpty()) {
            dropOffsets(distance).forEachIndexed { i, offset ->
                val trail = placement.map { Cell(it.x, it.y - offset) }
                    .filterNot { cell -> after.clearedRowContents.any { it.y == cell.y } }
                if (trail.isNotEmpty()) echoes += Echo(trail, piece, clock,
                    .37f - .065f*i, drop = true)
            }
        } else if (Feedback.LOCK !in after.feedback && after.activeType == piece &&
            before.active != after.active && before.holdUsed == after.holdUsed) {
            echoes += Echo(before.active - after.active.toSet(), piece, clock, .14f)
        }
    }

    fun draw(scope: DrawScope, origin: Offset, cell: Float, v: Visuals) = with(scope) {
        val now = clock
        for (echo in echoes.asReversed()) {
            // A moving cell leaves a full LCD imprint for one tick. Only hard drops fade.
            val alpha = if (echo.drop) echo.alpha * (1f - (now - echo.start) / DROP_TRAIL_MS).coerceIn(0f, 1f)
                else echo.alpha
            for (p in echo.cells) if (p.y in 0 until ROWS) {
                block(origin.x+p.x*cell, origin.y+p.y*cell, cell, echo.piece, v, null, opacity = alpha)
            }
        }
    }
}

private data class Rocket(val x: Int, val y: Int, val burst: Int, val radius: Int)

// Original 360 x 610 drawing, with the board beginning at x = 27.
private val rockets = listOf(Rocket(69, 118, 10, 53), Rocket(292, 165, 13, 43), Rocket(115, 75, 16, 32))
private val shades = listOf(Color(0xFFD5E4C9), Color(0xFFA9C58A), Color(0xFF839E6B), Color(0xFF53694B), Color(0xFF394936))

internal class LcdSalute {
    private var elapsed = 0f
    var frame by mutableFloatStateOf(28f)
        private set

    fun launch() {
        elapsed = 0f
        frame = 6f
    }

    fun advance(ms: Float) {
        if (frame >= 28) return
        elapsed += ms
        // Preserve the original 12 fps trajectory while sampling it 16 times per second.
        frame = 6f + floor(elapsed * 16 / 1000) * .75f
    }

    fun draw(scope: DrawScope, origin: Offset, cell: Float) = with(scope) {
        if (frame >= 28) return@with
        val scale = cell / 30.5f
        val dot = round(3 * scale).coerceAtLeast(1f)
        fun spark(x: Int, y: Int, shade: Int, height: Float = dot) {
            val pos = Offset(round(origin.x + (x - 27) * scale), round(origin.y + y * scale))
            drawRect(shades[shade], pos, Size(dot, height))
        }
        for (rocket in rockets) {
            val age = frame - rocket.burst
            if (age >= -4f && age < 0f) spark(rocket.x, rocket.y - (age * 31).roundToInt(), 1, round(7 * scale))
            if (age < 0f || age >= 12f) continue
            for (ray in 0 until 14) {
                val angle = ray * PI / 7
                for (tail in 0..min(2, age.toInt())) {
                    val t = age - tail
                    val r = rocket.radius * (1 - (1 - t / 14.0).pow(3)) * if (ray % 2 == 0) 1.0 else .82
                    val dx = (sin(angle) * r / 3).roundToInt() * 3
                    val dy = ((cos(angle) * r + t * t * .28) / 3).roundToInt() * 3
                    spark(rocket.x + dx, rocket.y + dy, min(4, age.toInt() / 4 + tail))
                }
            }
        }
    }
}
