package com.example.ziya

import org.junit.Assert.*
import org.junit.Test

class StrokeMatcherTest {
    // Synthetic medians: independent of Android assets, JSON libraries and Compose.
    private val vertical = listOf(StrokePoint(250f, 760f), StrokePoint(260f, 480f), StrokePoint(270f, 160f))
    private val corner = listOf(StrokePoint(250f, 760f), StrokePoint(740f, 760f), StrokePoint(740f, 180f))

    @Test fun forwardAndCornerAreAccepted() {
        assertTrue(StrokeMatcher.matches(StrokeMatcher.resample(vertical), vertical))
        assertTrue(StrokeMatcher.matches(StrokeMatcher.resample(corner), corner))
        val wobbly = StrokeMatcher.resample(vertical).mapIndexed { i, p ->
            StrokePoint(p.x + if (i % 2 == 0) 8f else -8f, p.y)
        }
        assertTrue(StrokeMatcher.matches(wobbly, vertical))
    }

    @Test fun realisticFingerOvershootAndOffsetAreAccepted() {
        val overshot = StrokeMatcher.resample(vertical).mapIndexed { index, point ->
            StrokePoint(point.x + (index % 5 - 2) * 9f, point.y + 20f + (index % 3) * 5f)
        }
        assertTrue(StrokeMatcher.matches(overshot, vertical))
    }

    @Test fun reverseIsRejected() {
        assertFalse(StrokeMatcher.matches(StrokeMatcher.resample(vertical).reversed(), vertical))
        assertFalse(StrokeMatcher.matches(StrokeMatcher.resample(corner).reversed(), corner))
    }

    @Test fun tapAndSmallWiggleAreRejected() {
        assertFalse(StrokeMatcher.matches(List(20) { vertical.first() }, vertical))
        assertFalse(StrokeMatcher.matches(listOf(vertical.first()), vertical))
        assertFalse(StrokeMatcher.matches(listOf(vertical.first(), StrokePoint(252f, 758f), vertical.first()), vertical))
    }

    @Test fun scribbleWithCorrectEndpointsIsRejected() {
        val scribble = listOf(vertical.first(), StrokePoint(900f, 850f), StrokePoint(100f, 400f), StrokePoint(850f, 100f), vertical.last())
        assertFalse(StrokeMatcher.matches(StrokeMatcher.resample(scribble), vertical))
        assertFalse(StrokeMatcher.matches(StrokeMatcher.resample(listOf(corner.first(), corner.last())), corner))
    }

    @Test fun partialStrokeAndNonFiniteInputAreRejected() {
        assertFalse(StrokeMatcher.matches(StrokeMatcher.resample(vertical).take(20), vertical))
        assertFalse(StrokeMatcher.matches(listOf(vertical.first(), StrokePoint(Float.NaN, 0f), vertical.last()), vertical))
    }

    @Test fun resamplingPreservesEndpointsAndHandlesRepeatedPoints() {
        val samples = StrokeMatcher.resample(listOf(vertical.first()) + vertical + vertical.last())
        assertEquals(48, samples.size)
        assertEquals(vertical.first(), samples.first())
        assertEquals(vertical.last().x, samples.last().x, .001f)
        assertEquals(vertical.last().y, samples.last().y, .001f)
    }
}
