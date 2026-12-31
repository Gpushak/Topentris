package com.topentris.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.topentris.audio.Effects
import com.topentris.audio.Soundtrack
import com.topentris.audio.PackStore
import com.topentris.audio.sfxDirectory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.topentris.data.SettingsRepository
import com.topentris.game.ControlConfig
import com.topentris.game.GameConfig
import com.topentris.game.GameMode
import com.topentris.game.MatchSave
import com.topentris.game.SettingsState
import com.topentris.game.TrainingStage
import kotlinx.coroutines.launch

private enum class Page { MENU, LIBRARY, MODES, TRAINING, GAME, SETTINGS, RULES, RECORDS }

private data class Session(
    val mode: GameMode?,
    val rules: GameConfig,
    val controls: ControlConfig,
    val scorePopups: Boolean,
    val splitRotate: Boolean,
    val showButtons: Boolean,
    val prikolMode: Boolean,
    val id: Int,
    val resume: MatchSave? = null,
    val zenFallMs: Int? = null,
    val blitzSpeed: Int? = null,
    val training: TrainingStage? = null,
)

@Composable
fun TopentrisApp(repository: SettingsRepository) {
    val stored by repository.settings.collectAsState(initial = null)
    val zenState by repository.zenSettings.collectAsState(initial = SettingsState())
    val blitzState by repository.blitzSettings.collectAsState(initial = SettingsState())
    val saved by repository.savedMatch.collectAsState(initial = null)
    // Don't start the default soundtrack or GL surface before reading the player's preferences.
    val settingsState = stored ?: return
    val settings = settingsState.settings
    val survivalState = SettingsState(
        settings = settings.copy(
            rules = GameConfig.author(),
            controls = ControlConfig(vibration = settings.controls.vibration),
        ),
    )
    fun modeState(mode: GameMode): SettingsState = when (mode) {
        GameMode.FREE -> settingsState
        GameMode.BLITZ -> blitzState
        GameMode.ZEN -> zenState
        GameMode.SURVIVAL -> survivalState
    }
    var page by remember { mutableStateOf(Page.MENU) }
    var selectedMode by remember { mutableStateOf(GameMode.FREE) }
    var session by remember { mutableStateOf<Session?>(null) }
    var nextId by remember { mutableIntStateOf(1) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val unlockPrikol: (() -> Unit)? = if (settings.prikolUnlocked) null else ({
        scope.launch {
            repository.update { it.copy(prikolUnlocked = true) }
            Toast.makeText(context, "Режим Прикола теперь доступен в настройках", Toast.LENGTH_SHORT).show()
        }
    })
    val soundtrack = remember { Soundtrack(context.applicationContext) }
    val sfxDirectory = settings.visualStyle.sfxDirectory
    val effects = remember(sfxDirectory) { Effects(context.applicationContext, sfxDirectory) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(soundtrack) {
        onDispose { soundtrack.release() }
    }
    DisposableEffect(effects) {
        onDispose { effects.release() }
    }
    DisposableEffect(lifecycleOwner, soundtrack) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> soundtrack.setForeground(true)
                Lifecycle.Event.ON_PAUSE -> soundtrack.setForeground(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        soundtrack.setForeground(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        repository.applyAuthorDefaultOnce()
    }
    val packs = remember { PackStore(context.applicationContext) }
    var revision by remember { mutableIntStateOf(0) }
    LaunchedEffect(settings.musicVolume) { soundtrack.setVolume(settings.musicVolume / 100f) }
    LaunchedEffect(settings.music, settings.musicSet, settings.customPack, page == Page.LIBRARY, revision) {
        val selected = if (settings.customPack.isBlank()) null else withContext(Dispatchers.IO) {
            packs.load(settings.customPack)
        }
        soundtrack.setMusic(settings.music && page != Page.LIBRARY, settings.musicSet, selected)
    }
    LaunchedEffect(effects, settings.sfxVolume) {
        effects.setVolume(settings.sfxVolume / 100f)
    }

    val onMenuBack: () -> Unit = {
        page = when (page) {
            Page.RULES, Page.RECORDS, Page.TRAINING -> Page.MODES
            else -> Page.MENU
        }
    }
    BackHandler(enabled = page != Page.MENU && page != Page.GAME, onBack = onMenuBack)

    TopentrisTheme(settings.visualStyle) {
        val visuals = LocalVisuals.current
        Surface(Modifier.fillMaxSize(), color = visuals.background) {
            val world = if (visuals.digital) remember { VoidWorld() } else null
            if (world != null) VoidBackground(world, soundtrack, settings.voidQuality, settings.voidMaxFps)
            val lcdMusic = if (visuals.lcd) rememberLcdMusic(soundtrack) else null
            CompositionLocalProvider(LocalWorld provides world, LocalLcdMusic provides lcdMusic) {
                Box(Modifier.fillMaxSize()
                    .then(if (visuals.simple) Modifier.monolithBackground(page == Page.MENU, visuals.background) else Modifier)
                    .safeDrawingPadding()) {
                    when (page) {
                        Page.LIBRARY -> LibraryScreen(packs, settings, onMenuBack) { id, builtIn ->
                            revision++
                            scope.launch {
                                repository.update { it.copy(customPack = id, musicSet = builtIn ?: it.musicSet, music = true) }
                            }
                        }
                        Page.MENU -> MenuScreen(
                            onUnlockPrikol = unlockPrikol,
                            onLibrary = { page = Page.LIBRARY },
                            soundtrack = soundtrack,
                            onNewGame = { page = Page.MODES },
                            savedScore = saved?.score,
                            onContinue = saved?.let { save ->
                                {
                                    session = Session(
                                        mode = save.mode,
                                        rules = save.rules,
                                        controls = save.controls,
                                        scorePopups = modeState(save.mode).settings.scorePopups,
                                        splitRotate = settings.splitRotate,
                                        showButtons = settings.showButtons,
                                        prikolMode = save.prikolMode,
                                        id = nextId,
                                        resume = save,
                                        zenFallMs = save.zenFallMs,
                                        blitzSpeed = save.blitzSpeed,
                                    )
                                    nextId += 1
                                    page = Page.GAME
                                }
                            },
                            onSettings = { page = Page.SETTINGS },
                        )
                        Page.MODES -> ModeSelectionScreen(
                            onTraining = { page = Page.TRAINING },
                            onPlay = { mode ->
                                scope.launch { repository.clearMatch() }
                                val modeSettings = modeState(mode).settings
                                session = Session(
                                    mode = mode,
                                    rules = modeSettings.rules,
                                    controls = modeSettings.controls,
                                    scorePopups = modeSettings.scorePopups,
                                    splitRotate = settings.splitRotate,
                                    showButtons = settings.showButtons,
                                    prikolMode = settings.prikolMode,
                                    id = nextId,
                                    zenFallMs = zenState.zenFallMs.takeIf { mode == GameMode.ZEN },
                                    blitzSpeed = blitzState.blitzSpeed.takeIf { mode == GameMode.BLITZ },
                                )
                                nextId += 1
                                page = Page.GAME
                            },
                            onRules = { mode ->
                                selectedMode = mode
                                page = Page.RULES
                            },
                            onRecords = { mode ->
                                selectedMode = mode
                                page = Page.RECORDS
                            },
                            onBack = onMenuBack,
                        )
                        Page.TRAINING -> TrainingScreen(
                            onStart = { stage ->
                                session = Session(
                                    mode = null,
                                    rules = GameConfig.guideline().copy(hold = false),
                                    controls = settings.controls,
                                    scorePopups = false,
                                    splitRotate = settings.splitRotate || !settings.showButtons,
                                    showButtons = settings.showButtons,
                                    prikolMode = false,
                                    id = nextId++,
                                    training = stage,
                                )
                                page = Page.GAME
                            },
                            onBack = onMenuBack,
                        )
                        Page.GAME -> {
                            val current = session
                            if (current == null) {
                                MenuScreen(
                                    onUnlockPrikol = unlockPrikol,
                                    onLibrary = { page = Page.LIBRARY },
                                    soundtrack = soundtrack,
                                    onNewGame = { page = Page.MODES },
                                    onContinue = null,
                                    onSettings = { page = Page.SETTINGS },
                                )
                            } else {
                                GameScreen(
                                    survival = current.mode == GameMode.SURVIVAL,
                                    rules = current.rules,
                                    controls = current.controls,
                                    sessionId = current.id,
                                    repository = repository,
                                    soundtrack = soundtrack,
                                    effects = effects,
                                    scorePopups = current.scorePopups,
                                    splitRotate = current.splitRotate,
                                    showButtons = current.showButtons,
                                    dropSensitivity = settings.dropSensitivity,
                                    swipeSensitivity = settings.swipeSensitivity,
                                    voidFieldTransparency = settings.voidFieldTransparency,
                                    prikolMode = current.prikolMode,
                                    prikolVolume = settings.prikolSfxVolume / 100f,
                                    resume = current.resume,
                                    zenFallMs = current.zenFallMs,
                                    blitzSpeed = current.blitzSpeed,
                                    training = current.training,
                                    onExit = {
                                        page = if (current.training == null) Page.MENU else Page.TRAINING
                                    },
                                    onRestart = {
                                        if (current.training == null) scope.launch { repository.clearMatch() }
                                        session = current.copy(id = nextId++, resume = null)
                                    },
                                    onTrainingSuccess = {
                                        session = current.copy(id = nextId++, training = current.training?.next())
                                    },
                                )
                            }
                        }
                        Page.SETTINGS -> SettingsScreen(
                            settings = settings,
                            soundtrack = soundtrack,
                            edit = { transform -> scope.launch { repository.update(transform) } },
                            onBack = onMenuBack,
                        )
                        Page.RULES -> {
                            val mode = selectedMode
                            RulesSettingsScreen(
                                mode = mode,
                                state = modeState(mode),
                                onZenFallMsChange = { ms -> scope.launch { repository.setZenFallMs(ms) } },
                                onBlitzSpeedChange = { speed -> scope.launch { repository.setBlitzSpeed(speed) } },
                                edit = { transform -> scope.launch { repository.updateRules(mode, transform) } },
                                onSelectBuiltIn = { preset -> scope.launch { repository.selectBuiltIn(mode, preset) } },
                                onSelectSaved = { name -> scope.launch { repository.selectSavedPreset(mode, name) } },
                                onSave = { name -> scope.launch { repository.savePreset(mode, name) } },
                                onDelete = { name -> scope.launch { repository.deletePreset(name) } },
                                onBack = onMenuBack,
                            )
                        }
                        Page.RECORDS -> RecordsScreen(
                            mode = selectedMode,
                            repository = repository,
                            onBack = onMenuBack,
                        )
                    }
                }
            }
        }
    }
}
