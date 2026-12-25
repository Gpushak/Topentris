package com.topentris.ui

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.*
import com.topentris.game.*
import kotlin.math.*
import kotlin.random.Random

internal class VoidFieldCache {
    val tiles = Array(ROWS * COLS) { TileGradient() }
    val strip = Path()
    val waves = FloatArray(81)
    val envelope = FloatArray(81) { sin(it * PI.toFloat() / 80) }
}

// Keep the exact screen-space gradient, including movement during line clears.
internal class TileGradient {
    private var center = Offset.Unspecified
    private var side = 0f
    private var base = Color.Unspecified
    private var highlight = Color.Unspecified
    private var brush: Brush? = null

    fun get(at: Offset, size: Float, color: Color, light: Color): Brush {
        if (center == at && side == size && base == color && highlight == light) {
            brush?.let { return it }
        }
        center = at
        side = size
        base = color
        highlight = light
        return tileBrush(at, size, color, light).also { brush = it }
    }
}

private fun tileBrush(center: Offset, side: Float, color: Color, light: Color) =
    Brush.radialGradient(listOf(light, color, lerp(color, Color.Black.copy(alpha = color.alpha), .32f)),
        center, side * .74f)

internal fun DrawScope.voidTile(x: Float, y: Float, cell: Float, color: Color, ghost: Boolean,
                                beat: Float = 0f, cache: TileGradient? = null) {
    val gap = cell*.035f
    val side = cell-2*gap
    val radius = CornerRadius(cell*.12f)
    val pos = Offset(x+gap,y+gap)
    val bounds = Size(side,side)
    if (ghost) {
        drawRoundRect(lerp(color,Color.White,.32f),pos,bounds,radius,style=Stroke(cell*.038f))
        return
    }
    val center = pos+Offset(side*.45f,side*.4f)
    val light = lerp(color, Color.White, beat * .3f)
    val brush = cache?.get(center, side, color, light) ?: tileBrush(center, side, color, light)
    drawRoundRect(brush,pos,bounds,radius)
}

internal fun DrawScope.voidEdge(origin: Offset, bounds: Size, frame: VoidFrame?, cache: VoidFieldCache) {
    val strip = cache.strip
    strip.reset()
    val line = 1.dp.toPx()
    val kick = frame?.score?.get("kick")
    val now = frame?.ms ?: 0
    val last = kick?.index(now) ?: -1
    val waves = cache.waves
    waves.fill(0f)
    if (kick != null) for (index in last downTo max(0,last-4)) {
        val hit = kick.keys[index]
        val progress = (now-hit.ms)/720f
        if (progress > 1f) break
        for (j in waves.indices) {
            val d = (j/80f-progress)*11
            waves[j] += exp(-d*d)*hit.value*(frame.rim)*cache.envelope[j]
        }
    }
    for (sign in -1..1 step 2) {
        val edge = if (sign < 0) origin.x else origin.x+bounds.width
        strip.moveTo(edge,origin.y+bounds.height)
        for (j in waves.indices) {
            strip.lineTo(edge+sign*(line+waves[j]*bounds.width*.033f), origin.y+bounds.height*(1-j/80f))
        }
        strip.lineTo(edge,origin.y)
        strip.close()
    }
    val ink = Color.White
    drawPath(strip,ink.copy(alpha=.13f),style=Stroke(line*4))
    drawPath(strip,ink)
    drawLine(ink,origin,origin+Offset(bounds.width,0f),line)
    drawLine(ink,origin+Offset(0f,bounds.height),origin+Offset(bounds.width,bounds.height),line)
}

// Both ends of a cleared row emit light along the frame, never over the active piece.
private fun DrawScope.drawClearPulse(origin: Offset, cell: Float, row: Float, elapsed: Long) {
    val t = elapsed / 780_000_000f
    if (t !in 0f..1f) return
    val alpha = (1f - t * t) * min(1f, t * 10f)
    val halfWidth = cell * COLS / 2
    val y = origin.y + cell * row
    val line = 1.dp.toPx()
    for (side in -1..1 step 2) {
        val x = origin.x + halfWidth + side * (halfWidth + line)
        for (end in listOf(origin.y + line, origin.y + ROWS * cell - line)) {
            val path = Path().apply {
                moveTo(x, y)
                lineTo(x, end)
                lineTo(origin.x + halfWidth, end)
            }
            val measure = PathMeasure().apply { setPath(path, false) }
            val segment = Path()
            val length = measure.length
            val head = (length + cell * 3) * t
            measure.getSegment(max(0f, head - cell * 3), min(length, head), segment, true)
            drawPath(segment, Color.White.copy(alpha = alpha * .16f), style = Stroke(line * 8))
            drawPath(segment, Color.White.copy(alpha = alpha * .35f), style = Stroke(line * 4))
            drawPath(segment, Color.White.copy(alpha = alpha), style = Stroke(line * 2))
        }
    }
}

internal class VoidDust(rows: List<ClearedRow>) {
    private val pulseRow = rows.filter { it.y in 0 until ROWS }.map { it.y + .5f }.average().toFloat()
    var elapsed by mutableLongStateOf(0L)
    val particleAgeMs get() = (elapsed - CLEAR_DURATION_NS) / 1e6f
    private val random = Random(rows.hashCode())
    private val particles = FloatArray(rows.size*COLS*120*6)
    init {
        // Interleaved position, velocity, life and point size in grid units.
        for (i in particles.indices step 6) {
            val a = random.nextFloat()*6.283185f
            val speed = .6f+random.nextFloat()*3.8f
            val x = (i/720)%COLS + random.nextFloat()
            particles[i] = x
            particles[i+1] = rows[i/(720*COLS)].y + random.nextFloat()
            particles[i+2] = cos(a)*speed + (x-5)*.28f
            particles[i+3] = sin(a)*speed*.6f
            particles[i+4] = 1750+random.nextFloat()*1250
            particles[i+5] = .018f+.045f*random.nextFloat()
        }
    }
    fun draw(scope: DrawScope, origin: Offset, cell: Float) = with(scope) {
        if (pulseRow.isFinite()) drawClearPulse(origin, cell, pulseRow, elapsed)
        val age = particleAgeMs
        if (age < 0f) return@with
        for (i in particles.indices step 6) {
            val t = age/particles[i+4]
            if (t>=1) continue
            val u = 1-exp(-5*t)
            val x = particles[i]+particles[i+2]*u+.4f*t*sin(t*18+i)
            val y = particles[i+1]+particles[i+3]*u-t*3.6f
            drawCircle(Color.White.copy(alpha=.83f*(1-t)*(1-t)),cell*particles[i+5]*(1-.55f*t)/2,
                origin+Offset(x*cell,y*cell))
        }
    }
}

internal fun DrawScope.whiteClear(row: ClearedRow, start: Offset, cell: Float, progress: Float, visuals: Visuals) {
    val t = (progress*160/105).coerceAtMost(1f)
    row.pieces.forEachIndexed { col, piece ->
        val x = start.x+col*cell
        voidTile(x,start.y,cell,visuals.piece(piece),false)
        drawRoundRect(Color.White.copy(alpha=t*(2-t)),Offset(x+cell*.035f,start.y+cell*.035f),
            Size(cell*.93f,cell*.93f),CornerRadius(cell*.12f))
    }
}
