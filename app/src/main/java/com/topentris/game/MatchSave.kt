package com.topentris.game

data class ActiveState(val type: Piece, val rotation: Int, val x: Int, val y: Int)

/** A match that can be written to disk and opened again. */
data class MatchSave(
    val rules: GameConfig,
    val controls: ControlConfig,
    val score: Int,
    val lines: Int,
    val level: Int,
    val combo: Int,
    val paused: Boolean,
    val lastRotation: Boolean,
    val locking: Boolean,
    val lockMs: Double,
    val lockResets: Int,
    val dropMs: Double,
    val softMs: Double,
    val hold: Piece?,
    val holdUsed: Boolean,
    val active: ActiveState?,
    val queue: List<Piece>,
    val bag: List<Piece>,
    val rerollPrevious: Piece?,
    val grid: List<String>,
    val prikolMode: Boolean = false,
    val zenFallMs: Int? = null,
    val blitzSpeed: Int? = null,
    val survival: SurvivalProgress? = null,
    val bagExtras: List<Piece> = emptyList(),
    val elapsedMs: Double = survival?.elapsedMs ?: 0.0,
    val stats: MatchStats = MatchStats(),
) {
    val mode: GameMode
        get() = when {
            survival != null -> GameMode.SURVIVAL
            zenFallMs != null -> GameMode.ZEN
            blitzSpeed != null -> GameMode.BLITZ
            else -> GameMode.FREE
        }

    fun encode(): String = buildString {
        appendLine("2")
        appendLine(encodeRules(rules))
        appendLine(encodeControls(controls))
        appendLine(
            listOf(
                score, lines, level, combo,
                bit(paused), bit(lastRotation), bit(locking),
                lockMs, lockResets, dropMs, softMs, bit(prikolMode),
            ).joinToString(",") + when (mode) {
                GameMode.FREE -> ""
                GameMode.ZEN -> ",$zenFallMs"
                GameMode.BLITZ -> ",$blitzSpeed"
                GameMode.SURVIVAL -> requireNotNull(survival).let {
                    ",,${it.elapsedMs},${it.waveAtMs},${it.waveRows},${it.cancelledRows},${bit(it.ranked)}"
                }
            },
        )
        appendLine(hold?.name ?: "-")
        appendLine(if (holdUsed) "1" else "0")
        val piece = active
        appendLine(if (piece == null) "-" else "${piece.type.name},${piece.rotation},${piece.x},${piece.y}")
        appendLine(queue.joinToString("") { it.name })
        append(encodeBag(bag))
        if (rules.generator == Generator.BAG_PLUS_X) append(',').append(encodeBag(bagExtras))
        appendLine()
        appendLine(rerollPrevious?.name ?: "-")
        // Keep the mode-dependent score line intact, including legacy wave fields.
        appendLine(listOf(
            survival?.elapsedMs ?: elapsedMs, stats.pieces, stats.tetrises,
            stats.tSpins, stats.bestStreak, bit(stats.partial),
        ).joinToString(","))
        grid.forEach { appendLine(it) }
    }

    companion object {
        fun decode(raw: String): MatchSave? = runCatching { parse(raw) }.getOrNull()

        private fun parse(raw: String): MatchSave {
            val lines = raw.trim().lines()
            val version = lines.first()
            require(version == "1" || version == "2")
            var index = 1
            val rules = decodeRules(lines[index++])
            val controls = decodeControls(lines[index++])
            val stats = lines[index++].split(',')
            val legacySurvival = stats.size == 14
            val survival = when {
                legacySurvival -> SurvivalProgress(ranked = false)
                stats.size >= 18 -> {
                    val elapsedMs = stats[13].toDouble()
                    val waveAtMs = stats[14].toDouble()
                    val waveRows = stats[15].toInt()
                    val cancelledRows = stats[16].toInt()
                    // Older saves could store the time bonus separately after a full cancellation.
                    val savedDelayMs = stats.getOrNull(18)?.toDouble() ?: 0.0
                    val deadline = waveAtMs + savedDelayMs
                    require(elapsedMs.isFinite() && elapsedMs >= 0 && elapsedMs < waveAtMs)
                    require(waveAtMs.isFinite() && waveRows in 1..survivalMaxRows(waveAtMs))
                    require(cancelledRows in 0..waveRows)
                    require(savedDelayMs.isFinite() && savedDelayMs >= 0.0 && deadline.isFinite())
                    SurvivalProgress(
                        elapsedMs = elapsedMs,
                        waveAtMs = deadline,
                        waveRows = waveRows,
                        cancelledRows = cancelledRows,
                        ranked = stats[17] == "1",
                    )
                }
                else -> null
            }
            val matchRules = if (legacySurvival) GameConfig.author().copy(generator = Generator.REROLL) else rules
            val hold = pieceOrNull(lines[index++])
            val holdUsed = lines[index++] == "1"
            val active = requireNotNull(activeOrNull(lines[index++]))
            val queue = pieces(lines[index++])
            val bagLine = lines[index++]
            val bag = decodeBag(bagLine.substringBefore(','))
            val bagExtras = decodeBag(bagLine.substringAfter(',', "-"))
            require(bagExtras.size in listOf(0, 1, 2, 4) && bagExtras.distinct().size == bagExtras.size)
            val reroll = pieceOrNull(lines[index++])
            val totals = if (version == "2") lines[index++].split(',') else null
            val elapsed = survival?.elapsedMs ?: totals?.first()?.toDouble() ?: 0.0
            require(elapsed.isFinite() && elapsed >= 0)
            val counters = if (totals == null) MatchStats(partial = true) else {
                require(totals.size == 6)
                val counts = totals.subList(1, 5).map { it.toInt().also { n -> require(n >= 0) } }
                MatchStats(counts[0], counts[1], counts[2], counts[3], partial = totals[5] == "1")
            }
            val grid = lines.subList(index, lines.size).filter { it.isNotEmpty() }
            require(grid.size == ROWS + HIDDEN_ROWS)
            require(grid.all { row -> row.length == COLS && row.all { it in GRID_SYMBOLS } })
            require(active.rotation in 0..3)
            require(Rotation.cells(active.type, active.rotation, active.x, active.y).all { cell ->
                cell.x in 0 until COLS && cell.y in -HIDDEN_ROWS until ROWS &&
                    grid[cell.y + HIDDEN_ROWS][cell.x] == '.'
            })
            val paceRaw = if (survival == null) stats.getOrNull(12)?.takeIf { it.isNotEmpty() } else null
            val pace = paceRaw?.toIntOrNull()
            require(paceRaw == null || pace != null && (ZenTempo.isValid(pace) || BlitzSpeed.isValid(pace)))
            return MatchSave(
                rules = matchRules,
                controls = if (legacySurvival) ControlConfig(vibration = controls.vibration) else controls,
                score = stats[0].toInt(),
                lines = stats[1].toInt(),
                level = if (legacySurvival) matchRules.startLevel + stats[1].toInt() / 10 else stats[2].toInt(),
                combo = stats[3].toInt(),
                paused = stats[4] == "1",
                lastRotation = stats[5] == "1",
                locking = stats[6] == "1",
                lockMs = timer(stats[7]),
                lockResets = stats[8].toInt(),
                dropMs = if (legacySurvival) 0.0 else timer(stats[9]),
                softMs = timer(stats[10]),
                hold = hold,
                holdUsed = holdUsed,
                active = active,
                queue = queue,
                bag = bag,
                rerollPrevious = reroll,
                grid = grid,
                prikolMode = stats.getOrNull(11) == "1",
                zenFallMs = pace?.takeIf(ZenTempo::isValid),
                blitzSpeed = pace?.takeIf(BlitzSpeed::isValid),
                survival = survival,
                bagExtras = bagExtras,
                elapsedMs = elapsed,
                stats = counters,
            )
        }
    }
}

