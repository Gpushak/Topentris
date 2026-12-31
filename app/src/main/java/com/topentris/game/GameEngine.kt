package com.topentris.game

import kotlin.math.pow

/**
 * Pure rules. Time is supplied by the caller, so a 60 Hz frame and a unit test
 * drive the same path: input, then gravity and lock, then line clear and spawn.
 */
internal class GameEngine(
    val config: GameConfig,
    private val nextInt: (Int) -> Int = { bound -> kotlin.random.Random.nextInt(bound) },
    restored: MatchSave? = null,
    private val zenFallMs: Int? = restored?.zenFallMs,
    private val blitzSpeed: Int? = restored?.blitzSpeed,
    survival: Boolean = restored?.mode == GameMode.SURVIVAL,
    private val training: TrainingPuzzle? = null,
) {
    private val buffer = HIDDEN_ROWS
    private val grid = Array(ROWS + buffer) { arrayOfNulls<Piece>(COLS) }
    private val queue = ArrayDeque<Piece>()
    private val trainingPieces = training?.let { ArrayDeque(it.pieces) }
    var trainingProgress = 0
        private set
    val trainingWon: Boolean get() = training != null && trainingProgress == training.steps.size
    private val randomizer: Randomizer = when (config.generator) {
        Generator.BAG -> BagRandomizer(pending = restored?.bag.orEmpty(), nextInt = nextInt)
        Generator.BAG_PLUS_X -> BagRandomizer.sevenPlusX(restored?.bag.orEmpty(), restored?.bagExtras, nextInt)
        Generator.REROLL -> RerollRandomizer(startPrevious = restored?.rerollPrevious, nextInt = nextInt)
        Generator.UNIFORM -> UniformRandomizer(nextInt)
    }

    private var active: Active? = null
    private var holdPiece: Piece? = null
    private var holdUsed = false
    private var score = 0
    private var lines = 0
    private var level = config.startLevel
    private var combo = -1
    private var stats = restored?.stats ?: MatchStats()
    private var elapsedMs = restored?.survival?.elapsedMs ?: restored?.elapsedMs ?: 0.0
    private var state = PlayState.PLAYING
    private var lastRotation = false
    private var locking = false
    private var lockMs = 0.0
    private var lockResets = 0
    private var survivalProgress = if (survival) restored?.survival ?: SurvivalProgress() else null
    private var survivalRise: SurvivalRise? = null
    // A rejected wave leaves the grid intact. A blocked active piece can end
    // the game after the rows have already been inserted.
    data class FatalRise(val rows: Int, val alreadyInserted: Boolean = false)
    var fatalRise: FatalRise? = null
        private set
    private var dropMs = 0.0
    private var softMs = 0.0
    private var landedThisFrame = false
    private val feedback = linkedSetOf<Feedback>()
    internal var hardDropDistance = 0
        private set
    internal var lastPlacement: List<Cell> = emptyList()
        private set
    private var clearedRowContents = emptyList<ClearedRow>()
    private var popupPoints = 0
    private var popupRow = ROWS / 2
    private var hardDropPoints = 0

    init {
        require(blitzSpeed == null || BlitzSpeed.isValid(blitzSpeed))
        require(zenFallMs == null || blitzSpeed == null)
        if (restored == null) {
            training?.filled?.forEach { cell -> grid[cell.y + buffer][cell.x] = Piece.GARBAGE }
            spawn(keepHoldUsed = false)
        } else {
            restore(restored)
        }
    }

    fun capture(controls: ControlConfig = ControlConfig()): MatchSave {
        val rows = ArrayList<String>(ROWS + buffer)
        for (y in -buffer until ROWS) {
            rows += (0 until COLS).joinToString("") { x ->
                when (val tile = grid[y + buffer][x]) {
                    null -> "."
                    Piece.GARBAGE -> "#"
                    else -> tile.name
                }
            }
        }
        val piece = active
        val bagRandomizer = randomizer as? BagRandomizer
        return MatchSave(
            rules = config,
            controls = controls,
            score = score,
            lines = lines,
            level = level,
            combo = combo,
            paused = state == PlayState.PAUSED,
            lastRotation = lastRotation,
            locking = locking,
            lockMs = lockMs,
            lockResets = lockResets,
            dropMs = dropMs,
            softMs = softMs,
            hold = holdPiece,
            holdUsed = holdUsed,
            active = piece?.let { ActiveState(it.type, it.rotation, it.x, it.y) },
            queue = queue.toList(),
            bag = bagRandomizer?.pending().orEmpty(),
            bagExtras = bagRandomizer?.pendingExtras().orEmpty(),
            rerollPrevious = (randomizer as? RerollRandomizer)?.previousPiece(),
            grid = rows,
            zenFallMs = zenFallMs,
            blitzSpeed = blitzSpeed,
            survival = survivalProgress,
            elapsedMs = elapsedMs,
            stats = stats,
        )
    }

    private fun restore(saved: MatchSave) {
        saved.grid.forEachIndexed { row, cells ->
            cells.forEachIndexed { x, char ->
                grid[row][x] = when (char) {
                    '.' -> null
                    '#' -> Piece.GARBAGE
                    else -> Piece.playable.first { it.name == char.toString() }
                }
            }
        }
        queue.clear()
        queue.addAll(saved.queue.take(config.queueSize))
        while (queue.size < config.queueSize) queue.addLast(randomizer.next())
        val piece = saved.active
        active = piece?.let { Active(it.type, it.rotation, it.x, it.y) }
        holdPiece = saved.hold
        holdUsed = saved.holdUsed
        score = saved.score
        lines = saved.lines
        level = saved.level
        combo = saved.combo
        state = if (saved.paused) PlayState.PAUSED else PlayState.PLAYING
        lastRotation = saved.lastRotation
        locking = saved.locking
        lockMs = saved.lockMs
        lockResets = saved.lockResets
        dropMs = saved.dropMs
        softMs = saved.softMs
    }

    fun frame(dtMillis: Double, input: FrameInput = FrameInput(), softDropMs: Double = 50.0): GameSnapshot {
        feedback.clear()
        hardDropDistance = 0
        lastPlacement = emptyList()
        clearedRowContents = emptyList()
        popupPoints = 0
        hardDropPoints = 0
        landedThisFrame = false
        if (state != PlayState.PLAYING) return snapshot()

        elapsedMs += dtMillis
        survivalProgress = survivalProgress?.copy(elapsedMs = elapsedMs)
        advancePiece(dtMillis, input, softDropMs)
        raiseDueSurvivalWaves()
        return snapshot()
    }

    private fun advancePiece(dtMillis: Double, input: FrameInput, softDropMs: Double) {
        if (input.hold) tryHold()
        if (state != PlayState.PLAYING) return

        val beforeMove = active
        when {
            input.rotateCw -> tryRotate(1)
            input.rotateCcw -> tryRotate(-1)
        }
        // A grounded move can exhaust the reset limit and spawn a new piece.
        // The rest of this frame's input still belongs to the previous piece.
        if (state != PlayState.PLAYING || Feedback.LOCK in feedback) return

        if (input.targetColumn != null) {
            alignToColumn(input.targetColumn)
        } else if (input.shift != 0 && input.shiftSteps > 0) {
            val dir = if (input.shift > 0) 1 else -1
            var remaining = input.shiftSteps
            while (remaining > 0 && state == PlayState.PLAYING && tryShift(dir)) remaining--
        }
        if (state != PlayState.PLAYING || Feedback.LOCK in feedback) return

        // A sideways escape from a blocked entrance should reveal the piece
        // immediately, even with slow gravity or no ghost.
        val piece = active
        if (piece != null && piece !== beforeMove && piece.y < 0 && cellsOf(piece).maxOf { it.y } == -1) {
            active = enterIfFree(piece)
        }
        if (input.hardDrop && config.hardDrop) {
            hardDrop()
        } else {
            val followedFinger = nudgeWithFinger(input.softSteps)
            if (state == PlayState.PLAYING && !followedFinger) {
                applyDrop(dtMillis, input.softDrop, softDropMs)
            }
            applyLock(dtMillis)
        }
    }

    private fun raiseDueSurvivalWaves() {
        var progress = survivalProgress ?: return
        while (state == PlayState.PLAYING && progress.elapsedMs >= progress.waveAtMs) {
            val rows = progress.pendingRows
            if (rows > 0 && addGarbageRows(rows)) {
                survivalRise = SurvivalRise(progress.waveAtMs, rows)
            }
            if (state != PlayState.PLAYING) break
            progress = progress.planNextWave(nextInt)
        }
        survivalProgress = progress
    }

    private fun addGarbageRows(rows: Int): Boolean {
        if (rows > ROWS || (0 until buffer + rows).any { row -> grid[row].any { it != null } }) {
            fatalRise = FatalRise(rows)
            state = PlayState.GAME_OVER
            return false
        }

        val gap = nextInt(COLS)
        val recycled = grid.take(rows)
        for (row in 0 until grid.size - rows) grid[row] = grid[row + rows]
        for ((index, row) in recycled.withIndex()) {
            row.fill(Piece.GARBAGE)
            row[gap] = null
            grid[grid.size - rows + index] = row
        }

        val piece = active ?: return true
        if (fits(piece)) return true
        for (lift in 1..rows) {
            val raised = piece.copy(y = piece.y - lift)
            if (fits(raised)) {
                active = raised
                return true
            }
        }
        fatalRise = FatalRise(rows, alreadyInserted = true)
        state = PlayState.GAME_OVER
        return false
    }

    /** One cell per call, so a finger soft drop catches up smoothly instead of jumping. */
    private fun nudgeWithFinger(requested: Int): Boolean {
        if (requested <= 0 || state != PlayState.PLAYING || !canMoveDown()) return false
        stepDown(scoreSoft = true, lockCredit = 0.0)
        return true
    }

    val playState: PlayState get() = state

    fun pause() {
        if (state == PlayState.PLAYING) state = PlayState.PAUSED
    }

    fun resume() {
        if (state == PlayState.PAUSED) state = PlayState.PLAYING
    }

    fun snapshot(): GameSnapshot {
        val locked = List(ROWS * COLS) { index ->
            val x = index % COLS
            val y = index / COLS
            grid[y + buffer][x]
        }
        val piece = active
        val activeCells = piece?.let { cellsOf(it) }.orEmpty()
        val ghost = if (config.ghost && piece != null && state != PlayState.GAME_OVER) {
            val dropped = piece.copy(y = ghostY(piece))
            val ghosts = cellsOf(dropped)
            if (ghosts.toSet() == activeCells.toSet()) emptyList() else ghosts
        } else {
            emptyList()
        }
        return GameSnapshot(
            cells = locked,
            active = activeCells,
            activeType = piece?.type,
            ghost = ghost,
            hold = holdPiece,
            holdUsed = holdUsed,
            queue = queue.toList(),
            score = score,
            level = level,
            lines = lines,
            state = state,
            feedback = feedback.toSet(),
            popupPoints = popupPoints,
            popupRow = popupRow,
            clearedRowContents = clearedRowContents,
            survival = survivalProgress,
            survivalRise = survivalRise,
            // Keep sub-second ticks out of the HUD's recomposition path.
            elapsedMs = if (state == PlayState.PLAYING) elapsedMs.toLong() / 1000 * 1000 else elapsedMs.toLong(),
            stats = stats,
        )
    }

    internal fun debugPiece(type: Piece, rotation: Int, x: Int, y: Int) {
        active = Active(type, rotation, x, y)
        lastRotation = false
        locking = false
        lockMs = 0.0
        lockResets = 0
        dropMs = 0.0
        softMs = 0.0
        state = PlayState.PLAYING
    }

    internal fun debugFill(x: Int, y: Int, type: Piece = Piece.J) {
        grid[y + buffer][x] = type
    }

    private fun tryHold() {
        if (!config.hold || holdUsed || state != PlayState.PLAYING) return
        val current = active ?: return
        val swapped = holdPiece
        holdPiece = current.type
        holdUsed = true
        if (swapped == null) {
            spawn(keepHoldUsed = true)
        } else {
            enterPiece(swapped)
        }
    }

    private fun tryRotate(direction: Int): Boolean {
        val piece = active ?: return false
        if (state != PlayState.PLAYING) return false
        val to = nextRotation(piece, direction)
        val kicks = if (config.rotation == RotationSystem.SRS && !twoState(piece.type)) {
            Rotation.kicks(piece.type, piece.rotation, to)
        } else {
            listOf(Cell(0, 0))
        }
        for (kick in kicks) {
            val moved = piece.copy(rotation = to, x = piece.x + kick.x, y = piece.y + kick.y)
            if (!fits(moved)) continue
            val wasLocking = locking
            active = moved
            lastRotation = true
            feedback.add(Feedback.ROTATE)
            noteGroundAction(wasLocking)
            return state == PlayState.PLAYING && Feedback.LOCK !in feedback
        }
        return false
    }

    private fun tryShift(direction: Int): Boolean {
        val piece = active ?: return false
        val moved = piece.copy(x = piece.x + direction)
        if (!fits(moved)) return false
        val wasLocking = locking
        active = moved
        lastRotation = false
        noteGroundAction(wasLocking)
        return state == PlayState.PLAYING && Feedback.LOCK !in feedback
    }

    private fun alignToColumn(target: Int) {
        repeat(COLS) {
            if (state != PlayState.PLAYING) return
            val cells = cellsOf(active ?: return)
            val center = (cells.minOf { it.x } + cells.maxOf { it.x }) / 2
            if (center == target) return
            val direction = if (target > center) 1 else -1
            if (!tryShift(direction)) return
        }
    }

    private fun hardDrop() {
        val piece = active ?: return
        var distance = 0
        var cursor = piece
        while (true) {
            val below = cursor.copy(y = cursor.y + 1)
            if (!fits(below)) break
            cursor = below
            distance++
        }
        active = cursor
        if (config.scoreTable == ScoreTable.GUIDELINE) {
            val bonus = distance * 2
            addScore(bonus)
            hardDropPoints = bonus
        }
        hardDropDistance = distance
        feedback.add(Feedback.HARD_DROP)
        lockPiece()
    }

    private fun applyDrop(dtMillis: Double, soft: Boolean, softDropMs: Double) {
        if (state != PlayState.PLAYING || active == null) return
        val gravityMs = gravityIntervalMs()
        if (soft && softDropMs < gravityMs) {
            dropByTimer(dtMillis, softDropMs, scoreSoft = true, accumulator = Accumulator.SOFT)
            return
        }
        softMs = 0.0
        dropByTimer(dtMillis, gravityMs, scoreSoft = false, accumulator = Accumulator.GRAVITY)
    }

    private enum class Accumulator { SOFT, GRAVITY }

    private fun dropByTimer(dtMillis: Double, step: Double, scoreSoft: Boolean, accumulator: Accumulator) {
        fun read(): Double = if (accumulator == Accumulator.SOFT) softMs else dropMs
        fun write(value: Double) {
            if (accumulator == Accumulator.SOFT) softMs = value else dropMs = value
        }
        if (!canMoveDown()) {
            if (config.lockDelayMs <= 0) {
                write(read() + dtMillis)
                if (step <= 0.0 || read() >= step) {
                    write(0.0)
                    lockPiece()
                }
            } else if (!locking) {
                locking = true
                lockMs = 0.0
                lockResets = 0
            }
            return
        }
        write(read() + dtMillis)
        if (step <= 0.0) {
            stepDown(scoreSoft = scoreSoft, lockCredit = 0.0)
            write(0.0)
            return
        }
        var steps = 0
        while (read() >= step && steps < 20 && state == PlayState.PLAYING) {
            if (!canMoveDown()) {
                if (config.lockDelayMs <= 0) lockPiece()
                return
            }
            write(read() - step)
            if (!stepDown(scoreSoft = scoreSoft, lockCredit = read())) return
            steps++
        }
    }

    private fun stepDown(scoreSoft: Boolean, lockCredit: Double): Boolean {
        val piece = active ?: return false
        val moved = piece.copy(y = piece.y + 1)
        if (!fits(moved)) return false
        active = moved
        if (scoreSoft) addScore(1)
        lastRotation = false
        lockResets = 0
        if (!canMoveDown()) {
            if (config.lockDelayMs <= 0) {
                lockPiece()
                return false
            }
            locking = true
            lockMs = lockCredit.coerceAtLeast(0.0)
            landedThisFrame = true
            if (lockMs >= config.lockDelayMs) {
                lockPiece()
                return false
            }
        } else {
            locking = false
            lockMs = 0.0
        }
        return true
    }

    private fun applyLock(dtMillis: Double) {
        if (!locking || state != PlayState.PLAYING || config.lockDelayMs <= 0) return
        if (landedThisFrame) return
        lockMs += dtMillis
        if (lockMs >= config.lockDelayMs) lockPiece()
    }

    private fun noteGroundAction(wasLocking: Boolean) {
        if (state != PlayState.PLAYING) return
        if (!canMoveDown()) {
            if (config.lockDelayMs <= 0) return
            if (!wasLocking) {
                locking = true
                lockMs = 0.0
                return
            }
            if (lockResets >= config.maxLockResets) {
                lockPiece()
            } else {
                lockResets += 1
                lockMs = 0.0
                locking = true
            }
        } else if (wasLocking) {
            locking = false
            lockMs = 0.0
            lockResets = 0
            dropMs = 0.0
            softMs = 0.0
        }
    }

    private fun lockPiece() {
        val piece = active ?: return
        if (state != PlayState.PLAYING) return
        val placed = cellsOf(piece)
        // A piece resting above row zero may still escape during lock delay.
        // Only a completely hidden lock ends the game here.
        if (placed.all { it.y < 0 }) {
            active = null
            state = PlayState.GAME_OVER
            return
        }
        val spin = isTSpin(piece)
        lastPlacement = placed
        for (cell in placed) {
            if (cell.y in -buffer until ROWS && cell.x in 0 until COLS) {
                grid[cell.y + buffer][cell.x] = piece.type
            }
        }
        clearedRowContents = clearFullRows()
        val cleared = clearedRowContents.size
        val scoringLevel = level
        var gained = if (spin) {
            tSpinBase(cleared) * scoringLevel
        } else if (cleared > 0) {
            lineBase(cleared, scoringLevel)
        } else {
            0
        }
        if (cleared > 0) {
            survivalProgress = survivalProgress?.reward(cleared, spin)
            combo += 1
            if (config.scoreTable == ScoreTable.GUIDELINE && combo > 0) {
                gained += 50 * combo * scoringLevel
            }
            lines += cleared
            level = levelFor(lines)
        } else {
            combo = -1
        }
        // The scoring combo starts at zero on the first consecutive clear.
        stats = stats.copy(
            pieces = stats.pieces + 1,
            tetrises = stats.tetrises + if (cleared == 4) 1 else 0,
            tSpins = stats.tSpins + if (spin) 1 else 0,
            bestStreak = maxOf(stats.bestStreak, combo + 1),
        )
        addScore(gained)
        if (gained > 0) popupPoints = gained + hardDropPoints
        popupRow = if (cleared > 0) {
            clearedRowContents.sumOf { it.y } / cleared
        } else {
            val rows = placed.map { it.y }.filter { it in 0 until ROWS }
            if (rows.isEmpty()) ROWS / 2 else rows.sum() / rows.size
        }
        feedback.add(Feedback.LOCK)
        lastRotation = false
        locking = false
        lockMs = 0.0
        lockResets = 0
        active = null
        when (training?.completion) {
            TrainingCompletion.SEQUENCE -> {
                if (training.steps.getOrNull(trainingProgress)?.matches(piece.type, spin, cleared) == true) {
                    trainingProgress++
                }
            }
            TrainingCompletion.FOUR_LINES -> {
                if (piece.type == Piece.I && cleared == 4) trainingProgress = training.steps.size
            }
            null -> Unit
        }
        if (trainingWon) {
            state = PlayState.GAME_OVER
        } else {
            spawn(keepHoldUsed = false)
        }
    }

    private fun clearFullRows(): List<ClearedRow> {
        val full = mutableListOf<ClearedRow>()
        for (y in -buffer until ROWS) {
            val row = grid[y + buffer]
            if (row.all { it != null }) full.add(ClearedRow(y, row.filterNotNull()))
        }
        if (full.isEmpty()) return full
        val fullRows = full.map { it.y }
        val kept = mutableListOf<Triple<Int, Int, Piece>>()
        for (y in -buffer until ROWS) {
            if (y in fullRows) continue
            for (x in 0 until COLS) {
                val type = grid[y + buffer][x] ?: continue
                kept.add(Triple(x, y, type))
            }
        }
        for (row in grid) row.fill(null)
        for ((x, y, type) in kept) {
            val fall = fullRows.count { it > y }
            val nextY = y + fall
            if (nextY in -buffer until ROWS) grid[nextY + buffer][x] = type
        }
        return full
    }

    private fun spawn(keepHoldUsed: Boolean) {
        fillQueue()
        val type = queue.removeFirstOrNull() ?: nextPiece()
        if (type == null) {
            state = PlayState.GAME_OVER
            return
        }
        fillQueue()
        if (!keepHoldUsed) holdUsed = false
        enterPiece(type)
    }

    private fun enterPiece(type: Piece) {
        val spawned = Active(type, 0, Rotation.spawnX(type), Rotation.spawnY(type))
        if (!fits(spawned)) {
            active = null
            state = PlayState.GAME_OVER
            return
        }
        active = enterIfFree(spawned)
        lastRotation = false
        locking = false
        lockMs = 0.0
        lockResets = 0
        dropMs = 0.0
        softMs = 0.0
    }

    // The initial step costs no gravity time and earns no drop points.
    private fun enterIfFree(piece: Active): Active =
        piece.copy(y = piece.y + 1).takeIf { fits(it) } ?: piece

    private fun nextPiece(): Piece? =
        if (trainingPieces == null) randomizer.next() else trainingPieces.removeFirstOrNull()

    private fun fillQueue() {
        while (queue.size < config.queueSize) queue.addLast(nextPiece() ?: break)
    }

    private fun isTSpin(piece: Active): Boolean {
        if (piece.type != Piece.T || !lastRotation || config.scoreTable != ScoreTable.GUIDELINE) return false
        val corners = listOf(
            piece.x to piece.y,
            piece.x + 2 to piece.y,
            piece.x to piece.y + 2,
            piece.x + 2 to piece.y + 2,
        )
        return corners.count { (x, y) -> solid(x, y) } >= 3
    }

    private fun tSpinBase(cleared: Int): Int = when (cleared) {
        0 -> 400
        1 -> 800
        2 -> 1200
        else -> 1600
    }

    private fun lineBase(cleared: Int, scoringLevel: Int): Int {
        return if (config.scoreTable == ScoreTable.GUIDELINE) {
            val base = when (cleared) {
                1 -> 100
                2 -> 300
                3 -> 500
                else -> 800
            }
            base * scoringLevel
        } else {
            val base = when (cleared) {
                1 -> 40
                2 -> 100
                3 -> 300
                else -> 1200
            }
            base * (scoringLevel + 1)
        }
    }

    private fun levelFor(clearedLines: Int): Int {
        val speed = blitzSpeed ?: 1
        return config.startLevel + clearedLines * speed / 10
    }

    private fun gravityIntervalMs(): Double {
        if (training != null) return 1_000.0
        if (survivalProgress != null) return SURVIVAL_FALL_MS.toDouble()
        if (zenFallMs != null) return zenFallMs.toDouble()
        return if (config.gravity == Gravity.NES) {
            nesFrames(level) * (1000.0 / 60.0)
        } else {
            val steps = (level - 1).coerceAtLeast(0)
            val base = (0.8 - 0.007 * steps).coerceAtLeast(0.001)
            val seconds = base.pow(steps)
            val ms = seconds * 1000.0
            val fastest = 1000.0 / 60.0 / 20.0
            ms.coerceAtLeast(fastest)
        }
    }

    private fun nesFrames(level: Int): Int = when {
        level <= 0 -> 48
        level == 1 -> 43
        level == 2 -> 38
        level == 3 -> 33
        level == 4 -> 28
        level == 5 -> 23
        level == 6 -> 18
        level == 7 -> 13
        level == 8 -> 8
        level == 9 -> 6
        level <= 12 -> 5
        level <= 15 -> 4
        level <= 18 -> 3
        level <= 28 -> 2
        else -> 1
    }

    private fun nextRotation(piece: Active, direction: Int): Int {
        if (piece.type == Piece.O) return 0
        if (twoState(piece.type)) return if (piece.rotation == 0) 1 else 0
        return if (direction > 0) (piece.rotation + 1) and 3 else (piece.rotation + 3) and 3
    }

    private fun twoState(type: Piece): Boolean {
        return config.twoStateSz && (type == Piece.S || type == Piece.Z)
    }

    private fun canMoveDown(): Boolean {
        val piece = active ?: return false
        return fits(piece, piece.y + 1)
    }

    private fun ghostY(piece: Active): Int {
        var y = piece.y
        while (fits(piece, y + 1)) y++
        return y
    }

    // Ghost projection checks up to a whole column on every frame.
    private fun fits(piece: Active, y: Int = piece.y): Boolean =
        Rotation.offsets(piece.type, piece.rotation).none { (dx, dy) -> solid(piece.x + dx, y + dy) }

    private fun solid(x: Int, y: Int): Boolean {
        if (x !in 0 until COLS || y >= ROWS || y < -buffer) return true
        return grid[y + buffer][x] != null
    }

    private fun cellsOf(piece: Active): List<Cell> {
        return Rotation.cells(piece.type, piece.rotation, piece.x, piece.y)
    }

    private fun addScore(points: Int) {
        if (points <= 0) return
        score = (score.toLong() + points).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    private data class Active(val type: Piece, val rotation: Int, val x: Int, val y: Int)
}
