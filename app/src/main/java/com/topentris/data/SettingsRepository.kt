package com.topentris.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.topentris.game.BlitzSpeed
import com.topentris.game.ControlConfig
import com.topentris.game.DropSensitivity
import com.topentris.game.SwipeSensitivity
import com.topentris.game.GameConfig
import com.topentris.game.GameMode
import com.topentris.game.GameplaySettings
import com.topentris.game.Generator
import com.topentris.game.MatchSave
import com.topentris.game.MusicSet
import com.topentris.game.Preset
import com.topentris.game.RotationSystem
import com.topentris.game.SavedPreset
import com.topentris.game.ScoreTable
import com.topentris.game.Settings
import com.topentris.game.SettingsState
import com.topentris.game.VisualStyle
import com.topentris.game.VoidQuality
import com.topentris.game.VoidFps
import com.topentris.game.VoidTransparency
import com.topentris.game.ZenTempo
import com.topentris.game.decodeControls
import com.topentris.game.decodeRules
import com.topentris.game.encodeControls
import com.topentris.game.encodeRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.store by preferencesDataStore(name = "topentris")

data class Records(
    val byPreset: Map<Preset, List<Int>> = emptyMap(),
    val prikol: List<Int> = emptyList(),
    val zen: List<ZenRecord> = emptyList(),
    val blitz: List<BlitzRecord> = emptyList(),
    val survival: List<SurvivalRecord> = emptyList(),
    val legacySurvival: List<Int> = emptyList(),
)

data class ZenRecord(val score: Int, val fallMs: Int)

data class BlitzRecord(val score: Int, val speed: Int)

data class SurvivalRecord(val elapsedMs: Long, val score: Int)

private val survivalRanking = compareByDescending<SurvivalRecord> { it.elapsedMs }
    .thenByDescending { it.score }

// An equal result follows earlier entries. When the top five are unchanged, no row is new.
internal fun insertedPlace(before: List<Int>, after: List<Int>, score: Int): Int? =
    if (after == before) null else after.lastIndexOf(score).takeIf { it >= 0 }?.plus(1)

class SettingsRepository(private val context: Context) {
    val settings = settingsFor(GameMode.FREE)
    val zenSettings = settingsFor(GameMode.ZEN)
    val blitzSettings = settingsFor(GameMode.BLITZ)

    private fun settingsFor(mode: GameMode): Flow<SettingsState> = context.store.data.map { prefs ->
        SettingsState(
            settings = prefs.toSettings(mode),
            savedPresets = prefs.savedPresets(),
            preferredPresetName = prefs[preferredPresetKey(mode)],
            zenFallMs = prefs[Keys.zenFallMs]?.takeIf(ZenTempo::isValid) ?: ZenTempo.DEFAULT_MS,
            blitzSpeed = prefs[Keys.blitzSpeed]?.takeIf(BlitzSpeed::isValid) ?: BlitzSpeed.DEFAULT,
        )
    }
    val records: Flow<Records> = context.store.data.map { prefs ->
        Records(
            byPreset = Preset.entries.associateWith { prefs.scores(scoresKey(it)) },
            prikol = prefs.scores(Keys.prikolScores),
            zen = prefs.zenScores(),
            blitz = prefs.blitzScores(),
            survival = prefs.survivalScores(),
            legacySurvival = prefs.scores(Keys.survivalScores),
        )
    }

    val savedMatch: Flow<MatchSave?> = context.store.data.map { prefs ->
        prefs[Keys.savedMatch]?.let { MatchSave.decode(it) }
    }

    suspend fun saveMatch(save: MatchSave) {
        context.store.edit { prefs -> prefs[Keys.savedMatch] = save.encode() }
    }

    suspend fun clearMatch() {
        context.store.edit { prefs -> prefs.remove(Keys.savedMatch) }
    }

    suspend fun update(transform: (Settings) -> Settings) {
        context.store.edit { prefs -> prefs.write(transform(prefs.toSettings())) }
    }

    suspend fun updateRules(mode: GameMode, transform: (Settings) -> Settings) {
        context.store.edit { prefs -> prefs.writeModeSettings(mode, transform(prefs.toSettings(mode))) }
    }

    suspend fun setZenFallMs(value: Int) {
        require(ZenTempo.isValid(value))
        context.store.edit { prefs -> prefs[Keys.zenFallMs] = value }
    }

    suspend fun setBlitzSpeed(value: Int) {
        require(BlitzSpeed.isValid(value))
        context.store.edit { prefs -> prefs[Keys.blitzSpeed] = value }
    }

