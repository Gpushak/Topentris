package com.topentris.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import com.topentris.R
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.topentris.game.Preset
import com.topentris.game.Piece

@Composable
fun Plate(
    label: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    centered: Boolean = false,
    emblem: Piece? = null,
    icon: Int? = null,
    score: Int? = null,
    onClick: () -> Unit,
) {
    val visuals = LocalVisuals.current
    PlateSurface(
        modifier = modifier,
        accent = accent,
        alignment = if (centered && !(visuals.simple && emblem != null)) Alignment.Center else Alignment.CenterStart,
        onClick = onClick,
    ) {
        if (visuals.simple) {
            MonolithLabel(label, accent, emblem, icon, score)
            return@PlateSurface
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            val color = if (accent && !visuals.digital) visuals.onAccent else visuals.text
            if (visuals.lcd && !centered) menuGlyph(label)?.let { PixelIcon(it, color) }
            Text(label, color = color, fontSize = 17.sp,
                fontWeight = if (visuals.digital) FontWeight.Bold else FontWeight.Medium)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonolithLabel(label: String, accent: Boolean, emblem: Piece?, icon: Int?, score: Int?) {
    val v = LocalVisuals.current
    val color = if (accent) v.onAccent else v.text
    val primary = accent && icon != null
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val narrow = screenWidth < 360.dp
    val fontScale = LocalDensity.current.fontScale
    Row(
        modifier = if (icon != null) Modifier.fillMaxWidth().padding(horizontal = if (narrow) 4.dp else 8.dp) else Modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    ) {
        if (emblem != null && screenWidth >= 180.dp + 126.dp * fontScale) {
            MiniPiece(emblem, false, pieceTiles(v), Modifier.size(30.dp, 26.dp))
        }
        if (icon != null) {
            val tint = when (icon) {
                R.drawable.ic_mono_music -> Color(0xFF72E6FF)
                R.drawable.ic_rules -> Color(0xFFC1ACFF)
                R.drawable.ic_mono_add -> Color(0xFF78E7B5)
                else -> color
            }
            Icon(painterResource(icon), null, Modifier.size(if (primary) 30.dp else 22.dp), tint = tint)
        }
        val fontSize = when {
            primary -> if (narrow) 19.sp else 21.sp
            emblem != null || narrow -> 16.sp
            else -> 17.sp
        }
        if (score != null) {
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label, color = color, fontSize = fontSize, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(end = 8.dp).align(Alignment.CenterVertically))
                Text("Счёт ${formatScore(score)}", color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.CenterVertically))
            }
        } else {
            Text(label, color = color, fontSize = fontSize, lineHeight = 22.sp, fontWeight = FontWeight.Bold,
                modifier = if (icon != null && !primary) Modifier.weight(1f) else Modifier)
        }
        if (icon != null && !primary && !narrow) {
            Canvas(Modifier.size(14.dp)) {
                val tip = Offset(size.width * .7f, center.y)
                for (y in listOf(.15f, .85f)) {
                    drawLine(v.muted, Offset(size.width * .35f, size.height * y), tip, 2.dp.toPx(), StrokeCap.Round)
                }
            }
        }
    }
}

