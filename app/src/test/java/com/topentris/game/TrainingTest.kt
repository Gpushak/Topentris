package com.topentris.game

import java.math.BigInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrainingTest {
    private val rules = GameConfig.guideline().copy(hold = false)

    @Test
    fun generatedPuzzlesAreSolvableFromNormalSpawn() {
        val rounds = (1L..32L).map(BigInteger::valueOf) + BigInteger("100000000000000000000000")
        for (kind in TrainingKind.entries) {
            for (round in rounds) {
                for (task in 1..TrainingStage.TASKS_PER_ROUND) {
                    val stage = TrainingStage(kind, round, task)
                    val puzzle = stage.puzzle()
                    val engine = GameEngine(rules, training = puzzle)
                    for ((index, step) in puzzle.steps.withIndex()) {
                        assertEquals("$stage, фигура $index", step.piece, engine.snapshot().activeType)
                        val positions = step.moves.map { move ->
                            repeat(move.times) { engine.frame(0.0, move.input) }
                            engine.snapshot().active
                        }
                        if (puzzle.completion == TrainingCompletion.SEQUENCE || index == puzzle.steps.lastIndex) {
                            assertEquals("$stage, фигура $index, позиции $positions", index + 1, engine.trainingProgress)
                        }
                    }
                    assertEquals(stage.toString(), puzzle.steps.sumOf { it.lines }, engine.snapshot().lines)
                    assertTrue(stage.toString(), engine.trainingWon)
                    assertEquals(PlayState.GAME_OVER, engine.playState)
                }
            }
        }
    }

    @Test
    fun roundAndTaskIdentifyARepeatablePuzzle() {
        val first = TrainingStage(TrainingKind.T_SPIN)
        assertEquals(2, first.next().task)
        assertEquals(3, first.next().next().task)
        assertEquals(TrainingStage(first.kind, BigInteger.TWO), first.next().next().next())
        assertTrue(first.next().puzzle().pieces.size > first.puzzle().pieces.size)

        val late = TrainingStage(first.kind, BigInteger("100000000000000000000000"), 3)
        val next = late.next().copy(task = late.task)
        assertEquals(late.tier, next.tier)
        assertEquals(late.puzzle(), late.copy().puzzle())
        assertNotEquals(late.puzzle().filled, next.puzzle().filled)
    }

    @Test
    fun ordinaryLineClearDoesNotWinAndExhaustedQueueLeavesFinalBoard() {
        val puzzle = TrainingPuzzle(
            filled = (3 until COLS).map { Cell(it, ROWS - 1) },
            steps = listOf(TrainingStep(Piece.T, 1, "T-Spin Single", emptyList(), spin = true)),
        )
        val engine = GameEngine(rules, nextInt = { error("Unexpected random piece") }, training = puzzle)
        val result = engine.frame(0.0, FrameInput(targetColumn = 1, hardDrop = true))
        assertEquals(1, result.lines)
        assertEquals(PlayState.GAME_OVER, result.state)
        assertFalse(engine.trainingWon)
        assertNull(result.activeType)
        assertTrue(result.queue.isEmpty())
        assertEquals(result.cells, engine.frame(1_000.0).cells)
        assertEquals(Piece.T, GameEngine(rules, training = puzzle).snapshot().activeType)
    }

    @Test
    fun solutionReplaysConsecutiveAndSeparatedSpinsWithoutChangingTheAttempt() {
        val first = TrainingStage(TrainingKind.T_SPIN)
        val consecutive = first.copy(task = 3).puzzle()
        val separated = first.copy(round = BigInteger.TWO, task = 3).puzzle()
        assertEquals(listOf(Piece.T, Piece.T), consecutive.pieces)
        assertEquals(listOf(Piece.T, Piece.I, Piece.T), separated.pieces)

        val attempt = GameEngine(rules, training = separated)
        val start = attempt.snapshot()
        repeat(separated.steps.size) { attempt.frame(0.0, FrameInput(hardDrop = true)) }
        assertFalse(attempt.trainingWon)
        val failed = attempt.snapshot()
        val solution = separated.solution(rules)
        assertEquals(start, solution.first().snapshot)
        assertEquals(separated.steps.sumOf { it.lines }, solution.last().snapshot.lines)
        assertEquals(PlayState.GAME_OVER, solution.last().snapshot.state)
        assertEquals(failed, attempt.snapshot())
    }

    @Test
    fun mixedSpinTrainingShufflesAllThreeCasesInEachRound() {
        val rounds = (1L..10L).map { round ->
            (1..TrainingStage.TASKS_PER_ROUND).map { task ->
                TrainingStage(TrainingKind.T_SPIN, BigInteger.valueOf(round), task).puzzle().steps.last().lines
            }
        }
        assertTrue(rounds.all { it.toSet() == setOf(1, 2, 3) })
        assertTrue(rounds.distinct().size > 1)
    }

    @Test
    fun identicalPiecesCanFillTheirTargetsInReverseOrder() {
        val well = 4
        val holes = listOf(0, 7).flatMap { Rotation.cells(Piece.L, 2, it, ROWS - 5) }.toSet()
        val puzzle = TrainingPuzzle(
            filled = (ROWS - 4 until ROWS).flatMap { y ->
                (0 until COLS).map { Cell(it, y) }.filter { it.x != well && it !in holes }
            },
            steps = listOf(0, 7).map { left ->
                TrainingStep(Piece.L, 0, "L", listOf(
                    trainingRotate(true), trainingRotate(true), trainingShift(left + 1), trainingDrop("заполни край"),
                ))
            } + TrainingStep(Piece.I, 4, "I", emptyList()),
            completion = TrainingCompletion.FOUR_LINES,
        )
        val engine = GameEngine(rules, training = puzzle)
        fun dropEdge(column: Int) {
            engine.frame(0.0, FrameInput(rotateCw = true))
            engine.frame(0.0, FrameInput(rotateCw = true, targetColumn = column, hardDrop = true))
        }
        dropEdge(8)
        assertFalse(engine.trainingWon)
        dropEdge(1)
        engine.frame(0.0, FrameInput(rotateCw = true, targetColumn = well, hardDrop = true))
        assertTrue(engine.trainingWon)
    }

    @Test
    fun fourLineGoalAcceptsAWellInADifferentColumn() {
        val well = 6
        val puzzle = TrainingPuzzle(
            filled = (ROWS - 4 until ROWS).flatMap { y ->
                (0 until COLS).filter { it != well }.map { Cell(it, y) }
            },
            steps = listOf(TrainingStep(Piece.I, 4, "I", listOf(trainingShift(4)))),
            completion = TrainingCompletion.FOUR_LINES,
        )
        val engine = GameEngine(rules, training = puzzle)
        engine.frame(0.0, FrameInput(rotateCw = true, targetColumn = well, hardDrop = true))
        assertTrue(engine.trainingWon)
    }

    @Test
    fun everyWellShowsItsWholeQueueAndTheAdvancedVariantsUseEveryPieceType() {
        val puzzles = (1L..32L).flatMap { round ->
            (1..TrainingStage.TASKS_PER_ROUND).map { task ->
                TrainingStage(TrainingKind.I_WELL, BigInteger.valueOf(round), task).puzzle()
            }
        }
        assertEquals(Piece.playable.toSet(), puzzles.flatMap { it.pieces }.toSet())
        assertEquals(16, puzzles.minOf { it.filled.size })
        assertEquals(6, puzzles.maxOf { it.pieces.size })
        for (puzzle in puzzles) {
            val start = GameEngine(rules, training = puzzle).snapshot()
            assertEquals(puzzle.pieces, listOfNotNull(start.activeType) + start.queue)
            assertEquals(Piece.I, puzzle.pieces.last())
        }
    }
}