    suspend fun selectBuiltIn(mode: GameMode, preset: Preset) {
        require(preset in Preset.builtIns)
        context.store.edit { prefs ->
            val selected = prefs.toSettings(mode).applyConfiguration(GameplaySettings(GameConfig.of(preset)))
            prefs.writeModeSettings(mode, selected)
            prefs.remove(preferredPresetKey(mode))
        }
    }

    suspend fun savePreset(mode: GameMode, name: String) {
        val title = name.trim()
        if (title.isEmpty()) return
        context.store.edit { prefs ->
            val presets = prefs.savedPresets()
            if (presets.any { it.name.equals(title, ignoreCase = true) }) return@edit
            prefs.writePresets(presets + SavedPreset(title, prefs.toSettings(mode).configuration))
            prefs[preferredPresetKey(mode)] = title
        }
    }

    suspend fun selectSavedPreset(mode: GameMode, name: String) {
        context.store.edit { prefs ->
            val preset = prefs.savedPresets().firstOrNull { it.name == name } ?: return@edit
            prefs.writeModeSettings(mode, prefs.toSettings(mode).applyConfiguration(preset.configuration))
            prefs[preferredPresetKey(mode)] = name
        }
    }

    suspend fun deletePreset(name: String) {
        context.store.edit { prefs ->
            prefs.writePresets(prefs.savedPresets().filterNot { it.name == name })
            for (mode in listOf(GameMode.FREE, GameMode.ZEN, GameMode.BLITZ)) {
                val key = preferredPresetKey(mode)
                if (prefs[key] == name) {
                    prefs.writeModeSettings(mode, prefs.toSettings(mode))
                    prefs.remove(key)
                }
            }
        }
    }

    /** Switches a still-default Guideline save to the author set once. Leaves any other preset alone. */
    suspend fun applyAuthorDefaultOnce() {
        context.store.edit { prefs ->
            if (prefs[Keys.authorDefault] == true) return@edit
            val stored = prefs[Keys.preset]
            if (stored == null || stored == Preset.GUIDELINE.name) {
                prefs.write(
                    prefs.toSettings().copy(
                        rules = GameConfig.author(),
                        controls = ControlConfig(vibration = prefs[Keys.vibration] ?: true),
                    ),
                )
            }
            prefs[Keys.authorDefault] = true
        }
    }

    /** @return 1-based place in the top five, or null when the score stays off the table. */
    suspend fun submitScore(preset: Preset, score: Int, prikolMode: Boolean): Int? {
        if (score <= 0) return null
        val key = if (prikolMode) Keys.prikolScores else scoresKey(preset)
        var place: Int? = null
        context.store.edit { prefs ->
            val before = prefs.scores(key)
            val after = (before + score).sortedDescending().take(5)
            prefs[key] = after.joinToString(",")
            place = insertedPlace(before, after, score)
        }
        return place
    }

    suspend fun submitSurvivalScore(elapsedMs: Long, score: Int): Int? {
        if (elapsedMs <= 0) return null
        var place: Int? = null
        context.store.edit { prefs ->
            val before = prefs.survivalScores()
            val ranked = (before + SurvivalRecord(elapsedMs, score)).withIndex()
                .sortedWith { a, b -> survivalRanking.compare(a.value, b.value) }
                .take(5)
            place = ranked.indexOfFirst { it.index == before.size }.takeIf { it >= 0 }?.plus(1)
            prefs[Keys.survivalTimes] = ranked.joinToString(",") { "${it.value.elapsedMs}:${it.value.score}" }
        }
        return place
    }

    private fun Preferences.survivalScores(): List<SurvivalRecord> =
        this[Keys.survivalTimes].orEmpty().split(',').mapNotNull { entry ->
            val time = entry.substringBefore(':').toLongOrNull() ?: return@mapNotNull null
            val score = entry.substringAfter(':', "").toIntOrNull() ?: return@mapNotNull null
            SurvivalRecord(time, score).takeIf { time > 0 && score >= 0 }
        }.sortedWith(survivalRanking).take(5)

    suspend fun submitZenScore(score: Int, fallMs: Int): Int? {
        if (score <= 0) return null
        require(ZenTempo.isValid(fallMs))
        val record = ZenRecord(score, fallMs)
        var place: Int? = null
        context.store.edit { prefs ->
            val before = prefs.zenScores()
            val ranked = (before + record).withIndex()
                .sortedByDescending { it.value.score }
                .take(5)
            place = ranked.indexOfFirst { it.index == before.size }.takeIf { it >= 0 }?.plus(1)
            prefs[Keys.zenScores] = ranked.joinToString(",") { "${it.value.score}:${it.value.fallMs}" }
        }
        return place
    }

