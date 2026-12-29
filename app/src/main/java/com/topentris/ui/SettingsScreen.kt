package com.topentris.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.topentris.audio.Soundtrack
import com.topentris.game.BlitzSpeed
import com.topentris.game.DropSensitivity
import com.topentris.game.SwipeSensitivity
import com.topentris.game.GameMode
import com.topentris.game.Generator
import com.topentris.game.MusicSet
import com.topentris.game.Preset
import com.topentris.game.RotationSystem
import com.topentris.game.ScoreTable
import com.topentris.game.Settings
import com.topentris.game.SettingsState
import com.topentris.game.VisualStyle
import com.topentris.game.VoidQuality
import com.topentris.game.VoidFps
import com.topentris.game.ZenTempo
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: Settings,
    soundtrack: Soundtrack,
    edit: ((Settings) -> Settings) -> Unit,
    onBack: () -> Unit,
) {
    val visuals = LocalVisuals.current
    val fieldPreview = remember(settings.voidFieldTransparency) { FieldPreview(settings.voidFieldTransparency) }
    SettingsPage("Настройки", Modifier.previewField(fieldPreview)) {
        Fold("Звук") {
            ToggleRow(
                label = "Музыка",
                hint = "На паузе партии музыку можно включить в плеере.",
                checked = settings.music,
            ) { value ->
                edit { it.copy(music = value) }
            }
            if (settings.customPack.isNotEmpty()) {
                Text("Выбран свой набор из музыкальной библиотеки", color = visuals.muted)
            }
            Text("Набор музыки", color = visuals.text, fontSize = 15.sp)
            ChipRow {
                MusicSet.entries.forEach { set ->
                    ChoiceChip(set.title, settings.customPack.isEmpty() && settings.musicSet == set) {
                        edit { it.copy(musicSet = set, customPack = "") }
                    }
                }
            }
            SliderRow(
                title = "Громкость музыки",
                valueLabel = "${settings.musicVolume}%",
                value = settings.musicVolume,
                range = 0f..100f,
            ) { value ->
                edit { it.copy(musicVolume = value) }
            }
            MusicPlayer(soundtrack)
            if (settings.prikolMode) {
                SliderRow(
                    title = "Громкость эффектов и видео",
                    valueLabel = "${settings.prikolSfxVolume}%",
                    value = settings.prikolSfxVolume,
                    range = 0f..200f,
                ) { value ->
                    edit { it.copy(prikolSfxVolume = value) }
                }
            } else {
                SliderRow(
                    title = "Громкость звуковых эффектов",
                    valueLabel = "${settings.sfxVolume}%",
                    value = settings.sfxVolume,
                    range = 0f..100f,
                ) { value ->
                    edit { it.copy(sfxVolume = value) }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Fold("Экран", summary = settings.visualStyle.title) {
            Text("Визуальный стиль", color = visuals.text, fontSize = 15.sp)
            Column(
                Modifier.fillMaxWidth().selectableGroup().padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                VisualStyle.entries.forEach { style ->
                    ChoiceChip(style.title, settings.visualStyle == style, Modifier.fillMaxWidth()) {
                        edit {
                            if (style == VisualStyle.DIGITAL_VOID && it.visualStyle != style)
                                it.copy(visualStyle = style, musicSet = MusicSet.TECHNO, music = true, customPack = "")
                            else it.copy(visualStyle = style)
                        }
                    }
                }
            }
            if (settings.visualStyle == VisualStyle.DIGITAL_VOID) {
                Text("Качество фона Digital Void", Modifier.padding(top = 12.dp, bottom = 6.dp), color = visuals.text)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    VoidQuality.entries.forEach { quality ->
                        ChoiceChip("${quality.title} · ${quality.stars / 1024}К", settings.voidQuality == quality,
                            Modifier.fillMaxWidth()) {
                            edit { it.copy(voidQuality = quality) }
                        }
                    }
                }
                SliderRow(
                    title = "Максимальный FPS фона",
                    valueLabel = "${settings.voidMaxFps} FPS",
                    hint = "Снизьте для экономии заряда. На управление не влияет.",
                    value = settings.voidMaxFps,
                    range = VoidFps.range.first.toFloat()..VoidFps.range.last.toFloat(),
                    steps = VoidFps.range.last - VoidFps.range.first - 1,
                ) { fps -> edit { it.copy(voidMaxFps = fps) } }
                FieldTransparencySlider(fieldPreview) { percent ->
                    edit { it.copy(voidFieldTransparency = percent) }
                }
            }
            ToggleRow(
                label = "Всплывающие очки",
                hint = if (visuals.simple) "Над блоками появятся заработанные очки. За четыре линии — «Тетрис!»."
                    else "Цифра поднимается и гаснет. Если закрыто четыре линии, рядом появляется «Тетрис!».",
                checked = settings.scorePopups,
            ) { value ->
                edit { it.copy(scorePopups = value) }
            }
        }
        Spacer(Modifier.height(18.dp))
        Fold("Управление") {
            Text(
                "Ведите палец вниз для мягкого спуска или вбок для смещения. Для жёсткого сброса сделайте отдельный быстрый свайп вниз и отпустите палец.",
                color = visuals.muted,
                fontSize = 13.sp,
            )
            val swipeRange = SwipeSensitivity.range
            SliderRow(
                title = "Чувствительность свайпа влево и вправо",
                valueLabel = "${settings.swipeSensitivity}%",
                hint = "При 100% фигура следует за пальцем. Чем выше значение, тем дальше она сдвигается.",
                value = settings.swipeSensitivity,
                range = swipeRange.first.toFloat()..swipeRange.last.toFloat(),
                steps = (swipeRange.last - swipeRange.first) / 5 - 1,
            ) { value -> edit { it.copy(swipeSensitivity = value) } }
            val range = DropSensitivity.range
            SliderRow(
                title = "Чувствительность жёсткого сброса",
                valueLabel = "${settings.dropSensitivity} из ${range.last}",
                hint = "Чем выше значение, тем короче и медленнее может быть свайп.",
                value = settings.dropSensitivity,
                range = range.first.toFloat()..range.last.toFloat(),
                steps = range.last - range.first - 1,
            ) { value -> edit { it.copy(dropSensitivity = value) } }
            ToggleRow(
                label = "Кнопки снизу",
                hint = "Стрелки, повороты и сброс. Пауза и запас, если он включён, остаются.",
                checked = settings.showButtons,
            ) { value ->
                edit { it.copy(showButtons = value) }
            }
            ToggleRow(
                label = "Поворот по сторонам",
                hint = "Короткое касание слева крутит против часовой, справа — по часовой. Если выключить, любое касание крутит по часовой.",
                checked = settings.splitRotate,
            ) { value ->
                edit { it.copy(splitRotate = value) }
            }
            ToggleRow(
                label = "Вибрация",
                hint = "Короткий отклик на поворот, фиксацию и жёсткий сброс.",
                checked = settings.controls.vibration,
            ) { value ->
                edit { it.copy(controls = it.controls.copy(vibration = value)) }
            }
        }
        Spacer(Modifier.height(20.dp))
        BackPlate(onBack)
        Spacer(Modifier.height(28.dp))
        ToggleRow(label = PrikolModeTitle, checked = settings.prikolMode) { value ->
            edit { it.copy(prikolMode = value) }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
fun RulesSettingsScreen(
    mode: GameMode,
    state: SettingsState,
    onZenFallMsChange: (Int) -> Unit,
    onBlitzSpeedChange: (Int) -> Unit,
    edit: ((Settings) -> Settings) -> Unit,
    onSelectBuiltIn: (Preset) -> Unit,
    onSelectSaved: (String) -> Unit,
    onSave: (String) -> Unit,
    onDelete: (String) -> Unit,
    onBack: () -> Unit,
) {
    val settings = state.settings
    val rules = settings.rules
    val activePresetName = state.activeSavedPreset?.name ?: presetTitle(state.activeBuiltIn ?: Preset.CUSTOM)
    SettingsPage(mode.title) {
        if (mode == GameMode.ZEN) {
            SliderRow(
                title = "Темп падения",
                valueLabel = formatZenTempo(state.zenFallMs),
                value = state.zenFallMs,
                range = ZenTempo.MIN_MS.toFloat()..ZenTempo.MAX_MS.toFloat(),
                steps = (ZenTempo.MAX_MS - ZenTempo.MIN_MS) / ZenTempo.STEP_MS - 1,
                onChange = onZenFallMsChange,
            )
            Spacer(Modifier.height(18.dp))
        }
        if (mode == GameMode.BLITZ) {
            SliderRow(
                title = "Скорость",
                valueLabel = formatBlitzSpeed(state.blitzSpeed),
                hint = blitzSpeedHint(state.blitzSpeed),
                value = state.blitzSpeed,
                range = BlitzSpeed.MIN.toFloat()..BlitzSpeed.MAX.toFloat(),
                steps = (BlitzSpeed.MAX - BlitzSpeed.MIN) / BlitzSpeed.STEP - 1,
                onChange = onBlitzSpeedChange,
            )
            Spacer(Modifier.height(18.dp))
        }
        Fold("Пресет", summary = activePresetName) {
            PresetSettings(state, onSelectBuiltIn, onSelectSaved, onSave, onDelete)
        }
        Spacer(Modifier.height(18.dp))
        Fold("Правила") {
            RuleBlock(
                title = "Поворот у стены",
                hint = "Современный сдвигает фигуру и всё равно поворачивает. Классический отменяет поворот, если она не влезает.",
            ) {
                ChipRow {
                    ChoiceChip("Современный", rules.rotation == RotationSystem.SRS) {
                        edit { it.copy(rules = it.rules.copy(rotation = RotationSystem.SRS)) }
                    }
                    ChoiceChip("Классический", rules.rotation == RotationSystem.CLASSIC) {
                        edit { it.copy(rules = it.rules.copy(rotation = RotationSystem.CLASSIC)) }
                    }
                }
            }
            RuleBlock(
                title = "Какие фигуры выпадают",
                hint = when (rules.generator) {
                    Generator.BAG_PLUS_X -> "В первые четыре набора добавляются 3, 2, 1 и 1 фигура. Дальше идут наборы по семь."
                    Generator.BAG -> "В каждом наборе по одной фигуре каждого типа в случайном порядке."
                    Generator.REROLL -> "Если выпала та же фигура, игра перебрасывает её один раз."
                    Generator.UNIFORM -> "Каждая фигура выбирается случайно с одинаковым шансом."
                },
            ) {
                ChipRow {
                    ChoiceChip("7+X", rules.generator == Generator.BAG_PLUS_X) {
                        edit { it.copy(rules = it.rules.copy(generator = Generator.BAG_PLUS_X)) }
                    }
                    ChoiceChip("Все семь по очереди", rules.generator == Generator.BAG) {
                        edit { it.copy(rules = it.rules.copy(generator = Generator.BAG)) }
                    }
                    ChoiceChip("Реже повтор", rules.generator == Generator.REROLL) {
                        edit { it.copy(rules = it.rules.copy(generator = Generator.REROLL)) }
                    }
                    ChoiceChip("Как повезёт", rules.generator == Generator.UNIFORM) {
                        edit { it.copy(rules = it.rules.copy(generator = Generator.UNIFORM)) }
                    }
                }
            }
            RuleBlock(
                title = "Сколько фигур видно дальше",
                hint = "Стопка справа от поля.",
            ) {
                ChipRow {
                    ChoiceChip("Одна", rules.queueSize == 1) {
                        edit { it.copy(rules = it.rules.copy(queueSize = 1)) }
                    }
                    ChoiceChip("Пять", rules.queueSize == 5) {
                        edit { it.copy(rules = it.rules.copy(queueSize = 5)) }
                    }
                }
            }
            RuleBlock(
                title = "Когда фигура фиксируется",
                hint = "«Можно подвинуть» даёт полсекунды после приземления, чтобы завести её в нишу.",
            ) {
                ChipRow {
                    ChoiceChip("Сразу", rules.lockDelayMs == 0) {
                        edit { it.copy(rules = it.rules.copy(lockDelayMs = 0, maxLockResets = 0)) }
                    }
                    ChoiceChip("Можно подвинуть", rules.lockDelayMs > 0) {
                        edit { it.copy(rules = it.rules.copy(lockDelayMs = 500, maxLockResets = 15)) }
                    }
                }
            }
            RuleBlock(
                title = "Подсчёт очков",
                hint = "Классический — как в старых тетрисах. Современный учитывает комбо и T-spin.",
            ) {
                ChipRow {
                    ChoiceChip("Классический", rules.scoreTable == ScoreTable.CLASSIC) {
                        edit { it.copy(rules = it.rules.copy(scoreTable = ScoreTable.CLASSIC)) }
                    }
                    ChoiceChip("Современный", rules.scoreTable == ScoreTable.GUIDELINE) {
                        edit { it.copy(rules = it.rules.copy(scoreTable = ScoreTable.GUIDELINE)) }
                    }
                }
            }
            ToggleRow(
                label = "Запас",
                hint = "Отложить фигуру и вернуть её позже. Кнопка H и свайп вверх.",
                checked = rules.hold,
            ) { value ->
                edit { it.copy(rules = it.rules.copy(hold = value)) }
            }
            ToggleRow(
                label = "Призрак",
                hint = "Показывает, куда фигура упадёт.",
                checked = rules.ghost,
            ) { value ->
                edit { it.copy(rules = it.rules.copy(ghost = value)) }
            }
            ToggleRow(
                label = "Жёсткий сброс",
                hint = "Резкий свайп вниз роняет фигуру до конца. Медленный свайп опускает её плавно.",
                checked = rules.hardDrop,
            ) { value ->
                edit { it.copy(rules = it.rules.copy(hardDrop = value)) }
            }
            SliderRow(
                title = "Пауза перед автосдвигом",
                valueLabel = "${settings.controls.dasMs} мс",
                hint = "После первого шага влево или вправо фигура ждёт, потом едет сама, пока кнопка зажата.",
                value = settings.controls.dasMs,
                range = 0f..300f,
            ) { value ->
                edit { it.copy(controls = it.controls.copy(dasMs = value)) }
            }
            SliderRow(
                title = "Как часто повторять шаг",
                valueLabel = if (settings.controls.arrMs == 0) "каждый кадр" else "каждые ${settings.controls.arrMs} мс",
                hint = "0 — фигура едет без пауз. Больше — медленнее и точнее.",
                value = settings.controls.arrMs,
                range = 0f..100f,
            ) { value ->
                edit { it.copy(controls = it.controls.copy(arrMs = value)) }
            }
            SliderRow(
                title = "Плавность мягкого сброса",
                valueLabel = if (settings.controls.softDropMs == 0) {
                    "клетка каждый кадр"
                } else {
                    "клетка за ${settings.controls.softDropMs} мс"
                },
                hint = "Кнопка вниз и медленный свайп. Больше миллисекунд — спокойнее, успеваете завести фигуру в нишу.",
                value = settings.controls.softDropMs,
                range = 0f..200f,
            ) { value ->
                edit { it.copy(controls = it.controls.copy(softDropMs = value)) }
            }
        }
        Spacer(Modifier.height(20.dp))
        BackPlate(onBack)
    }
}

@Composable
private fun SettingsPage(title: String, modifier: Modifier = Modifier, content: @Composable SettingsSections.() -> Unit) {
    val visuals = LocalVisuals.current
    val sections = remember { SettingsSections() }
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        ScreenTitle(title)
        Spacer(Modifier.height(16.dp))
        sections.content()
    }
}

private class SettingsSections {
    private var openSection by mutableStateOf<String?>(null)

    @Composable
    fun Fold(title: String, summary: String? = null, content: @Composable () -> Unit) {
        Section(
            title = if (summary == null) title else "$title · $summary",
            expanded = openSection == title,
            onToggle = { openSection = if (openSection == title) null else title },
            content = content,
        )
    }
}

@Composable
private fun PresetSettings(
    state: SettingsState,
    onSelectBuiltIn: (Preset) -> Unit,
    onSelectSaved: (String) -> Unit,
    onSave: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var newName by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }

    ChipRow {
        Preset.builtIns.forEach { preset ->
            ChoiceChip(presetTitle(preset), state.activeBuiltIn == preset) {
                onSelectBuiltIn(preset)
            }
        }
    }
    if (state.activeBuiltIn != null) {
        Text(
            text = presetBlurb(state.activeBuiltIn),
            color = LocalVisuals.current.muted,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    state.savedPresets.forEach { preset ->
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChoiceChip(preset.name, state.activeSavedPreset == preset, Modifier.weight(1f)) {
                onSelectSaved(preset.name)
            }
            TextButton(onClick = { deleting = preset.name }) { Text("Удалить") }
        }
    }
    TextButton(onClick = { newName = "" }) { Text("Сохранить текущий набор") }

    newName?.let { name ->
        val duplicate = state.savedPresets.any { it.name.equals(name.trim(), ignoreCase = true) }
        AlertDialog(
            onDismissRequest = { newName = null },
            title = { Text("Сохранить набор") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { newName = it },
                    label = { Text("Название") },
                    singleLine = true,
                    isError = duplicate,
                    supportingText = if (duplicate) { { Text("Набор с таким названием уже есть") } } else null,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank() && !duplicate,
                    onClick = {
                        onSave(name)
                        newName = null
                    },
                ) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { newName = null }) { Text("Отмена") } },
        )
    }
    deleting?.let { name ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Удалить набор?") },
            text = { Text(name) },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(name)
                    deleting = null
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun RuleBlock(title: String, hint: String, content: @Composable () -> Unit) {
    val visuals = LocalVisuals.current
    Text(title, color = visuals.text, fontSize = 15.sp, modifier = Modifier.padding(top = 14.dp))
    Text(hint, color = visuals.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 6.dp))
    content()
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    if (LocalVisuals.current.lcd) {
        androidx.compose.foundation.layout.FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) { content() }
        return
    }
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        content()
    }
}

@Composable
private fun ChoiceChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val visuals = LocalVisuals.current
    Text(
        text = text,
        color = if (selected) visuals.onAccent else if (visuals.lcd) visuals.keyText else visuals.text,
        fontSize = 14.sp,
        maxLines = if (visuals.lcd || visuals.digital) 2 else 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(if (visuals.lcd) 0.dp else 8.dp))
            .then(if (visuals.lcd) Modifier.border(1.dp, visuals.edge) else Modifier)
            .background(if (selected) visuals.accent else visuals.key)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun ToggleRow(label: String, hint: String? = null, checked: Boolean, onChecked: (Boolean) -> Unit) {
    val visuals = LocalVisuals.current
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, color = visuals.text, fontSize = 16.sp)
            if (hint != null) Text(hint, color = visuals.muted, fontSize = 12.sp,
                lineHeight = if (visuals.digital) 16.sp else androidx.compose.ui.unit.TextUnit.Unspecified)
        }
        if (visuals.lcd) {
            Box(Modifier.size(52.dp, 48.dp).semantics { contentDescription = label }.toggleable(checked, role = Role.Switch, onValueChange = onChecked),
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(50.dp, 24.dp).background(if (checked) visuals.accent else visuals.edge).padding(3.dp),
                    contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart) {
                    Box(Modifier.size(20.dp, 18.dp).background(visuals.field))
                }
            }
        } else if (visuals.digital) VoidCapsule(label, checked, change = onChecked)
        else Switch(checked = checked, onCheckedChange = onChecked)
    }
}