private val GRID_SYMBOLS = ".#" + Piece.playable.joinToString("") { it.name }

private fun timer(raw: String) = raw.toDouble().also { require(it.isFinite() && it >= 0.0) }

private fun bit(value: Boolean) = if (value) "1" else "0"

private fun pieceOrNull(raw: String): Piece? {
    if (raw == "-") return null
    return Piece.playable.first { it.name == raw }
}

private fun pieces(raw: String): List<Piece> = raw.map { char -> Piece.playable.first { it.name == char.toString() } }

private fun encodeBag(bag: List<Piece>): String = if (bag.isEmpty()) "-" else bag.joinToString("") { it.name }

private fun decodeBag(raw: String): List<Piece> = if (raw == "-") emptyList() else pieces(raw)

private fun activeOrNull(raw: String): ActiveState? {
    if (raw == "-") return null
    val parts = raw.split(',')
    return ActiveState(
        type = Piece.playable.first { it.name == parts[0] },
        rotation = parts[1].toInt(),
        x = parts[2].toInt(),
        y = parts[3].toInt(),
    )
}

internal fun encodeRules(rules: GameConfig): String = listOf(
    rules.preset.name,
    rules.rotation.name,
    bit(rules.twoStateSz),
    rules.generator.name,
    bit(rules.hold),
    bit(rules.ghost),
    bit(rules.hardDrop),
    rules.lockDelayMs,
    rules.maxLockResets,
    rules.queueSize,
    rules.scoreTable.name,
).joinToString(",")

internal fun decodeRules(raw: String): GameConfig {
    val parts = raw.split(',')
    return GameConfig(
        preset = enumValueOf(parts[0]),
        rotation = enumValueOf(parts[1]),
        twoStateSz = parts[2] == "1",
        generator = enumValueOf(parts[3]),
        hold = parts[4] == "1",
        ghost = parts[5] == "1",
        hardDrop = parts[6] == "1",
        lockDelayMs = parts[7].toInt(),
        maxLockResets = parts[8].toInt(),
        queueSize = parts[9].toInt().also { require(it in 1..5) },
        scoreTable = enumValueOf(parts[10]),
    )
}

internal fun encodeControls(controls: ControlConfig): String =
    listOf(controls.dasMs, controls.arrMs, controls.softDropMs, bit(controls.vibration)).joinToString(",")

internal fun decodeControls(raw: String): ControlConfig {
    val parts = raw.split(',')
    return ControlConfig(
        dasMs = parts[0].toInt(),
        arrMs = parts[1].toInt(),
        softDropMs = parts[2].toInt(),
        vibration = parts[3] == "1",
    )
}
