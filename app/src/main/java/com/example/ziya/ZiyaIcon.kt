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
            fun shadedPath(block: Path.() -> Unit) {
                val shape = Path().apply(block)
                drawPath(shape, tint, alpha = 0.2f)
                drawPath(shape, tint, style = stroke)
            }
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
                    shadedPath {
                        moveTo(8.8f, 5.7f)
                        cubicTo(8.5f, 0.5f, 15.5f, 0.5f, 15.2f, 5.7f)
                        cubicTo(20f, 3.8f, 22.2f, 10.5f, 17.1f, 11.7f)
                        cubicTo(20.4f, 15.7f, 14.7f, 19.7f, 12f, 15.4f)
                        cubicTo(9.3f, 19.7f, 3.6f, 15.7f, 6.9f, 11.7f)
                        cubicTo(1.8f, 10.5f, 4f, 3.8f, 8.8f, 5.7f)
                        close()
                    }
                    drawCircle(tint, 2f, Offset(12f, 9.7f))
                    line(12f, 15.4f, 12f, 22f)
                    path { moveTo(12f, 22f); quadraticTo(16f, 22f, 18f, 19.5f) }
                }
                ZiyaGlyph.Lock -> {
                    box(5f, 10f, 14f, 11f)
                    path { moveTo(8f, 10f); lineTo(8f, 7f); cubicTo(8f, 1f, 16f, 1f, 16f, 7f); lineTo(16f, 10f) }
                    line(12f, 15f, 12f, 17f)
                }
                ZiyaGlyph.Chest -> {
                    shadedPath {
                        moveTo(2f, 11f); lineTo(2f, 10f)
                        quadraticTo(2f, 4f, 8f, 4f); lineTo(16f, 4f)
                        quadraticTo(22f, 4f, 22f, 10f); lineTo(22f, 11f)
                        lineTo(15f, 11f); lineTo(15f, 9.5f); lineTo(9f, 9.5f); lineTo(9f, 11f)
                        close()
                    }
                    path {
                        moveTo(3f, 11f); lineTo(3f, 18f); quadraticTo(3f, 20.5f, 5.5f, 20.5f)
                        lineTo(18.5f, 20.5f); quadraticTo(21f, 20.5f, 21f, 18f); lineTo(21f, 11f)
                        moveTo(9f, 11f); lineTo(9f, 14f); quadraticTo(12f, 18f, 15f, 14f); lineTo(15f, 11f)
                    }
                    drawCircle(tint, 1f, Offset(12f, 12.5f))
                }
                ZiyaGlyph.Ear -> path {
                    moveTo(7f, 9f); cubicTo(7f, 0f, 21.5f, 0f, 21.5f, 9f)
                    cubicTo(21.5f, 14f, 17.5f, 14f, 16f, 18.5f)
                    cubicTo(14.5f, 23.5f, 7.5f, 22.5f, 7.5f, 17f)
                    moveTo(11f, 9.5f); cubicTo(11f, 5f, 17.5f, 5f, 17.5f, 9.5f)
                    cubicTo(17.5f, 12f, 14f, 12.5f, 14f, 15f)
                    moveTo(2.5f, 7f); quadraticTo(0.5f, 10.5f, 3f, 14f)
                }
                ZiyaGlyph.Puzzle -> shadedPath {
                    moveTo(5f, 6f); lineTo(8f, 6f)
                    cubicTo(6f, 0f, 15f, 0f, 13f, 6f)
                    lineTo(16f, 6f); quadraticTo(18f, 6f, 18f, 8f); lineTo(18f, 11f)
                    cubicTo(24f, 9f, 24f, 18f, 18f, 16f)
                    lineTo(18f, 19f); quadraticTo(18f, 21f, 16f, 21f); lineTo(13f, 21f)
                    cubicTo(15f, 15f, 6f, 15f, 8f, 21f)
                    lineTo(5f, 21f); quadraticTo(3f, 21f, 3f, 19f); lineTo(3f, 16f)
                    cubicTo(9f, 18f, 9f, 9f, 3f, 11f)
                    lineTo(3f, 8f); quadraticTo(3f, 6f, 5f, 6f); close()
                }
                ZiyaGlyph.Cards -> {
                    path {
                        moveTo(3f, 17f); lineTo(3f, 5f); quadraticTo(3f, 2f, 6f, 2f); lineTo(16f, 2f)
                    }
                    box(7f, 6f, 14f, 16f)
                    line(10f, 12f, 18f, 12f); line(14f, 9.5f, 14f, 18.5f)
                    path {
                        moveTo(10f, 17f); quadraticTo(13f, 15f, 14f, 12f); quadraticTo(15f, 15f, 18f, 17f)
                    }
                }
                ZiyaGlyph.Book -> {
                    path { moveTo(12f, 6f); quadraticTo(7f, 2f, 2f, 5f); lineTo(2f, 20f); quadraticTo(7f, 17f, 12f, 21f); quadraticTo(17f, 17f, 22f, 20f); lineTo(22f, 5f); quadraticTo(17f, 2f, 12f, 6f); lineTo(12f, 21f) }
                }
                ZiyaGlyph.Island -> {
                    shadedPath {
                        moveTo(12f, 11f); quadraticTo(12f, 3f, 21f, 3f)
                        quadraticTo(21f, 11f, 12f, 11f)
                        quadraticTo(4f, 11f, 4f, 5f); quadraticTo(12f, 5f, 12f, 11f); close()
                    }
                    line(12f, 11f, 12f, 15f)
                    shadedPath {
                        moveTo(2f, 19f); quadraticTo(12f, 11f, 22f, 19f)
                        quadraticTo(12f, 24f, 2f, 19f); close()
                    }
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