@Composable
private fun SliderRow(
    title: String,
    valueLabel: String,
    hint: String? = null,
    value: Int,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onChange: (Int) -> Unit,
) {
    val visuals = LocalVisuals.current
    Text(title, color = visuals.text, fontSize = 15.sp, modifier = Modifier.padding(top = 14.dp))
    Text(valueLabel, color = visuals.accent, fontSize = 13.sp)
    if (hint != null) Text(hint, color = visuals.muted, fontSize = 12.sp)
    ThemedSlider(
        modifier = Modifier.semantics { contentDescription = title },
        value = value.toFloat(),
        onValueChange = { onChange(if (steps == 0) it.toInt() else it.roundToInt()) },
        valueRange = range,
        steps = steps,
    )
}

private fun presetBlurb(preset: Preset): String = when (preset) {
    Preset.AUTHOR -> "Набор по умолчанию: современный поворот и очки, повтор реже, пять следующих фигур, можно подвинуть после приземления."
    Preset.GUIDELINE -> "Современные правила: поворот у стены, запас, призрак и пауза после приземления."
    Preset.GAME_BOY -> "Как на Game Boy: без выталкивания из стены, одна следующая фигура, фиксация сразу."
    Preset.NES -> "Как на NES: четыре поворота, повтор выпадает реже, скорость старой приставки."
    Preset.CUSTOM -> ""
}
