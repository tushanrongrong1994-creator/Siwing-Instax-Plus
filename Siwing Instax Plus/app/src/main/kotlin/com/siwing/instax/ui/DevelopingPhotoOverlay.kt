package com.siwing.instax.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siwing.instax.imaging.ChemicalDevelopmentCurve
import com.siwing.instax.imaging.DevelopmentVisualParams
import com.siwing.instax.imaging.InstaxCardGeometry
import com.siwing.instax.ui.theme.InstaxAmberAccent
import com.siwing.instax.ui.theme.InstaxChassisBorder
import com.siwing.instax.ui.theme.InstaxChassisSurface
import com.siwing.instax.ui.theme.InstaxGreenAccent
import com.siwing.instax.ui.theme.InstaxPaperCream
import com.siwing.instax.ui.theme.InstaxTextPrimary
import com.siwing.instax.ui.theme.InstaxTextSecondary
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Displays the physical Instax ejection slot, slides out either an Instax Mini (portrait) or
 * Instax Wide (landscape) print over ~1.5s, and renders the 15s chemical development curve.
 */
@Composable
fun DevelopingPhotoOverlay(
    sessionId: String,
    cardBitmap: Bitmap,
    effectiveElapsedMs: Long,
    isDeveloped: Boolean,
    isShakingBoostActive: Boolean,
    onEjectionStarted: () -> Unit,
    onShakeDetected: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val cardImage: ImageBitmap = remember(sessionId, cardBitmap) { cardBitmap.asImageBitmap() }
    val geometry = remember(cardImage.width, cardImage.height) {
        InstaxCardGeometry.forBitmapSize(cardImage.width, cardImage.height)
    }

    val ejectProgress = remember(sessionId) { Animatable(0f) }

    LaunchedEffect(sessionId) {
        onEjectionStarted()
        ejectProgress.snapTo(0f)
        ejectProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 1500, easing = FastOutSlowInEasing)
        )
    }

    DisposableEffect(sessionId, isDeveloped) {
        if (isDeveloped) {
            onDispose { }
        } else {
            val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            val accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val ax = event.values[0]
                    val ay = event.values[1]
                    val az = event.values[2]
                    val magnitude = sqrt(ax * ax + ay * ay + az * az)
                    val linearDelta = abs(magnitude - SensorManager.GRAVITY_EARTH)
                    if (linearDelta > 4.2f) {
                        onShakeDetected()
                    }
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            if (accelSensor != null) {
                sensorManager.registerListener(listener, accelSensor, SensorManager.SENSOR_DELAY_UI)
            }
            onDispose {
                sensorManager?.unregisterListener(listener)
            }
        }
    }

    val visualParams = remember(effectiveElapsedMs) {
        ChemicalDevelopmentCurve.computeVisualParams(effectiveElapsedMs)
    }
    val remainingSec = remember(effectiveElapsedMs, isDeveloped) {
        if (isDeveloped) 0
        else ceil(((ChemicalDevelopmentCurve.TOTAL_DURATION_MS - effectiveElapsedMs).coerceAtLeast(0L)) / 1000.0).toInt()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEB0E0D0C))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (ejectProgress.value >= 0.95f && isDeveloped) {
                    onDismiss()
                }
            }
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        if (isLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    EjectionSlotBar(widthFraction = 0.72f)

                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clipToBounds(),
                        contentAlignment = Alignment.Center
                    ) {
                        val trackHeightPx = constraints.maxHeight.toFloat()
                        val progress = ejectProgress.value
                        InstaxDevelopingCard(
                            cardImage = cardImage,
                            geometry = geometry,
                            visualParams = visualParams,
                            modifier = Modifier
                                .fillMaxHeight(0.88f)
                                .aspectRatio(geometry.cardAspect)
                                .graphicsLayer {
                                    val hiddenOffset = -(size.height + trackHeightPx * 0.16f)
                                    translationY = hiddenOffset * (1f - progress)
                                }
                        )
                    }
                }

                Column(
                    modifier = Modifier.width(220.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    DevelopmentStatusPill(isDeveloped, isShakingBoostActive, remainingSec)
                    DevelopmentDismissButton(
                        visible = ejectProgress.value >= 0.85f,
                        isDeveloped = isDeveloped,
                        onDismiss = onDismiss
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                EjectionSlotBar(widthFraction = 0.86f)

                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds(),
                    contentAlignment = Alignment.Center
                ) {
                    val trackHeightPx = constraints.maxHeight.toFloat()
                    val progress = ejectProgress.value

                    InstaxDevelopingCard(
                        cardImage = cardImage,
                        geometry = geometry,
                        visualParams = visualParams,
                        modifier = Modifier
                            .fillMaxWidth(0.84f)
                            .aspectRatio(geometry.cardAspect)
                            .graphicsLayer {
                                val hiddenOffset = -(size.height + trackHeightPx * 0.16f)
                                translationY = hiddenOffset * (1f - progress)
                            }
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                DevelopmentStatusPill(isDeveloped, isShakingBoostActive, remainingSec)
                Spacer(modifier = Modifier.height(12.dp))
                DevelopmentDismissButton(
                    visible = ejectProgress.value >= 0.85f,
                    isDeveloped = isDeveloped,
                    onDismiss = onDismiss
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun EjectionSlotBar(widthFraction: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth(widthFraction)
            .height(16.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF060606))
            .border(1.dp, Color(0xFF3A3631), RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0xFF1D1B18))
        )
    }
}

@Composable
private fun DevelopmentStatusPill(
    isDeveloped: Boolean,
    isShakingBoostActive: Boolean,
    remainingSec: Int
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(24.dp))
            .background(InstaxChassisSurface)
            .border(1.dp, InstaxChassisBorder, RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val dotColor = when {
            isDeveloped -> InstaxGreenAccent
            isShakingBoostActive -> InstaxAmberAccent
            else -> InstaxPaperCream.copy(alpha = 0.7f)
        }
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        val statusText = when {
            isDeveloped -> "显影完成 · 已存入系统相册"
            isShakingBoostActive -> "摇晃加速显影中 (${remainingSec}s)"
            else -> "显影中 ${remainingSec}s · 轻晃加速"
        }
        Text(
            text = statusText,
            color = InstaxTextPrimary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun DevelopmentDismissButton(
    visible: Boolean,
    isDeveloped: Boolean,
    onDismiss: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(250)),
        exit = fadeOut(tween(150))
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(if (isDeveloped) InstaxPaperCream else Color(0xFF2B2824))
                .clickable { onDismiss() }
                .padding(horizontal = 24.dp, vertical = 11.dp)
        ) {
            Text(
                text = if (isDeveloped) "继续拍摄" else "收起并继续拍摄",
                color = if (isDeveloped) Color(0xFF161513) else InstaxTextSecondary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun InstaxDevelopingCard(
    cardImage: ImageBitmap,
    geometry: InstaxCardGeometry,
    visualParams: DevelopmentVisualParams,
    modifier: Modifier = Modifier
) {
    val colorFilter = remember(visualParams.saturation, visualParams.contrast) {
        val sat = visualParams.saturation
        val con = visualParams.contrast
        val satMatrix = ColorMatrix().apply { setToSaturation(sat) }
        val offset = 128f * (1f - con)
        val conMatrix = ColorMatrix(
            floatArrayOf(
                con, 0f, 0f, 0f, offset,
                0f, con, 0f, 0f, offset,
                0f, 0f, con, 0f, offset,
                0f, 0f, 0f, 1f, 0f
            )
        )
        satMatrix.timesAssign(conMatrix)
        ColorFilter.colorMatrix(satMatrix)
    }

    Box(
        modifier = modifier
            .shadow(18.dp, RoundedCornerShape(8.dp), clip = false)
            .clip(RoundedCornerShape(8.dp))
            .background(InstaxPaperCream)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            drawImage(
                image = cardImage,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(cardImage.width, cardImage.height),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(w.roundToInt(), h.roundToInt())
            )

            if (visualParams.revealProgress < 0.999f) {
                val leftFrac = geometry.frameLeft.toFloat() / geometry.cardWidth
                val topFrac = geometry.frameTop.toFloat() / geometry.cardHeight
                val winWFrac = geometry.imageWidth.toFloat() / geometry.cardWidth
                val winHFrac = geometry.imageHeight.toFloat() / geometry.cardHeight

                val dstLeft = (w * leftFrac).roundToInt()
                val dstTop = (h * topFrac).roundToInt()
                val dstW = (w * winWFrac).roundToInt()
                val dstH = (h * winHFrac).roundToInt()

                drawImage(
                    image = cardImage,
                    srcOffset = IntOffset(geometry.frameLeft, geometry.frameTop),
                    srcSize = IntSize(geometry.imageWidth, geometry.imageHeight),
                    dstOffset = IntOffset(dstLeft, dstTop),
                    dstSize = IntSize(dstW, dstH),
                    colorFilter = colorFilter
                )

                drawRect(
                    color = Color(0xFFE3EBE0).copy(alpha = visualParams.emulsionVeilAlpha),
                    topLeft = Offset(dstLeft.toFloat(), dstTop.toFloat()),
                    size = androidx.compose.ui.geometry.Size(dstW.toFloat(), dstH.toFloat())
                )

                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFFB7C9B4).copy(alpha = visualParams.emulsionTintAlpha),
                            Color(0xFFDCE4D8).copy(alpha = visualParams.emulsionTintAlpha * 0.8f)
                        ),
                        startY = dstTop.toFloat(),
                        endY = (dstTop + dstH).toFloat()
                    ),
                    topLeft = Offset(dstLeft.toFloat(), dstTop.toFloat()),
                    size = androidx.compose.ui.geometry.Size(dstW.toFloat(), dstH.toFloat())
                )
            }
        }
    }
}