@Composable
internal fun BackPlate(onClick: () -> Unit) {
    val visuals = LocalVisuals.current
    if (!visuals.simple) {
        Plate("Назад", onClick = onClick)
        return
    }
    PlateSurface(Modifier, accent = false, alignment = Alignment.Center, onClick = onClick, subtle = true) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Canvas(Modifier.size(16.dp)) {
                val tip = Offset(2.dp.toPx(), center.y)
                drawLine(visuals.muted, tip, Offset(size.width, center.y), 2.dp.toPx(), StrokeCap.Round)
                for (y in listOf(.15f, .85f)) {
                    drawLine(visuals.muted, tip, Offset(center.x, size.height * y), 2.dp.toPx(), StrokeCap.Round)
                }
            }
            Text("Назад", color = visuals.muted, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

@Composable
internal fun IconPlate(icon: Int, label: String, modifier: Modifier, onClick: () -> Unit) {
    val visuals = LocalVisuals.current
    PlateSurface(modifier = modifier, accent = false, alignment = Alignment.Center, onClick = onClick, subtle = true) {
        if (LocalVisuals.current.lcd) {
            val glyph = when (icon) {
                R.drawable.ic_records -> Glyph.CUP
                R.drawable.ic_rules -> Glyph.GEAR
                else -> Glyph.INFO
            }
            PixelIcon(glyph, LocalVisuals.current.text, Modifier.semantics { contentDescription = label })
        } else Icon(
            painter = painterResource(icon),
            contentDescription = label,
            tint = when {
                !visuals.simple -> visuals.text
                icon == R.drawable.ic_records -> visuals.accent
                else -> visuals.muted
            },
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
internal fun PlateSurface(
    modifier: Modifier,
    accent: Boolean,
    alignment: Alignment,
    onClick: () -> Unit,
    subtle: Boolean = false,
    content: @Composable () -> Unit,
) {
    val visuals = LocalVisuals.current
    val shape = RoundedCornerShape(visuals.plateRadius)
    val interaction = remember { MutableInteractionSource() }
    val pressed = interaction.collectIsPressedAsState().value
    Box(
        modifier
            .fillMaxWidth()
            .then(if (visuals.lcd) Modifier.background(visuals.keyBase).padding(bottom = 3.dp).offset(y = if (pressed) 3.dp else 0.dp) else Modifier)
            .then(if (visuals.simple && subtle) Modifier
                .background(if (pressed) visuals.keyPressed else visuals.panel, shape)
                .border(1.dp, visuals.edge, shape).heightIn(min = 54.dp)
            else if (visuals.simple) Modifier.monolithKey(
                if (accent) visuals.accent else visuals.key, if (pressed) 3f else 0f, gold = accent,
            ).heightIn(min = 54.dp)
            else if (visuals.digital) Modifier.voidGlass(accent, pressed) else Modifier
                .clip(shape)
                .background(if (accent) visuals.accent else visuals.key)
                .then(if (!accent) Modifier.border(1.dp, visuals.edge, shape) else Modifier))
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .then(if (visuals.simple && !subtle) Modifier.offset(y = if (pressed) 1.dp else (-2).dp) else Modifier)
            .padding(
                vertical = if (visuals.lcd) 14.dp else 12.dp,
                horizontal = if (visuals.simple) 8.dp else if (visuals.digital) 12.dp else 9.dp,
            ),
        contentAlignment = alignment,
    ) {
        content()
    }
}

@Composable
fun Section(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val visuals = LocalVisuals.current
    Column(Modifier.fillMaxWidth().voidGlass(panel = true)) {
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (visuals.simple) Modifier.monolithKey(visuals.key).heightIn(min = 50.dp)
                    else if (visuals.lcd) Modifier.background(visuals.key).border(1.dp, visuals.edge) else Modifier)
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                color = if (visuals.simple && !expanded) visuals.text else visuals.accent,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = if (visuals.simple) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Text(text = if (expanded) "–" else "+", color = visuals.text, fontSize = 20.sp)
        }
        if (expanded) {
            if (visuals.simple) Column(Modifier.padding(top = 6.dp).monolithPanel().padding(10.dp)) { content() }
            else if (visuals.digital) Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) { content() }
            else content()
        }
    }
}

@Composable
internal fun ScreenTitle(title: String) {
    val visuals = LocalVisuals.current
    Text(title, color = visuals.text, fontSize = if (visuals.simple || visuals.digital) 22.sp else 28.sp,
        fontFamily = if (visuals.digital || visuals.simple) visuals.logoFont else null, fontWeight = FontWeight.Bold)
}

internal const val PrikolModeTitle = "Режим Прикола"

fun presetTitle(preset: Preset): String = when (preset) {
    Preset.AUTHOR -> "Авторский"
    Preset.GUIDELINE -> "Guideline"
    Preset.GAME_BOY -> "Game Boy"
    Preset.NES -> "NES"
    Preset.CUSTOM -> "Свои"
}

fun formatScore(value: Int): String {
    val digits = value.toString()
    return digits.reversed().chunked(3).joinToString(" ").reversed()
}