    private fun Preferences.zenScores(): List<ZenRecord> =
        this[Keys.zenScores].orEmpty().split(',').mapNotNull { entry ->
            val score = entry.substringBefore(':').toIntOrNull()
            val fallMs = entry.substringAfter(':', "").toIntOrNull()
            if (score != null && score > 0 && fallMs != null && ZenTempo.isValid(fallMs)) {
                ZenRecord(score, fallMs)
            } else {
                null
            }
        }.sortedByDescending { it.score }.take(5)

    suspend fun submitBlitzScore(score: Int, speed: Int): Int? {
        if (score <= 0) return null
        require(BlitzSpeed.isValid(speed))
        val record = BlitzRecord(score, speed)
        var place: Int? = null
        context.store.edit { prefs ->
            val before = prefs.blitzScores()
            val ranked = (before + record).withIndex()
                .sortedByDescending { it.value.score }
                .take(5)
            place = ranked.indexOfFirst { it.index == before.size }.takeIf { it >= 0 }?.plus(1)
            prefs[Keys.blitzScores] = ranked.joinToString(",") { "${it.value.score}:${it.value.speed}" }
        }
        return place
    }

    private fun Preferences.blitzScores(): List<BlitzRecord> =
        this[Keys.blitzScores].orEmpty().split(',').mapNotNull { entry ->
            val score = entry.substringBefore(':').toIntOrNull()
            val speed = entry.substringAfter(':', "").toIntOrNull()
            if (score != null && score > 0 && speed != null && BlitzSpeed.isValid(speed)) {
                BlitzRecord(score, speed)
            } else {
                null
            }
        }.sortedByDescending { it.score }.take(5)

    private fun preferredPresetKey(mode: GameMode) =
        modePresetKeys(mode)?.preferredPreset ?: Keys.preferredPreset

    private fun modePresetKeys(mode: GameMode) = when (mode) {
        GameMode.FREE, GameMode.SURVIVAL -> null
        GameMode.ZEN -> Keys.zenPreset
        GameMode.BLITZ -> Keys.blitzPreset
    }

    private fun Preferences.toSettings(mode: GameMode = GameMode.FREE): Settings {
        val settings = freeSettings()
        val keys = modePresetKeys(mode) ?: return settings

        val rules = this[keys.rules]?.let { raw ->
            runCatching {
                val saved = decodeRules(raw)
                if (saved.preset == Preset.AUTHOR && this[keys.preferredPreset] == null) {
                    GameConfig.author()
                } else {
                    saved.detectPreset()
                }
            }.getOrNull()
        }
        val controls = this[keys.controls]?.let { runCatching { decodeControls(it) }.getOrNull() }
        return settings.applyConfiguration(
            GameplaySettings(
                rules = rules ?: GameConfig.author(),
                controls = controls ?: ControlConfig(),
                scorePopups = this[keys.scorePopups] ?: true,
            ),
        )
    }

    private fun MutablePreferences.writeModeSettings(mode: GameMode, settings: Settings) {
        val keys = modePresetKeys(mode)
        if (keys == null) {
            write(settings)
        } else {
            val configuration = settings.configuration
            this[keys.rules] = encodeRules(configuration.rules.detectPreset())
            this[keys.controls] = encodeControls(configuration.controls)
            this[keys.scorePopups] = configuration.scorePopups
        }
    }

