package com.siwing.instax.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FocalLengthCalculatorTest {

    @Test
    fun computeEquivalent35mm_standardPhoneSensor_matchesExpected() {
        // Typical 1/1.56" main camera: 5.59mm focal length, 8.16mm x 6.12mm sensor (diag ~10.20mm)
        val equiv = FocalLengthCalculator.computeEquivalent35mm(
            physicalFocalLengthMm = 5.59f,
            sensorWidthMm = 8.16f,
            sensorHeightMm = 6.12f
        )
        assertEquals(23.71f, equiv, 0.25f)
    }

    @Test
    fun computeEquivalent35mm_invalidInputs_fallbackTo24mm() {
        assertEquals(24.0f, FocalLengthCalculator.computeEquivalent35mm(null, 6f, 4.5f), 0.001f)
        assertEquals(24.0f, FocalLengthCalculator.computeEquivalent35mm(4f, null, 4.5f), 0.001f)
        assertEquals(24.0f, FocalLengthCalculator.computeEquivalent35mm(0f, 6f, 4.5f), 0.001f)
        assertEquals(24.0f, FocalLengthCalculator.computeEquivalent35mm(-5f, 6f, 4.5f), 0.001f)
        assertEquals(24.0f, FocalLengthCalculator.computeEquivalent35mm(Float.NaN, 6f, 4.5f), 0.001f)
        // Absurdly wide / tele metadata out of sane range
        assertEquals(24.0f, FocalLengthCalculator.computeEquivalent35mm(0.5f, 10f, 10f), 0.001f)
        assertEquals(24.0f, FocalLengthCalculator.computeEquivalent35mm(200f, 6f, 4.5f), 0.001f)
    }

    @Test
    fun computeCropFactor_classic35mmVsNative() {
        val crop24 = FocalLengthCalculator.computeCropFactor(24.0f, isClassic35mmCrop = true)
        assertEquals(24.0f / 35.0f, crop24, 0.001f)

        val crop50 = FocalLengthCalculator.computeCropFactor(50.0f, isClassic35mmCrop = true)
        assertEquals(1.0f, crop50, 0.001f)

        val native24 = FocalLengthCalculator.computeCropFactor(24.0f, isClassic35mmCrop = false)
        assertEquals(1.0f, native24, 0.001f)
    }

    @Test
    fun computeViewfinderTransform_includesOverscanAndParallax() {
        val rearNative = FocalLengthCalculator.computeViewfinderTransform(1.0f, isFrontCamera = false)
        assertTrue(rearNative.scale > 1.05f)
        assertTrue(rearNative.translationXFraction > 0f)
        assertTrue(rearNative.translationYFraction > 0f)

        val frontClassic = FocalLengthCalculator.computeViewfinderTransform(24f / 35f, isFrontCamera = true)
        assertTrue(frontClassic.scale > 35f / 24f)
        assertTrue(frontClassic.translationXFraction < 0f)
        assertTrue(frontClassic.translationYFraction > 0f)
    }
}
