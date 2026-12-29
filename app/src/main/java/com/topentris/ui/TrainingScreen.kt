package com.topentris.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.topentris.game.TrainingStage
import com.topentris.game.TrainingKind

@Composable
internal fun TrainingScreen(onStart: (TrainingStage) -> Unit, onBack: () -> Unit) {
    val visuals = LocalVisuals.current
    var kind by rememberSaveable { mutableStateOf<TrainingKind?>(null) }
    var roundText by rememberSaveable { mutableStateOf("1") }
    val selected = kind
    BackHandler(selected != null) { kind = null }

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        ScreenTitle(selected?.title ?: "Тренировка")
        if (selected == null) {
            Text("Выбери упражнение", color = visuals.muted)
            for (option in TrainingKind.entries) {
                val select = {
                    roundText = "1"
                    kind = option
                }
                if (visuals.simple) {
                    val rows = if (option == TrainingKind.T_SPIN) tSpinRows else wellRows
                    PlateSurface(Modifier, accent = false, alignment = Alignment.Center, onClick = select) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(option.title, color = visuals.text, fontWeight = FontWeight.Bold)
                            pieceTiles(visuals)?.let { atlas ->
                                Column(Modifier.monolithPanel().padding(8.dp)) { MonolithRows(rows, atlas) }
                            }
                        }
                    }
                } else {
                    Plate(option.title, accent = true, onClick = select)
                }
            }
        } else {
            Text(
                when (selected) {
                    TrainingKind.T_SPIN -> "Single, Double и Triple перемешиваются в каждом круге."
                    TrainingKind.I_WELL -> "Дострой колодец и очисти четыре линии фигурой I. Все фигуры видны заранее."
                },
                color = visuals.muted,
            )
            val round = roundText.toBigIntegerOrNull()?.takeIf { it.signum() > 0 }
            OutlinedTextField(
                value = roundText,
                onValueChange = { roundText = it.filter { digit -> digit in '0'..'9' }.take(24) },
                label = { Text("Номер круга") },
                isError = round == null && roundText.isNotEmpty(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (round == null) {
                Text("Введи номер круга от 1", color = visuals.muted)
            } else {
                for (task in 1..TrainingStage.TASKS_PER_ROUND) {
                    Plate("Задание $task", accent = task == 1) {
                        onStart(TrainingStage(selected, round, task))
                    }
                }
            }
        }
        BackPlate { if (selected == null) onBack() else kind = null }
    }
}
