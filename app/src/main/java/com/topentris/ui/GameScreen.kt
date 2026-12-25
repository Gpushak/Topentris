package com.topentris.ui

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntSize
import com.topentris.R
import com.topentris.game.VisualStyle
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.topentris.audio.Effects
import com.topentris.audio.PrikolEffects
import com.topentris.audio.Soundtrack
import com.topentris.data.SettingsRepository
import com.topentris.game.COLS
import com.topentris.game.Cell
import com.topentris.game.ControlConfig
import com.topentris.game.DropSensitivity
import com.topentris.game.SwipeSensitivity
import com.topentris.game.DasController
import com.topentris.game.Feedback
import com.topentris.game.FrameInput
import com.topentris.game.GameConfig
import com.topentris.game.GameMode
import com.topentris.game.GameEngine
import com.topentris.game.TrainingStage
import com.topentris.game.TrainingCompletion
import com.topentris.game.puzzle
import com.topentris.game.SURVIVAL_FLASH_MS
import com.topentris.game.SURVIVAL_RISE_MS
import com.topentris.game.SurvivalProgress
import com.topentris.game.survivalFlashStrength
import com.topentris.game.survivalMaxRows
import com.topentris.game.GameSnapshot
import com.topentris.game.MatchSave
import com.topentris.game.Piece
import com.topentris.game.PlayState
import com.topentris.game.ROWS
import com.topentris.game.Rotation
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt

