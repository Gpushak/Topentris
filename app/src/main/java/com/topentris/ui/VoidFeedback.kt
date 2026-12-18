package com.topentris.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import com.topentris.game.Cell
import com.topentris.game.COLS
import com.topentris.game.ROWS
import kotlin.math.exp
import kotlin.math.min
import kotlin.random.Random

private const val SERIES_MS = 3000f
private const val DUST_MS = 1340f

internal class VoidFeedback {
    private var landed = emptyList<Cell>()
    private var shineMs by mutableFloatStateOf(0f)
    private var duration = 0f
    private val trails = mutableStateListOf<VoidDrop>()
    internal val trailCount get() = trails.size
    private val gains = mutableStateListOf<VoidGain>()

    fun advance(ms: Float) {
        if (shineMs < duration) shineMs += ms
        for (trail in trails) trail.age += ms
        while (trails.firstOrNull()?.expired == true) trails.removeAt(0)
        for (gain in gains) gain.age += ms
        while (gains.firstOrNull()?.expired == true) gains.removeAt(0)
    }

    fun land(cells: List<Cell>, clearing: Boolean, dropDistance: Int) {
        if (dropDistance > 0 && cells.isNotEmpty()) {
            if (trails.size >= 3) trails.removeAt(0)
            trails.add(VoidDrop(cells, dropDistance))
            duration = 0f
            return
        }
        landed = cells
        shineMs = 0f
        // Before compaction the row renderer still shows every cell at its original position.
        duration = if (clearing) 155f else 290f
    }

    fun drawTrails(scope: DrawScope, origin: Offset, cell: Float) {
        for (trail in trails) trail.draw(scope, origin, cell)
    }

    fun award(points: Int) {
        val previous = gains.lastOrNull()?.takeIf { it.canMerge }
        if (previous != null) gains.removeAt(gains.lastIndex)
        gains.add(VoidGain(points, previous))
    }

    fun drawLanding(scope: DrawScope, origin: Offset, cell: Float, rise: Float) = with(scope) {
        if (shineMs >= duration) return@with
        val t = shineMs / duration
        val strength = (1f - t) * (1f - t)
        val side = cell * .93f
        for (block in landed) {
            if (block.y !in 0 until ROWS) continue
            val pos = origin + Offset((block.x + .035f) * cell, (block.y + .035f) * cell + rise)
            val light = Brush.verticalGradient(
                0f to Color.White.copy(alpha = .05f * strength),
                .72f to Color.White.copy(alpha = .22f * strength),
                1f to Color.White.copy(alpha = .74f * strength),
                startY = pos.y, endY = pos.y + side,
            )
            drawRoundRect(light, pos, Size(side, side), CornerRadius(cell * .12f))
        }
    }

    fun drawGains(scope: DrawScope, origin: Offset, cell: Float, kick: Float, freeRows: Float) {
        for (gain in gains) {
            val baseline = gain.baseline(freeRows) ?: continue
            gain.draw(scope.drawContext.canvas.nativeCanvas, origin, cell, kick, baseline)
        }
    }
}

internal class VoidGain(points: Int, previous: VoidGain? = null) {
    val total: Int = (points.toLong() + (previous?.total ?: 0)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val count: Int = (previous?.count ?: 0) + 1
    var age by mutableFloatStateOf(0f)
    val canMerge get() = age < SERIES_MS
    val expired get() = age >= SERIES_MS + DUST_MS

    // Reserve two empty rows below the underline, including the maximum beat scale.
    fun baseline(freeRows: Float): Float? {
        val bottom = if (count > 1) 1.35f else .5f
        val start = freeRows - 2f - bottom
        if (start < 2f) return null
        return (start - min(age / SERIES_MS, 1f) * .73f).coerceAtLeast(2f)
    }

    private val text = "+" + formatScore(total)
    private val label = "С Е Р И Я  × $count"
    private val paint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
            textSize = 48f
        }
    }
    private val width by lazy { paint.measureText(text) }
    private val particles by lazy { sampleDigits() }

    // Rasterize only at breakup. Positions are sampled from the same glyphs as the live score.
    private fun sampleDigits(): FloatArray {
        val w = width.toInt() + 8
        val mask = Bitmap.createBitmap(w, 64, Bitmap.Config.ALPHA_8)
        paint.alpha = 255
        Canvas(mask).drawText(text, w / 2f, 50f, paint)
        val random = Random(total)
        val dots = FloatArray(((w + 1) / 2) * 32 * 4)
        var n = 0
        for (y in 0 until 64 step 2) for (x in 0 until w step 2) {
            if (mask.getPixel(x, y) ushr 24 < 90) continue
            dots[n++] = x - w / 2f
            dots[n++] = y - 50f
            dots[n++] = random.nextFloat() * 122f - 61f
            dots[n++] = random.nextFloat() * 108f - 78f
        }
        mask.recycle()
        return dots.copyOf(n)
    }

    fun draw(canvas: Canvas, origin: Offset, cell: Float, kick: Float, baseline: Float) {
        val breakup = ((age - SERIES_MS) / DUST_MS).coerceIn(0f, 1f)
        val pulse = 1f + .10f * kick + .18f * exp(-age / 115f)
        val zoom = min(cell / 30f, cell * 6.5f / width) * pulse *
            (if (count == 1) (.55f + .45f * (age / 95f).coerceAtMost(1f)) else 1f)
        canvas.save()
        canvas.translate(origin.x + cell * COLS / 2, origin.y + cell * baseline)
        canvas.scale(zoom, zoom)
        if (breakup < .16f) {
            paint.alpha = (255 * (1f - breakup / .16f)).toInt()
            canvas.drawText(text, 0f, 0f, paint)
            if (count > 1) {
                paint.textSize = 12f
                canvas.drawText(label, 0f, 21f, paint)
                paint.textSize = 48f
            }
            val half = 18f + 14f * min(count - 1, 3) + kick * 6f
            val top = if (count > 1) 28f else 9f
            canvas.drawRect(-half, top, half, top + 1.4f, paint)
        }
        if (breakup > 0f) {
            val dots = particles
            paint.alpha = (255 * min(1f, breakup / .16f) * (1f - breakup)).toInt()
            for (i in dots.indices step 4) {
                canvas.drawCircle(dots[i] + dots[i+2] * breakup,
                    dots[i+1] + dots[i+3] * breakup - 75f * breakup * breakup, 1.1f, paint)
            }
        }
        canvas.restore()
    }
}
