package com.topentris.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.topentris.game.COLS
import com.topentris.game.Cell
import com.topentris.game.Piece
import com.topentris.game.ROWS
import kotlin.random.Random

// The first atlas row contains the standalone bevels in Piece order.
private const val TILE_PX = 42
private const val TILE_GUTTER = 1
private const val TILE_STRIDE = TILE_PX + 2 * TILE_GUTTER

internal fun monolithSource(column: Int) = IntOffset(column * TILE_STRIDE + TILE_GUTTER, TILE_GUTTER)

internal fun monolithBounds(x: Float, y: Float, cell: Float): Rect {
    // Keep subpixel insets in previews too. Two adjacent margins make a 2% gap.
    val inset = cell * .01f
    return Rect(x + inset, y + inset, x + cell - inset, y + cell - inset)
}

internal fun DrawScope.monolithTile(
    atlas: ImageBitmap, column: Int, x: Float, y: Float, cell: Float, opacity: Float,
) {
    val bounds = monolithBounds(x, y, cell)
    withTransform({
        translate(bounds.left, bounds.top)
        scale(bounds.width / TILE_PX, bounds.height / TILE_PX, pivot = Offset.Zero)
    }) {
        drawImage(atlas, monolithSource(column), IntSize(TILE_PX, TILE_PX),
            dstSize = IntSize(TILE_PX, TILE_PX), alpha = opacity)
    }
}

internal fun DrawScope.monolithGhost(x: Float, y: Float, cell: Float, color: Color) {
    val bounds = monolithBounds(x, y, cell)
    val stroke = (cell * .05f).coerceAtLeast(1f).coerceAtMost(bounds.width / 2)
    val outline = bounds.deflate(stroke / 2)
    drawRect(color.copy(alpha = .16f), bounds.topLeft, bounds.size)
    drawRect(lerp(color, Color.White, .22f), outline.topLeft, outline.size, alpha = .9f, style = Stroke(stroke))
}

internal fun Modifier.monolithBackground(menu: Boolean, background: Color) = drawWithCache {
    val glow = Brush.radialGradient(
        listOf(if (menu) Color(0xFF293F81) else Color(0xFF1A2A54), Color.Transparent),
        center = Offset(size.width / 2, size.height * .32f), radius = size.maxDimension * .66f,
    )
    val fade = Brush.verticalGradient(listOf(background, background.copy(alpha = 0f)), endY = size.height * .18f)
    val random = Random(71)
    val stars = List(if (menu) 84 else 44) {
        Offset(random.nextFloat() * size.width, random.nextFloat() * size.height)
    }
    onDrawBehind {
        drawRect(glow)
        stars.forEachIndexed { i, at ->
            drawCircle(if (menu) Color(0x557EA3F3) else Color(0x337EA3F3), (if (i % 4 == 0) 1.4.dp else .8.dp).toPx(), at)
        }
        drawRect(fade, size = Size(size.width, size.height * .18f))
    }
}

internal fun Modifier.monolithPanel() = drawWithCache {
    val radius = CornerRadius(14.dp.toPx())
    val shade = Brush.verticalGradient(listOf(Color(0xFF162345), Color(0xFF111A34)))
    val border = Stroke(1.dp.toPx())
    onDrawBehind {
        drawRoundRect(shade, cornerRadius = radius)
        drawRoundRect(Color(0xFF31436A), cornerRadius = radius, style = border)
    }
}

internal fun Modifier.monolithKey(face: Color, travel: Float = 0f, notch: Boolean = false, gold: Boolean = false) = drawWithCache {
    val radius = CornerRadius(14.dp.toPx())
    val depth = 5.dp.toPx()
    val top = Offset(0f, travel.dp.toPx())
    val cap = Size(size.width, (size.height - depth).coerceAtLeast(0f))
    val surface = if (gold) Brush.verticalGradient(listOf(Color(0xFFFFDE72), face, Color(0xFFFFB933)))
        else Brush.verticalGradient(listOf(lerp(face, Color.White, .085f), face))
    val base = if (gold) Color(0xFFC97718) else lerp(face, Color(0xFF060D24), .55f)
    val rim = Brush.verticalGradient(listOf(Color(if (gold) 0x99FFF4B1 else 0x38FFFFFF), Color(0x14FFFFFF)))
    val border = Stroke(1.dp.toPx())
    onDrawBehind {
        drawRoundRect(Color(0x66030918), Offset(0f, 2.dp.toPx()), size, radius)
        drawRoundRect(base, top, Size(size.width, size.height - top.y), radius)
        drawRoundRect(surface, top, cap, radius)
        drawRoundRect(rim, top, cap, radius, style = border)
        if (notch) {
            drawRoundRect(Color(0x6643546A), Offset(center.x - 7.dp.toPx(), cap.height + top.y - 5.dp.toPx()),
                Size(14.dp.toPx(), 2.dp.toPx()), CornerRadius(1.dp.toPx()))
        }
    }
}

