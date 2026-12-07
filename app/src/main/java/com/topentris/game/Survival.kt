package com.topentris.game

import kotlin.math.PI
import kotlin.math.cos

internal const val SURVIVAL_FIRST_WAVE_MS = 30_000
internal const val SURVIVAL_FALL_MS = 500
internal const val SURVIVAL_FLASH_MS = 580.0
private const val SURVIVAL_WARNING_MS = SURVIVAL_FLASH_MS * 2
private const val SURVIVAL_LINE_REWARD_MS = 500.0
internal const val SURVIVAL_RISE_MS = 210.0
internal const val SURVIVAL_INTERVAL_STEP_MS = 60_000
internal const val SURVIVAL_ROW_LIMIT_STEP_MS = 180_000
internal const val SURVIVAL_INTERVAL_REDUCTION_MS = 2_500
internal const val SURVIVAL_MIN_WAVE_INTERVAL_MS = 10_000
private const val LAST_INTERVAL_STAGE =
    (SURVIVAL_FIRST_WAVE_MS - SURVIVAL_MIN_WAVE_INTERVAL_MS) / SURVIVAL_INTERVAL_REDUCTION_MS

data class SurvivalProgress(
    val elapsedMs: Double = 0.0,
    val waveAtMs: Double = SURVIVAL_FIRST_WAVE_MS.toDouble(),
    val waveRows: Int = 1,
    val cancelledRows: Int = 0,
    val ranked: Boolean = true,
) {
    val pendingRows: Int get() = waveRows - cancelledRows
    internal val waveRemainingMs: Double get() = (waveAtMs - elapsedMs).coerceAtLeast(0.0)

    internal fun warningFlashStartedSince(previous: SurvivalProgress?): Boolean {
        if (previous == null || previous.waveAtMs != waveAtMs || pendingRows == 0) return false
        val remaining = waveRemainingMs
        if (remaining <= 0) return false
        val before = waveAtMs - previous.elapsedMs
        return (before > SURVIVAL_WARNING_MS && remaining <= SURVIVAL_WARNING_MS) ||
            (before > SURVIVAL_FLASH_MS && remaining <= SURVIVAL_FLASH_MS)
    }

    internal fun reward(lines: Int, spin: Boolean): SurvivalProgress {
        val earned = (lines - 1) + if (spin) 1 else 0
        return copy(
            waveAtMs = waveAtMs + lines * SURVIVAL_LINE_REWARD_MS,
            cancelledRows = (cancelledRows + earned).coerceAtMost(waveRows),
        )
    }

    internal fun planNextWave(nextInt: (Int) -> Int): SurvivalProgress {
        val deadline = nextSurvivalWaveAt(waveAtMs)
        return copy(
            waveAtMs = deadline,
            waveRows = 1 + nextInt(survivalMaxRows(deadline)),
            cancelledRows = 0,
        )
    }
}

data class SurvivalRise(val atMs: Double, val rows: Int)

internal fun survivalFlashStrength(
    progress: SurvivalProgress,
    riseElapsedMs: Double,
    animate: Boolean,
): Float {
    val untilWaveMs = progress.waveRemainingMs
    val flashElapsed = when {
        riseElapsedMs >= 0 && riseElapsedMs < SURVIVAL_FLASH_MS -> riseElapsedMs
        progress.pendingRows > 0 && untilWaveMs > 0 && untilWaveMs <= SURVIVAL_WARNING_MS ->
            (SURVIVAL_WARNING_MS - untilWaveMs) % SURVIVAL_FLASH_MS
        else -> return 0f
    }
    if (!animate) return 0.48f

    val phase = flashElapsed / SURVIVAL_FLASH_MS
    return when {
        phase < 0.33 -> (0.5 - cos(PI * phase / 0.33) / 2).toFloat()
        phase < 0.82 -> (0.5 + cos(PI * (phase - 0.33) / 0.49) / 2).toFloat()
        else -> 0f
    }
}

internal fun survivalMaxRows(elapsedMs: Double): Int =
    1 + (elapsedMs / SURVIVAL_ROW_LIMIT_STEP_MS).toInt()

internal fun nextSurvivalWaveAt(previousMs: Double): Double {
    val stage = (previousMs / SURVIVAL_INTERVAL_STEP_MS).toInt().coerceAtMost(LAST_INTERVAL_STAGE)
    val deadline = previousMs + SURVIVAL_FIRST_WAVE_MS - SURVIVAL_INTERVAL_REDUCTION_MS * stage
    if (stage == LAST_INTERVAL_STAGE) return deadline

    val fasterStageStarts = (stage + 1) * SURVIVAL_INTERVAL_STEP_MS.toDouble()
    return if (fasterStageStarts < deadline) {
        maxOf(fasterStageStarts, deadline - SURVIVAL_INTERVAL_REDUCTION_MS)
    } else {
        deadline
    }
}
