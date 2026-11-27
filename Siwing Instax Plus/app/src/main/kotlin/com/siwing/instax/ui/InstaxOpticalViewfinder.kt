package com.siwing.instax.ui

import androidx.camera.view.PreviewView
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.siwing.instax.camera.FocalLengthCalculator
import com.siwing.instax.data.InstaxFormat
import com.siwing.instax.imaging.InstaxCardGeometry
import com.siwing.instax.ui.theme.InstaxCameraPalette

/**
 * Physical Instax optical viewfinder & lens barrel bezel:
 * - Portrait 3:4 window for Instax Mini, Landscape 16:10 window for Instax Wide
 * - Crisp optical view with authentic parallax offset and OVF framing reticles
 * - No film LUT or finished card preview inside the viewfinder
 * - No tap-to-focus interaction (uses reliable global AF)
 */
@Composable
fun InstaxOpticalViewfinder(
    filmFormat: InstaxFormat,
    cropFactor: Float,
    isFrontCamera: Boolean,
    palette: InstaxCameraPalette,
    onPreviewViewReady: (PreviewView) -> Unit,
    modifier: Modifier = Modifier
) {
    val geometry = remember(filmFormat) { InstaxCardGeometry.forFormat(filmFormat) }
    val transform = remember(cropFactor, isFrontCamera) {
        FocalLengthCalculator.computeViewfinderTransform(cropFactor, isFrontCamera)
    }

    val animatedScale by animateFloatAsState(
        targetValue = transform.scale,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "vf_scale"
    )
    val animatedShiftXFraction by animateFloatAsState(
        targetValue = transform.translationXFraction,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "vf_shift_x"
    )
    val animatedShiftYFraction by animateFloatAsState(
        targetValue = transform.translationYFraction,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "vf_shift_y"
    )

    // Outer Instax metallic/satin lens barrel housing around the viewfinder glass
    Box(
        modifier = modifier
            .aspectRatio(geometry.photoAspect)
            .shadow(10.dp, RoundedCornerShape(20.dp), clip = false)
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(palette.lensRingBevel, palette.lensRingOuter)
                )
            )
            .border(1.5.dp, palette.controlBorder, RoundedCornerShape(20.dp))
            .padding(7.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.lensRingInner)
            .padding(4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
        ) {
            val density = LocalDensity.current
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }

            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = animatedScale
                        scaleY = animatedScale
                        translationX = widthPx * animatedShiftXFraction
                        translationY = heightPx * animatedShiftYFraction
                    },
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        onPreviewViewReady(this)
                    }
                }
            )

            // Clear optical viewfinder glass overlay: subtle rim tunnel vignette, glass sheen,
            // and Instax OVF parallax framing marks
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Transparent,
                            Color.Transparent,
                            Color(0x36050505)
                        ),
                        center = Offset(w * 0.5f, h * 0.5f),
                        radius = maxOf(w, h) * 0.72f
                    )
                )

                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0x14FFFFFF),
                            Color.Transparent,
                            Color.Transparent
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(w * 0.44f, h * 0.34f)
                    )
                )

                val bracketColor = Color(0x70F5F2EA)
                val strokePx = 1.4.dp.toPx()
                val insetX = w * 0.08f
                val insetY = h * 0.08f
                val arm = minOf(w, h) * 0.07f

                drawLine(bracketColor, Offset(insetX, insetY), Offset(insetX + arm, insetY), strokePx)
                drawLine(bracketColor, Offset(insetX, insetY), Offset(insetX, insetY + arm), strokePx)
                drawLine(bracketColor, Offset(w - insetX, insetY), Offset(w - insetX - arm, insetY), strokePx)
                drawLine(bracketColor, Offset(w - insetX, insetY), Offset(w - insetX, insetY + arm), strokePx)
                drawLine(bracketColor, Offset(insetX, h - insetY), Offset(insetX + arm, h - insetY), strokePx)
                drawLine(bracketColor, Offset(insetX, h - insetY), Offset(insetX, h - insetY - arm), strokePx)
                drawLine(bracketColor, Offset(w - insetX, h - insetY), Offset(w - insetX - arm, h - insetY), strokePx)
                drawLine(bracketColor, Offset(w - insetX, h - insetY), Offset(w - insetX, h - insetY - arm), strokePx)

                // Parallax correction tick
                val pxMarkX = insetX + w * 0.045f
                val pyMarkY = insetY + h * 0.045f
                drawLine(Color(0x4AF5F2EA), Offset(pxMarkX, pyMarkY), Offset(pxMarkX + arm * 0.6f, pyMarkY), strokePx)
                drawLine(Color(0x4AF5F2EA), Offset(pxMarkX, pyMarkY), Offset(pxMarkX, pyMarkY + arm * 0.6f), strokePx)

                drawCircle(
                    color = Color(0x5CF5F2EA),
                    radius = minOf(w, h) * 0.036f,
                    center = Offset(w * 0.5f, h * 0.5f),
                    style = Stroke(width = 1.2.dp.toPx())
                )

                drawRect(
                    color = Color(0x32000000),
                    topLeft = Offset.Zero,
                    size = Size(w, h),
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }
    }
}
