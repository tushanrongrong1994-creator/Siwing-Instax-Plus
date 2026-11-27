package com.siwing.instax.imaging

import kotlin.math.pow

data class DevelopmentVisualParams(
    val revealProgress: Float,
    val saturation: Float,
    val contrast: Float,
    val emulsionVeilAlpha: Float,
    val emulsionTintAlpha: Float
)

/**
 * Models the 15-second non-linear chemical development of Fujifilm Instax Mini integral film:
 * - 0..5s: Slow reagent diffusion & induction (0.00 -> 0.14), milky greenish-cream blank
 * - 5..10s: Rapid dye coupling & midtone emergence (0.14 -> 0.78)
 * - 10..15s: Final fixing & tone stabilization (0.78 -> 1.00)
 */
object ChemicalDevelopmentCurve {
    const val TOTAL_DURATION_MS = 15_000L

    fun computeRevealProgress(effectiveElapsedMs: Long): Float {
        val t = (effectiveElapsedMs.toFloat() / TOTAL_DURATION_MS.toFloat()).coerceIn(0f, 1f)
        return when {
            t < 1f / 3f -> {
                // Phase 1 (0-5s): very slow induction
                val localT = t * 3f
                0.14f * localT.pow(2.2f)
            }
            t < 2f / 3f -> {
                // Phase 2 (5-10s): accelerated chemical dye emergence
                val localT = (t - 1f / 3f) * 3f
                val smooth = localT * localT * (3f - 2f * localT)
                0.14f + 0.64f * smooth
            }
            else -> {
                // Phase 3 (10-15s): final fixing & stabilization
                val localT = (t - 2f / 3f) * 3f
                val easeOut = 1f - (1f - localT).pow(2.0f)
                0.78f + 0.22f * easeOut
            }
        }.coerceIn(0f, 1f)
    }

    fun computeVisualParams(effectiveElapsedMs: Long): DevelopmentVisualParams {
        val p = computeRevealProgress(effectiveElapsedMs)
        val saturation = (0.04f + 0.96f * p.pow(0.88f)).coerceIn(0f, 1f)
        val contrast = (0.12f + 0.88f * p.pow(0.80f)).coerceIn(0f, 1f)
        val veilAlpha = (1f - p).pow(1.25f).coerceIn(0f, 0.96f)
        val tintAlpha = ((1f - p) * 0.42f).coerceIn(0f, 0.42f)
        return DevelopmentVisualParams(
            revealProgress = p,
            saturation = saturation,
            contrast = contrast,
            emulsionVeilAlpha = veilAlpha,
            emulsionTintAlpha = tintAlpha
        )
    }
}
