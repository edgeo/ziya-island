package com.example.ziya

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Test

class KidMetricsTest {
    @Test fun shortLandscape_usesMinimumSizesWhileKeepingWideContent() {
        val metrics = kidMetrics(1280, 560)
        assertEquals(150.sp, metrics.hanzi)
        assertEquals(88.dp, metrics.speaker)
        assertEquals(720.dp, metrics.contentWidth)
    }

    @Test fun mediumLandscape_usesTabletSizesWhileKeepingWideContent() {
        val metrics = kidMetrics(1280, 640)
        assertEquals(190.sp, metrics.hanzi)
        assertEquals(108.dp, metrics.speaker)
        assertEquals(720.dp, metrics.contentWidth)
    }

    @Test fun tallLandscape_usesLargeSizesWhileKeepingWideContent() {
        val metrics = kidMetrics(1280, 800)
        assertEquals(220.sp, metrics.hanzi)
        assertEquals(120.dp, metrics.speaker)
        assertEquals(720.dp, metrics.contentWidth)
    }
}