@Composable
internal fun GameScreen(
    survival: Boolean,
    rules: GameConfig,
    controls: ControlConfig,
    sessionId: Int,
    repository: SettingsRepository,
    soundtrack: Soundtrack,
    effects: Effects,
    scorePopups: Boolean,
    splitRotate: Boolean,
    showButtons: Boolean,
    dropSensitivity: Int,
    swipeSensitivity: Int,
    prikolMode: Boolean,
    prikolVolume: Float,
    resume: MatchSave?,
    zenFallMs: Int?,
    blitzSpeed: Int?,
    training: TrainingStage?,
    onExit: () -> Unit,
    onRestart: () -> Unit,
    onTrainingSuccess: () -> Unit,
) {
    val visuals = LocalVisuals.current
    val world = LocalWorld.current
    val music = LocalLcdMusic.current
    val lcd = if (visuals.lcd) {
        val image = ImageBitmap.imageResource(R.drawable.lcd_moscow)
        // A successful training task opens the next board while its fireworks are still visible.
        val salute = remember { LcdSalute() }
        remember(sessionId, image) { LcdMotion(image, salute) }
    } else null
    var recordsOpen by remember(sessionId) { mutableStateOf(false) }
    var fillFinished by remember(sessionId) { mutableStateOf(false) }
    val voidFeedback = remember(sessionId, world) { world?.let { VoidFeedback() } }
    val dust = remember(sessionId) { androidx.compose.runtime.mutableStateListOf<VoidDust>() }
    val tiles = neonTiles(visuals)
    val voidCache = if (visuals.digital) remember { VoidFieldCache() } else null
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val puzzle = remember(sessionId) { training?.puzzle() }
    val engine = remember(sessionId) {
        GameEngine(
            rules,
            restored = resume,
            zenFallMs = zenFallMs,
            blitzSpeed = blitzSpeed,
            survival = survival,
            training = puzzle,
        )
    }
    val live = remember(sessionId) { LiveInput() }
    val das = remember(sessionId) { DasController() }
    var snap by remember(sessionId) { mutableStateOf(engine.snapshot()) }
    var solutionIndex by remember(sessionId) { mutableStateOf<Int?>(null) }
    val showingSolution = solutionIndex != null
    val solution = remember(puzzle, showingSolution) {
        if (showingSolution) puzzle?.solution(rules).orEmpty() else emptyList()
    }
    val solutionFrame = solutionIndex?.let { solution[it] }
    val displayed = solutionFrame?.snapshot ?: snap
    var resumeSeconds by remember(sessionId) { mutableStateOf<Int?>(null) }
    val countingDown = resumeSeconds != null
    val playing = snap.state == PlayState.PLAYING
    DisposableEffect(world, playing, showingSolution) {
        world?.playing = playing && !showingSolution
        onDispose { world?.playing = false }
    }
    var lineClear by remember(sessionId) { mutableStateOf<LineClearAnimation?>(null) }
    var lineClearElapsed by remember(sessionId) { mutableLongStateOf(0L) }
    var survivalRiseElapsedMs by remember(sessionId) { mutableDoubleStateOf(SURVIVAL_FLASH_MS) }
    val gameOver = snap.state == PlayState.GAME_OVER || (lineClear != null && engine.playState == PlayState.GAME_OVER)
    val lifecycleOwner = LocalLifecycleOwner.current
    var foreground by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    val prikolEffects = remember(sessionId) {
        if (prikolMode) PrikolEffects(context.applicationContext) else null
    }
    val board = remember(sessionId) { BoardRef(rules, snap, splitRotate) }
    board.rules = rules
    board.snap = snap
    board.splitRotate = splitRotate
    val controlsState = rememberUpdatedState(controls)
    val popupsEnabled = rememberUpdatedState(scorePopups)
    var floaters by remember(sessionId) { mutableStateOf(emptyList<ScoreFloater>()) }
    var clock by remember(sessionId) { mutableLongStateOf(0L) }
    var recordPlace by remember(sessionId) { mutableStateOf<Int?>(null) }
    var scoreSent by remember(sessionId) { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val window = (context as Activity).window
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    DisposableEffect(prikolEffects) {
        onDispose { prikolEffects?.release() }
    }
    SideEffect { prikolEffects?.setVolume(prikolVolume) }

    suspend fun storeMatch() {
        if (training != null) return
        if (engine.playState == PlayState.GAME_OVER) repository.clearMatch()
        else repository.saveMatch(engine.capture(controls).copy(prikolMode = prikolMode))
    }

    fun persist() {
        scope.launch {
            withContext(NonCancellable) { storeMatch() }
        }
    }
    fun publishSnapshot(next: GameSnapshot) {
        snap = next
        board.snap = next
    }
    fun refreshSnapshot(stateDuringClear: PlayState) {
        publishSnapshot(if (lineClear == null) engine.snapshot() else snap.copy(state = stateDuringClear))
    }
    fun showScoreGain(next: GameSnapshot, now: Long) {
        if (!popupsEnabled.value || next.popupPoints <= 0) return
        if (voidFeedback != null) {
            voidFeedback.award(next.popupPoints)
            return
        }
        clock = now
        floaters = floaters + ScoreFloater(
            points = next.popupPoints,
            tetris = next.clearedLines >= 4,
            row = next.popupRow,
            born = now,
        )
    }
    fun pauseMatch() {
        engine.pause()
        prikolEffects?.setPaused(true)
        resumeSeconds = null
        live.clear()
        das.reset()
        refreshSnapshot(PlayState.PAUSED)
    }
    DisposableEffect(lifecycleOwner, engine) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    foreground = false
                    prikolEffects?.setPaused(true)
                    if (snap.state != PlayState.GAME_OVER) pauseMatch()
                    persist()
                }
                Lifecycle.Event.ON_RESUME -> {
                    foreground = true
                    prikolEffects?.setPaused(snap.state == PlayState.PAUSED)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(engine, countingDown) {
        if (!countingDown) return@LaunchedEffect
        for (seconds in 2 downTo 0) {
            delay(1_000)
            if (resumeSeconds == null) return@LaunchedEffect
            if (seconds > 0) resumeSeconds = seconds
        }
        live.clear()
        engine.resume()
        prikolEffects?.setPaused(!foreground)
        refreshSnapshot(PlayState.PLAYING)
        resumeSeconds = null
    }

    LaunchedEffect(engine, lcd) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (floaters.isNotEmpty()) {
                    clock = now
                    val alive = floaters.filter { now - it.born < POPUP_LIFE_NS }
                    if (alive.size != floaters.size) floaters = alive
                }
                val finishingTraining = training != null &&
                    snap.state == PlayState.GAME_OVER && engine.trainingWon
                if (!foreground || (snap.state != PlayState.PLAYING && !finishingTraining)) {
                    last = 0L
                    return@withFrameNanos
                }
                val elapsed = if (last == 0L) 0L else now - last
                val dt = if (last == 0L) 16.0 else elapsed.coerceAtMost(100_000_000L) / 1_000_000.0
                last = now
                lcd?.advance(elapsed / 1_000_000f)
                if (finishingTraining) return@withFrameNanos
                if (survivalRiseElapsedMs < SURVIVAL_FLASH_MS) {
                    survivalRiseElapsedMs = (survivalRiseElapsedMs + dt).coerceAtMost(SURVIVAL_FLASH_MS)
                }
                voidFeedback?.advance(elapsed / 1_000_000f)
                if (dust.isNotEmpty()) {
                    for (cloud in dust) cloud.elapsed += elapsed
                    dust.removeAll { it.elapsed > CLEAR_DURATION_NS + 3_000_000_000L }
                }
                if (lineClear != null) {
                    live.bufferClear(das, dt, controlsState.value)
                    if (engine.playState == PlayState.PLAYING) prikolEffects?.advance(dt)
                    lineClearElapsed += elapsed
                    if (lineClearElapsed >= LINE_CLEAR_DURATION_NS) {
                        lineClear = null
                        val settled = engine.snapshot()
                        publishSnapshot(settled)
                        showScoreGain(settled, now)
                    }
                    return@withFrameNanos
                }
                val cfg = controlsState.value
                val next = engine.frame(dt, live.consume(das, dt, cfg), cfg.softDropMs.toDouble())
                if (lcd != null && ValueAnimator.areAnimatorsEnabled()) {
                    lcd.step(snap, next, engine.hardDropDistance, engine.lastPlacement)
                }
                if (Feedback.LOCK in next.feedback || next.holdUsed && !snap.holdUsed) {
                    board.pieceVersion++
                }
                if (cfg.vibration && next.feedback.isNotEmpty()) vibrate(context)
                if (Feedback.LOCK in next.feedback) {
                    if (prikolEffects == null) effects.playLock(next.clearedLines)
                    else prikolEffects.playLock(next.clearedLines)
                }
                if (next.state == PlayState.PLAYING) prikolEffects?.advance(dt)
                val waveRaised = next.survivalRise != snap.survivalRise
                if (world != null && (waveRaised || Feedback.LOCK in next.feedback)) {
                    world.impact = if (next.clearedLines > 0) 1f else .42f
                    voidFeedback?.land(
                        if (waveRaised) emptyList() else engine.lastPlacement,
                        clearing = next.clearedLines > 0,
                        dropDistance = if (next.state == PlayState.PLAYING) engine.hardDropDistance else 0,
                    )
                }
                if (waveRaised) {
                    survivalRiseElapsedMs = 0.0
                    effects.playSurvivalRise()
                } else if (next.state == PlayState.PLAYING &&
                    next.survival?.warningFlashStartedSince(snap.survival) == true
                ) {
                    effects.playSurvivalWarning()
                }
                if (next.clearedRowContents.isNotEmpty() && !waveRaised) {
                    lineClear = LineClearAnimation(next.clearedRowContents, prikolMode)
                    if (world != null) dust.add(VoidDust(next.clearedRowContents))
                    lineClearElapsed = 0L
                    live.discardActions()
                    // The settled engine state is ready to save while the screen still shows the clear.
                    publishSnapshot(
                        next.copy(
                            active = emptyList(),
                            activeType = null,
                            ghost = emptyList(),
                            holdUsed = snap.holdUsed,
                            queue = snap.queue,
                            state = PlayState.PLAYING,
                        ),
                    )
                } else {
                    publishSnapshot(next)
                    showScoreGain(next, now)
                }
            }
        }
    }

    LaunchedEffect(prikolMode, snap.state) {
        soundtrack.setMatch(prikolMode, paused = snap.state == PlayState.PAUSED)
    }
    DisposableEffect(soundtrack) {
        onDispose { soundtrack.setMatch(prikolMode = false, paused = false) }
    }

    LaunchedEffect(gameOver, sessionId) {
        if (training == null && gameOver && !scoreSent) {
            scoreSent = true
            prikolEffects?.playLoss()
            val finalSnapshot = engine.snapshot()
            val survival = finalSnapshot.survival
            recordPlace = when {
                survival != null -> if (survival.ranked) {
                    repository.submitSurvivalScore(survival.elapsedMs.toLong(), finalSnapshot.score)
                } else {
                    null
                }
                zenFallMs != null -> repository.submitZenScore(finalSnapshot.score, zenFallMs)
                blitzSpeed != null -> repository.submitBlitzScore(finalSnapshot.score, blitzSpeed)
                else -> repository.submitScore(rules.preset, finalSnapshot.score, prikolMode)
            }
            repository.clearMatch()
        }
    }

    val trainingFinished = training != null && snap.state == PlayState.GAME_OVER
    LaunchedEffect(engine, trainingFinished, foreground) {
        if (trainingFinished && engine.trainingWon && foreground) {
            delay(700)
            onTrainingSuccess()
        }
    }

    fun leave() {
        scope.launch {
            withContext(NonCancellable) { storeMatch() }
            onExit()
        }
    }

    BackHandler {
        if (recordsOpen) {
            recordsOpen = false
        } else if (showingSolution) {
            solutionIndex = null
        } else if (snap.state == PlayState.PLAYING || resumeSeconds != null) {
            pauseMatch()
            persist()
        } else {
            leave()
        }
    }

    val mode = when {
        survival -> GameMode.SURVIVAL
        zenFallMs != null -> GameMode.ZEN
        blitzSpeed != null -> GameMode.BLITZ
        else -> GameMode.FREE
    }
    if (recordsOpen && (visuals.lcd || visuals.digital)) {
        RecordsScreen(mode, repository, recordPlace, rules.preset, prikolMode) { recordsOpen = false }
        return
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (training != null && puzzle != null) {
                Text(
                    "${training.kind.title} · круг ${training.round} · ${training.task}/${TrainingStage.TASKS_PER_ROUND}",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    color = visuals.text,
                    fontSize = 14.sp,
                )
                val goal = if (puzzle.completion == TrainingCompletion.FOUR_LINES) {
                    "Собери колодец и очисти 4 линии фигурой I"
                } else {
                    val prefix = if (showingSolution) "Цель · " else "Цель ${engine.trainingProgress}/${puzzle.steps.size} · "
                    prefix + puzzle.steps.joinToString(" → ") { it.label.removePrefix("T-Spin ") }
                }
                Text(
                    goal,
                    modifier = Modifier.padding(horizontal = 12.dp),
                    color = visuals.muted,
                    fontSize = 12.sp,
                )
            }
            ConsoleFrame(Modifier.weight(1f).fillMaxWidth(), visuals) {
                InfoBar(
                    displayed,
                    holdEnabled = rules.hold,
                    tiles = tiles,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = if (visuals.simple) 2.dp else 3.dp),
                ) {
                    Canvas(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(sessionId, playing, dropSensitivity, swipeSensitivity) {
                                if (playing) watchField(live, board, dropSensitivity, swipeSensitivity)
                            }
                            .survivalIndicatorSemantics(snap.survival),
                    ) {
                        val clear = lineClear
                        if (lcd != null && playing && !showingSolution) {
                            lcd.frozen = music?.city ?: LcdPulse()
                        }
                        drawField(
                            displayed, prikolMode, visuals, tiles, clear,
                            if (clear == null) 0L else lineClearElapsed,
                            survivalRiseElapsedMs, world?.frame, voidCache,
                            if (showingSolution) emptyList() else dust,
                            if (showingSolution) null else voidFeedback, scorePopups, lcd,
                        )
                    }
                    if (!showingSolution && visuals.lcd && scorePopups) {
                        floaters.lastOrNull()?.let { gain ->
                            val points = "+${formatScore(gain.points)}"
                            val shape = RoundedCornerShape(4.dp)
                            Text(
                                if (gain.tetris) "Тетрис!  $points" else points,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .background(visuals.field, shape)
                                    .border(1.dp, visuals.edge, shape)
                                    .padding(horizontal = 6.dp, vertical = 3.dp),
                                color = visuals.text,
                                fontFamily = visuals.displayFont,
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    } else if (!showingSolution && !visuals.lcd && voidFeedback == null) {
                        ScoreFloaters(floaters, clock, snap.survival != null, Modifier.fillMaxSize())
                    }
                }
            }
            if (trainingFinished) {
                Column(
                    Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (engine.trainingWon) {
                        Text("Задание выполнено", color = visuals.text)
                    } else if (solutionFrame != null) {
                        val step = requireNotNull(solutionIndex)
                        Text("Решение · ${step + 1}/${solution.size}", color = visuals.muted, fontSize = 12.sp)
                        Text(solutionFrame.label, color = visuals.text)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (step > 0) {
                                Plate("Шаг назад", Modifier.weight(1f)) { solutionIndex = step - 1 }
                            }
                            if (step < solution.lastIndex) {
                                Plate("Шаг вперёд", Modifier.weight(1f), accent = true) { solutionIndex = step + 1 }
                            } else {
                                Plate("Повторить", Modifier.weight(1f), accent = true, onClick = onRestart)
                            }
                        }
                        Plate("Закрыть решение") { solutionIndex = null }
                    } else {
                        Text("Задание не выполнено", color = visuals.text)
                        Plate("Посмотреть решение", accent = true) { solutionIndex = 0 }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Plate("Повторить", Modifier.weight(1f), onClick = onRestart)
                            Plate("К заданиям", Modifier.weight(1f), onClick = { leave() })
                        }
                    }
                }
            } else {
                ControlPad(
                    input = live,
                    hardEnabled = rules.hardDrop,
                    holdEnabled = rules.hold,
                    showButtons = showButtons,
                    onPause = {
                        pauseMatch()
                        persist()
                    },
                )
            }
        }
        if (prikolMode && snap.state != PlayState.GAME_OVER) {
            key(sessionId) {
                PrikolOverlay(running = playing && foreground, sfxVolume = prikolVolume)
            }
        }
        val seconds = resumeSeconds
        if (seconds != null) {
            ResumeCountdown(seconds)
        } else if (snap.state == PlayState.PAUSED) {
            Overlay(title = "Пауза", detail = "Партия на паузе") {
                Plate(label = "Продолжить", accent = true, centered = visuals.lcd || visuals.digital, onClick = { resumeSeconds = 3 })
                Plate(label = if (training == null) "Заново" else "Повторить", centered = visuals.lcd || visuals.digital, onClick = onRestart)
                Plate(label = if (training == null) "В меню" else "К заданиям", centered = visuals.lcd || visuals.digital, onClick = { leave() })
                MusicPlayer(soundtrack, compact = visuals.lcd)
            }
        } else if (training == null && snap.state == PlayState.GAME_OVER && lcd != null) {
            if (!fillFinished) LcdFill(lcd) { fillFinished = true }
            LcdResults(mode, snap, recordPlace, onRestart, { recordsOpen = true }, { leave() },
                filling = !fillFinished)
        } else if (training == null && snap.state == PlayState.GAME_OVER) {
            val place = recordPlace
            val detail = buildString {
                if (visuals.digital) append("Линии ") else {
                    append("Счёт ")
                    append(formatScore(snap.score))
                    append("  ·  линии ")
                }
                append(snap.lines)
                snap.survival?.let {
                    append("\nВремя ")
                    append(formatSurvivalTime(it.elapsedMs.toLong(), precise = true))
                }
                if (place != null) {
                    append("\nНовый рекорд, ")
                    append(place)
                    append(" место")
                }
            }
            Overlay(title = "Конец партии", detail = detail, score = snap.score) {
                Plate(label = "Заново", accent = true, centered = visuals.digital, onClick = onRestart)
                if (visuals.digital) Plate("Рекорды", centered = true) { recordsOpen = true }
                Plate(label = "В меню", centered = visuals.digital, onClick = { leave() })
            }
        }
    }
}

