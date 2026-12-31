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

internal data class LcdPulse(
    val time: Float = 0f,
    val power: Float = .35f,
    val wave: Float = -1f,
    val kick: Float = 0f,
    val snare: Float = 0f,
    val hat: Float = 0f,
    val bass: Float = 0f,
    val energy: Float = 0f,
    val melody: Float = 0f,
    val stop: LcdStop = LcdStop(),
) {
    val blocks = (.86f * kick + .35f * snare + .32f * bass).coerceAtMost(1f)
}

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
        if (previous < 0 || tick / 3 != previous / 3 || pulse.stop.blend < 1f) city = pulse
        else if (city.wave != pulse.wave) city = city.copy(wave = pulse.wave)
        previous = tick
    }
}

internal fun lcdPulse(score: VoidScore?, ms: Int, time: Float, stop: LcdStop = LcdStop()): LcdPulse {
    if (score == null) return LcdPulse(time, .42f + .18f * sin(time * 1.6f), stop = stop)
    val drops = score["drop"]
    var i = drops.index(ms)
    // Keep an existing wave alive when a second cue lands during its ascent.
    while (i > 0 && ms - drops.keys[i].ms <= 2500 && drops.keys[i].ms - drops.keys[i-1].ms < 5000) i--
    val age = drops.keys.getOrNull(i)?.let { ms - it.ms } ?: -1
    val wave = if (age in 0..2500) age / 2500f else -1f
    val energy = score["energy"].sample(ms)
    val bass = score["bass"].sample(ms)
    val kick = score["kick"].pulse(ms, 172f)
    return LcdPulse(
        time, .12f + .35f * energy + .25f * bass + .28f * kick, wave,
        kick = kick, bass = bass, energy = energy,
        snare = score.lanes["snare"]?.pulse(ms, 141f) ?: 0f,
        hat = score.lanes["hat"]?.pulse(ms, 96f) ?: 0f,
        melody = score.lanes["melody"]?.sample(ms) ?: 0f,
        stop = stop,
    )
}

@Composable
internal fun rememberLcdMusic(soundtrack: Soundtrack): LcdMusic {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val music = remember(soundtrack) { LcdMusic() }
    val journey = remember(music) { LcdJourney() }
    LaunchedEffect(music, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var track: String? = null
            var route: LcdRoute? = null
            var loading: Job? = null
            while (isActive) {
                val playback = soundtrack.playback()
                val current = playback.track
                if (current != track) {
                    loading?.cancel()
                    route = null
                    track = current
                    if (current != null) loading = launch {
                        route = withContext(Dispatchers.IO) {
                            val file = if (current.startsWith("packs/")) null else previewFile(context, voidScoreId(current))
                            VoidScore.load(context, current, file)?.let(::LcdRoute)
                        }
                    }
                }
                val valid = route?.takeIf { abs(it.score.duration - playback.durationMs) < 1000 }
                val now = SystemClock.elapsedRealtime()
                val tick = now * 24 / 1000
                val pulse = if (ValueAnimator.areAnimatorsEnabled()) {
                    val ms = playback.positionMs
                    val stop = journey.sample(playback.playId, valid?.at(ms), now)
                    val time = if (valid == null) (tick % 86400) / 24f else ms / 1000f
                    lcdPulse(valid?.score, ms, time, stop)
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
                scale(sx, sy, Offset.Zero) { drawMoscowWindows(pulse, menu = true) }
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
