package com.topentris.ui

internal class VoidStarLayers(
    val incoming: FloatArray,
    val outgoing: FloatArray? = null,
    val mix: Float = 1f,
)

/** Keep the two star fields on independent clocks, including while the next score loads. */
internal class VoidTrackBlend {
    private class Scene(val score: VoidScore?, val playId: Long, var offsetMs: Long, var active: Boolean) {
        fun matches(frame: VoidFrame, id: Long) = score === frame.score && (score == null || playId == id)

        fun sample(now: Long, seconds: Float, impact: Float) =
            voidFrame(score, (now + offsetMs).toInt(), seconds, active, impact).data
    }

    private var current: Scene? = null
    private var previous: Scene? = null
    private var startedAt = 0L

    fun sample(
        frame: VoidFrame, playId: Long, loading: Boolean, now: Long,
        seconds: Float, active: Boolean, impact: Float,
    ): VoidStarLayers {
        if (now - startedAt >= DURATION_MS) previous = null
        val scene = current
        val offset = frame.ms - now
        val incoming = when {
            scene != null && scene.matches(frame, playId) -> {
                scene.offsetMs = offset
                scene.active = active
                frame.data
            }
            // Finish an in-flight blend before accepting the latest skip. Never stack a third layer.
            scene != null && (loading || previous != null) -> scene.sample(now, seconds, impact)
            else -> {
                previous = scene
                current = Scene(frame.score, playId, offset, active)
                startedAt = now
                frame.data
            }
        }
        val tail = previous ?: return VoidStarLayers(incoming)
        val t = (now - startedAt).toFloat() / DURATION_MS
        return VoidStarLayers(incoming, tail.sample(now, seconds, impact), t*t*(3f-2f*t))
    }

    private companion object {
        const val DURATION_MS = 1400L
    }
}
