package com.topentris.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import com.topentris.game.MusicSet

/** Loops the current soundtrack. Quiet while a match is paused or the app is in the background. */
class Soundtrack(private val context: Context) {
    private val player = MediaPlayer()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val classic = TrackQueue(tracksIn("music", ".ogg", ".flac"))
    private val ultrakill = TrackQueue(tracksIn("ultrakill", ".mp3"))
    private val metal = TrackQueue(tracksIn("prikol/MetalOst", ".mp3"))
    private var selected = classic
    private var prikolMode = false
    private var queue = classic
    private var enabled = false
    private var level = 0.8f
    private var foreground = false
    private var matchPaused = false
    private var wantPlay = false
    private var preparing = false
    private var ready = false
    private var failures = 0
    private var released = false

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(musicAttributes())
        .setOnAudioFocusChangeListener { change -> onFocus(change) }
        .build()

    init {
        player.setAudioAttributes(musicAttributes())
        player.setOnPreparedListener { prepared ->
            preparing = false
            ready = true
            failures = 0
            prepared.setVolume(level, level)
            if (queue.positionMs > 0) prepared.seekTo(queue.positionMs)
            queue.positionMs = 0
            if (wantPlay) prepared.start()
        }
        player.setOnCompletionListener {
            ready = false
            queue.advance()
            if (!released && wantPlay) open()
        }
        player.setOnErrorListener { _, _, _ ->
            preparing = false
            ready = false
            queue.advance()
            failures += 1
            if (!released && wantPlay && failures < queue.size) open()
            true
        }
    }

    fun setVolume(fraction: Float) {
        level = fraction.coerceIn(0f, 1f)
        runCatching { if (ready) player.setVolume(level, level) }
    }

    fun setMusic(value: Boolean, set: MusicSet) {
        enabled = value
        selected = when (set) {
            MusicSet.CLASSIC -> classic
            MusicSet.ULTRAKILL -> ultrakill
        }
        updateQueue()
    }

    fun setForeground(value: Boolean) {
        foreground = value
        sync()
    }

    fun setMatch(prikolMode: Boolean, paused: Boolean) {
        if (released) return
        matchPaused = paused
        this.prikolMode = prikolMode
        updateQueue()
    }

    private fun updateQueue() {
        if (released) return
        val next = if (prikolMode && metal.size > 0) metal else selected
        if (next !== queue) {
            if (ready) queue.positionMs = runCatching { player.currentPosition }.getOrDefault(0)
            player.reset()
            ready = false
            preparing = false
            failures = 0
            queue = next
        }
        sync()
    }

    fun release() {
        released = true
        wantPlay = false
        abandonFocus()
        runCatching { player.release() }
    }

    private fun sync() {
        if (released) return
        wantPlay = enabled && foreground && !matchPaused && queue.size > 0
        if (!wantPlay) {
            pausePlayer()
            abandonFocus()
            return
        }
        requestFocus()
        when {
            preparing -> Unit
            ready -> startPlayer()
            else -> open()
        }
    }

    private fun open() {
        if (released || failures >= queue.size) return
        ready = false
        preparing = true
        runCatching {
            player.reset()
            player.setAudioAttributes(musicAttributes())
            context.assets.openFd(queue.current).use { player.setDataSource(it) }
            player.prepareAsync()
        }.onFailure {
            preparing = false
            ready = false
            queue.advance()
            failures += 1
            if (failures < queue.size) open()
        }
    }

    private fun startPlayer() {
        runCatching {
            if (!player.isPlaying) player.start()
        }
    }

    private fun pausePlayer() {
        runCatching {
            if (ready && player.isPlaying) player.pause()
        }
    }

    private fun requestFocus() {
        audio?.requestAudioFocus(focusRequest)
    }

    private fun abandonFocus() {
        audio?.abandonAudioFocusRequest(focusRequest)
    }

    private fun onFocus(change: Int) {
        if (released) return
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                runCatching { player.setVolume(level, level) }
                if (wantPlay) startPlayer()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                val ducked = level * 0.35f
                runCatching { player.setVolume(ducked, ducked) }
            }
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            -> pausePlayer()
        }
    }

    private fun musicAttributes() = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private fun tracksIn(folder: String, vararg extensions: String): List<String> = context.assets.list(folder)
        .orEmpty()
        .filter { asset -> extensions.any { asset.endsWith(it, ignoreCase = true) } }
        .sorted()
        .map { "$folder/$it" }
}