internal fun Modifier.monolithWell(survival: Boolean) = drawWithCache {
    val metrics = fieldMetrics(size.width, size.height, survival)
    val board = Size(metrics.cell * COLS, metrics.cell * ROWS)
    val dark = Color(0x8001040C)
    val edge = Color(0x5501040C)
    val width = 6.dp.toPx()
    val top = Brush.verticalGradient(listOf(dark, Color.Transparent), endY = 9.dp.toPx())
    val left = Brush.horizontalGradient(listOf(edge, Color.Transparent), endX = width)
    val right = Brush.horizontalGradient(listOf(Color.Transparent, edge), startX = board.width - width, endX = board.width)
    val rim = Brush.verticalGradient(listOf(Color(0xFF4B6396), Color(0xFF283D68), Color(0xFF425989)))
    val lip = 4.dp.toPx()
    onDrawWithContent {
        drawRoundRect(rim, Offset(metrics.left - lip, metrics.top - lip), Size(board.width + lip * 2, board.height + lip * 2),
            CornerRadius(6.dp.toPx()))
        drawContent()
        translate(metrics.left, metrics.top) {
            drawRect(top, size = Size(board.width, 9.dp.toPx()))
            drawRect(left, size = Size(width, board.height))
            drawRect(right, Offset(board.width - width, 0f), Size(width, board.height))
        }
    }
}

private val starPath by lazy {
    Path().apply {
        moveTo(0f, -1f)
        lineTo(.23f, -.23f)
        lineTo(.85f, 0f)
        lineTo(.23f, .23f)
        lineTo(0f, 1f)
        lineTo(-.23f, .23f)
        lineTo(-.85f, 0f)
        lineTo(-.23f, -.23f)
        close()
    }
}

internal fun DrawScope.monolithStar(at: Offset, radius: Float, color: Color, alpha: Float = 1f) {
    translate(at.x, at.y) {
        scale(radius, pivot = Offset.Zero) { drawPath(starPath, color, alpha) }
    }
}

@Composable
internal fun MonolithBanner(visuals: Visuals) {
    val atlas = pieceTiles(visuals) ?: return
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val titleSize = with(LocalDensity.current) { (maxWidth / 8.25f).toSp() }
        val depth = maxWidth / 145
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.TopCenter) {
                for (shadow in listOf(true, false)) {
                    Text(buildAnnotatedString {
                        append("ТОПЕН")
                        withStyle(SpanStyle(color = if (shadow) Color(0xFFB86918) else visuals.accent)) { append("ТРИС") }
                    }, if (shadow) Modifier.padding(top = depth).clearAndSetSemantics {} else Modifier,
                        color = if (shadow) Color(0xFF728BC4) else visuals.text, fontFamily = visuals.logoFont,
                        fontWeight = FontWeight.Bold, fontSize = titleSize, lineHeight = titleSize, maxLines = 1,
                        letterSpacing = (-.02).em)
                }
            }
            Canvas(Modifier.fillMaxWidth().aspectRatio(19f / 8f)) {
                val unit = size.width / 19f
                val light = Offset(center.x, size.height * .76f)
                drawCircle(Brush.radialGradient(listOf(Color(0x554E8BFF), Color.Transparent), light, unit * 6), unit * 6, light)
                fun star(x: Float, y: Float, radius: Float, color: Color) {
                    monolithStar(Offset(x * unit, y * unit), radius * unit, color)
                }
                star(2.6f, 1.7f, .44f, visuals.accent)
                star(5.7f, 3.45f, .28f, Color.White)
                star(14.5f, 1.1f, .29f, Color.White)
                star(13.4f, 3.95f, .48f, visuals.accent)
                star(17.9f, 1.25f, .16f, Color(0xFF71DDFF))
                drawMonolithRows(skyline, atlas, rowOffset = 2)
                for (cell in bannerPiece) {
                    monolithGhost((8 + cell.x) * unit, (6 + cell.y) * unit, unit,
                        visuals.piece(Piece.T))
                }
                rotate(-10f, Offset(center.x, unit * 3)) {
                    for (i in -1..1) {
                        val x = center.x + unit * i
                        drawLine(Color(0x668EB3FF), Offset(x, unit * (if (i == 0) .6f else 1.2f)),
                            Offset(x, unit * 2.4f), unit * .12f, StrokeCap.Round)
                    }
                    for (cell in bannerPiece) monolithTile(atlas, Piece.T.ordinal,
                        (8 + cell.x) * unit, (2.1f + cell.y) * unit, unit, 1f)
                }
            }
        }
    }
}

@Composable
internal fun MonolithRows(rows: List<String>, atlas: ImageBitmap) {
    val columns = rows.first().length
    Canvas(Modifier.fillMaxWidth().aspectRatio(columns.toFloat() / rows.size)) {
        drawMonolithRows(rows, atlas)
    }
}

private fun DrawScope.drawMonolithRows(rows: List<String>, atlas: ImageBitmap, rowOffset: Int = 0) {
    val side = size.width / rows.first().length
    for ((y, row) in rows.withIndex()) for ((x, letter) in row.withIndex()) {
        if (letter == '.') continue
        monolithTile(atlas, "IOTSZJL".indexOf(letter), x * side, (y + rowOffset) * side, side, 1f)
    }
}

internal val tSpinRows = listOf(
    ".........T..........",
    "........TTT.........",
    ".....OO....JJJ......",
    "...LLOOS..SJIIII....",
)
internal val wellRows = listOf(
    ".........I..........",
    "....LLL..I...OO.....",
    "..ZZLJTT.I.SSOOJJJ..",
    "IIIIZJJT.I.SLLLLJJ..",
)

private val bannerPiece = listOf(Cell(0, 0), Cell(1, 0), Cell(2, 0), Cell(1, 1))
private val skyline = listOf(
    "L.................I",
    "L.................I",
    "LLSS...........OOJI",
    "JSSOO.........SOOJI",
    "JJJOOTZZ...TZZSSJJL",
    "IIIITTTZZ.TTTZZSLLL",
)
