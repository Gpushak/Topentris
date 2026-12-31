package com.topentris.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.topentris.game.MusicSet
import kotlin.math.sqrt

internal const val AUTO_FADE_MS = 1800
internal const val SKIP_FADE_MS = 480

internal fun fadeGain(progress: Float) = sqrt(progress.coerceIn(0f, 1f))

/** Plays the selected soundtrack while the app is in the foreground. */
class Soundtrack(private val context: Context) {
    internal data class Playback(
        val enabled: Boolean,
        val track: String? = null,
        val positionMs: Int = 0,
        val durationMs: Int = 0,
        val playing: Boolean = false,
        val canSkip: Boolean = false,
        val playId: Long = 0,
    )

    private var player = MediaPlayer()
    private var playId = 0L
    private val timer = Handler(Looper.getMainLooper())
    private var tail: MediaPlayer? = null
    private var fadeStart = 0L
    private var fadeMs = 0
    private var mix = 1f
    private var duck = 1f
    private val tick = Runnable { updateMix() }
    private val audio = context.getSystemService(AudioManager::class.java)
    private val classic = TrackQueue(tracksIn("music", ".ogg", ".flac"))
    private val ultrakill = TrackQueue(tracksIn("ultrakill", ".mp3"))
    private val techno = TrackQueue(tracksIn("techno", ".mp3"))
    private val metal = TrackQueue(tracksIn("prikol/MetalOst", ".mp3"))
    private var selected = classic
    private var prikolMode = false
    private var queue = classic
    private var enabled = false
    private var level = 0.8f
    private var foreground = false
    private var matchPaused = false
    private var manuallyPaused = false
    private var playDuringPause = false
    private var wantPlay = false
    private var hasFocus = false
    private var preparing = false
    private var ready = false
    private var seekPositionMs: Int? = null
    private var failures = 0
    private var released = false

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(musicAttributes())
        .setOnAudioFocusChangeListener { change -> onFocus(change) }
        .build()

    init { bindPlayer() }

    private fun bindPlayer() {
        player.setAudioAttributes(musicAttributes())
        player.setOnPreparedListener {
            preparing = false
            ready = true
            failures = 0
            applyVolumes()
            if (queue.positionMs > 0) seek(queue.current, queue.positionMs)
            queue.positionMs = 0
            startPlayer()
        }
        player.setOnSeekCompleteListener {
            seekPositionMs = null
            timer.removeCallbacks(tick)
            timer.post(tick)
        }
        player.setOnCompletionListener {
            timer.removeCallbacks(tick)
            finishFade()
            ready = false
            queue.advance()
            if (!released && enabled && foreground) open()
        }
        player.setOnErrorListener { _, _, _ ->
            timer.removeCallbacks(tick)
            finishFade()
            preparing = false
            ready = false
            queue.advance(rememberCurrent = false)
            failures += 1
            if (!released && enabled && foreground) open()
            true
        }
    }

    internal fun playback(): Playback {
        if (released || !enabled) return Playback(enabled = false)
        val track = if (failures < queue.size) queue.current else null
        val status = Playback(
            enabled = true,
            track = track,
            playing = preparing && wantPlay && hasFocus,
            canSkip = track != null && queue.size > 1,
            playId = playId,
        )
        if (!ready) return status
        return runCatching {
            status.copy(
                positionMs = seekPositionMs ?: player.currentPosition,
                durationMs = player.duration,
                playing = player.isPlaying,
            )
        }.getOrDefault(status)
    }

    internal fun togglePlayback() {
        if (released || !enabled || !foreground || failures >= queue.size) return
        manuallyPaused = playback().playing
        playDuringPause = matchPaused && !manuallyPaused
        sync()
    }

    internal fun seek(track: String, positionMs: Int) {
        if (released || !ready || track != queue.current) return
        runCatching {
            val target = positionMs.coerceIn(0, player.duration)
            finishFade()
            player.seekTo(target.toLong(), MediaPlayer.SEEK_CLOSEST)
            seekPositionMs = target
        }
    }

    internal fun previous(track: String) {
        if (released || !enabled || !foreground || !ready || track != queue.current) return
        if (playback().positionMs >= 3_000 || !queue.rewind()) {
            seek(track, 0)
        } else {
            open()
        }
    }

    internal fun skip() {
        if (released || !enabled || !foreground || queue.size < 2) return
        queue.advance()
        failures = 0
        open()
    }

    fun setVolume(fraction: Float) {
        level = fraction.coerceIn(0f, 1f)
        applyVolumes()
    }

    private var libraryQueue: TrackQueue? = null
    private var libraryVersion: String? = null

    internal fun setMusic(value: Boolean, set: MusicSet, pack: Pack? = null) {
        if (libraryVersion != pack?.dir?.name) {
            libraryVersion = pack?.dir?.name
            libraryQueue = pack?.let { TrackQueue(it.paths(), shuffle = it.shuffle) }
            manuallyPaused = false
        }
        enabled = value
        selected = libraryQueue ?: when (set) {
            MusicSet.CLASSIC -> classic
            MusicSet.ULTRAKILL -> ultrakill
            MusicSet.TECHNO -> techno
        }
        updateQueue()
    }

