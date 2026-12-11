package com.example.ziya

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** A single rounded, 24-unit pictogram family. Null descriptions are decorative. */
enum class ZiyaGlyph {
    Island, Ear, Cards, Flower, Leaf, Lock, Chest, Puzzle, Book, Pencil,
    Play, Pause, Replay, Speaker, Muted, Check, ArrowBack, ArrowForward, Settings, Close, Help, Star
}

@Composable
fun ZiyaIcon(
    icon: ZiyaGlyph,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current
) {
    Canvas(modifier.size(24.dp).semantics {
        if (contentDescription != null) this.contentDescription = contentDescription
    }) {
        val stroke = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
            fun path(block: Path.() -> Unit) = drawPath(Path().apply(block), tint, style = stroke)
            fun line(x: Float, y: Float, x2: Float, y2: Float) =
                drawLine(tint, Offset(x, y), Offset(x2, y2), 1.8f, StrokeCap.Round)
            fun circle(x: Float, y: Float, r: Float) = drawCircle(tint, r, Offset(x, y), style = stroke)
            fun box(x: Float, y: Float, w: Float, h: Float) = drawRoundRect(
                tint, Offset(x, y), Size(w, h), CornerRadius(2f), style = stroke)
            when (icon) {
                ZiyaGlyph.Leaf -> {
                    path { moveTo(4f, 19f); cubicTo(1f, 7f, 11f, 3f, 21f, 3f); cubicTo(21f, 16f, 14f, 22f, 4f, 19f); close() }
                    path { moveTo(3f, 22f); lineTo(15f, 10f); moveTo(9f, 16f); lineTo(9f, 11f) }
                }
                ZiyaGlyph.Flower -> {
                    for (p in listOf(Offset(12f, 5f), Offset(18f, 9f), Offset(16f, 15f), Offset(8f, 15f), Offset(6f, 9f))) circle(p.x, p.y, 3.5f)
                    circle(12f, 10f, 2.5f); line(12f, 18f, 12f, 22f); line(12f, 21f, 17f, 18f)
                }
                ZiyaGlyph.Lock -> {
                    box(5f, 10f, 14f, 11f)
                    path { moveTo(8f, 10f); lineTo(8f, 7f); cubicTo(8f, 1f, 16f, 1f, 16f, 7f); lineTo(16f, 10f) }
                    line(12f, 15f, 12f, 17f)
                }
                ZiyaGlyph.Chest -> {
                    box(3f, 6f, 18f, 15f); line(3f, 12f, 21f, 12f); box(10f, 10f, 4f, 5f)
                    line(7f, 6f, 7f, 20f); line(17f, 6f, 17f, 20f)
                }
                ZiyaGlyph.Ear -> path {
                    moveTo(7f, 9f); cubicTo(7f, 0f, 21f, 1f, 20f, 10f)
                    cubicTo(20f, 14f, 15f, 15f, 14f, 19f); cubicTo(12f, 24f, 6f, 21f, 7f, 17f)
                    moveTo(11f, 10f); cubicTo(10f, 5f, 17f, 5f, 16f, 10f); lineTo(13f, 13f)
                }
                ZiyaGlyph.Puzzle -> path {
                    moveTo(4f, 4f); lineTo(10f, 4f); cubicTo(8f, -1f, 17f, -1f, 15f, 4f)
                    lineTo(20f, 4f); lineTo(20f, 10f); cubicTo(15f, 8f, 15f, 17f, 20f, 15f)
                    lineTo(20f, 21f); lineTo(4f, 21f); lineTo(4f, 15f)
                    cubicTo(9f, 17f, 9f, 8f, 4f, 10f); close()
                }
                ZiyaGlyph.Cards -> { box(3f, 3f, 14f, 16f); box(7f, 7f, 14f, 16f); line(11f, 12f, 17f, 12f); line(11f, 16f, 15f, 16f) }
                ZiyaGlyph.Book -> {
                    path { moveTo(12f, 6f); quadraticTo(7f, 2f, 2f, 5f); lineTo(2f, 20f); quadraticTo(7f, 17f, 12f, 21f); quadraticTo(17f, 17f, 22f, 20f); lineTo(22f, 5f); quadraticTo(17f, 2f, 12f, 6f); lineTo(12f, 21f) }
                }
                ZiyaGlyph.Island -> {
                    path { moveTo(2f, 18f); quadraticTo(12f, 10f, 22f, 18f); quadraticTo(12f, 25f, 2f, 18f); close(); moveTo(12f, 15f); quadraticTo(15f, 8f, 11f, 4f); moveTo(11f, 4f); quadraticTo(6f, 1f, 4f, 7f); quadraticTo(9f, 5f, 11f, 4f); quadraticTo(17f, 0f, 20f, 6f) }
                }
                ZiyaGlyph.Pencil -> path { moveTo(4f, 16f); lineTo(16f, 4f); lineTo(20f, 8f); lineTo(8f, 20f); lineTo(3f, 21f); close(); moveTo(13f, 7f); lineTo(17f, 11f) }
                ZiyaGlyph.Play -> path { moveTo(7f, 3f); lineTo(21f, 12f); lineTo(7f, 21f); close() }
                ZiyaGlyph.Pause -> { box(5f, 4f, 4f, 16f); box(15f, 4f, 4f, 16f) }
                ZiyaGlyph.Replay -> {
                    path { moveTo(5f, 8f); cubicTo(11f, -2f, 25f, 8f, 18f, 18f); cubicTo(14f, 24f, 4f, 21f, 3f, 15f); moveTo(5f, 3f); lineTo(5f, 9f); lineTo(11f, 9f) }
                }
                ZiyaGlyph.Speaker, ZiyaGlyph.Muted -> {
                    path { moveTo(3f, 9f); lineTo(7f, 9f); lineTo(12f, 4f); lineTo(12f, 20f); lineTo(7f, 15f); lineTo(3f, 15f); close() }
                    if (icon == ZiyaGlyph.Muted) { line(17f, 8f, 22f, 16f); line(22f, 8f, 17f, 16f) }
                    else path { moveTo(16f, 8f); quadraticTo(20f, 12f, 16f, 16f); moveTo(19f, 4f); quadraticTo(27f, 12f, 19f, 20f) }
                }
                ZiyaGlyph.Star -> path {
                    moveTo(12f, 2f); lineTo(15f, 8f); lineTo(22f, 9f); lineTo(17f, 14f)
                    lineTo(18f, 21f); lineTo(12f, 18f); lineTo(6f, 21f); lineTo(7f, 14f)
                    lineTo(2f, 9f); lineTo(9f, 8f); close()
                }
                ZiyaGlyph.Check -> path { moveTo(4f, 12f); lineTo(9f, 18f); lineTo(21f, 5f) }
                ZiyaGlyph.ArrowBack, ZiyaGlyph.ArrowForward -> {
                    val back = icon == ZiyaGlyph.ArrowBack
                    val tip = if (back) 4f else 20f
                    val tail = if (back) 20f else 4f
                    val bend = if (back) 11f else 13f
                    line(tail, 12f, tip, 12f); path { moveTo(bend, 5f); lineTo(tip, 12f); lineTo(bend, 19f) }
                }
                ZiyaGlyph.Close -> { line(5f, 5f, 19f, 19f); line(19f, 5f, 5f, 19f) }
                ZiyaGlyph.Settings -> {
                    circle(12f, 12f, 7f); circle(12f, 12f, 2.5f)
                    for (i in 0..7) {
                        val a = i * Math.PI / 4
                        line(12f + (7 * kotlin.math.cos(a)).toFloat(), 12f + (7 * kotlin.math.sin(a)).toFloat(), 12f + (10 * kotlin.math.cos(a)).toFloat(), 12f + (10 * kotlin.math.sin(a)).toFloat())
                    }
                }
                ZiyaGlyph.Help -> {
                    circle(12f, 12f, 10f)
                    path { moveTo(9f, 8f); cubicTo(9f, 4f, 17f, 5f, 15f, 10f); lineTo(12f, 13f); lineTo(12f, 14f) }
                    drawCircle(tint, 1f, Offset(12f, 18f))
                }
            }
        }
    }
}
