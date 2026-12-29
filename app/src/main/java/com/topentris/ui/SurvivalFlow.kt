package com.topentris.ui

import com.topentris.game.ROWS
import com.topentris.game.SURVIVAL_RISE_MS

internal const val FLOW_FILL_MS = 260.0

internal fun flowHeight(from: Float, to: Float, elapsedMs: Double, raised: Boolean): Float {
    if (raised && elapsedMs < SURVIVAL_RISE_MS) {
        val remaining = (1 - elapsedMs / SURVIVAL_RISE_MS).toFloat()
        return from * remaining * remaining
    }
    val start = if (raised) 0f else from
    val delay = if (raised) SURVIVAL_RISE_MS else 0.0
    val t = ((elapsedMs - delay) / FLOW_FILL_MS).coerceIn(0.0, 1.0).toFloat()
    return start + (to - start) * t * t * (3 - 2 * t)
}

/** Advanced only by the playing frame loop, including frames during a line clear. */
internal class SurvivalFlow(initialRows: Int) {
    private var from = initialRows.coerceIn(0, ROWS).toFloat()
    val initialHeight = from
    private var target = from
    private var raised = false
    private var elapsedMs = FLOW_FILL_MS

    fun advance(dt: Double, pendingRows: Int, waveRaised: Boolean, animate: Boolean): Float {
        val next = pendingRows.coerceIn(0, ROWS).toFloat()
        if (!animate || waveRaised || next != target) {
            from = if (animate) flowHeight(from, target, elapsedMs, raised) else next
            raised = animate && waveRaised
            elapsedMs = 0.0
            target = next
        }
        elapsedMs += dt
        return flowHeight(from, target, elapsedMs, raised)
    }
}
