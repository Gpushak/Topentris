package com.topentris.game

enum class Preset {
    AUTHOR, GUIDELINE, GAME_BOY, NES, CUSTOM;

    companion object {
        val builtIns = entries.filter { it != CUSTOM }
    }
}

enum class GameMode { FREE, BLITZ, ZEN, SURVIVAL }

internal object SwipeSensitivity {
    const val DEFAULT = 100
    val range = 50..200
}

internal object DropSensitivity {
    const val DEFAULT = 5
    val range = 1..10
}

internal object ZenTempo {
    const val MIN_MS = 250
    const val MAX_MS = 1_000
    const val STEP_MS = 50
    const val DEFAULT_MS = MAX_MS

    fun isValid(ms: Int): Boolean = ms in MIN_MS..MAX_MS && ms % STEP_MS == 0
}

internal object BlitzSpeed {
    const val MIN = 2
    const val MAX = 10
    const val STEP = 1
    const val DEFAULT = MIN

    fun isValid(speed: Int): Boolean = speed in MIN..MAX && speed % STEP == 0
}

enum class RotationSystem { SRS, CLASSIC }

enum class Generator { BAG, REROLL, UNIFORM, BAG_PLUS_X }

enum class ScoreTable { CLASSIC, GUIDELINE }

enum class Gravity { GUIDELINE, NES }

data class GameConfig(
    val preset: Preset,
    val rotation: RotationSystem,
    val twoStateSz: Boolean,
    val generator: Generator,
    val hold: Boolean,
    val ghost: Boolean,
    val hardDrop: Boolean,
    val lockDelayMs: Int,
    val maxLockResets: Int,
    val queueSize: Int,
    val scoreTable: ScoreTable,
) {
    val startLevel: Int
        get() = if (scoreTable == ScoreTable.GUIDELINE) 1 else 0

    val gravity: Gravity
        get() = when (preset) {
            Preset.AUTHOR, Preset.GUIDELINE -> Gravity.GUIDELINE
            Preset.GAME_BOY, Preset.NES -> Gravity.NES
            Preset.CUSTOM -> if (scoreTable == ScoreTable.GUIDELINE) Gravity.GUIDELINE else Gravity.NES
        }

    fun detectPreset(): GameConfig {
        val custom = copy(preset = Preset.CUSTOM)
        val match = Preset.builtIns.firstOrNull { of(it).copy(preset = Preset.CUSTOM) == custom }
        return custom.copy(preset = match ?: Preset.CUSTOM)
    }

    companion object {
        fun of(preset: Preset): GameConfig = when (preset) {
            Preset.AUTHOR -> author()
            Preset.GUIDELINE -> guideline()
            Preset.GAME_BOY -> gameBoy()
            Preset.NES -> nes()
            Preset.CUSTOM -> guideline().copy(preset = Preset.CUSTOM)
        }

        fun author() = GameConfig(
            preset = Preset.AUTHOR,
            rotation = RotationSystem.SRS,
            twoStateSz = false,
            generator = Generator.BAG_PLUS_X,
            hold = true,
            ghost = true,
            hardDrop = true,
            lockDelayMs = 500,
            maxLockResets = 15,
            queueSize = 5,
            scoreTable = ScoreTable.GUIDELINE,
        )

        fun guideline() = GameConfig(
            preset = Preset.GUIDELINE,
            rotation = RotationSystem.SRS,
            twoStateSz = false,
            generator = Generator.BAG,
            hold = true,
            ghost = true,
            hardDrop = true,
            lockDelayMs = 500,
            maxLockResets = 15,
            queueSize = 5,
            scoreTable = ScoreTable.GUIDELINE,
        )

        fun gameBoy() = GameConfig(
            preset = Preset.GAME_BOY,
            rotation = RotationSystem.CLASSIC,
            twoStateSz = true,
            generator = Generator.REROLL,
            hold = false,
            ghost = false,
            hardDrop = false,
            lockDelayMs = 0,
            maxLockResets = 0,
            queueSize = 1,
            scoreTable = ScoreTable.CLASSIC,
        )

        fun nes() = GameConfig(
            preset = Preset.NES,
            rotation = RotationSystem.CLASSIC,
            twoStateSz = false,
            generator = Generator.REROLL,
            hold = false,
            ghost = false,
            hardDrop = false,
            lockDelayMs = 0,
            maxLockResets = 0,
            queueSize = 1,
            scoreTable = ScoreTable.CLASSIC,
        )
    }
}

