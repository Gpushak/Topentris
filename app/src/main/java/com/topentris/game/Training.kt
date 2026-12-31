package com.topentris.game

import java.math.BigInteger
import kotlin.random.Random

private enum class TrainingTrick(val title: String, val lines: Int) {
    SINGLE("T-Spin Single", 1),
    DOUBLE("T-Spin Double", 2),
    TRIPLE("T-Spin Triple", 3),
}

internal enum class TrainingKind(val title: String) {
    T_SPIN("T-Spin"),
    I_WELL("Колодец для I"),
}

internal data class TrainingStage(
    val kind: TrainingKind,
    val round: BigInteger = BigInteger.ONE,
    val task: Int = 1,
) {
    init {
        require(round.signum() > 0 && task in 1..TASKS_PER_ROUND)
    }

    val tier: Int get() = round.min(MAX_TIER).toInt()
    val challenge: Int get() = tier + task - 2

    fun next(): TrainingStage = if (task < TASKS_PER_ROUND) {
        copy(task = task + 1)
    } else {
        copy(round = round + BigInteger.ONE, task = 1)
    }

    companion object {
        const val TASKS_PER_ROUND = 3
        private val MAX_TIER = BigInteger.valueOf(3)
    }
}

internal data class TrainingPuzzle(
    val filled: List<Cell>,
    val steps: List<TrainingStep>,
    val completion: TrainingCompletion = TrainingCompletion.SEQUENCE,
) {
    val pieces: List<Piece> get() = steps.map { it.piece }

    fun solution(rules: GameConfig): List<TrainingSolutionFrame> {
        val engine = GameEngine(rules, training = this)
        return buildList {
            add(TrainingSolutionFrame("Исходный стакан и очередь фигур", engine.snapshot()))
            for (step in steps) {
                for (move in step.moves) {
                    var snapshot = engine.snapshot()
                    repeat(move.times) { snapshot = engine.frame(0.0, move.input) }
                    add(TrainingSolutionFrame(move.label, snapshot))
                }
            }
        }
    }
}

internal enum class TrainingCompletion { SEQUENCE, FOUR_LINES }

internal data class TrainingStep(
    val piece: Piece,
    val lines: Int,
    val label: String,
    val moves: List<TrainingMove>,
    val spin: Boolean = false,
) {
    fun matches(piece: Piece, spin: Boolean, lines: Int): Boolean =
        this.piece == piece && this.spin == spin && this.lines == lines
}

internal data class TrainingMove(val label: String, val input: FrameInput, val times: Int = 1)

internal data class TrainingSolutionFrame(val label: String, val snapshot: GameSnapshot)

internal fun TrainingStage.puzzle(): TrainingPuzzle = when (kind) {
    TrainingKind.T_SPIN -> spinPuzzle()
    TrainingKind.I_WELL -> wellPuzzle()
}

internal fun trainingShift(column: Int, label: String = "Смести фигуру в столбец ${column + 1}") =
    TrainingMove(label, FrameInput(targetColumn = column))

private fun lowerTTo(y: Int): TrainingMove {
    val count = y - (Rotation.spawnY(Piece.T) + 1)
    return TrainingMove("Опусти на $count клеток мягким сбросом", FrameInput(softSteps = 1), count)
}

internal fun trainingRotate(clockwise: Boolean): TrainingMove {
    val direction = if (clockwise) "по часовой" else "против часовой"
    return TrainingMove("Поверни фигуру $direction", FrameInput(rotateCw = clockwise, rotateCcw = !clockwise))
}

internal fun trainingDrop(label: String) =
    TrainingMove("Зафиксируй фигуру жёстким сбросом · $label", FrameInput(hardDrop = true))

private fun TrainingStage.spinPuzzle(): TrainingPuzzle {
    val trick = TrainingTrick.entries.shuffled(Random(round.hashCode()))[task - 1]
    val random = Random(round.hashCode() * 31 + task)
    val vertical = trick == TrainingTrick.TRIPLE || challenge > 0 && (challenge == 1 || random.nextBoolean())
    val preceding = if (vertical) TrainingTrick.TRIPLE else TrainingTrick.DOUBLE
    val course = when (challenge) {
        0 -> listOf(trick)
        1 -> listOf(null, trick)
        2 -> listOf(preceding, trick)
        3 -> listOf(preceding, null, trick)
        else -> listOf(null, preceding, preceding, null, trick)
    }
    fun height(goal: TrainingTrick?): Int = when {
        goal == null -> 1
        vertical -> 3
        goal == TrainingTrick.SINGLE -> 4
        else -> 2
    }

    val mirrored = round.testBit(0) == (task % 2 == 0)
    val pivot = if (challenge == 0) 4 else random.nextInt(3, 5)
    val filled = mutableListOf<Cell>()
    val steps = mutableListOf<TrainingStep>()
    var top = ROWS - course.sumOf(::height)
    fun column(x: Int) = if (mirrored) COLS - 1 - x else x
    fun fill(x: Int, y: Int) { filled.add(Cell(column(x), y)) }
    fun row(y: Int, holes: IntRange) {
        for (x in 0 until COLS) if (x !in holes) fill(x, y)
    }
    // The cleared rows bring this roof down with the course, above the next pocket.
    fill(if (vertical) pivot else pivot - 1, top - if (vertical) 2 else 1)
    for ((index, goal) in course.withIndex()) {
        val moves = when {
            goal == null -> {
                val below = course[index + 1]
                val start = pivot + if (below == TrainingTrick.TRIPLE && random.nextBoolean()) 2 else 1
                row(top, start..start + 3)
                val left = minOf(column(start), column(start + 3))
                listOf(trainingShift(left + 1, "Поставь I над проёмом в столбцах ${left + 1}–${left + 4}"))
            }
            vertical -> {
                val side = if (index % 2 == 0) 1 else -1
                if (goal.lines == 3) row(top, pivot..pivot)
                else {
                    fill(pivot + side, top)
                    fill(pivot + 2, top)
                    fill(pivot - 2, top)
                }
                if (goal.lines >= 2) row(top + 1, minOf(pivot, pivot + side)..maxOf(pivot, pivot + side))
                else fill(pivot + 2 * side, top + 1)
                row(top + 2, pivot..pivot)
                listOf(
                    trainingShift(column(pivot + 2 * side)),
                    lowerTTo(top - 2),
                    trainingShift(column(pivot + side), "Подведи T сбоку под навес"),
                    trainingRotate(column(pivot + side) > column(pivot)),
                )
            }
            goal == TrainingTrick.SINGLE -> {
                for (y in top..top + 2) {
                    fill(pivot - 1, y)
                    fill(pivot + 2, y)
                }
                row(top + 3, pivot - 1..pivot + 1)
                listOf(
                    trainingRotate(mirrored),
                    trainingShift(minOf(column(pivot), column(pivot + 1))),
                    lowerTTo(top + 1),
                    trainingRotate(!mirrored),
                )
            }
            else -> {
                row(top, pivot - 1..pivot + 1)
                row(top + 1, pivot..pivot)
                listOf(
                    trainingRotate(!mirrored),
                    trainingShift(minOf(column(pivot), column(pivot + 1))),
                    lowerTTo(top - 1),
                    trainingRotate(!mirrored),
                )
            }
        }
        val label = goal?.title ?: "Обычная линия"
        steps.add(
            TrainingStep(if (goal == null) Piece.I else Piece.T, goal?.lines ?: 1, label,
                moves + trainingDrop(label), spin = goal != null),
        )
        top += height(goal)
    }
    return TrainingPuzzle(filled, steps)
}
