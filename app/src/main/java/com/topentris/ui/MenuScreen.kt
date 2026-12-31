package com.topentris.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.topentris.game.Piece

@Composable
fun MenuScreen(
    soundtrack: Soundtrack,
    onNewGame: () -> Unit,
    onContinue: (() -> Unit)?,
    onSettings: () -> Unit,
    onLibrary: () -> Unit,
    onUnlockPrikol: (() -> Unit)?,
    savedScore: Int? = null,
) {
    val visuals = LocalVisuals.current
    val height = LocalConfiguration.current.screenHeightDp
    val shortMenu = visuals.digital && height < 600 && onContinue != null
    val compact = (visuals.simple && height < 700) || shortMenu
    val spacing = if (compact) 8.dp else 12.dp
    val side = when {
        visuals.lcd -> 0.dp
        compact -> 14.dp
        else -> 18.dp
    }
    val top = if (compact) 6.dp else 12.dp
    val bannerGap = when {
        shortMenu -> 8.dp
        compact -> 14.dp
        visuals.simple -> 22.dp
        else -> 16.dp
    }
    val menuWidth = if (visuals.simple) Modifier.widthIn(max = 420.dp) else Modifier
    val primary = if (visuals.simple) Modifier.heightIn(min = if (compact) 58.dp else 66.dp) else Modifier
    val secondary = if (visuals.simple && !compact) Modifier.heightIn(min = 58.dp) else Modifier
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = side, vertical = top),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = if (visuals.simple) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        var taps by remember { mutableIntStateOf(0) }
        val logo = if (onUnlockPrikol == null) menuWidth else menuWidth.clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null,
        ) {
            taps++
            if (taps == 5) onUnlockPrikol()
        }
        Box(logo) {
            when {
                visuals.lcd -> LcdPanorama("TOPENTRIS", "Классика с настраиваемыми правилами", large = true)
                visuals.simple -> MonolithBanner(visuals)
                else -> MenuMarquee(visuals, shortMenu)
            }
        }
        Spacer(Modifier.height(bannerGap))
        Column(menuWidth.padding(horizontal = if (visuals.lcd) 24.dp else 0.dp)) {
            if (onContinue != null) {
                Plate(label = "Продолжить", modifier = primary, centered = visuals.digital, accent = true, icon = R.drawable.ic_track_play,
                    score = savedScore, onClick = onContinue)
                Spacer(Modifier.height(spacing))
            }
            Plate(label = "Новая игра", centered = visuals.digital, accent = onContinue == null,
                modifier = if (onContinue == null) primary else secondary,
                icon = if (onContinue == null) R.drawable.ic_track_play else R.drawable.ic_mono_add, onClick = onNewGame)
            Spacer(Modifier.height(spacing))
            Plate(label = "Музыкальная библиотека", modifier = secondary, centered = visuals.digital, icon = R.drawable.ic_mono_music, onClick = onLibrary)
            Spacer(Modifier.height(if (visuals.simple || shortMenu) spacing else 10.dp))
            Plate(label = "Настройки", modifier = secondary, centered = visuals.digital, icon = R.drawable.ic_rules, onClick = onSettings)
            Spacer(Modifier.height(if (shortMenu) 10.dp else if (compact) 14.dp else 24.dp))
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
            .padding(horizontal = if (visuals.simple) 12.dp else 24.dp, vertical = if (visuals.lcd) 12.dp else 28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        ScreenTitle("Выбор режима")
        val iconWidth = 48.dp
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
                    accent = !visuals.simple,
                    centered = true,
                    emblem = when (mode) {
                        GameMode.FREE -> Piece.T
                        GameMode.BLITZ -> Piece.Z
                        GameMode.ZEN -> Piece.O
                        GameMode.SURVIVAL -> Piece.J
                    },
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
        Plate(label = "Тренировка", accent = !visuals.simple, centered = true, onClick = onTraining)
        Spacer(Modifier.height(12.dp))
        BackPlate(onBack)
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
private fun MenuMarquee(visuals: Visuals, compact: Boolean) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(if (compact) Modifier.size(39.dp, 26.dp) else Modifier.size(56.dp, 38.dp)) {
            val unit = size.width / 3
            for (i in 0..3) {
                val pos = Offset((i % 2 + 1 - i / 2) * unit, i / 2 * unit)
                val center = pos + Offset(unit / 2, unit / 2)
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .65f), Color.Transparent),
                    center, unit), unit, center)
                drawRoundRect(Color.White, pos, Size(unit * .92f, unit * .92f), CornerRadius(unit * .18f))
            }
        }
        Spacer(Modifier.height(if (compact) 4.dp else 10.dp))
        BoxWithConstraints {
            val limit = with(LocalDensity.current) { (maxWidth / 7.45f).toSp() }
            Text("TOPENTRIS", color = visuals.text, fontFamily = visuals.logoFont,
                fontSize = minOf(40f, limit.value).sp, fontWeight = FontWeight.Bold, maxLines = 1,
                style = TextStyle(shadow = Shadow(Color.White.copy(alpha = .55f), blurRadius = 22f)))
        }
    }
}
