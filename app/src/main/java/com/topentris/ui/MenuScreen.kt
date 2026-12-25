package com.topentris.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.topentris.R
import com.topentris.audio.Soundtrack
import com.topentris.game.GameMode

@Composable
fun MenuScreen(
    soundtrack: Soundtrack,
    onNewGame: () -> Unit,
    onContinue: (() -> Unit)?,
    onSettings: () -> Unit,
    onLibrary: () -> Unit,
) {
    val visuals = LocalVisuals.current
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (visuals.lcd) 0.dp else if (visuals.digital) 18.dp else 24.dp,
                vertical = if (visuals.lcd || visuals.digital) 12.dp else 28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        if (visuals.lcd) {
            LcdPanorama("TOPENTRIS", "Классика с настраиваемыми правилами", large = true)
        } else if (visuals.simple) {
            Text(
                text = "ТОПЕНТРИС",
                color = visuals.text,
                fontSize = 40.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp,
            )
            Spacer(Modifier.height(8.dp))
            Text("Классика с настраиваемыми правилами", color = visuals.muted, fontSize = 16.sp)
        } else {
            MenuMarquee(visuals)
        }
        Spacer(Modifier.height(if (visuals.lcd || visuals.digital) 16.dp else 36.dp))
        Column(Modifier.padding(horizontal = if (visuals.lcd) 24.dp else 0.dp)) {
            if (onContinue != null) {
                Plate(label = "Продолжить", centered = visuals.digital, accent = true, onClick = onContinue)
                Spacer(Modifier.height(12.dp))
            }
            Plate(label = "Новая игра", centered = visuals.digital, accent = onContinue == null, onClick = onNewGame)
            Spacer(Modifier.height(12.dp))
            Plate(label = "Музыкальная библиотека", centered = visuals.digital, onClick = onLibrary)
            Spacer(Modifier.height(10.dp))
            Plate(label = "Настройки", centered = visuals.digital, onClick = onSettings)
            Spacer(Modifier.height(24.dp))
            MusicPlayer(soundtrack)
        }
    }
}

@Composable
fun ModeSelectionScreen(
    onPlay: (GameMode) -> Unit,
    onTraining: () -> Unit,
    onRules: (GameMode) -> Unit,
    onRecords: (GameMode) -> Unit,
    onBack: () -> Unit,
) {
    val visuals = LocalVisuals.current
    var showingSurvivalInfo by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = if (visuals.lcd) 12.dp else 28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        ScreenTitle("Выбор режима")
        val iconWidth = if (visuals.digital || visuals.lcd) 48.dp else 60.dp
        Spacer(Modifier.height(20.dp))
        GameMode.entries.forEach { mode ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconPlate(R.drawable.ic_records, "Рекорды · ${mode.title}", Modifier.width(iconWidth)) {
                    onRecords(mode)
                }
                Plate(
                    label = mode.title,
                    modifier = Modifier.weight(1f),
                    accent = true,
                    centered = true,
                    onClick = { onPlay(mode) },
                )
                if (mode == GameMode.SURVIVAL) {
                    IconPlate(R.drawable.ic_info, "О режиме «${mode.title}»", Modifier.width(iconWidth)) {
                        showingSurvivalInfo = true
                    }
                } else {
                    IconPlate(R.drawable.ic_rules, "Настройки · ${mode.title}", Modifier.width(iconWidth)) {
                        onRules(mode)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Plate(label = "Тренировка", accent = true, centered = true, onClick = onTraining)
        Spacer(Modifier.height(12.dp))
        Plate(label = "Назад", onClick = onBack)
    }
    if (showingSurvivalInfo) {
        SurvivalInfoDialog(onDismiss = { showingSurvivalInfo = false })
    }
}

internal val GameMode.title: String
    get() = when (this) {
        GameMode.FREE -> "Классический"
        GameMode.BLITZ -> "Блиц"
        GameMode.ZEN -> "Дзен"
        GameMode.SURVIVAL -> "Выживание"
    }

@Composable
private fun MenuMarquee(visuals: Visuals) {
    if (visuals.digital) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(56.dp, 38.dp)) {
                val unit = size.width / 3
                for (i in 0..3) {
                    val pos = Offset((i % 2 + 1 - i / 2) * unit, i / 2 * unit)
                    val center = pos + Offset(unit / 2, unit / 2)
                    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .65f), Color.Transparent),
                        center, unit), unit, center)
                    drawRoundRect(Color.White, pos, Size(unit * .92f, unit * .92f), CornerRadius(unit * .18f))
                }
            }
            Spacer(Modifier.height(10.dp))
            BoxWithConstraints {
                val limit = with(LocalDensity.current) { (maxWidth / 7.45f).toSp() }
                Text("TOPENTRIS", color = visuals.text, fontFamily = visuals.logoFont,
                    fontSize = minOf(40f, limit.value).sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    style = TextStyle(shadow = Shadow(Color.White.copy(alpha = .55f), blurRadius = 22f)))
            }
        }
        return
    }
    val frame = Modifier.padding(vertical = 12.dp)
    Column(Modifier.fillMaxWidth().then(frame), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GameWordmark(visuals, Modifier.fillMaxWidth(), large = true)
        Text("Классика с настраиваемыми правилами", color = visuals.muted,
            fontFamily = visuals.displayFont, fontSize = 14.sp)
    }
}

@Composable
internal fun GameWordmark(visuals: Visuals, modifier: Modifier, large: Boolean = false) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            val logoSize = if (large) 33.sp else 20.sp
            if (visuals.digital) {
                BoxWithConstraints(Modifier.weight(1f).padding(end = 8.dp)) {
                    // TOPENTRIS in Unbounded Bold spans just over seven em.
                    val limit = with(LocalDensity.current) { (maxWidth / 7.4f).toSp() }
                    Text("TOPENTRIS", color = visuals.text, fontFamily = visuals.logoFont,
                        fontSize = minOf(logoSize.value, limit.value).sp, fontWeight = FontWeight.Bold,
                        letterSpacing = 0.sp, maxLines = 1)
                }
            } else {
                Text("TOPENTRIS", color = visuals.text, fontFamily = visuals.logoFont,
                    fontSize = logoSize, fontWeight = FontWeight.Bold)
            }
            if (large) {
                Canvas(Modifier.size(width = 28.dp, height = 17.dp)) {
                    val unit = size.height / 2
                    val tile = Size(unit * 0.84f, unit * 0.84f)
                    drawRect(visuals.accent, Offset(unit, 0f), tile)
                    drawRect(visuals.accent, Offset(unit * 2, 0f), tile)
                    drawRect(visuals.accent, Offset(0f, unit), tile)
                    drawRect(visuals.accent, Offset(unit, unit), tile)
                }
            }
        }
        if (!visuals.lcd) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Box(Modifier.fillMaxWidth(0.25f).height(1.dp).background(visuals.accent))
                Box(Modifier.width(62.dp).height(1.dp).background(visuals.drop))
            }
        }
    }
}