    private fun Preferences.freeSettings(): Settings {
        val preset = enumOr(this[Keys.preset], Preset.AUTHOR)
        val rules = if (preset == Preset.CUSTOM) {
            GameConfig(
                preset = Preset.CUSTOM,
                rotation = enumOr(this[Keys.rotation], RotationSystem.SRS),
                twoStateSz = this[Keys.twoStateSz] ?: false,
                generator = enumOr(this[Keys.generator], Generator.BAG),
                hold = this[Keys.hold] ?: true,
                ghost = this[Keys.ghost] ?: true,
                hardDrop = this[Keys.hardDrop] ?: true,
                lockDelayMs = if ((this[Keys.lockDelay] ?: 500) <= 0) 0 else 500,
                maxLockResets = if ((this[Keys.lockDelay] ?: 500) <= 0) 0 else 15,
                queueSize = if ((this[Keys.queue] ?: 5) <= 1) 1 else 5,
                scoreTable = enumOr(this[Keys.score], ScoreTable.GUIDELINE),
            )
        } else if (preset == Preset.AUTHOR && this[Keys.preferredPreset] != null) {
            // A named preset can still point to the rules from the previous Author preset.
            val author = GameConfig.author()
            author.copy(generator = enumOr(this[Keys.generator], author.generator))
        } else {
            GameConfig.of(preset)
        }
        val controls = ControlConfig(
            dasMs = (this[Keys.das] ?: 133).coerceIn(0, 300),
            arrMs = (this[Keys.arr] ?: 0).coerceIn(0, 100),
            softDropMs = (this[Keys.soft] ?: 99).coerceIn(0, 200),
            vibration = this[Keys.vibration] ?: true,
        )
        val musicVolume = (this[Keys.musicVolume] ?: 80).coerceIn(0, 100)
        val sfxVolume = (this[Keys.sfxVolume] ?: musicVolume).coerceIn(0, 100)
        val prikolMode = this[Keys.prikolMode] ?: false
        return Settings(
            rules = rules.detectPreset(),
            controls = controls,
            music = this[Keys.music] ?: true,
            musicVolume = musicVolume,
            customPack = this[Keys.customPack].orEmpty(),
            musicSet = enumOr(this[Keys.musicSet], MusicSet.TECHNO),
            sfxVolume = sfxVolume,
            scorePopups = this[Keys.scorePopups] ?: true,
            splitRotate = this[Keys.splitRotate] ?: true,
            showButtons = this[Keys.showButtons] ?: false,
            dropSensitivity = this[Keys.dropSensitivity]?.coerceIn(DropSensitivity.range) ?: DropSensitivity.DEFAULT,
            prikolMode = prikolMode,
            // Older installs could enable this mode before there was an unlock flag.
            prikolUnlocked = prikolMode || this[Keys.prikolUnlocked] == true,
            prikolSfxVolume = (this[Keys.prikolSfxVolume] ?: sfxVolume * 3 / 2).coerceIn(0, 200),
            voidQuality = VoidQuality.fromPreference(this[Keys.voidQuality], this[Keys.reducedVoidQuality]),
            voidMaxFps = this[Keys.voidMaxFps]?.coerceIn(VoidFps.range) ?: VoidFps.DEFAULT,
            voidFieldTransparency = this[Keys.voidFieldTransparency]?.coerceIn(0, 100) ?: VoidTransparency.DEFAULT,
            swipeSensitivity = this[Keys.swipeSensitivity]?.coerceIn(SwipeSensitivity.range) ?: SwipeSensitivity.DEFAULT,
            visualStyle = VisualStyle.fromPreference(this[Keys.visualStyle]),
        )
    }

    private fun MutablePreferences.write(settings: Settings) {
        val rules = settings.rules.detectPreset()
        this[Keys.preset] = rules.preset.name
        this[Keys.rotation] = rules.rotation.name
        this[Keys.twoStateSz] = rules.twoStateSz
        this[Keys.generator] = rules.generator.name
        this[Keys.hold] = rules.hold
        this[Keys.ghost] = rules.ghost
        this[Keys.hardDrop] = rules.hardDrop
        this[Keys.lockDelay] = rules.lockDelayMs
        this[Keys.queue] = rules.queueSize
        this[Keys.score] = rules.scoreTable.name
        this[Keys.das] = settings.controls.dasMs
        this[Keys.arr] = settings.controls.arrMs
        this[Keys.soft] = settings.controls.softDropMs
        this[Keys.vibration] = settings.controls.vibration
        this[Keys.customPack] = settings.customPack
        this[Keys.musicSet] = settings.musicSet.name
        this[Keys.music] = settings.music
        this[Keys.musicVolume] = settings.musicVolume.coerceIn(0, 100)
        this[Keys.sfxVolume] = settings.sfxVolume.coerceIn(0, 100)
        this[Keys.scorePopups] = settings.scorePopups
        this[Keys.splitRotate] = settings.splitRotate
        this[Keys.showButtons] = settings.showButtons
        this[Keys.dropSensitivity] = settings.dropSensitivity.coerceIn(DropSensitivity.range)
        this[Keys.prikolMode] = settings.prikolMode
        this[Keys.prikolUnlocked] = settings.prikolUnlocked
        this[Keys.prikolSfxVolume] = settings.prikolSfxVolume.coerceIn(0, 200)
        this[Keys.voidQuality] = settings.voidQuality.name
        this[Keys.voidMaxFps] = settings.voidMaxFps.coerceIn(VoidFps.range)
        this[Keys.voidFieldTransparency] = settings.voidFieldTransparency.coerceIn(0, 100)
        this[Keys.swipeSensitivity] = settings.swipeSensitivity.coerceIn(SwipeSensitivity.range)
        this[Keys.visualStyle] = settings.visualStyle.name
    }

