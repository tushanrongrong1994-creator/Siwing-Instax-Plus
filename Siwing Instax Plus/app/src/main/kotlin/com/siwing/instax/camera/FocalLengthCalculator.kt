package com.siwing.instax.camera

import kotlin.math.hypot

/**
 * Computes 35mm full-frame equivalent focal length, Instax center crop factor,
 * and optical viewfinder parallax geometry.
 */
object FocalLengthCalculator {
    const val FULL_FRAME_DIAGONAL_MM = 43.27f
    const val TARGET_INSTAX_EQUIV_MM = 35.0f
    const val FALLBACK_EQUIV_MM = 24.0f

    private const val MIN_VALID_EQUIV_MM = 10.0f
    private const val MAX_VALID_EQUIV_MM = 120.0f
    private const val MIN_CROP_FACTOR = 0.35f

    /**
     * Formula: physicalFocalLength * 43.27 / sensorDiagonalMm.
     * Falls back to 24mm when camera metadata is missing or out of sane bounds.
     */
    fun computeEquivalent35mm(
        physicalFocalLengthMm: Float?,
        sensorWidthMm: Float?,
        sensorHeightMm: Float?
    ): Float {
        if (physicalFocalLengthMm == null || sensorWidthMm == null || sensorHeightMm == null) {
            return FALLBACK_EQUIV_MM
        }
        if (!physicalFocalLengthMm.isFinite() || !sensorWidthMm.isFinite() || !sensorHeightMm.isFinite()) {
            return FALLBACK_EQUIV_MM
        }
        if (physicalFocalLengthMm <= 0f || sensorWidthMm <= 0f || sensorHeightMm <= 0f) {
            return FALLBACK_EQUIV_MM
        }
        val diagonalMm = hypot(sensorWidthMm.toDouble(), sensorHeightMm.toDouble()).toFloat()
        if (diagonalMm <= 0.1f) {
            return FALLBACK_EQUIV_MM
        }
        val equiv = physicalFocalLengthMm * FULL_FRAME_DIAGONAL_MM / diagonalMm
        return if (equiv in MIN_VALID_EQUIV_MM..MAX_VALID_EQUIV_MM) equiv else FALLBACK_EQUIV_MM
    }

    /**
     * Linear center crop ratio applied to the 3:4 sensor frame:
     * - Classic 35mm mode: equivMm / 35.0f (clamped to [0.35f, 1.0f])
     * - Native uncropped mode: 1.0f
     */
    fun computeCropFactor(equivFocalLengthMm: Float, isClassic35mmCrop: Boolean): Float {
        if (!isClassic35mmCrop) return 1.0f
        val safeEquiv = if (equivFocalLengthMm.isFinite() && equivFocalLengthMm > 0f) {
            equivFocalLengthMm
        } else {
            FALLBACK_EQUIV_MM
        }
        return (safeEquiv / TARGET_INSTAX_EQUIV_MM).coerceIn(MIN_CROP_FACTOR, 1.0f)
    }

    /**
     * Computes viewfinder preview scale and fractional parallax offset so the
     * optical viewfinder always shows slightly offset framing without black edges.
     *
     * On a real Instax Mini camera held vertically, the optical viewfinder window sits
     * above and slightly to the left of the taking lens (seen from behind), creating a
     * slight upward-left parallax shift relative to the actual taking lens axis.
     */
    fun computeViewfinderTransform(
        cropFactor: Float,
        isFrontCamera: Boolean
    ): ViewfinderTransform {
        val safeCrop = cropFactor.coerceIn(MIN_CROP_FACTOR, 1.0f)
        // Base zoom matches 35mm crop, plus a small 8% overscan margin in native mode
        // so parallax translation never reveals blank borders around the viewfinder.
        val baseZoom = 1.0f / safeCrop
        val overscanZoom = if (baseZoom < 1.09f) 1.09f else baseZoom * 1.03f
        val shiftXFraction = if (isFrontCamera) -0.032f else 0.032f
        val shiftYFraction = 0.042f
        return ViewfinderTransform(
            scale = overscanZoom,
            translationXFraction = shiftXFraction,
            translationYFraction = shiftYFraction
        )
    }
}

data class ViewfinderTransform(
    val scale: Float,
    val translationXFraction: Float,
    val translationYFraction: Float
)