    fun setForeground(value: Boolean) {
        foreground = value
        sync()
    }

    fun setMatch(prikolMode: Boolean, paused: Boolean) {
        if (released) return
        if (matchPaused != paused) playDuringPause = false
        matchPaused = paused
        this.prikolMode = prikolMode
        updateQueue()
    }

    private fun updateQueue() {
        if (released) return
        val next = if (prikolMode && metal.size > 0) metal else selected
        if (next !== queue) {
            if (ready) queue.positionMs = seekPositionMs ?: runCatching { player.currentPosition }.getOrDefault(0)
            timer.removeCallbacks(tick)
            finishFade()
            player.reset()
            seekPositionMs = null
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
        timer.removeCallbacks(tick)
        finishFade()
        runCatching { player.release() }
    }

    private fun sync() {
        if (released) return
        val available = enabled && foreground && queue.size > 0
        wantPlay = available && !manuallyPaused && (!matchPaused || playDuringPause)
        if (wantPlay) {
            if (!hasFocus) {
                hasFocus = audio?.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }
            startPlayer()
        } else {
            pausePlayer()
            abandonFocus()
        }
        if (available && !preparing && !ready) open()
    }

    private fun open(overlapMs: Int = SKIP_FADE_MS) {
        if (released || failures >= queue.size) return
        playId++ // A one-song queue can reopen the same file without changing its path.
        timer.removeCallbacks(tick)
        if (ready && wantPlay && hasFocus && runCatching { player.isPlaying }.getOrDefault(false)) {
            // Keep exactly one audible tail while the next decoder prepares.
            if (tail == null || mix >= .5f) {
                tail?.release()
                tail = player
                player.setOnCompletionListener(null)
                player.setOnErrorListener { _, _, _ -> true }
                player.setOnSeekCompleteListener(null)
                player = MediaPlayer()
                bindPlayer()
            }
            fadeMs = overlapMs
            mix = 0f
            fadeStart = 0L
        }
        ready = false
        seekPositionMs = null
        preparing = true
        runCatching {
            player.reset()
            player.setAudioAttributes(musicAttributes())
            if (queue.current.startsWith("packs/")) {
                player.setDataSource(java.io.File(context.filesDir,queue.current).path)
            } else context.assets.openFd(queue.current).use { player.setDataSource(it) }
            player.prepareAsync()
        }.onFailure {
            preparing = false
            ready = false
            queue.advance(rememberCurrent = false)
            failures += 1
            if (failures < queue.size) open() else finishFade()
        }
    }

    private fun startPlayer() {
        if (!ready || !wantPlay || !hasFocus) return
        runCatching {
            if (!player.isPlaying) player.start()
            if (tail != null && fadeStart == 0L) {
                fadeStart = SystemClock.uptimeMillis()
                fadeMs = minOf(fadeMs, tail?.let { it.duration - it.currentPosition }?.coerceAtLeast(1) ?: 1)
            }
            timer.removeCallbacks(tick)
            timer.post(tick)
        }
    }

    private fun updateMix() {
        if (!ready || released || !wantPlay || !hasFocus) return
        if (tail != null) {
            mix = ((SystemClock.uptimeMillis() - fadeStart).toFloat() / fadeMs).coerceIn(0f, 1f)
            if (mix >= 1f) finishFade() else applyVolumes()
        }
        if (tail != null) {
            timer.postDelayed(tick, 16L)
            return
        }
        val duration = runCatching { player.duration }.getOrDefault(0)
        val remaining = runCatching { duration - player.currentPosition }.getOrDefault(-1)
        if (queue.size > 1 && remaining in 80..AUTO_FADE_MS && duration > 4000 && seekPositionMs == null) {
            queue.advance()
            open(remaining)
            return
        }
        timer.postDelayed(tick, (remaining.toLong() - AUTO_FADE_MS).coerceIn(60L, 1000L))
    }

    private fun applyVolumes() {
        val gain = level * duck
        val incoming = gain * fadeGain(mix)
        val outgoing = gain * fadeGain(1f - mix)
        if (ready) runCatching { player.setVolume(incoming, incoming) }
        runCatching { tail?.setVolume(outgoing, outgoing) }
    }

    private fun finishFade() {
        tail?.release()
        tail = null
        mix = 1f
        fadeStart = 0L
        applyVolumes()
    }

    private fun pausePlayer() {
        timer.removeCallbacks(tick)
        finishFade()
        runCatching {
            if (ready && player.isPlaying) player.pause()
        }
    }

    private fun abandonFocus() {
        hasFocus = false
        duck = 1f
        applyVolumes()
        audio?.abandonAudioFocusRequest(focusRequest)
    }

    private fun onFocus(change: Int) {
        if (released) return
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasFocus = wantPlay
                duck = 1f
                applyVolumes()
                startPlayer()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                duck = .35f
                applyVolumes()
            }
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            -> {
                hasFocus = false
                pausePlayer()
            }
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
