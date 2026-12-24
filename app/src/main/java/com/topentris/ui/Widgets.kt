package com.topentris.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.topentris.game.Preset

fun Modifier.tap(onTap: () -> Unit): Modifier = pointerInput(onTap) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        val release = waitForUpOrCancellation()
        if (release != null) onTap()
    }
}

@Composable
fun Plate(
    label: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    centered: Boolean = false,
    onClick: () -> Unit,
) {
    val visuals = LocalVisuals.current
    PlateSurface(
        modifier = modifier,
        accent = accent,
        alignment = if (centered) Alignment.Center else Alignment.CenterStart,
        onClick = onClick,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            val color = if (accent) visuals.onAccent else visuals.text
            if (visuals.lcd && !centered) menuGlyph(label)?.let { PixelIcon(it, color) }
            Text(label, color = color, fontSize = if (visuals.lcd) 17.sp else 18.sp,
                fontWeight = if (visuals.digital) FontWeight.Bold else FontWeight.Medium)
        }
    }
}

@Composable
internal fun IconPlate(icon: Int, label: String, modifier: Modifier, onClick: () -> Unit) {
    PlateSurface(modifier = modifier, accent = false, alignment = Alignment.Center, onClick = onClick) {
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
            tint = LocalVisuals.current.text,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun PlateSurface(
    modifier: Modifier,
    accent: Boolean,
    alignment: Alignment,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val visuals = LocalVisuals.current
    val shape = RoundedCornerShape(visuals.plateRadius)
    val interaction = remember { MutableInteractionSource() }
    val pressed = visuals.lcd && interaction.collectIsPressedAsState().value
    Box(
        modifier
            .fillMaxWidth()
            .then(if (visuals.lcd) Modifier.background(visuals.keyBase).padding(bottom = 3.dp).offset(y = if (pressed) 3.dp else 0.dp) else Modifier)
            .clip(shape)
            .background(if (accent) visuals.accent else if (visuals.lcd) visuals.key else visuals.panel)
            .then(if (!visuals.simple && !accent) Modifier.border(1.dp, visuals.edge, shape) else Modifier)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(vertical = if (visuals.lcd) 14.dp else 16.dp, horizontal = if (visuals.lcd) 9.dp else 18.dp),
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
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (visuals.lcd) Modifier.background(visuals.key).border(1.dp, visuals.edge) else Modifier)
                .then(if (visuals.lcd) Modifier.clickable(onClick = onToggle) else Modifier.tap(onToggle))
                .padding(horizontal = if (visuals.lcd) 12.dp else 0.dp)
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                color = visuals.accent,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Text(text = if (expanded) "–" else "+", color = visuals.text, fontSize = 20.sp)
        }
        if (expanded) content()
    }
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
