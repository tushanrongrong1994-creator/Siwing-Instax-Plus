package com.siwing.instax.imaging

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Pure Kotlin Fujifilm Instax Plus optical & chemical film engine.
 *
 * Tuned for unmistakable stylized instant print character:
 * 1. Plastic single-element lens micro-softness + highlight halation (removes harsh phone DSP sharpness)
 * 2. Stylized Fujifilm Instax 3D LUT (+25% contrast S-curve p=2.15, cool icy-cyan highlights, moody slate-plum shadows)
 * 3. Highlight protection shoulder (~246 max peak, zero #FFFFFF blowouts)
 * 4. Larger, irregular monochromatic organic silver-halide grain (~2.7-4px domain-warped clumps, zero color noise)
 */
object InstaxColorLut {
    private const val LUT_SIZE = 33
    private const val LUT_MAX = LUT_SIZE - 1
    private const val NOISE_TABLE_SIZE = 4096
    private const val NOISE_MASK = NOISE_TABLE_SIZE - 1

    private val lut3d: IntArray by lazy { buildInstaxLut() }

    // Aperiodic triangular-distributed noise LUT in [-1.0f, 1.0f]
    private val noiseTable: FloatArray by lazy { buildNoiseTable() }

    /**
     * Applies plastic-lens optics (vignette, outer CA, subtle optical diffusion),
     * stylized cool +25% contrast Instax 3D LUT, highlight halation, and irregular
     * monochromatic silver film grain in-place on [pixels].
     */
    fun processPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        flashUsed: Boolean
    ) {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return

        val opticalBuffer = IntArray(pixels.size)
        applyOpticsAndVignette(
            src = pixels,
            dst = opticalBuffer,
            width = width,
            height = height,
            vignetteStrength = if (flashUsed) 0.33f else 0.27f
        )

        val lut = lut3d
        val nTable = noiseTable

        for (y in 0 until height) {
            val rowOffset = y * width
            val rowUp1 = (y - 1).coerceAtLeast(0) * width
            val rowDown1 = (y + 1).coerceAtMost(height - 1) * width
            val rowUp2 = (y - 2).coerceAtLeast(0) * width
            val rowDown2 = (y + 2).coerceAtMost(height - 1) * width

            for (x in 0 until width) {
                val idx = rowOffset + x
                val px = opticalBuffer[idx]
                val r0 = (px ushr 16) and 0xFF
                val g0 = (px ushr 8) and 0xFF
                val b0 = px and 0xFF

                // 1. Subtle plastic resin lens micro-softness (removes sterile digital smartphone sharpness)
                val xL = (x - 1).coerceAtLeast(0)
                val xR = (x + 1).coerceAtMost(width - 1)
                val n1 = opticalBuffer[rowOffset + xL]
                val n2 = opticalBuffer[rowOffset + xR]
                val n3 = opticalBuffer[rowUp1 + x]
                val n4 = opticalBuffer[rowDown1 + x]
                val avg1R = (((n1 ushr 16) and 0xFF) + ((n2 ushr 16) and 0xFF) + ((n3 ushr 16) and 0xFF) + ((n4 ushr 16) and 0xFF)) * 0.25f
                val avg1G = (((n1 ushr 8) and 0xFF) + ((n2 ushr 8) and 0xFF) + ((n3 ushr 8) and 0xFF) + ((n4 ushr 8) and 0xFF)) * 0.25f
                val avg1B = ((n1 and 0xFF) + (n2 and 0xFF) + (n3 and 0xFF) + (n4 and 0xFF)) * 0.25f

                // 24% optical lens diffusion before color mapping & sharp grain overlay
                var rSoft = (r0 * 0.76f + avg1R * 0.24f)
                var gSoft = (g0 * 0.76f + avg1G * 0.24f)
                var bSoft = (b0 * 0.76f + avg1B * 0.24f)

                // Bright highlight halation glow (radius 2 cross)
                val lumSoft = (rSoft * 0.299f + gSoft * 0.587f + bSoft * 0.114f)
                if (lumSoft > 205f) {
                    val xL2 = (x - 2).coerceAtLeast(0)
                    val xR2 = (x + 2).coerceAtMost(width - 1)
                    val h1 = opticalBuffer[rowOffset + xL2]
                    val h2 = opticalBuffer[rowOffset + xR2]
                    val h3 = opticalBuffer[rowUp2 + x]
                    val h4 = opticalBuffer[rowDown2 + x]
                    val avg2R = (((h1 ushr 16) and 0xFF) + ((h2 ushr 16) and 0xFF) + ((h3 ushr 16) and 0xFF) + ((h4 ushr 16) and 0xFF)) * 0.25f
                    val avg2G = (((h1 ushr 8) and 0xFF) + ((h2 ushr 8) and 0xFF) + ((h3 ushr 8) and 0xFF) + ((h4 ushr 8) and 0xFF)) * 0.25f
                    val avg2B = ((h1 and 0xFF) + (h2 and 0xFF) + (h3 and 0xFF) + (h4 and 0xFF)) * 0.25f
                    val bloomW = ((lumSoft - 205f) * 0.0032f).coerceAtMost(0.15f)
                    rSoft += (avg2R - rSoft) * bloomW
                    gSoft += (avg2G - gSoft) * bloomW
                    bSoft += (avg2B - bSoft) * bloomW
                }

                val rIn = rSoft.roundToInt().coerceIn(0, 255)
                val gIn = gSoft.roundToInt().coerceIn(0, 255)
                val bIn = bSoft.roundToInt().coerceIn(0, 255)

                // 2. Stylized high-contrast cool Fujifilm Instax 3D LUT
                val mapped = sampleLut3D(lut, rIn, gIn, bIn)
                var outR = (mapped ushr 16) and 0xFF
                var outG = (mapped ushr 8) and 0xFF
                var outB = mapped and 0xFF

                // 3. Domain-warped irregular monochromatic organic silver film grain (~2.7px-4.2px clumps)
                val warpX = sampleValueNoise(nTable, x * 0.28f, y * 0.28f, 0x1B873593) * 1.35f
                val warpY = sampleValueNoise(nTable, x * 0.28f, y * 0.28f, 0x5BD1E995) * 1.35f

                // Primary ~2.7px irregular organic silver clumps (72%)
                val gPrimary = sampleValueNoise(
                    nTable,
                    x * 0.37f + warpX * 0.65f,
                    y * 0.37f + warpY * 0.65f,
                    0x27D4EB2D
                )
                // Secondary ~4.3px counter-warped organic density clusters (28%)
                val gCluster = sampleValueNoise(
                    nTable,
                    x * 0.23f - warpY * 0.55f,
                    y * 0.23f + warpX * 0.55f,
                    0x165667B1
                )

                val combined = (gPrimary * 0.72f + gCluster * 0.28f).coerceIn(-1.4f, 1.4f)
                val shaped = sign(combined) * abs(combined).pow(0.84f)

                val outLum = (outR * 77 + outG * 150 + outB * 29) ushr 8
                val lNorm = outLum / 255.0f
                val zoneWeight = 0.52f + 0.58f * sin(lNorm * PI).toFloat()

                // Strictly monochromatic luminance grain (ZERO color/rainbow confetti noise!)
                val monoDelta = (shaped * zoneWeight * 23.0f).roundToInt()

                outR = (outR + monoDelta).coerceIn(0, 255)
                outG = (outG + monoDelta).coerceIn(0, 255)
                outB = (outB + monoDelta).coerceIn(0, 255)

                pixels[idx] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }
    }

    internal fun evaluateColorMapping(r: Int, g: Int, b: Int): Int {
        return sampleLut3D(lut3d, r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
    }

    private fun applyOpticsAndVignette(
        src: IntArray,
        dst: IntArray,
        width: Int,
        height: Int,
        vignetteStrength: Float
    ) {
        val cx = width * 0.5f
        val cy = height * 0.5f
        val invHalfW = 1.0f / max(1f, cx)
        val invHalfH = 1.0f / max(1f, cy)
        val maxDiag = sqrt(cx * cx + cy * cy)
        val invMaxDiag = 1.0f / max(1f, maxDiag)

        for (y in 0 until height) {
            val dy = y - cy
            val ny = dy * invHalfH
            val ny2 = ny * ny
            val rowOffset = y * width

            for (x in 0 until width) {
                val dx = x - cx
                val nx = dx * invHalfW
                val r2 = nx * nx + ny2

                val distNorm = sqrt(dx * dx + dy * dy) * invMaxDiag
                val edgeFactor = ((distNorm - 0.48f) / 0.52f).coerceIn(0f, 1f)
                val shift = 1.45f * edgeFactor * edgeFactor

                val centerPx = src[rowOffset + x]
                val g = (centerPx ushr 8) and 0xFF
                val r: Int
                val b: Int

                if (shift <= 0.05f) {
                    r = (centerPx ushr 16) and 0xFF
                    b = centerPx and 0xFF
                } else {
                    val invDist = 1.0f / (distNorm * maxDiag)
                    val dirX = dx * invDist
                    val dirY = dy * invDist
                    r = sampleBilinearChannel(src, width, height, x + dirX * shift, y + dirY * shift, 16)
                    b = sampleBilinearChannel(src, width, height, x - dirX * shift, y - dirY * shift, 0)
                }

                val vignette = (1.0f - vignetteStrength * r2.coerceAtMost(1.85f)).coerceIn(0.42f, 1.0f)
                val vr = (r * vignette).roundToInt().coerceIn(0, 255)
                val vg = (g * vignette).roundToInt().coerceIn(0, 255)
                val vb = (b * vignette).roundToInt().coerceIn(0, 255)

                dst[rowOffset + x] = (0xFF shl 24) or (vr shl 16) or (vg shl 8) or vb
            }
        }
    }

    private fun sampleBilinearChannel(
        src: IntArray,
        width: Int,
        height: Int,
        fx: Float,
        fy: Float,
        shift: Int
    ): Int {
        val cx = fx.coerceIn(0f, (width - 1).toFloat())
        val cy = fy.coerceIn(0f, (height - 1).toFloat())
        val x0 = cx.toInt()
        val y0 = cy.toInt()
        val x1 = (x0 + 1).coerceAtMost(width - 1)
        val y1 = (y0 + 1).coerceAtMost(height - 1)
        val tx = cx - x0
        val ty = cy - y0

        val v00 = (src[y0 * width + x0] ushr shift) and 0xFF
        val v10 = (src[y0 * width + x1] ushr shift) and 0xFF
        val v01 = (src[y1 * width + x0] ushr shift) and 0xFF
        val v11 = (src[y1 * width + x1] ushr shift) and 0xFF

        val top = v00 + (v10 - v00) * tx
        val bottom = v01 + (v11 - v01) * tx
        return (top + (bottom - top) * ty).roundToInt().coerceIn(0, 255)
    }

    private fun sampleLut3D(lut: IntArray, r: Int, g: Int, b: Int): Int {
        val rPos = r * LUT_MAX / 255.0f
        val gPos = g * LUT_MAX / 255.0f
        val bPos = b * LUT_MAX / 255.0f

        val r0 = rPos.toInt().coerceIn(0, LUT_MAX - 1)
        val g0 = gPos.toInt().coerceIn(0, LUT_MAX - 1)
        val b0 = bPos.toInt().coerceIn(0, LUT_MAX - 1)

        val dr = rPos - r0
        val dg = gPos - g0
        val db = bPos - b0

        val strideR = LUT_SIZE * LUT_SIZE
        val base000 = r0 * strideR + g0 * LUT_SIZE + b0

        val c000 = lut[base000]
        val c001 = lut[base000 + 1]
        val c010 = lut[base000 + LUT_SIZE]
        val c011 = lut[base000 + LUT_SIZE + 1]
        val c100 = lut[base000 + strideR]
        val c101 = lut[base000 + strideR + 1]
        val c110 = lut[base000 + strideR + LUT_SIZE]
        val c111 = lut[base000 + strideR + LUT_SIZE + 1]

        val outR = trilinearChannel(c000, c001, c010, c011, c100, c101, c110, c111, 16, dr, dg, db)
        val outG = trilinearChannel(c000, c001, c010, c011, c100, c101, c110, c111, 8, dr, dg, db)
        val outB = trilinearChannel(c000, c001, c010, c011, c100, c101, c110, c111, 0, dr, dg, db)

        return (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
    }

    private fun trilinearChannel(
        c000: Int, c001: Int, c010: Int, c011: Int,
        c100: Int, c101: Int, c110: Int, c111: Int,
        shift: Int,
        dr: Float, dg: Float, db: Float
    ): Int {
        val v000 = (c000 ushr shift) and 0xFF
        val v001 = (c001 ushr shift) and 0xFF
        val v010 = (c010 ushr shift) and 0xFF
        val v011 = (c011 ushr shift) and 0xFF
        val v100 = (c100 ushr shift) and 0xFF
        val v101 = (c101 ushr shift) and 0xFF
        val v110 = (c110 ushr shift) and 0xFF
        val v111 = (c111 ushr shift) and 0xFF

        val c00 = v000 + (v001 - v000) * db
        val c01 = v010 + (v011 - v010) * db
        val c10 = v100 + (v101 - v100) * db
        val c11 = v110 + (v111 - v110) * db

        val c0 = c00 + (c01 - c00) * dg
        val c1 = c10 + (c11 - c10) * dg

        return (c0 + (c1 - c0) * dr).roundToInt().coerceIn(0, 255)
    }

    private fun buildInstaxLut(): IntArray {
        val table = IntArray(LUT_SIZE * LUT_SIZE * LUT_SIZE)
        var idx = 0
        for (ri in 0 until LUT_SIZE) {
            val rIn = ri.toFloat() / LUT_MAX
            for (gi in 0 until LUT_SIZE) {
                val gIn = gi.toFloat() / LUT_MAX
                for (bi in 0 until LUT_SIZE) {
                    val bIn = bi.toFloat() / LUT_MAX

                    // 1. Distinct cool Fuji Instax daylight temperature balance
                    val rCool = (rIn * 0.905f).coerceIn(0f, 1f)
                    val gCool = (gIn * 0.985f).coerceIn(0f, 1f)
                    val bCool = (bIn * 1.072f).coerceIn(0f, 1f)

                    // 2. Stylized Fujifilm Instax filter dye cross-talk (emerald-teal greens, coral reds, vintage blues)
                    val mr = (1.06f * rCool - 0.04f * gCool - 0.02f * bCool).coerceIn(0f, 1f)
                    val mg = (-0.02f * rCool + 1.08f * gCool - 0.06f * bCool).coerceIn(0f, 1f)
                    val mb = (-0.03f * rCool + 0.05f * gCool + 0.98f * bCool).coerceIn(0f, 1f)

                    // 3. Lower saturation by ~10% and negative vibrance by ~20% for calmer analog tones
                    val lum = 0.299f * mr + 0.587f * mg + 0.114f * mb
                    val maxC = maxOf(mr, mg, mb)
                    val minC = minOf(mr, mg, mb)
                    val chroma = (maxC - minC).coerceIn(0f, 1f)

                    val highRoll = smoothstep(0.45f, 0.90f, lum)
                    val shadRoll = 1.0f - smoothstep(0.04f, 0.30f, lum)

                    val satBase = 1.02f * 0.90f // -10% base saturation
                    val vibranceScale = 1.0f - 0.20f * (1.0f - 0.45f * chroma) // -20% vibrance focusing muted/midtones
                    val satFactor = (satBase * vibranceScale - 0.28f * highRoll - 0.20f * shadRoll).coerceIn(0.44f, 0.84f)

                    val sr = (lum + (mr - lum) * satFactor).coerceIn(0f, 1f)
                    val sg = (lum + (mg - lum) * satFactor).coerceIn(0f, 1f)
                    val sb = (lum + (mb - lum) * satFactor).coerceIn(0f, 1f)

                    // 4. Deepened shadows + soft natural highlight shoulder S-curve
                    val tr = applyInstaxToneCurve(sr)
                    val tg = applyInstaxToneCurve(sg)
                    val tb = applyInstaxToneCurve(sb)

                    // 5. Stylized Instax split-toning: cool icy highlights, deep cool slate-plum shadows
                    val yOut = 0.299f * tr + 0.587f * tg + 0.114f * tb
                    val wHigh = smoothstep(0.42f, 0.92f, yOut)
                    val wShad = 1.0f - smoothstep(0.04f, 0.38f, yOut)

                    val finalR = (tr - 0.032f * wHigh - 0.005f * wShad).coerceIn(0f, 1f)
                    val finalG = (tg + 0.010f * wHigh - 0.012f * wShad).coerceIn(0f, 1f)
                    val finalB = (tb + 0.022f * wHigh + 0.026f * wShad).coerceIn(0f, 1f)

                    val ir = (finalR * 255f).roundToInt().coerceIn(0, 255)
                    val ig = (finalG * 255f).roundToInt().coerceIn(0, 255)
                    val ib = (finalB * 255f).roundToInt().coerceIn(0, 255)

                    table[idx++] = (ir shl 16) or (ig shl 8) or ib
                }
            }
        }
        return table
    }

    private fun applyInstaxToneCurve(x: Float): Float {
        // Deeper shadow toe + continuous natural filmic highlight roll-off (soft H&D shoulder)
        val safeX = x.coerceIn(0f, 1f)
        val lin = safeX.toDouble().pow(2.30).toFloat()
        // Gradual shoulder compression (no sharp highlight wall)
        val shoulder = (lin / (lin * 0.28f + 0.84f)).coerceIn(0f, 1f)
        val gammaBack = shoulder.toDouble().pow(1.0 / 2.22).toFloat()

        // High-contrast toe/mid S-curve with softened top rolloff so highlights glide naturally
        val xp = gammaBack.toDouble().pow(2.15)
        val ixp = (1.0f - gammaBack).toDouble().pow(2.15)
        val denom = xp + ixp
        val sCurve = if (denom > 1e-6) (xp / denom).toFloat() else gammaBack

        // Blend upper half gently toward gammaBack shoulder so [180..255] never flattens harshly
        val softTopBlend = smoothstep(0.55f, 1.0f, gammaBack) * 0.34f
        val tone = sCurve * (1.0f - softTopBlend) + gammaBack * softTopBlend

        // Deep matte black floor (~0.044) with natural unclipped peak (~0.928 + cool blue <= 245)
        return (0.044f + 0.884f * tone).coerceIn(0f, 1f)
    }

    private fun buildNoiseTable(): FloatArray {
        val rng = Random(20261128)
        return FloatArray(NOISE_TABLE_SIZE) {
            rng.nextFloat() + rng.nextFloat() - 1.0f
        }
    }

    private fun sampleValueNoise(table: FloatArray, fx: Float, fy: Float, seed: Int): Float {
        val x0 = fx.toInt()
        val y0 = fy.toInt()
        val tx = fx - x0
        val ty = fy - y0
        val sx = tx * tx * (3f - 2f * tx)
        val sy = ty * ty * (3f - 2f * ty)

        val v00 = hashNoise(table, x0, y0, seed)
        val v10 = hashNoise(table, x0 + 1, y0, seed)
        val v01 = hashNoise(table, x0, y0 + 1, seed)
        val v11 = hashNoise(table, x0 + 1, y0 + 1, seed)

        val top = v00 + (v10 - v00) * sx
        val bot = v01 + (v11 - v01) * sx
        return top + (bot - top) * sy
    }

    private fun hashNoise(table: FloatArray, x: Int, y: Int, seed: Int): Float {
        var h = x * 374761393 + y * 668265263 + seed
        h = (h xor (h ushr 13)) * 1274126177
        return table[(h xor (h ushr 16)) and NOISE_MASK]
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
