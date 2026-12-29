package com.topentris.audio

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.AudioAttributes
import android.media.SoundPool
import com.topentris.game.VisualStyle
import kotlin.math.pow
import kotlin.random.Random

internal val VisualStyle.sfxDirectory: String
    get() = when (this) {
        VisualStyle.SIMPLE -> "sfx"
        VisualStyle.OLIVE_LCD -> "sfx/retro"
        VisualStyle.DIGITAL_VOID -> "sfx/void"
    }

/** Short cues for piece locks and survival waves. */
class Effects(context: Context, directory: String) {
    private enum class Cue(val asset: String, val pitchRange: Double = 0.0, val gain: Float = 1f) {
        LAND("land", 1.0, 0.5f),
        LINE("line", 0.8, 0.4f),
        TETRIS("tetris", 0.5, 0.4f),
        SURVIVAL_WARNING("survival-warning"),
        SURVIVAL_RISE("survival-rise"),
    }

    private val pool = SoundPool.Builder()
        .setMaxStreams(3)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()
    private val sources = HashMap<Int, AssetFileDescriptor>()
    private val ids = HashMap<Cue, Int>()
    private val lastPitchSteps = HashMap<Cue, Int>()
    private val ready = HashSet<Int>()
    private var level = 0.8f
    private var released = false

    init {
        pool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) ready.add(sampleId)
            sources.remove(sampleId)?.let { runCatching { it.close() } }
        }
        Cue.entries.forEach { load(context, directory, it) }
    }

    fun setVolume(fraction: Float) {
        level = fraction.coerceIn(0f, 1f)
    }

    fun playLock(clearedLines: Int) {
        val cue = when {
            clearedLines >= 4 -> Cue.TETRIS
            clearedLines >= 1 -> Cue.LINE
            else -> Cue.LAND
        }
        play(cue)
    }

    fun playSurvivalWarning() = play(Cue.SURVIVAL_WARNING)

    fun playSurvivalRise() = play(Cue.SURVIVAL_RISE)

    private fun play(cue: Cue) {
        val id = ids[cue] ?: return
        if (released || level <= 0f || id == 0 || id !in ready) return

        val volume = level * cue.gain
        if (cue.pitchRange == 0.0) {
            pool.play(id, volume, volume, 2, 0, 1f)
            return
        }
        val previous = lastPitchSteps[cue]
        val step = if (previous == null) Random.nextInt(5) else (previous + Random.nextInt(1, 5)) % 5
        val semitones = (step - 2) * cue.pitchRange / 2
        val rate = 2.0.pow(semitones / 12).toFloat()
        if (pool.play(id, volume, volume, 1, 0, rate) != 0) lastPitchSteps[cue] = step
    }

    fun release() {
        released = true
        sources.values.forEach { runCatching { it.close() } }
        sources.clear()
        runCatching { pool.release() }
    }

    private fun load(context: Context, directory: String, cue: Cue) {
        val descriptor = context.assets.openFd("$directory/${cue.asset}.ogg")
        val id = pool.load(descriptor, 1)
        ids[cue] = id
        if (id != 0) sources[id] = descriptor else runCatching { descriptor.close() }
    }
}
