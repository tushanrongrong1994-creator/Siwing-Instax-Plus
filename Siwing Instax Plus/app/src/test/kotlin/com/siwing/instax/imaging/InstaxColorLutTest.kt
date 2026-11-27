package com.siwing.instax.imaging

import kotlin.math.abs
import kotlin.math.max
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InstaxColorLutTest {

    @Test
    fun evaluateColorMapping_liftsBlackWithMoodyCoolSlateTone() {
        val mapped = InstaxColorLut.evaluateColorMapping(0, 0, 0)
        val r = (mapped ushr 16) and 0xFF
        val g = (mapped ushr 8) and 0xFF
        val b = mapped and 0xFF

        assertTrue("Expected deeper moody matte black in 8..22, got $r", r in 8..22)
        assertTrue("Expected cool slate-cobalt shadow B >= 14, got $b", b >= 14)
        assertTrue("Expected cool Instax shadow B($b) > R($r) > G($g)", b > r && r > g)
    }

    @Test
    fun evaluateColorMapping_tintsHighlightsCoolIceWithHighlightProtection() {
        val mapped = InstaxColorLut.evaluateColorMapping(245, 245, 245)
        val r = (mapped ushr 16) and 0xFF
        val g = (mapped ushr 8) and 0xFF
        val b = mapped and 0xFF
        val peak = max(r, max(g, b))

        assertTrue("Expected cool Instax highlight G($g) > R($r) and B($b) >= G($g)", g > r && b >= g)
        assertTrue("Expected soft natural unclipped highlight peak <= 246, got $peak", peak <= 246)
    }

    @Test
    fun evaluateColorMapping_exhibitsPlus25PercentStylizedContrast() {
        val darkMid = InstaxColorLut.evaluateColorMapping(55, 55, 55)
        val lightMid = InstaxColorLut.evaluateColorMapping(175, 175, 175)
        val darkG = (darkMid ushr 8) and 0xFF
        val lightG = (lightMid ushr 8) and 0xFF

        assertTrue("Expected deepened shadow depth in 14..32, got $darkG", darkG in 14..32)
        assertTrue("Expected natural mid-high in 170..215, got $lightG", lightG in 170..215)
        assertTrue("Expected stylized high contrast gap > 145, got ${lightG - darkG}", (lightG - darkG) > 145)
    }

    @Test
    fun processPixels_appliesOpticalSoftnessIrregularMonochromeGrainAndStylizedVignette() {
        val w = 160
        val h = 200
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val base = when {
                    x == w / 2 -> 240
                    x == w / 2 + 1 -> 20
                    x == w - 6 -> 245
                    else -> 125
                }
                pixels[y * w + x] = (0xFF shl 24) or (base shl 16) or (base shl 8) or base
            }
        }

        InstaxColorLut.processPixels(pixels, w, h, flashUsed = false)

        val centerBright = pixels[(h / 2) * w + (w / 2)]
        val centerDark = pixels[(h / 2) * w + (w / 2 + 1)]
        val brightLum = (centerBright ushr 16) and 0xFF
        val darkLum = (centerDark ushr 16) and 0xFF
        assertTrue("Subject structure should remain well-defined: bright=$brightLum, dark=$darkLum", brightLum - darkLum > 85)

        // Verify organic irregular grain is visible and strictly monochromatic (zero per-pixel chroma noise)
        var minG = 255
        var maxG = 0
        var maxNeighborChromaJump = 0
        for (y in (h / 2 - 15)..(h / 2 + 15)) {
            for (x in (w / 2 - 35)..(w / 2 - 8)) {
                val px = pixels[y * w + x]
                val nextPx = pixels[y * w + x + 1]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                if (g < minG) minG = g
                if (g > maxG) maxG = g
                val nr = (nextPx ushr 16) and 0xFF
                val ng = (nextPx ushr 8) and 0xFF
                val nb = nextPx and 0xFF
                val diffRG = abs((r - g) - (nr - ng))
                val diffBG = abs((b - g) - (nb - ng))
                maxNeighborChromaJump = maxOf(maxNeighborChromaJump, diffRG, diffBG)
            }
        }
        val spread = maxG - minG
        assertTrue("Expected tangible irregular grain spread in 25..95, got $spread", spread in 25..95)
        assertTrue("Expected zero chroma color noise across neighbors, got $maxNeighborChromaJump", maxNeighborChromaJump <= 2)

        val centerGray = pixels[(h / 2) * w + (w / 2 - 14)]
        val cornerGray = pixels[2 * w + 2]
        val centerSum = ((centerGray ushr 16) and 0xFF) + ((centerGray ushr 8) and 0xFF) + (centerGray and 0xFF)
        val cornerSum = ((cornerGray ushr 16) and 0xFF) + ((cornerGray ushr 8) and 0xFF) + (cornerGray and 0xFF)
        assertTrue("Stylized vignette corner ($cornerSum) should be noticeably darker than center ($centerSum)", cornerSum < centerSum - 50)
    }
}
