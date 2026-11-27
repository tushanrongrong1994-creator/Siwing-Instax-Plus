package com.siwing.instax.imaging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChemicalDevelopmentCurveTest {

    @Test
    fun revealProgress_isSlowEarlyAcceleratedMiddleAndCompleteAt15s() {
        val p0 = ChemicalDevelopmentCurve.computeRevealProgress(0L)
        val p5 = ChemicalDevelopmentCurve.computeRevealProgress(5_000L)
        val p10 = ChemicalDevelopmentCurve.computeRevealProgress(10_000L)
        val p15 = ChemicalDevelopmentCurve.computeRevealProgress(15_000L)

        assertEquals(0f, p0, 0.001f)
        assertEquals(0.14f, p5, 0.005f)
        assertEquals(0.78f, p10, 0.005f)
        assertEquals(1.0f, p15, 0.001f)

        // Middle 5 seconds develops much faster than first 5 seconds or last 5 seconds
        val deltaFirst5s = p5 - p0
        val deltaMid5s = p10 - p5
        val deltaLast5s = p15 - p10
        assertTrue(deltaMid5s > deltaFirst5s * 3f)
        assertTrue(deltaMid5s > deltaLast5s * 2f)
    }

    @Test
    fun visualParams_startMilkyLowSaturationAndFinishClear() {
        val start = ChemicalDevelopmentCurve.computeVisualParams(0L)
        assertTrue(start.emulsionVeilAlpha > 0.9f)
        assertTrue(start.saturation < 0.1f)
        assertTrue(start.contrast < 0.2f)

        val end = ChemicalDevelopmentCurve.computeVisualParams(15_000L)
        assertEquals(0f, end.emulsionVeilAlpha, 0.001f)
        assertEquals(1f, end.saturation, 0.001f)
        assertEquals(1f, end.contrast, 0.001f)
    }
}
