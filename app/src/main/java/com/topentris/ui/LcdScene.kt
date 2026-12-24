package com.topentris.ui

import android.animation.ValueAnimator
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.topentris.R
import com.topentris.audio.Soundtrack
import kotlinx.coroutines.*
import kotlin.math.*

internal data class LcdPulse(val time: Float = 0f, val power: Float = .35f, val wave: Float = -1f)
internal val LocalLcdMusic = staticCompositionLocalOf<LcdMusic?> { null }

internal class LcdMusic {
    var meter by mutableStateOf(LcdPulse())
        private set
    var menu by mutableStateOf(LcdPulse())
        private set
    var city by mutableStateOf(LcdPulse())
        private set
    private var previous = -1L

    fun sample(tick: Long, pulse: LcdPulse) {
        meter = pulse
        if (previous < 0 || tick / 2 != previous / 2) menu = pulse
        if (previous < 0 || tick / 3 != previous / 3) city = pulse
        else if (city.wave != pulse.wave) city = city.copy(wave = pulse.wave)
        previous = tick
    }
}

internal fun lcdPulse(score: VoidScore?, ms: Int, time: Float): LcdPulse {
    if (score == null) return LcdPulse(time, .42f + .18f * sin(time * 1.6f))
    val drops = score["drop"]
    var i = drops.index(ms)
    // Keep an existing wave alive when a second cue lands during its ascent.
    while (i > 0 && ms - drops.keys[i].ms <= 2500 && drops.keys[i].ms - drops.keys[i-1].ms < 5000) i--
    val age = drops.keys.getOrNull(i)?.let { ms - it.ms } ?: -1
    val wave = if (age in 0..2500) age / 2500f else -1f
    val power = .12f + .35f * score["energy"].sample(ms) + .25f * score["bass"].sample(ms) +
        .28f * score["kick"].pulse(ms, 210f)
    return LcdPulse(time, power.coerceIn(0f,1f), wave)
}

@Composable
internal fun rememberLcdMusic(soundtrack: Soundtrack): LcdMusic {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val music = remember(soundtrack) { LcdMusic() }
    LaunchedEffect(music, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var track: String? = null
            var score: VoidScore? = null
            var loading: Job? = null
            while (isActive) {
                val playback = soundtrack.playback()
                val current = playback.track
                if (current != track) {
                    loading?.cancel()
                    score = null
                    track = current
                    if (current != null) loading = launch {
                        score = withContext(Dispatchers.IO) {
                            val file = if (current.startsWith("packs/")) null else previewFile(context, voidScoreId(current))
                            VoidScore.load(context, current, file)
                        }
                    }
                }
                val valid = score?.takeIf { playback.playing && abs(it.duration-playback.durationMs) < 1000 }
                val tick = SystemClock.elapsedRealtime() * 24 / 1000
                val pulse = if (ValueAnimator.areAnimatorsEnabled()) {
                    lcdPulse(valid, playback.positionMs, (tick % 86400) / 24f)
                } else LcdPulse()
                music.sample(tick, pulse)
                val next = ((tick + 1) * 1000 + 23) / 24
                delay((next - SystemClock.elapsedRealtime()).coerceAtLeast(1))
            }
        }
    }
    return music
}

private val glow = Color(0xFFA9C58A)

@Composable
internal fun LcdPanorama(title: String, subtitle: String, large: Boolean = false) {
    val image = ImageBitmap.imageResource(R.drawable.lcd_panorama)
    val music = LocalLcdMusic.current
    val v = LocalVisuals.current
    val minutes by produceState(0) {
        while (isActive) {
            value = java.time.LocalTime.now().let { it.hour * 60 + it.minute }
            delay(60000L - System.currentTimeMillis() % 60000L)
        }
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Spacer(Modifier.fillMaxWidth().aspectRatio(360f / 174f))
        Canvas(Modifier.matchParentSize()) {
            val pulse = music?.menu ?: LcdPulse()
            val height = (size.width * 174 / 360).roundToInt()
            val top = size.height.roundToInt() - height
            translate(0f, top.toFloat()) {
                drawImage(image, dstSize = IntSize(size.width.roundToInt(), height),
                    filterQuality = FilterQuality.None)
                val sx = size.width / 360
                val sy = sx
                val unit = sx
                for (i in 0..42) {
                    val lit = sin(i * 13.3f + pulse.time * .95f) + pulse.power > .96f
                    if (lit && (i*47%354 !in 66..294)) drawRect(glow.copy(alpha = .65f), Offset((i*47%354)*sx, (i*31%74)*sy), Size(2*unit,2*unit))
                }
                for (i in 0..24) {
                    if (sin(i*17f + pulse.time*1.5f) + pulse.power < .9f) continue
                    val x = if (i<9) 6 + (i%3)*11 else 284 + (i%8)*9
                    drawRect(glow, Offset(x*sx, (112+i%4*9)*sy), Size(2*sx,4*sy))
                }
                val pivot = Offset(18.5f*sx, 85.5f*sy)
                for (hand in 0..1) {
                    val angle = minutes * 2 * PI / (if (hand==0) 720 else 60)
                    val length = if (hand==0) 5f else 8f
                    drawLine(glow, pivot, pivot + Offset(sin(angle).toFloat()*length*sx,
                        -cos(angle).toFloat()*length*sy), 2*unit)
                }
            }
        }
        Column(Modifier.fillMaxWidth(.72f).padding(top = 6.dp, bottom = if (large) 76.dp else 58.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = v.text, fontSize = if (large) 36.sp else 26.sp,
                lineHeight = if (large) 38.sp else 28.sp,
                letterSpacing = 0.sp, textAlign = TextAlign.Center)
            if (subtitle.isNotEmpty()) Text(subtitle, Modifier.fillMaxWidth(.83f),
                color = v.accent, fontSize = 14.sp, fontFamily = v.displayFont,
                style = androidx.compose.ui.text.TextStyle(
                    shadow = Shadow(v.background, Offset(0f, 1f), 3f),
                ),
                lineHeight = 16.sp, textAlign = TextAlign.Center)
        }
    }
}

