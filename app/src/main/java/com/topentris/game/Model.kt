package com.topentris.game

const val COLS = 10
const val ROWS = 20
internal const val HIDDEN_ROWS = 8

enum class Piece {
    I, O, T, S, Z, J, L, GARBAGE;

    companion object {
        internal val playable = entries.filter { it != GARBAGE }
    }
}

enum class PlayState { PLAYING, PAUSED, GAME_OVER }

enum class Feedback { ROTATE, LOCK, HARD_DROP }

data class Cell(val x: Int, val y: Int)

data class ClearedRow(val y: Int, val pieces: List<Piece>)

data class FrameInput(
    val shift: Int = 0,
    val shiftSteps: Int = 0,
    val softDrop: Boolean = false,
    val hardDrop: Boolean = false,
    val rotateCw: Boolean = false,
    val rotateCcw: Boolean = false,
    val hold: Boolean = false,
    val targetColumn: Int? = null,
    val softSteps: Int = 0,
)

data class MatchStats(
    val pieces: Int = 0,
    val tetrises: Int = 0,
    val tSpins: Int = 0,
    val bestStreak: Int = 0,
    val partial: Boolean = false,
)

data class GameSnapshot(
    val cells: List<Piece?>,
    val active: List<Cell>,
    val activeType: Piece?,
    val ghost: List<Cell>,
    val hold: Piece?,
    val holdUsed: Boolean,
    val queue: List<Piece>,
    val score: Int,
    val level: Int,
    val lines: Int,
    val state: PlayState,
    val feedback: Set<Feedback>,
    val popupPoints: Int = 0,
    val popupRow: Int = 0,
    val clearedRowContents: List<ClearedRow> = emptyList(),
    val survival: SurvivalProgress? = null,
    val survivalRise: SurvivalRise? = null,
    val elapsedMs: Long = 0,
    val stats: MatchStats = MatchStats(),
) {
    val clearedRows: List<Int> get() = clearedRowContents.map { it.y }
    val clearedLines: Int get() = clearedRowContents.size

    fun cellAt(x: Int, y: Int): Piece? = cells[y * COLS + x]
}
