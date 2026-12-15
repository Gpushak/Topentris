package com.topentris.game

import kotlin.random.Random

internal fun TrainingStage.wellPuzzle(): TrainingPuzzle {
    val random = Random(round.hashCode() * 31 + task)
    val (narrow, wide) = WELL_LAYOUTS.random(random)
    val wideLeft = random.nextBoolean()
    val well = if (wideLeft) 5 else 4
    val bottom = ROWS - 4
    val left = ArrayDeque(if (wideLeft) wide else narrow)
    val right = ArrayDeque(if (wideLeft) narrow else wide)
    val placements = buildList {
        while (left.isNotEmpty() || right.isNotEmpty()) {
            if (right.isEmpty() || left.isNotEmpty() && random.nextBoolean()) {
                val item = left.removeFirst()
                add(item.copy(top = item.top + bottom))
            } else {
                val item = right.removeFirst()
                add(item.copy(left = item.left + well + 1, top = item.top + bottom))
            }
        }
    }
    val buildCount = challenge + 1
    val filled = placements.dropLast(buildCount).flatMap { it.cells }
    val steps = placements.takeLast(buildCount).map { it.step("Дострой колодец фигурой ${it.piece}") }
    val bar = Placement(Piece.I, rotation = 1, left = well, top = bottom)
    return TrainingPuzzle(filled, steps + bar.step("4 линии фигурой I", lines = 4), TrainingCompletion.FOUR_LINES)
}

private data class Placement(val piece: Piece, val rotation: Int, val left: Int, val top: Int) {
    val cells: Set<Cell>
        get() {
            val shape = Rotation.cells(piece, rotation)
            val x = left - shape.minOf { it.x }
            val y = top - shape.minOf { it.y }
            return Rotation.cells(piece, rotation, x, y).toSet()
        }

    val center: Int get() = (cells.minOf { it.x } + cells.maxOf { it.x }) / 2

    fun turns(): List<TrainingMove> = when (rotation) {
        3 -> listOf(trainingRotate(clockwise = false))
        else -> List(rotation) { trainingRotate(clockwise = true) }
    }

    fun step(label: String, lines: Int = 0) = TrainingStep(
        piece, lines, label, turns() + listOf(trainingShift(center), trainingDrop(label)),
    )
}

// Each pair is a drop order for the four- and five-column strips beside the well.
private val WELL_LAYOUTS = listOf(
    listOf(
        Placement(Piece.I, 1, 0, 0),
        Placement(Piece.O, 0, 1, 2),
        Placement(Piece.L, 3, 2, 1),
        Placement(Piece.L, 2, 1, 0),
    ) to listOf(
        Placement(Piece.T, 0, 0, 2),
        Placement(Piece.Z, 0, 2, 2),
        Placement(Piece.T, 3, 3, 0),
        Placement(Piece.S, 0, 1, 0),
        Placement(Piece.J, 1, 0, 0),
    ),
    listOf(
        Placement(Piece.L, 1, 0, 1),
        Placement(Piece.J, 3, 2, 1),
        Placement(Piece.O, 0, 1, 1),
        Placement(Piece.I, 0, 0, 0),
    ) to listOf(
        Placement(Piece.J, 3, 3, 1),
        Placement(Piece.S, 0, 1, 2),
        Placement(Piece.T, 1, 0, 1),
        Placement(Piece.Z, 0, 0, 0),
        Placement(Piece.T, 2, 2, 0),
    ),
    listOf(
        Placement(Piece.L, 0, 0, 2),
        Placement(Piece.O, 0, 0, 1),
        Placement(Piece.J, 2, 0, 0),
        Placement(Piece.I, 1, 3, 0),
    ) to listOf(
        Placement(Piece.L, 0, 2, 2),
        Placement(Piece.S, 0, 0, 2),
        Placement(Piece.T, 1, 0, 0),
        Placement(Piece.Z, 1, 3, 0),
        Placement(Piece.T, 2, 1, 0),
    ),
)