    private fun Preferences.savedPresets(): List<SavedPreset> {
        val raw = this[Keys.savedPresets] ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            runCatching {
                val entry = array.getJSONObject(index)
                SavedPreset(
                    name = entry.getString("name"),
                    configuration = GameplaySettings(
                        rules = decodeRules(entry.getString("rules")).detectPreset(),
                        controls = decodeControls(entry.getString("controls")).copy(vibration = true),
                        scorePopups = entry.getBoolean("scorePopups"),
                    ),
                )
            }.getOrNull()
        }
    }

    private fun MutablePreferences.writePresets(presets: List<SavedPreset>) {
        val array = JSONArray()
        for ((name, configuration) in presets) {
            array.put(
                JSONObject()
                    .put("name", name)
                    .put("rules", encodeRules(configuration.rules))
                    .put("controls", encodeControls(configuration.controls))
                    .put("scorePopups", configuration.scorePopups),
            )
        }
        this[Keys.savedPresets] = array.toString()
    }

    private fun Preferences.scores(key: Preferences.Key<String>): List<Int> {
        return this[key]
            .orEmpty()
            .split(',')
            .mapNotNull { it.toIntOrNull() }
            .sortedDescending()
            .take(5)
    }

    private fun scoresKey(preset: Preset) = stringPreferencesKey("scores_${preset.name}")

    private inline fun <reified T : Enum<T>> enumOr(raw: String?, fallback: T): T {
        return raw?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: fallback
    }

    private class ModePresetKeys(prefix: String) {
        val rules = stringPreferencesKey(prefix + "_rules")
        val controls = stringPreferencesKey(prefix + "_controls")
        val scorePopups = booleanPreferencesKey(prefix + "_score_popups")
        val preferredPreset = stringPreferencesKey(prefix + "_preferred_preset")
    }

    private object Keys {
        val preset = stringPreferencesKey("preset")
        val rotation = stringPreferencesKey("rotation")
        val twoStateSz = booleanPreferencesKey("two_state_sz")
        val generator = stringPreferencesKey("generator")
        val hold = booleanPreferencesKey("hold")
        val ghost = booleanPreferencesKey("ghost")
        val hardDrop = booleanPreferencesKey("hard_drop")
        val lockDelay = intPreferencesKey("lock_delay")
        val queue = intPreferencesKey("queue")
        val score = stringPreferencesKey("score_table")
        val das = intPreferencesKey("das")
        val arr = intPreferencesKey("arr")
        val soft = intPreferencesKey("soft_drop")
        val vibration = booleanPreferencesKey("vibration")
        val customPack = stringPreferencesKey("customPack")
        val musicSet = stringPreferencesKey("musicSet")
        val music = booleanPreferencesKey("music")
        val musicVolume = intPreferencesKey("volume")
        val sfxVolume = intPreferencesKey("sfx_volume")
        val scorePopups = booleanPreferencesKey("score_popups")
        val splitRotate = booleanPreferencesKey("split_rotate")
        val showButtons = booleanPreferencesKey("show_buttons")
        val dropSensitivity = intPreferencesKey("drop_sensitivity")
        val prikolMode = booleanPreferencesKey("prikol_mode")
        val prikolUnlocked = booleanPreferencesKey("prikol_unlocked")
        val prikolSfxVolume = intPreferencesKey("prikol_sfx_volume")
        val reducedVoidQuality = booleanPreferencesKey("reduced_void_quality")
        val voidQuality = stringPreferencesKey("void_quality")
        val voidMaxFps = intPreferencesKey("void_max_fps")
        val voidFieldTransparency = intPreferencesKey("void_field_transparency")
        val swipeSensitivity = intPreferencesKey("horizontal_swipe_percent")
        val visualStyle = stringPreferencesKey("visual_style")
        val prikolScores = stringPreferencesKey("scores_prikol")
        val savedPresets = stringPreferencesKey("saved_presets")
        val preferredPreset = stringPreferencesKey("preferred_preset")
        val zenPreset = ModePresetKeys("zen")
        val zenFallMs = intPreferencesKey("zen_fall_ms")
        val zenScores = stringPreferencesKey("scores_zen")
        val blitzPreset = ModePresetKeys("blitz")
        val blitzSpeed = intPreferencesKey("blitz_speed")
        val blitzScores = stringPreferencesKey("scores_blitz")
        val survivalTimes = stringPreferencesKey("survival_times")
        val survivalScores = stringPreferencesKey("scores_survival")
        val savedMatch = stringPreferencesKey("saved_match")
        val authorDefault = booleanPreferencesKey("author_default")
    }
}
