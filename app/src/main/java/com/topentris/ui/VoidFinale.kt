package com.topentris.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import com.topentris.audio.Effects
import com.topentris.game.COLS
import com.topentris.game.Piece
import com.topentris.game.ROWS
import kotlin.math.*
import kotlin.random.Random

@Composable
internal fun VoidFinale(
    motion: VoidFinaleMotion, field: Rect, foreground: Boolean, finished: Boolean,
    effects: Effects, finish: () -> Unit,
) {
    val visuals = LocalVisuals.current
    val insets = WindowInsets.safeDrawing
    val painter = remember(motion, visuals, insets) { FinalePainter(motion, visuals, insets) }
    val cue = if (motion.breach) motion.lead - .23f else null
    FinaleCanvas(field, foreground, finished, motion.duration, cue, effects, finish) { bounds, time ->
        painter.draw(this, bounds, time)
    }
}

private const val DEG = 57.29578f
private val white = Color.White
private fun Float.unit() = coerceIn(0f, 1f)
private fun square(x: Float) = x * x

private class FinalePainter(
    private val motion: VoidFinaleMotion,
    private val visuals: Visuals,
    private val insets: WindowInsets,
) {
    private val path = Path()
    private val gradients = Array(Piece.entries.size) { TileGradient() }
    private val noise = Random(714).let { random -> FloatArray(1800) { random.nextFloat() } }
    private val halo = Brush.radialGradient(listOf(white, Color.Transparent), Offset.Zero, 1f)
    private val red = Brush.radialGradient(listOf(Color(0xFFFF345E), Color.Transparent), Offset.Zero, 1f)

    private fun DrawScope.glow(at: Offset, radius: Float, opacity: Float, brush: Brush = halo) {
        if (opacity <= 0f) return
        withTransform({ translate(at.x, at.y); scale(radius, radius, Offset.Zero) }) {
            drawCircle(brush, 1f, Offset.Zero, opacity.unit())
        }
    }

    fun draw(scope: DrawScope, field: Rect, elapsed: Float) = with(scope) {
        val t = elapsed - motion.lead
        val breach = motion.breach
        // Pull back from the actual board to leave space for escaping blocks above the rim.
        val zoom = if (field.isEmpty) 1f else finaleEase(elapsed / motion.lead)
        val initial = fieldMetrics(field.width, field.height, breach)
        val target = min(size.width / 13.9f, size.height / (if (breach) 28.8f else 23.2f))
        val cell = initial.cell + (target - initial.cell) * zoom
        val center = lerp(field.center, Offset(size.width / 2, size.height / 2 + if (breach) 2.7f * cell else 0f), zoom)
        if (cell <= 0) return@with
        // Keep the live Digital Void star field visible.
        drawGameScrim(Color.Black.copy(alpha = .54f * zoom), insets)
        withTransform({ translate(center.x, center.y); scale(cell, cell, Offset.Zero) }) {
            if (breach) translate(-COLS / 2f, -ROWS / 2f) { rupture(t) } else singularity(t)
        }
    }

    private fun DrawScope.blocks(t: Float, core: Float = 0f) {
        val breach = motion.breach
        for (tile in motion.tiles) {
            if (t >= tile.end + (if (breach) .66f else 0f)) continue
            val tail = tile.position(t - (if (breach) .024f else .052f))
            val pos = tile.position(t)
            if (breach && (pos.y < -8.5f || pos.y > ROWS + .6f)) continue
            if (!breach && pos.getDistance() < core - .55f) continue
            val side = tile.scale
            val q = tile.progress
            val color = visuals.piece(tile.type)
            if (q > .1f) drawLine(color, tail, pos, side * .55f, alpha = .4f * q)
            val tilt = tile.angle
            val skew = sin(tilt * .85f) * .26f
            val pitch = sin(tilt * 1.27f) * .53f
            withTransform({
                translate(pos.x, pos.y)
                rotate(tilt * DEG, Offset.Zero)
                scale(side * (1 - abs(skew) * .75f), side * (1 - abs(pitch) * .54f), Offset.Zero)
            }) {
                if (q > .01f) {
                    drawRoundRect(lerp(color, Color.Black, .55f), Offset(-.46f + skew * .67f, -.46f + pitch * .36f),
                        Size(.92f,.92f), CornerRadius(.11f))
                }
                voidTile(-.5f, -.5f, 1f, color, false, cache = gradients[tile.type.ordinal])
                if (q > .01f) drawRoundRect(white, Offset(-.447f,-.447f), Size(.894f,.894f), CornerRadius(.1f),
                    style = Stroke(.032f), alpha = .15f + .55f * q * q)
            }
        }
    }

    private fun DrawScope.edge() {
        drawPath(path, white, style = Stroke(.15f), alpha = .16f)
        drawPath(path, white, style = Stroke(.04f))
    }

    private fun DrawScope.warning(y: Float, strength: Float) {
        if (strength <= .01f) return
        for (i in 0..COLS) glow(Offset(i.toFloat(), y), 2.2f, .42f * strength, red)
        drawLine(Color(0xFFFF809A), Offset(0f,y), Offset(COLS.toFloat(),y), .085f, alpha = strength)
    }

    private fun DrawScope.singularity(t: Float) {
        val dt = t - 3.43f
        if (dt >= .68f) return
        val power = finaleEase(t / .46f) * (1 - finaleEase((dt + .36f) / .36f))
        val radius = 1.21f * power * (1 + .031f * sin(t * 10) + .145f * finaleEase((dt + .64f) / .28f))
        if (power > 0) {
            glow(Offset.Zero, 9f, power * .10f)
            for (i in 0 until 240) {
                val q = (noise[i] + t * (.35f + .63f * noise[i+240])) % 1f
                val a = i * 2.4f + 4.6f * q * q
                val r = 12 - 11.25f * q
                val old = r + .04f + noise[i+480].pow(4) * .72f
                val start = a - (old - r) * q * .55f
                drawLine(white, Offset(cos(start),sin(start)) * old, Offset(cos(a),sin(a)) * r,
                    .011f + noise[i+720] * .021f, alpha = power * (.14f + .74f * noise[i+960]) * sin(q * PI.toFloat()).unit())
            }
        }
        blocks(t, radius)
        collapsingRim(t, power)
        translate(-COLS / 2f, -ROWS / 2f) { warning(0f, exp(-square((t + .276f) / .109f))) }
        if (radius > .002f) scale(radius, radius, Offset.Zero) {
            rotate(-15f + 4f * sin(2*t), Offset.Zero) { blackHole(t) }
        }
        if (dt > 0) {
            val wave = 1 - (1 - dt / .68f).pow(3)
            drawCircle(white, wave * 7, Offset.Zero, style = Stroke(.035f), alpha = (1-wave)*.82f)
        }
    }

    private fun DrawScope.collapsingRim(t: Float, power: Float) {
        if (t >= 3.33f) return
        path.rewind()
        // Map all four sides continuously, so the corners follow the same spiral.
        for (side in 0..3) for (i in 0..100) {
            val s = i / 50f - 1
            val u = when (side) { 0 -> s; 1 -> 1f; 2 -> -s; else -> -1f }
            val v = when (side) { 0 -> -1f; 1 -> s; 2 -> 1f; else -> -s }
            val k = square(u * v)
            val delay = .29f * v * v + .21f * k + .115f * u * v
            val ripple = (1-k) * power * .065f * sin(8 * (t + u + v))
            val q = ((t - 1.68f - delay) / 1.03f).unit()
            val r = (1 - finaleEase(q).pow(1.58f)) * (1 - .105f * finaleEase(q / .42f))
            val a = 3.85f * q.pow(2.56f)
            val x = u * COLS / 2 * (1 + ripple * .12f)
            val y = v * ROWS / 2 * (1 + ripple * .08f) * (1 - .51f * finaleEase((t - 1.53f - .30f*k) / .93f))
            val px = (x * cos(a) - y * sin(a)) * r
            val py = (x * sin(a) + y * cos(a)) * r
            if (side == 0 && i == 0) path.moveTo(px,py) else path.lineTo(px,py)
        }
        path.close()
        edge()
    }

    private fun DrawScope.blackHole(t: Float) {
        glow(Offset.Zero, 3.9f, .23f)
        glow(Offset.Zero, 1.9f, .37f)
        for (i in 0 until 150) {
            val k = noise[i]
            val disc = i < 100
            val r = if (disc) 1.04f + 2.15f*k*k else 1.07f + .47f*k*k
            val x = if (disc) r*1.18f else r
            val y = if (disc) r*.20f else r
            val a = t * (3 + noise[i+150]*3.5f) / r + 11*noise[i+300]
            drawArc(white, a * DEG, 26 + 145*noise[i+450], false, Offset(-x,-y), Size(2*x,2*y),
                style = Stroke(.01f + .024f*noise[i+600]), alpha = (1-k*.92f)*(.09f+.3f*noise[i+750]))
        }
        drawCircle(white, 1.085f, Offset.Zero, style = Stroke(.026f))
        drawCircle(white, 1.2f, Offset.Zero, style = Stroke(.011f), alpha = .68f)
        for (i in 0 until 26) {
            val r = 1.04f + square(noise[i+115])*2.45f
            drawArc(white, 0f, 180f, false, Offset(-r,-.19f*r), Size(2*r,.38f*r),
                style = Stroke(.011f + .024f*noise[i+819]), alpha = .46f/r)
        }
        glow(Offset(-1f,.07f), .57f, .87f)
        glow(Offset(1f,.02f), .67f, .81f)
        // Occlude even the near side of the disc and its highlights.
        drawCircle(Color.Black, 1.055f, Offset.Zero)
    }

    private fun DrawScope.rupture(t: Float) {
        val hit = if (t < 0) 0f else exp(-t * 10)
        val force = finaleEase(t / .09f) * (1 - finaleEase((t - motion.lastExit + .1f) / .56f))
        val pressure = finaleEase((t + .72f) / .34f) * (1 - finaleEase((t + .2f) / .4f))
        translate(hit * .105f * sin(t*111), hit * .175f * sin(t*83)) {
            drawRect(Color.Black, Offset.Zero, Size(COLS.toFloat(), ROWS.toFloat()), alpha = .62f)
            for (x in 1 until COLS) drawLine(white, Offset(x.toFloat(),0f), Offset(x.toFloat(),20f), .013f, alpha = .06f)
            for (y in 1 until ROWS) drawLine(white, Offset(0f,y.toFloat()), Offset(10f,y.toFloat()), .013f, alpha = .06f)
            path.rewind()
            for (side in -1..1 step 2) {
                val x = if (side < 0) 0f else COLS.toFloat()
                path.moveTo(x,0f)
                for (j in 1..140) {
                    val y = j / 7f
                    val w = pressure * .13f * exp(-square((y-19)/2)) + force * .035f * sin(y*1.7f + t*22) +
                        if (t > 0) .18f * exp(-square((y-37*t)/1.8f)) else 0f
                    path.lineTo(x + side*w,y)
                }
            }
            path.moveTo(0f,20f)
            path.lineTo(10f,20f)
            edge()
            if (force > 0) air(t, force)
            clipRect(-10f, -10f, 20f, ROWS.toFloat()) { blocks(t) }
            clipRect(0f, 0f, COLS.toFloat(), ROWS.toFloat()) { warning(ROWS.toFloat(), pressure) }
            val gap = 1.66f * finaleEase((t + .018f) / .059f)
            val pulse = exp(-abs(t)*10)
            val height = gap.unit() * (.135f + .20f*force + .25f*pulse)
            path.rewind()
            for (side in -1..1 step 2) {
                val x = motion.mouth + gap*side
                path.moveTo(if (side < 0) 0f else COLS.toFloat(), 0f)
                if (t > 0) {
                    path.lineTo(x+.65f*side,0f)
                    path.lineTo(x+.21f*side,-height*.7f)
                    path.lineTo(x+.12f*side,-height*.35f)
                }
                path.lineTo(x,-height)
                glow(Offset(x,-height),1.4f,.58f*force+pulse*.55f)
                glow(Offset(x,-height),.38f,force+pulse)
            }
            edge()
            if (t > 0 && t < .67f) for (i in 0 until 108) {
                val x = motion.mouth + (noise[i+75]-.5f)*2.92f + (noise[i+146]*30-15)*t
                val y = -(2 + noise[i+654]*20)*t - .6f*t*t
                val at = Offset(x,y)
                val dir = Offset(cos(i+t*11),sin(i+t*11))
                drawLine(white, at, at + dir * (if (i<14) .36f else .085f), if (i<14) .065f else .031f,
                    alpha = 1 - finaleEase((t-.085f)*1.72f))
            }
            glow(Offset(motion.mouth,0f), 5f, hit*.86f)
            glow(Offset(motion.mouth,0f), 3f, force*.125f)
        }
    }

    private fun DrawScope.air(t: Float, force: Float) {
        for (i in 0 until 300) {
            val d = (noise[i]-.5f)*9.8f
            val q = (noise[i+300] + t*(.75f + noise[i+600]*1.5f)) % 1f
            fun point(a: Float): Offset {
                val y = 20 - 29*a.pow(1.65f)
                val x = motion.mouth + d*(.22f + .78f*finaleEase(y/12)) + max(0f,-y)*d*.096f
                return Offset(x,y)
            }
            val at = point(q)
            val tail = point(max(0f,q-.006f-.045f*noise[i+900].pow(3)))
            drawLine(Color(0xFFC3E7FF),at,tail,.012f+.016f*noise[i+1200],
                alpha = force*(.14f+.50f*noise[i+1500])*((20-at.y)/4).unit()*((at.y+7)/3).unit())
        }
    }
}