@Composable
private fun ConsoleFrame(modifier: Modifier, visuals: Visuals, content: @Composable ColumnScope.() -> Unit) {
    if (visuals.simple || visuals.digital || visuals.lcd) {
        Column(modifier, content = content)
        return
    }
    BoxWithConstraints(modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        val width = minOf(maxWidth, (maxHeight - 108.dp).coerceAtLeast(0.dp) / 2 + 20.dp)
        Column(Modifier.width(width).fillMaxHeight()) {
            GameWordmark(visuals, Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp))
            Column(Modifier.fillMaxWidth().weight(1f), content = content)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InfoBar(snap: GameSnapshot, holdEnabled: Boolean, tiles: ImageBitmap?, modifier: Modifier) {
    val visuals = LocalVisuals.current
    val panelShape = RoundedCornerShape(if (visuals.lcd) 0.dp else 6.dp)
    val slotShape = RoundedCornerShape(if (visuals.lcd) 0.dp else 4.dp)
    val panelColor = if (visuals.lcd) lerp(visuals.field, visuals.grid, 0.35f) else visuals.panel
    val panel = if (visuals.digital) Modifier else Modifier.background(panelColor, panelShape).border(1.dp, visuals.edge, panelShape)
    val label = TextStyle(
        color = if (visuals.lcd) visuals.text else visuals.muted,
        fontFamily = visuals.displayFont,
        fontSize = if (visuals.lcd) 13.sp else 11.sp,
        lineHeight = 14.sp,
    )
    val slotHeight = 27.dp
    Column(modifier.voidGlass(panel = true, radius = 13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FlowRow(
            Modifier.fillMaxWidth().then(panel).padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Счёт", style = if (visuals.digital) label.copy(
                    fontFamily = visuals.scoreFont, fontWeight = FontWeight.Bold,
                ) else label)
                Text(
                    formatScore(snap.score),
                    color = visuals.text,
                    fontSize = 18.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = visuals.scoreFont,
                )
            }
            snap.survival?.let { progress ->
                val tenths = ceil(progress.waveRemainingMs / 100.0).toLong()
                val countdown = "${tenths / 10},${tenths % 10}"
                Row(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(formatSurvivalTime(progress.elapsedMs.toLong()), style = label)
                    Text(
                        countdown,
                        modifier = Modifier.clearAndSetSemantics {
                            contentDescription = "До волны $countdown с"
                        },
                        style = label.copy(color = visuals.accent, fontFeatureSettings = "tnum"),
                    )
                }
            }
            Text(
                "Ур. ${snap.level} · Лин. ${snap.lines}",
                modifier = Modifier.align(Alignment.CenterVertically),
                style = label,
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (holdEnabled) {
                Column(
                    Modifier.widthIn(min = 48.dp).then(panel).padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text("Запас", style = label)
                    val heldPiece = snap.hold
                    MiniPiece(
                        heldPiece,
                        dim = snap.holdUsed,
                        tiles = tiles,
                        modifier = Modifier.width(34.dp).height(slotHeight).semantics {
                            contentDescription = heldPiece?.let { "В запасе фигура ${it.name}" } ?: "Запас пуст"
                        },
                    )
                }
            }
            Column(
                Modifier.weight(1f).then(panel).padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text("Дальше", modifier = Modifier.padding(start = 2.dp), style = label)
                Row(Modifier.fillMaxWidth().height(slotHeight), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    snap.queue.forEachIndexed { index, piece ->
                        val next = index == 0
                        val size = if (snap.queue.size == 1) Modifier.width(42.dp) else Modifier.weight(1f)
                        val slotColor = if (visuals.digital) Color.Transparent else if (next) lerp(visuals.field, visuals.accent, 0.16f) else visuals.field
                        val outline = if (next) Modifier.border(1.dp, if (visuals.digital) visuals.edge else visuals.accent, slotShape) else Modifier
                        MiniPiece(
                            piece,
                            dim = false,
                            tiles = tiles,
                            modifier = size
                                .fillMaxHeight()
                                .background(slotColor, slotShape)
                                .then(outline)
                                .semantics { contentDescription = "Фигура ${index + 1} в очереди, ${piece.name}" },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoreFloaters(floaters: List<ScoreFloater>, now: Long, survival: Boolean, modifier: Modifier) {
    if (floaters.isEmpty()) return
    val visuals = LocalVisuals.current
    val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val metrics = fieldMetrics(widthPx, heightPx, survival)
        floaters.forEach { floater ->
            val age = ((now - floater.born).coerceAtLeast(0L) / 1_000_000f) / (POPUP_LIFE_NS / 1_000_000f)
            val t = age.coerceIn(0f, 1f)
            val fade = if (t < 0.4f) 1f else ((1f - t) / 0.6f).coerceIn(0f, 1f)
            val pop = if (t < 0.12f) 0.72f + 0.28f * (t / 0.12f) else 1f
            val rise = t * metrics.cell * 1.8f
            val top = metrics.top + floater.row.coerceIn(0, ROWS - 1) * metrics.cell - rise
            Column(
                Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, top.roundToInt()) }
                    .graphicsLayer {
                        alpha = fade
                        scaleX = pop
                        scaleY = pop
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (floater.tetris) {
                    Text("Тетрис!", color = visuals.accent, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = "+${formatScore(floater.points)}",
                    color = visuals.text,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = visuals.scoreFont,
                )
            }
        }
    }
}

private data class ScoreFloater(
    val points: Int,
    val tetris: Boolean,
    val row: Int,
    val born: Long,
)

private const val POPUP_LIFE_NS = 1_000_000_000L

@Composable
internal fun neonTiles(visuals: Visuals): ImageBitmap? =
    if (visuals.style == VisualStyle.NEON) ImageBitmap.imageResource(R.drawable.neon_tiles) else null

@Composable
private fun MiniPiece(piece: Piece?, dim: Boolean, tiles: ImageBitmap?, modifier: Modifier) {
    val visuals = LocalVisuals.current
    Canvas(modifier) {
        val shown = piece ?: return@Canvas
        val cells = Rotation.cells(shown, 0)
        val minX = cells.minOf { it.x }
        val maxX = cells.maxOf { it.x }
        val minY = cells.minOf { it.y }
        val maxY = cells.maxOf { it.y }
        val spanX = maxX - minX + 1
        val spanY = maxY - minY + 1
        val cell = minOf(size.width / (spanX + 0.6f), size.height / (spanY + 0.6f))
        val left = (size.width - spanX * cell) / 2f
        val top = (size.height - spanY * cell) / 2f
        for (block in cells) {
            block(left + (block.x - minX) * cell, top + (block.y - minY) * cell, cell, shown, visuals, tiles, opacity = if (dim) 0.35f else 1f)
        }
    }
}

@Composable
private fun ControlPad(
    input: LiveInput,
    hardEnabled: Boolean,
    holdEnabled: Boolean,
    showButtons: Boolean,
    onPause: () -> Unit,
) {
    val simple = LocalVisuals.current.simple
    val margin = if (simple || LocalVisuals.current.digital) 10.dp else 24.dp
    val upperHeight = if (simple) 52.dp else 48.dp
    val lowerHeight = if (simple) 56.dp else 48.dp
    if (!showButtons) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = margin, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (holdEnabled) {
                GameKey(GameKeyKind.HOLD, true, Modifier.weight(1f).height(48.dp), onDown = { input.hold = true })
            }
            GameKey(GameKeyKind.PAUSE, true, Modifier.weight(1f).height(48.dp), onDown = onPause)
        }
        return
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = margin, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GameKey(GameKeyKind.ROTATE_LEFT, true, Modifier.weight(1f).height(upperHeight), onDown = { input.ccw = true })
            GameKey(GameKeyKind.ROTATE_RIGHT, true, Modifier.weight(1f).height(upperHeight), onDown = { input.cw = true })
            GameKey(GameKeyKind.HOLD, holdEnabled, Modifier.weight(1f).height(upperHeight), onDown = { input.hold = true })
            GameKey(GameKeyKind.PAUSE, true, Modifier.weight(1f).height(upperHeight), onDown = onPause)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GameKey(
                GameKeyKind.LEFT,
                true,
                Modifier.weight(1f).height(lowerHeight),
                onDown = { input.pressLeft(true) },
                onUp = { input.pressLeft(false) },
            )
            GameKey(
                GameKeyKind.DOWN,
                true,
                Modifier.weight(1f).height(lowerHeight),
                onDown = { input.soft = true },
                onUp = { input.soft = false },
            )
            GameKey(
                GameKeyKind.RIGHT,
                true,
                Modifier.weight(1f).height(lowerHeight),
                onDown = { input.pressRight(true) },
                onUp = { input.pressRight(false) },
            )
            GameKey(GameKeyKind.DROP, hardEnabled, Modifier.weight(1f).height(lowerHeight), onDown = { input.hard = true })
        }
    }
}

@Composable
private fun ResumeCountdown(seconds: Int) {
    val visuals = LocalVisuals.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        BlockingScrim(if (visuals.lcd) Color(0x82111A15) else visuals.scrim)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Продолжение через", color = visuals.text, fontSize = 18.sp)
            Text("$seconds", color = visuals.accent, fontSize = 64.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Overlay(
    title: String,
    detail: String,
    score: Int? = null,
    actions: @Composable () -> Unit,
) {
    val visuals = LocalVisuals.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        BlockingScrim(if (visuals.lcd) Color(0x82111A15) else visuals.scrim)
        Column(
            Modifier
                .padding(horizontal = if (visuals.lcd) 34.dp else 28.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .background(visuals.panel, RoundedCornerShape(if (visuals.simple) 16.dp else visuals.plateRadius))
                .then(if (visuals.lcd) Modifier.border(2.dp, Color(0xFF718269))
                    else if (visuals.digital) Modifier.border(1.dp, visuals.edge, RoundedCornerShape(visuals.plateRadius))
                    else Modifier)
                .padding(horizontal = 20.dp, vertical = if (visuals.lcd) 14.dp else 20.dp),
            verticalArrangement = Arrangement.spacedBy(if (visuals.lcd) 8.dp else 10.dp),
            horizontalAlignment = if (visuals.lcd) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            if (visuals.digital) ScreenTitle(title)
            else Text(title, color = visuals.text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            if (visuals.digital && score != null) {
                Text(formatScore(score), color = visuals.text, fontFamily = visuals.scoreFont,
                    fontSize = 30.sp, lineHeight = 35.sp, fontWeight = FontWeight.Bold)
            }
            if (!visuals.digital || score != null) Text(detail, color = visuals.muted, fontSize = 15.sp)
            actions()
        }
    }
}

@Composable
private fun BlockingScrim(color: Color = LocalVisuals.current.scrim) {
    Box(
        Modifier
            .fillMaxSize()
            .background(color)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    }
                }
            },
    )
}

private fun DrawScope.drawField(
    snap: GameSnapshot,
    prikolMode: Boolean,
    visuals: Visuals,
    tiles: ImageBitmap?,
    lineClear: LineClearAnimation?,
    elapsed: Long,
    survivalRiseElapsedMs: Double,
    frame: VoidFrame?,
    voidCache: VoidFieldCache?,
    dust: List<VoidDust>,
    voidFeedback: VoidFeedback?,
    scorePopups: Boolean,
    lcd: LcdMotion?,
) {
    val metrics = fieldMetrics(size.width, size.height, snap.survival != null)
    if (metrics.cell <= 1f) return
    val origin = Offset(metrics.left, metrics.top)
    val dimensions = Size(metrics.cell * COLS, metrics.cell * ROWS)
    val playing = snap.state == PlayState.PLAYING
    val animateSurvival = snap.survival != null && ValueAnimator.areAnimatorsEnabled()
    if (lcd != null) drawLcdCity(lcd.city, lcd.frozen, origin, dimensions)
    val survival = snap.survival
    survival?.let { drawSurvivalIndicator(metrics, it, visuals, playing && animateSurvival) }
    val usePrikolColors = prikolMode && visuals.simple
    if (lcd == null) drawRoundRect(
        color = if (usePrikolColors) Color(0xFF301034) else visuals.field,
        topLeft = origin,
        size = dimensions,
        cornerRadius = CornerRadius(6f),
    )
    val grid = if (usePrikolColors) Color(0xFF6C2769) else visuals.grid
    for (column in 0..COLS) {
        val x = metrics.left + column * metrics.cell
        drawLine(grid, Offset(x, metrics.top), Offset(x, metrics.top + metrics.cell * ROWS), strokeWidth = 1f)
    }
    for (row in 0..ROWS) {
        val y = metrics.top + row * metrics.cell
        drawLine(grid, Offset(metrics.left, y), Offset(metrics.left + metrics.cell * COLS, y), strokeWidth = 1f)
    }
    if (voidCache != null) {
        voidEdge(origin, dimensions, frame, voidCache)
        for (cloud in dust) cloud.draw(this, origin, metrics.cell)
    } else if (visuals.lcd) {
        val stroke = 1.dp.roundToPx().toFloat()
        val left = origin.x.roundToInt().toFloat()
        val top = origin.y.roundToInt().toFloat()
        val width = dimensions.width.roundToInt().toFloat()
        val height = dimensions.height.roundToInt().toFloat()
        for (x in listOf(left, left + width - stroke))
            drawRect(visuals.accent, Offset(x, top), Size(stroke, height))
        for (y in listOf(top, top + height - stroke))
            drawRect(visuals.edge, Offset(left, y), Size(width, stroke))
    } else if (!visuals.simple) {
        val stroke = 1.dp.toPx()
        val inset = stroke / 2f
        drawRoundRect(
            visuals.edge,
            origin + Offset(inset, inset),
            Size(dimensions.width - stroke, dimensions.height - stroke),
            CornerRadius(6f),
            style = Stroke(stroke),
        )
    }
    lcd?.draw(this, origin, metrics.cell, visuals)
    val falling = snap.activeType
    if (falling != null) {
        for (cell in snap.ghost) {
            if (cell.y !in 0 until ROWS || cell in snap.active) continue
            paint(metrics, cell, falling, visuals, tiles, ghost = true)
        }
    }
    val remainingFall = lineClear?.remainingFall(elapsed) ?: 0f
    val rise = snap.survivalRise
    val riseOffset = if (rise != null && animateSurvival && survivalRiseElapsedMs < SURVIVAL_RISE_MS) {
        val remaining = (1.0 - survivalRiseElapsedMs / SURVIVAL_RISE_MS).toFloat()
        rise.rows * remaining * remaining * metrics.cell
    } else {
        0f
    }
    clipRect(origin.x, origin.y, origin.x + dimensions.width, origin.y + dimensions.height) {
        voidFeedback?.drawTrails(this, origin, metrics.cell)
        var stackTop = dimensions.height + origin.y
        for (y in 0 until ROWS) {
            val rowOffset = (lineClear?.sourceDistance(y) ?: 0) * remainingFall
            val top = origin.y + (y - rowOffset) * metrics.cell + riseOffset
            for (x in 0 until COLS) {
                val type = snap.cellAt(x, y) ?: continue
                stackTop = minOf(stackTop, top)
                block(origin.x + x * metrics.cell, top, metrics.cell, type, visuals, tiles,
                    beat = frame?.blocks ?: 0f, gradient = voidCache?.tiles?.get(y * COLS + x))
            }
        }
        lineClear?.draw(this, elapsed, origin, metrics.cell, visuals, tiles)
        voidFeedback?.drawLanding(this, origin, metrics.cell, riseOffset)
        if (scorePopups && voidFeedback != null) {
            val clearTop = lineClear?.visibleTop(elapsed) ?: ROWS
            val freeRows = minOf((stackTop - origin.y) / metrics.cell, clearTop.toFloat())
            voidFeedback.drawGains(this, origin, metrics.cell, frame?.data?.get(8) ?: 0f, freeRows)
        }
    }
    if (falling != null) {
        for (cell in snap.active) {
            if (cell.y !in 0 until ROWS) continue
            paint(metrics, cell, falling, visuals, tiles, active = true, beat = frame?.blocks ?: 0f)
        }
    }
    if (lcd != null && lcd.fillRows > 0) {
        for (row in ROWS-lcd.fillRows until ROWS) for (col in 0 until COLS) {
            val pos = origin + Offset(col*metrics.cell, row*metrics.cell)
            drawRect(visuals.field, pos, Size(metrics.cell, metrics.cell))
            block(pos.x, pos.y, metrics.cell, Piece.GARBAGE, visuals, null,
                opacity = if (row == ROWS-lcd.fillRows) .95f else .45f)
        }
    }
    if (playing) {
        survival?.let { progress ->
            val strength = survivalFlashStrength(progress, survivalRiseElapsedMs, animateSurvival)
            if (strength > 0f) {
                drawSurvivalGlow(origin, dimensions, metrics.cell, visuals, strength)
            }
        }
    }
}

internal fun DrawScope.drawSurvivalGlow(
    origin: Offset,
    fieldSize: Size,
    cell: Float,
    visuals: Visuals,
    strength: Float,
) {
    val light = visuals.accent
    val height = minOf(cell * 4.6f, fieldSize.height)
    val bottom = origin.y + fieldSize.height
    val top = bottom - height
    val brush = Brush.verticalGradient(
        0f to light.copy(alpha = 0f),
        0.62f to light.copy(alpha = strength * 0.20f),
        1f to light.copy(alpha = strength * 0.49f),
        startY = top,
        endY = bottom,
    )
    drawRoundRect(
        brush = brush,
        topLeft = Offset(origin.x, top),
        size = Size(fieldSize.width, height),
        cornerRadius = CornerRadius(6f),
    )
}

private fun DrawScope.paint(
    metrics: FieldMetrics,
    cell: Cell,
    piece: Piece,
    visuals: Visuals,
    tiles: ImageBitmap?,
    ghost: Boolean = false,
    active: Boolean = false,
    beat: Float = 0f,
) {
    block(
        metrics.left + cell.x * metrics.cell, metrics.top + cell.y * metrics.cell,
        metrics.cell, piece, visuals, tiles, ghost, active, beat = beat,
    )
}

internal fun DrawScope.block(
    x: Float,
    y: Float,
    cell: Float,
    piece: Piece,
    visuals: Visuals,
    tiles: ImageBitmap?,
    ghost: Boolean = false,
    active: Boolean = false,
    opacity: Float = 1f,
    beat: Float = 0f,
    gradient: TileGradient? = null,
) {
    if (cell <= 1f) return
    val color = visuals.piece(piece).copy(alpha = opacity)
    if (visuals.digital) return voidTile(x, y, cell, color, ghost, beat, gradient)
    val gap = (cell * 0.08f).coerceAtLeast(1f)
    val side = cell - gap
    val origin = Offset(x + gap / 2f, y + gap / 2f)
    val dimensions = Size(side, side)
    when {
        visuals.simple -> {
            drawRect(color.copy(alpha = if (ghost) 0.28f else color.alpha), origin, dimensions)
            drawRect(Color.White.copy(alpha = 0.24f * opacity), origin, Size(side, side * 0.16f))
        }
        ghost -> {
            val inset = side * 0.12f
            val leg = side * 0.22f
            val stroke = side * 0.06f
            val outline = color.copy(alpha = 0.76f)
            for (dx in listOf(1f, -1f)) {
                for (dy in listOf(1f, -1f)) {
                    val corner = origin + Offset(
                        if (dx > 0) inset else side - inset,
                        if (dy > 0) inset else side - inset,
                    )
                    drawLine(outline, corner, corner + Offset(dx * leg, 0f), stroke)
                    drawLine(outline, corner, corner + Offset(0f, dy * leg), stroke)
                }
            }
        }
        visuals.lcd -> {
            val sidePx = (cell * .9f).roundToInt().coerceAtLeast(1)
            val rim = (cell * 2 / 30).roundToInt().coerceAtLeast(1)
            val coreInset = (cell / 6).roundToInt().coerceAtLeast(rim + 1)
            val left = (x + (cell - sidePx) / 2).roundToInt()
            val top = (y + (cell - sidePx) / 2).roundToInt()
            val ink = if (active) visuals.text.copy(alpha = opacity) else color
            fun square(inset: Int, fill: Color) {
                val width = (sidePx - inset * 2).toFloat()
                if (width > 0) drawRect(fill, Offset((left + inset).toFloat(), (top + inset).toFloat()), Size(width, width))
            }
            square(0, ink)
            square(rim, visuals.field.copy(alpha = opacity))
            square(coreInset, ink)
        }
        tiles != null -> {
            // The atlas uses Piece order across columns, with the brighter falling pieces below.
            val sprite = tiles.height / 2
            val extent = (cell * 44f / 48f).roundToInt().coerceAtLeast(1)
            val inset = (cell - extent) / 2f
            drawImage(
                tiles,
                srcOffset = IntOffset(
                    (if (piece == Piece.GARBAGE) Piece.I.ordinal else piece.ordinal) * sprite,
                    if (active) sprite else 0,
                ),
                srcSize = IntSize(sprite, sprite),
                dstOffset = IntOffset((x + inset).roundToInt(), (y + inset).roundToInt()),
                dstSize = IntSize(extent, extent),
                alpha = opacity,
                colorFilter = if (piece == Piece.GARBAGE) GrayBlockFilter else null,
            )
        }
        piece == Piece.GARBAGE -> drawRect(color, origin, dimensions)
    }
}

private val GrayBlockFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

private fun Modifier.survivalIndicatorSemantics(progress: SurvivalProgress?): Modifier {
    if (progress == null) return this
    val maximum = survivalMaxRows(progress.waveAtMs)
    return semantics {
        contentDescription = "Рядов после отмен: ${progress.pendingRows}. Максимум: $maximum."
    }
}

private fun DrawScope.drawSurvivalIndicator(
    metrics: FieldMetrics,
    progress: SurvivalProgress,
    visuals: Visuals,
    animate: Boolean,
) {
    val fieldHeight = metrics.cell * ROWS
    val maximum = survivalMaxRows(progress.waveAtMs)
    val segments = maximum.coerceAtMost((fieldHeight / 3f).toInt().coerceAtLeast(1))
    val lit = if (segments == maximum) progress.pendingRows else
        ceil(progress.pendingRows.toDouble() * segments / maximum).toInt()
    val pitch = minOf(metrics.cell * 0.82f, fieldHeight / segments)
    val width = metrics.cell * 0.30f
    val left = metrics.left - metrics.cell * 0.46f
    val bottom = metrics.top + fieldHeight
    val height = (pitch * 0.82f).coerceAtLeast(1f)
    val radius = CornerRadius(if (visuals.lcd) 0f else width * 0.22f)
    val pulseElapsed = (5.0 - progress.waveRemainingMs / 1000).coerceIn(0.0, 5.0)
    val phase = 0.55 * pulseElapsed + 0.085 * pulseElapsed * pulseElapsed
    val alpha = if (animate && pulseElapsed > 0) {
        (0.80 + 0.20 * cos(2 * PI * phase)).toFloat()
    } else {
        1f
    }

    repeat(segments) { index ->
        val origin = Offset(left, bottom - (index + 1) * pitch)
        val dimensions = Size(width, height)
        if (index < lit) {
            drawRoundRect(visuals.accent.copy(alpha = alpha), origin, dimensions, radius)
        } else {
            drawRoundRect(
                visuals.muted,
                origin,
                dimensions,
                radius,
                style = Stroke(1.dp.toPx().coerceAtMost(height / 3f)),
            )
        }
    }
}

private data class FieldMetrics(val cell: Float, val left: Float, val top: Float)

private fun fieldMetrics(width: Float, height: Float, survival: Boolean): FieldMetrics {
    val fieldWidth = if (survival) width * 0.90f else width
    val cell = minOf(fieldWidth / COLS, height / ROWS)
    return FieldMetrics(
        cell = cell,
        left = (width - cell * COLS) / 2f,
        top = (height - cell * ROWS) / 2f,
    )
}

/**
 * Horizontal distance that should move the piece.
 * A downward swipe drops its sideways wobble. A sideways move, including a tuck while falling, is kept.
 */
internal class SidewaysIntent(private val windowPx: Float) {
    var travel: Float = 0f
        private set
    private var pendingX = 0f
    private var pendingY = 0f

    fun sample(dx: Float, dy: Float) {
        pendingX += dx
        pendingY += dy
        if (windowPx > 0f && abs(pendingX) + abs(pendingY) < windowPx) return
        if (abs(pendingX) > abs(pendingY) * 1.25f) travel += pendingX
        pendingX = 0f
        pendingY = 0f
    }

    fun reset() {
        travel = 0f
        pendingX = 0f
        pendingY = 0f
    }
}

/**
 * During a downward swipe, ignore a small sideways arc. A real sideways tuck still comes through.
 * A sideways swipe is left unchanged.
 */
internal fun committedSideTravel(aimedPx: Float, travelX: Float, travelY: Float, cellPx: Float): Float {
    if (cellPx <= 0f) return aimedPx
    val dropping = travelY > abs(travelX) && travelY >= cellPx * 0.5f
    if (dropping && abs(aimedPx) < cellPx * 1.35f) return 0f
    return aimedPx
}

/** Column the piece should occupy after a horizontal drag, measured from where it already stood. */
internal fun relativeDragColumn(anchor: Int, travelPx: Float, cellPx: Float, sensitivity: Int = SwipeSensitivity.DEFAULT): Int {
    if (cellPx <= 0f) return anchor.coerceIn(0, COLS - 1)
    val multiplier = sensitivity.coerceIn(SwipeSensitivity.range) / 100f
    return (anchor + (travelPx / cellPx * multiplier).roundToInt()).coerceIn(0, COLS - 1)
}

/** How many cells a slow downward swipe has earned. The piece never gets ahead of the finger. */
internal fun softDropCells(downPx: Float, cellPx: Float): Int {
    if (cellPx <= 0f || downPx <= 0f) return 0
    return (downPx / cellPx).toInt()
}

/** Once a drag starts slowly or sideways, only a new touch can trigger a hard drop. */
internal class DownwardFlick(
    private val cellPx: Float,
    private val startMs: Long,
    sensitivity: Int = DropSensitivity.DEFAULT,
) {
    private val level = sensitivity.coerceIn(DropSensitivity.range)
    private val minDistance = cellPx * (1.2f - 0.06f * level)
    private val minSpeed = cellPx / (55f + 7f * level)
    private var farthestDown = 0f
    private var lastAdvancePx = 0f
    private var lastAdvanceMs = startMs
    private var offCourse = false

    fun sample(dx: Float, dy: Float, timeMs: Long) {
        if (offCourse) return
        val elapsed = timeMs - startMs
        if (abs(dx) > cellPx * 0.25f && abs(dx) > dy) offCourse = true
        if (farthestDown - dy > cellPx * 0.35f) offCourse = true
        if (elapsed >= 45L && dy < minSpeed * elapsed) offCourse = true
        if (lastAdvancePx > 0f && timeMs - lastAdvanceMs > 55L) offCourse = true
        farthestDown = maxOf(farthestDown, dy)
        if (dy - lastAdvancePx >= cellPx * 0.15f) {
            lastAdvancePx = dy
            lastAdvanceMs = timeMs
        }
    }

    fun released(dx: Float, dy: Float, timeMs: Long): Boolean {
        if (cellPx <= 0f) return false
        sample(dx, dy, timeMs)
        val elapsed = timeMs - startMs
        return !offCourse && elapsed in 1L..150L && timeMs - lastAdvanceMs <= 45L &&
            dy >= minDistance && dy >= minSpeed * elapsed && dy >= abs(dx) * 1.5f
    }
}

/** A short tap on the right half turns clockwise. The left half turns the other way when [split] is on. */
internal fun tapIsClockwise(x: Float, mid: Float, split: Boolean): Boolean {
    if (!split) return true
    return x >= mid
}

private fun pieceCenter(snap: GameSnapshot): Int {
    val cells = snap.active
    if (cells.isEmpty()) return COLS / 2
    return (cells.minOf { it.x } + cells.maxOf { it.x }) / 2
}

private class BoardRef(var rules: GameConfig, var snap: GameSnapshot, var splitRotate: Boolean) {
    var pieceVersion = 0L
}

internal class LiveInput {
    var left = false
    var right = false
    var soft = false
    var drag: Int? = null
    var hard = false
    var cw = false
    var ccw = false
    var hold = false
    private var recent = 0
    private var bufferedShift = 0
    private val direction: Int
        get() = when {
            left && right -> recent
            left -> -1
            right -> 1
            else -> 0
        }
    private var aimedCells = 0
    private var pendingCells = 0

    fun pressLeft(down: Boolean) {
        left = down
        if (down) recent = -1
    }

    fun pressRight(down: Boolean) {
        right = down
        if (down) recent = 1
    }

    fun followDrop(cells: Int) {
        val next = cells.coerceAtLeast(0)
        if (next > aimedCells) {
            pendingCells += next - aimedCells
            aimedCells = next
        }
    }

    fun resetGestureDrop() {
        aimedCells = 0
        pendingCells = 0
    }

    fun clear() {
        left = false
        right = false
        soft = false
        recent = 0
        discardActions()
    }

    // Retain hold and rotation for the next piece. A drop must target a visible piece.
    fun bufferClear(das: DasController, dtMs: Double, controls: ControlConfig) {
        drag = null
        hard = false
        resetGestureDrop()
        val dir = direction
        if (dir != bufferedShift) bufferedShift = 0
        if (das.advance(dir, dtMs, controls.dasMs, controls.arrMs) > 0) bufferedShift = dir
    }

    fun discardActions() {
        bufferedShift = 0
        drag = null
        resetGestureDrop()
        resetButtons()
    }

    private fun resetButtons() {
        hard = false
        cw = false
        ccw = false
        hold = false
    }

    fun consume(das: DasController, dtMs: Double, controls: ControlConfig): FrameInput {
        val dir = direction
        val steps = if (drag != null) 0 else das.advance(dir, dtMs, controls.dasMs, controls.arrMs)
            .coerceAtLeast(if (dir != 0 && dir == bufferedShift) 1 else 0)
        bufferedShift = 0
        val softSteps = if (pendingCells > 0) 1 else 0
        if (softSteps == 1) pendingCells -= 1
        val frame = FrameInput(
            shift = if (steps > 0) dir else 0,
            shiftSteps = steps,
            softDrop = soft,
            hardDrop = hard,
            rotateCw = cw,
            rotateCcw = ccw,
            hold = hold,
            targetColumn = drag,
            softSteps = softSteps,
        )
        resetButtons()
        return frame
    }
}

private suspend fun PointerInputScope.watchField(input: LiveInput, board: BoardRef, dropSensitivity: Int, swipeSensitivity: Int) {
    val slop = viewConfiguration.touchSlop
    val swipe = slop * 3f
    awaitPointerEventScope {
        var pointer: PointerId? = null
        var start = Offset.Zero
        var gestureStart = Offset.Zero
        var gesturePieceVersion = 0L
        var flick: DownwardFlick? = null
        var steered = false
        var anchorColumn = 0
        var anchorType: Piece? = null
        var lastX = 0f
        var lastY = 0f
        var aiming = false
        var sideways = SidewaysIntent(1f)
        fun release() {
            pointer = null
            steered = false
            flick = null
            aiming = false
            anchorType = null
            sideways.reset()
            input.drag = null
            input.resetGestureDrop()
        }
        while (true) {
            val event = awaitPointerEvent()
            val metrics = fieldMetrics(size.width.toFloat(), size.height.toFloat(), board.snap.survival != null)
            event.changes.forEach { change ->
                if (pointer == null) {
                    if (!change.changedToDown()) return@forEach
                    val x = change.position.x
                    val y = change.position.y
                    val inside = x in metrics.left..(metrics.left + metrics.cell * COLS) &&
                        y in metrics.top..(metrics.top + metrics.cell * ROWS)
                    if (!inside) return@forEach
                    pointer = change.id
                    start = change.position
                    gestureStart = start
                    gesturePieceVersion = board.pieceVersion
                    flick = if (board.snap.activeType == null) null else DownwardFlick(metrics.cell, change.uptimeMillis, dropSensitivity)
                    lastX = change.position.x
                    lastY = change.position.y
                    steered = false
                    aiming = false
                    sideways = SidewaysIntent((metrics.cell * 0.45f).coerceAtLeast(1f))
                    anchorColumn = pieceCenter(board.snap)
                    anchorType = board.snap.activeType
                    input.drag = null
                    input.resetGestureDrop()
                    change.consume()
                    return@forEach
                }
                if (change.id != pointer) return@forEach
                if (event.changes.any { it.id != pointer && it.pressed }) flick = null
                val gestureTravel = change.position - gestureStart
                if (!change.pressed) {
                    if (change.changedToUp() && gesturePieceVersion == board.pieceVersion) {
                        if (board.rules.hardDrop && gestureTravel.y >= slop &&
                            flick?.released(gestureTravel.x, gestureTravel.y, change.uptimeMillis) == true
                        ) {
                            input.hard = true
                        } else if (!steered && gestureTravel.getDistance() < slop) {
                            val mid = metrics.left + metrics.cell * COLS / 2f
                            if (tapIsClockwise(start.x, mid, board.splitRotate)) input.cw = true else input.ccw = true
                        }
                    }
                    release()
                    change.consume()
                    return@forEach
                }
                flick?.sample(gestureTravel.x, gestureTravel.y, change.uptimeMillis)
                val dx = change.position.x - start.x
                val dy = change.position.y - start.y
                val instantDx = change.position.x - lastX
                val instantDy = change.position.y - lastY
                lastX = change.position.x
                lastY = change.position.y
                if (!steered && abs(dx) < slop && abs(dy) < slop) {
                    change.consume()
                    return@forEach
                }
                if (!steered && -dy > swipe && -dy > abs(dx)) {
                    steered = true
                    aiming = true
                    sideways.reset()
                    start = change.position
                    if (board.rules.hold) input.hold = true
                    change.consume()
                    return@forEach
                }
                steered = true
                val snap = board.snap
                if (snap.activeType != anchorType) {
                    anchorType = snap.activeType
                    anchorColumn = pieceCenter(snap)
                    start = change.position
                    sideways.reset()
                    aiming = false
                    input.resetGestureDrop()
                }
                val travelX = change.position.x - start.x
                val travelY = change.position.y - start.y
                if (!aiming) {
                    sideways.sample(travelX, travelY)
                    aiming = true
                } else {
                    sideways.sample(instantDx, instantDy)
                }
                val aimed = committedSideTravel(sideways.travel, travelX, travelY, metrics.cell)
                input.drag = relativeDragColumn(anchorColumn, aimed, metrics.cell, swipeSensitivity)
                if (input.drag != anchorColumn) flick = null
                input.followDrop(softDropCells(travelY, metrics.cell))
                change.consume()
            }
        }
    }
}

private fun vibrate(context: Context) {
    val vibrator = context.getSystemService(Vibrator::class.java) ?: return
    if (!vibrator.hasVibrator()) return
    vibrator.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE))
}
