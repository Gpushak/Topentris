package com.topentris.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import com.topentris.game.COLS
import com.topentris.game.Piece
import com.topentris.game.ROWS
import kotlin.math.roundToInt

internal class FieldPreview(initial: Int) {
    val interactions = MutableInteractionSource()
    var percent by mutableIntStateOf(initial)
    var pageOrigin by mutableStateOf(Offset.Zero)
    var slider by mutableStateOf(Rect.Zero)
}

@Composable
internal fun FieldTransparencySlider(preview: FieldPreview, save: (Int) -> Unit) {
    val visuals = LocalVisuals.current
    val title = "Прозрачность фона стакана"
    val label = "${preview.percent}%"
    Text(title, Modifier.padding(top = 14.dp), color = visuals.text, fontSize = 15.sp)
    Text(label, color = visuals.accent, fontSize = 13.sp)
    Text("Двигайте ползунок, чтобы увидеть стакан.", color = visuals.muted, fontSize = 12.sp)
    ThemedSlider(
        value = preview.percent.toFloat(),
        valueRange = 0f..100f,
        steps = 99,
        interactionSource = preview.interactions,
        modifier = Modifier.semantics { contentDescription = title; stateDescription = label }
            .onGloballyPositioned { preview.slider = Rect(it.positionInRoot(), it.size.toSize()) },
        onValueChange = { preview.percent = it.roundToInt() },
        onValueChangeFinished = { save(preview.percent) },
    )
}

// Replace only the drawing. The real slider keeps the gesture and the page keeps its scroll position.
@Composable
internal fun Modifier.previewField(preview: FieldPreview): Modifier {
    val world = LocalWorld.current ?: return this
    val visuals = LocalVisuals.current
    val dragging by preview.interactions.collectIsDraggedAsState()
    val measurer = rememberTextMeasurer()
    val cache = remember { VoidFieldCache() }
    DisposableEffect(world, dragging) {
        world.previewingField = dragging
        onDispose { world.previewingField = false }
    }
    return onGloballyPositioned { preview.pageOrigin = it.positionInRoot() }.drawWithContent {
        if (!dragging || preview.slider.isEmpty) {
            drawContent()
            return@drawWithContent
        }
        val slider = preview.slider.translate(-preview.pageOrigin)
        val percent = preview.percent
        val above = slider.center.y >= center.y
        val gap = 12.dp.toPx()
        val label = measurer.measure("$percent%", TextStyle(color = Color.White, fontSize = 18.sp))
        val top = if (above) gap else slider.bottom + gap
        val bottom = if (above) slider.top - gap else size.height - gap
        val textY = if (above) bottom - label.size.height else top
        drawText(label, topLeft = Offset(center.x - label.size.width / 2f, textY))
        val height = bottom - top - label.size.height - gap
        if (height > ROWS) {
            val areaTop = if (above) top else textY + label.size.height + gap
            val m = fieldMetrics(size.width, height, false).let { it.copy(top = it.top + areaTop) }
            drawBoardBackground(m, visuals, percent)
            voidEdge(Offset(m.left, m.top), Size(m.cell * COLS, m.cell * ROWS), world.frame, cache)
            val color = visuals.piece(Piece.T)
            for (x in 3..5) voidTile(m.left + x*m.cell, m.top + 4*m.cell, m.cell, color, false)
            voidTile(m.left + 4*m.cell, m.top + 3*m.cell, m.cell, color, false)
        }
        inset(slider.left, slider.top, size.width - slider.right, size.height - slider.bottom) {
            digitalTrack(visuals, percent / 100f)
        }
    }
}
