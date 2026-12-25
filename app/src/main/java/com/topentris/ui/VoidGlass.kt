package com.topentris.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun Modifier.voidGlass(
    accent: Boolean = false,
    pressed: Boolean = false,
    panel: Boolean = false,
    radius: Dp = if (panel) 18.dp else 15.dp,
    disabled: Boolean = false,
): Modifier {
    val world = LocalWorld.current ?: return this
    val key = remember { Any() }
    val px = with(LocalDensity.current) { radius.toPx() }
    val pressure = animateFloatAsState(if (pressed) 1f else 0f, tween(if (pressed) 65 else 165), label = "glass")
    DisposableEffect(world, key) { onDispose { world.updatePanel(key, null) } }
    return onGloballyPositioned {
        val bounds = it.boundsInRoot()
        world.updatePanel(key, if (bounds.isEmpty) null else GlassBounds(bounds, px))
    }.clip(RoundedCornerShape(radius)).drawWithCache {
        val w = size.width
        val h = size.height
        val white = Color.White
        val fill = when {
            disabled -> listOf(Color(0xE01A1A1A), Color(0xE0080808))
            panel -> listOf(Color(0xCA343434), Color(0xC9090909), Color(0xBE202020))
            accent -> listOf(Color(0xE6818181), Color(0xCA363636), Color(0xBD171717), Color(0xC53B3B3B))
            else -> listOf(Color(0xCD464646), Color(0xB8101010), Color(0xBB090909), Color(0xC42D2D2D))
        }
        val face = Brush.verticalGradient(fill)
        val edge = Brush.linearGradient(listOf(white, Color(0x55FFFFFF), Color(0x33FFFFFF), white),
            Offset.Zero, Offset(w, h))
        val stroke = Stroke(1.dp.toPx())
        val inset = stroke.width / 2
        val top = Offset(inset, inset)
        val area = Size((w - stroke.width).coerceAtLeast(0f), (h - stroke.width).coerceAtLeast(0f))
        val corners = CornerRadius((px - inset).coerceAtLeast(0f))
        val light = Brush.verticalGradient(listOf(white, Color.Transparent), endY = 6.dp.toPx())
        onDrawBehind {
            drawRect(face)
            val press = pressure.value
            val beat = if (disabled) 0f else world.beat * if (panel) .15f else .32f
            drawRoundRect(edge, top, area, corners, alpha = when {
                disabled -> .25f
                accent -> .98f
                else -> .72f
            }, style = stroke)
            if (!disabled) {
                drawRect(light, alpha = (if (accent) .34f else .16f) + beat)
                if (beat > 0f) drawRoundRect(white, top, area, corners, alpha = beat, style = stroke)
            }
            if (press > 0f) {
                val shine = Brush.radialGradient(listOf(white.copy(.45f), Color.Transparent),
                    Offset(w * .46f, h * (press * .65f - .42f)), maxOf(w * .45f, h * .8f))
                drawRect(shine, alpha = press)
                drawRoundRect(white, top, area, corners, alpha = press * .65f, style = stroke)
            }
        }
    }
}

@Composable
internal fun VoidCapsule(label: String, checked: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) {
    val progress = animateFloatAsState(if (checked) 1f else 0f, tween(180), label = "switch")
    Box(Modifier.size(54.dp, 48.dp)
        .semantics { contentDescription = label }
        .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = change),
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(50.dp, 27.dp)) {
            val t = progress.value
            val ink = if (enabled) 1f else .4f
            val radius = CornerRadius(size.height / 2)
            val gradient = Brush.linearGradient(listOf(
                lerp(Color(0xFF080808), Color(0xFFACACAC), t),
                lerp(Color(0xFF202020), Color(0xFF333333), t),
                lerp(Color(0xFF292929), Color(0xFF777777), t)))
            drawRoundRect(gradient, cornerRadius = radius, alpha = ink)
            drawRoundRect(Color.White, cornerRadius = radius, alpha = (.4f + .5f * t) * ink,
                style = Stroke(1.dp.toPx()))
            val knob = Offset(center.y + (size.width - size.height) * t, center.y)
            val r = 10.5.dp.toPx()
            drawCircle(Color.Black, r + 1.dp.toPx(), knob, alpha = .5f * ink)
            drawCircle(Brush.verticalGradient(listOf(
                lerp(Color.LightGray, Color.White, t), lerp(Color.Gray, Color(0xFFE0E0E0), t))),
                r, knob, alpha = ink)
        }
    }
}