data class ControlConfig(
    val dasMs: Int = 133,
    val arrMs: Int = 0,
    val softDropMs: Int = 99,
    val vibration: Boolean = true,
)

enum class VisualStyle {
    SIMPLE, OLIVE_LCD, DIGITAL_VOID;

    companion object {
        fun fromPreference(name: String?): VisualStyle = when (name) {
            "LCD" -> OLIVE_LCD
            "NEON" -> SIMPLE
            else -> entries.firstOrNull { it.name == name } ?: DIGITAL_VOID
        }
    }
}

enum class VoidQuality(val title: String, val stars: Int, val sizeScale: Float, val glowGain: Float) {
    // Additive light roughly follows star count × diameter² × intensity.
    ECONOMY("Экономичный", 16_384, 1.5f, 1.9f),
    BALANCED("Баланс", 32_768, 1.23f, 1.35f),
    MAXIMUM("Максимальный", 65_536, 1f, 1f);

    companion object {
        fun fromPreference(name: String?, legacyReduced: Boolean?): VoidQuality =
            entries.firstOrNull { it.name == name }
                ?: if (legacyReduced == false) MAXIMUM else BALANCED
    }
}

object VoidFps {
    val range = 30..60
    const val DEFAULT = 60
}

object VoidTransparency {
    const val DEFAULT = 15
    fun alpha(percent: Int) = (100 - percent.coerceIn(0, 100)) / 100f
}

enum class MusicSet(val title: String) {
    CLASSIC("Классический"),
    ULTRAKILL("Ultrakill"),
    TECHNO("Techno Music Pack"),
}

data class Settings(
    val rules: GameConfig = GameConfig.author(),
    val controls: ControlConfig = ControlConfig(),
    val music: Boolean = true,
    val musicVolume: Int = 80,
    val sfxVolume: Int = 80,
    val scorePopups: Boolean = true,
    val splitRotate: Boolean = true,
    val showButtons: Boolean = false,
    val dropSensitivity: Int = DropSensitivity.DEFAULT,
    val prikolMode: Boolean = false,
    val prikolSfxVolume: Int = 120,
    val visualStyle: VisualStyle = VisualStyle.DIGITAL_VOID,
    val musicSet: MusicSet = MusicSet.TECHNO,
    val customPack: String = "",
    val voidQuality: VoidQuality = VoidQuality.BALANCED,
    val voidMaxFps: Int = VoidFps.DEFAULT,
    val voidFieldTransparency: Int = VoidTransparency.DEFAULT,
    val swipeSensitivity: Int = SwipeSensitivity.DEFAULT,
    val prikolUnlocked: Boolean = false,
) {
    val configuration: GameplaySettings
        get() = GameplaySettings(rules, controls.copy(vibration = true), scorePopups)

    fun applyConfiguration(configuration: GameplaySettings): Settings = copy(
        rules = configuration.rules,
        controls = configuration.controls.copy(vibration = controls.vibration),
        scorePopups = configuration.scorePopups,
    )
}

data class GameplaySettings(
    val rules: GameConfig,
    val controls: ControlConfig = ControlConfig(),
    val scorePopups: Boolean = true,
)

data class SavedPreset(val name: String, val configuration: GameplaySettings)

data class SettingsState(
    val settings: Settings = Settings(),
    val savedPresets: List<SavedPreset> = emptyList(),
    val preferredPresetName: String? = null,
    val zenFallMs: Int = ZenTempo.DEFAULT_MS,
    val blitzSpeed: Int = BlitzSpeed.DEFAULT,
) {
    private val configuration = settings.configuration
    private val matchingBuiltIn = settings.rules.preset.takeIf { preset ->
        preset != Preset.CUSTOM && configuration == GameplaySettings(GameConfig.of(preset))
    }
    val activeSavedPreset = savedPresets.firstOrNull {
        it.name == preferredPresetName && it.configuration == configuration
    } ?: if (matchingBuiltIn == null) {
        savedPresets.firstOrNull { it.configuration == configuration }
    } else {
        null
    }
    val activeBuiltIn = matchingBuiltIn.takeIf { activeSavedPreset == null }
}
