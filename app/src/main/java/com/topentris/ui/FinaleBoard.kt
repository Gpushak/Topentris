package com.topentris.ui

import com.topentris.game.*

// Reconstruct the instant before a fatal wave without modifying the final score,
// consuming the next random gap, or adding an already inserted wave twice.
internal class FinaleBoard(val snap: GameSnapshot, rise: GameEngine.FatalRise?) {
    val rows = rise?.rows?.coerceAtMost(ROWS) ?: 0
    val inserted = if (rise?.alreadyInserted == true) rows else 0
    val peak = snap.cells.indexOfFirst { it != null }
    val mouth = (if (peak >= 0) peak % COLS + .5f else COLS / 2f).coerceIn(1.8f, COLS - 1.8f)

    fun forEachTile(emit: (col: Int, row: Int, type: Piece, headroom: Int) -> Unit) {
        for (y in 0 until ROWS) for (x in 0 until COLS) {
            emit(x, y + inserted, snap.cellAt(x, y) ?: continue, rows)
        }
        if (rows == 0) return
        // A blocked spawn never entered the well. Only a wave can carry a live piece.
        snap.activeType?.let { type ->
            val space = snap.active.minOfOrNull { it.y }?.coerceAtLeast(0) ?: 0
            for (p in snap.active) if (p.y in 0 until ROWS) emit(p.x, p.y, type, space)
        }
        if (inserted == 0) {
            val gap = (mouth.toInt() + COLS / 2) % COLS
            for (y in ROWS until ROWS + rows) for (x in 0 until COLS) {
                if (x != gap) emit(x, y, Piece.GARBAGE, rows)
            }
        }
    }
}
