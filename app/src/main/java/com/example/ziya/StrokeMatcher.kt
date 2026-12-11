package com.example.ziya

import kotlin.math.*

/** Coordinates are original Hanzi Writer units, not screen pixels. No Android dependency. */
data class StrokePoint(val x: Float, val y: Float)

object StrokeMatcher {
    private fun distance(a: StrokePoint, b: StrokePoint): Float = hypot(a.x - b.x, a.y - b.y)
    private fun length(p: List<StrokePoint>): Float = p.zipWithNext().sumOf { (a, b) -> distance(a, b).toDouble() }.toFloat()

    fun resample(points: List<StrokePoint>, count: Int = 48): List<StrokePoint> {
        require(count >= 2)
        if (points.isEmpty()) return emptyList()
        val cumulative = FloatArray(points.size)
        for (i in 1 until points.size) cumulative[i] = cumulative[i - 1] + distance(points[i - 1], points[i])
        val total = cumulative.last()
        if (total < 0.001f) return List(count) { points.first() }
        var segment = 1
        return List(count) { index ->
            val target = total * index / (count - 1)
            while (segment < points.lastIndex && cumulative[segment] < target) segment++
            val span = cumulative[segment] - cumulative[segment - 1]
            val t = if (span > 0f) (target - cumulative[segment - 1]) / span else 0f
            val a = points[segment - 1]
            val b = points[segment]
            StrokePoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
        }
    }

    /** Handwriting tolerance for finger input while still rejecting taps, reversals and scribbles. */
    fun matches(input: List<StrokePoint>, median: List<StrokePoint>): Boolean {
        if (input.size < 3 || median.size < 2 || (input + median).any { !it.x.isFinite() || !it.y.isFinite() }) return false
        val expectedLength = length(median)
        val actualLength = length(input)
        if (expectedLength < 8f || actualLength < max(12f, expectedLength * .35f) || actualLength > expectedLength * 2.2f) return false
        val endpointTolerance = min(150f, max(48f, expectedLength * .32f))
        if (distance(input.first(), median.first()) > endpointTolerance || distance(input.last(), median.last()) > endpointTolerance) return false
        // Even short strokes must be closer to the forward than the reversed endpoints.
        val forward = distance(input.first(), median.first()) + distance(input.last(), median.last())
        val reverse = distance(input.first(), median.last()) + distance(input.last(), median.first())
        if (forward + min(12f, expectedLength * .1f) >= reverse) return false
        val a = resample(input)
        val b = resample(median)
        val tolerance = min(110f, max(45f, expectedLength * .22f))
        val ordered = a.indices.map { distance(a[it], b[it]) }
        if (ordered.average() > tolerance || ordered.count { it <= tolerance * 1.7f } < a.size * .85f) return false
        fun coverage(from: List<StrokePoint>, to: List<StrokePoint>) = from.count { p -> to.minOf { distance(p, it) } <= tolerance }.toFloat() / from.size
        if (coverage(a, b) < .84f || coverage(b, a) < .84f) return false
        var aligned = 0
        var compared = 0
        for (i in 0 until a.size - 4 step 4) {
            val ax = a[i + 4].x - a[i].x
            val ay = a[i + 4].y - a[i].y
            val bx = b[i + 4].x - b[i].x
            val by = b[i + 4].y - b[i].y
            val norm = hypot(ax, ay) * hypot(bx, by)
            if (norm > 1f) {
                compared++
                if ((ax * bx + ay * by) / norm > 0f) aligned++
            }
        }
        return compared > 0 && aligned >= compared * .65f
    }
}