internal fun DrawScope.drawLcdCity(image: ImageBitmap, pulse: LcdPulse, origin: Offset, board: Size) {
    // Keep buildings square. Extra horizontal space goes to the repeating wall between towers.
    val width = size.width.roundToInt()
    val bottom = (origin.y + board.height).roundToInt()
    val scale = minOf(size.width / 180, board.height / 215, max(origin.x / 26, board.height / 350))
    if (scale <= 0f) return
    val height = (305 * scale).roundToInt()
    val top = bottom - height
    val tower = (20 * scale).roundToInt()
    val cathedral = (41 * scale).roundToInt()
    val right = width - cathedral
    clipRect(0f, origin.y, size.width, bottom.toFloat()) {
        fun strip(source: Int, columns: Int, x: Int, pixels: Int) {
            drawImage(image, srcOffset = IntOffset(source, 0), srcSize = IntSize(columns, 305),
                dstOffset = IntOffset(x, top), dstSize = IntSize(pixels, height), filterQuality = FilterQuality.None)
        }
        strip(0, 20, 0, tower)
        strip(139, 41, right, cathedral)
        val span = (119 * scale).roundToInt().coerceAtMost(right - tower)
        val middle = (tower + right - span) / 2
        strip(20, 119, middle, span)
        // Only repeat the undecorated section, so a seam never cuts through a spire.
        val wall = (12 * scale).roundToInt().coerceAtLeast(1)
        if (middle > tower) clipRect(tower.toFloat(), origin.y, middle.toFloat(), bottom.toFloat()) {
            for (x in tower until middle step wall) strip(48, 12, x, wall)
        }
        if (middle + span < right) clipRect((middle + span).toFloat(), origin.y, right.toFloat(), bottom.toFloat()) {
            for (x in middle + span until right step wall) strip(48, 12, x, wall)
        }
        for (i in 0 until 38) {
            val x = if (i < 18) scale * when (i % 3) { 0 -> 3; 1 -> 8; else -> 14 }
                else right + scale * (3 + i % 5 * 8)
            val y = if (i < 18) 213 + i / 3 * 9 else 273 + (i - 18) / 5 * 7
            if (sin(i*7f + pulse.time*1.3f) + pulse.power > .85f)
                drawRect(glow, Offset(round(x), round(top+y*scale)), Size(round(scale), round(scale*3)))
        }
    }
    drawRect(Color(0xFF111A15).copy(alpha=.78f),origin,board)
    for (i in 0..56) {
        val light = sin(i*13f+pulse.time*1.7f)
        if (light > .58f) drawRect(glow.copy(alpha=(light-.58f)*(.28f+pulse.power*.36f)),
            Offset(round(i*71%179*size.width/180), round(origin.y+i*43%174*board.height/305)),Size(round(scale*1.4f),round(scale*1.4f)))
    }
    if (pulse.wave >= 0) clipRect(origin.x,origin.y,origin.x+board.width,origin.y+board.height) {
        for (i in 0..49) {
            val y = board.height*(1.05f-pulse.wave*1.2f) + abs(25-i)*scale
            for (j in 0..2) drawRect(glow.copy(alpha=.12f-j*.03f),
                origin+Offset(i*board.width/50,round(y+j*scale*4)),Size(board.width/65,round(scale)))
        }
    }
}
