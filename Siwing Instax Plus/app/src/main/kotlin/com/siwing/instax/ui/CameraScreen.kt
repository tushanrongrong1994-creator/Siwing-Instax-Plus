package com.siwing.instax.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Surface
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.siwing.instax.data.InstaxBodyColor
import com.siwing.instax.data.InstaxFormat
import com.siwing.instax.data.InstaxPhotoItem
import com.siwing.instax.ui.theme.InstaxAmberAccent
import com.siwing.instax.ui.theme.InstaxCameraPalette
import com.siwing.instax.ui.theme.InstaxChassisBlack
import com.siwing.instax.ui.theme.InstaxGreenAccent
import com.siwing.instax.ui.theme.InstaxPalettes
import com.siwing.instax.ui.theme.InstaxPaperCream
import com.siwing.instax.ui.theme.InstaxRedAccent
import com.siwing.instax.ui.theme.InstaxTextPrimary
import com.siwing.instax.ui.theme.InstaxTextSecondary
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun CameraScreen(
    viewModel: CameraViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsState()
    val palette = remember(uiState.bodyColor) { InstaxPalettes.forBodyColor(uiState.bodyColor) }
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val requiredPermissions = remember {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            arrayOf(Manifest.permission.CAMERA, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            arrayOf(Manifest.permission.CAMERA)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasCameraPermission = results[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(requiredPermissions)
        }
    }

    val activity = remember(context) { context.findActivity() }

    // Automatically rotate screen between portrait (Mini / SQUARE) and landscape (Wide)
    LaunchedEffect(uiState.filmFormat) {
        activity?.requestedOrientation = when (uiState.filmFormat) {
            InstaxFormat.MINI, InstaxFormat.SQUARE -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            InstaxFormat.WIDE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    // Adapt status/navigation bar icons cleanly to light vs dark Instax camera chassis
    LaunchedEffect(palette.isLightChassis, palette.chassisTop) {
        val componentActivity = activity as? ComponentActivity ?: return@LaunchedEffect
        val barColor = Color.Transparent.toArgb()
        if (palette.isLightChassis) {
            componentActivity.enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.light(barColor, barColor),
                navigationBarStyle = SystemBarStyle.light(barColor, barColor)
            )
        } else {
            componentActivity.enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(barColor),
                navigationBarStyle = SystemBarStyle.dark(barColor)
            )
        }
    }

    // Keep CameraX targetRotation synced with live display orientation (including 180° flips in Wide)
    DisposableEffect(context, hasCameraPermission) {
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                val rot = currentDisplayRotation(activity)
                viewModel.updateDisplayRotation(rot)
            }
        }
        displayManager?.registerDisplayListener(listener, null)
        onDispose {
            displayManager?.unregisterDisplayListener(listener)
        }
    }

    // Refresh photo stack whenever user returns from System Gallery so externally deleted photos vanish
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSavedPhotos()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(configuration.orientation, hasCameraPermission) {
        if (hasCameraPermission) {
            // Allow window rotation transition to settle, then rebind CameraX for the new PreviewView & targetRotation
            kotlinx.coroutines.delay(100L)
            viewModel.bindCamera(lifecycleOwner, currentDisplayRotation(activity))
        }
    }

    // Temporarily boost screen brightness during front-camera fill flash
    DisposableEffect(uiState.screenFlashActive) {
        val window = activity?.window
        val previousBrightness = window?.attributes?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        if (uiState.screenFlashActive && window != null) {
            val params = window.attributes
            params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
            window.attributes = params
        }
        onDispose {
            if (uiState.screenFlashActive && window != null) {
                val params = window.attributes
                params.screenBrightness = previousBrightness
                window.attributes = params
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(palette.chassisTop, palette.chassisBase, palette.chassisBottom)
                )
            )
    ) {
        if (!hasCameraPermission) {
            CameraPermissionPrompt(
                palette = palette,
                onRequestPermission = { permissionLauncher.launch(requiredPermissions) }
            )
        } else {
            if (isLandscape) {
                InstaxWideLandscapeBody(
                    uiState = uiState,
                    palette = palette,
                    onAttachPreview = viewModel::attachPreviewView,
                    onToggleFlash = viewModel::toggleFlash,
                    onToggleFocalCrop = viewModel::toggleFocalCropMode,
                    onSelectFormat = viewModel::setFilmFormat,
                    onSelectBodyColor = viewModel::setBodyColor,
                    onOpenGallery = viewModel::openGalleryOverlay,
                    onCaptureClick = viewModel::capturePhoto,
                    onSwitchCamera = viewModel::toggleFrontBackCamera
                )
            } else {
                InstaxMiniPortraitBody(
                    uiState = uiState,
                    palette = palette,
                    onAttachPreview = viewModel::attachPreviewView,
                    onToggleFlash = viewModel::toggleFlash,
                    onToggleFocalCrop = viewModel::toggleFocalCropMode,
                    onSelectFormat = viewModel::setFilmFormat,
                    onSelectBodyColor = viewModel::setBodyColor,
                    onOpenGallery = viewModel::openGalleryOverlay,
                    onCaptureClick = viewModel::capturePhoto,
                    onSwitchCamera = viewModel::toggleFrontBackCamera
                )
            }
        }

        // Front-camera / no-LED screen fill-flash overlay
        AnimatedVisibility(
            visible = uiState.screenFlashActive,
            enter = fadeIn(tween(60)),
            exit = fadeOut(tween(180))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFFFFBF0))
            )
        }

        val activeSession = uiState.developingSession
        if (uiState.showDevelopingOverlay && activeSession != null) {
            DevelopingPhotoOverlay(
                sessionId = activeSession.photoItem.id,
                cardBitmap = activeSession.cardBitmap,
                effectiveElapsedMs = activeSession.effectiveElapsedMs,
                isDeveloped = activeSession.isDeveloped,
                isShakingBoostActive = activeSession.isShakingBoostActive,
                onEjectionStarted = viewModel::notifyEjectionAnimationStarted,
                onShakeDetected = viewModel::notifyShakeDetected,
                onDismiss = viewModel::dismissDevelopingOverlay
            )
        }

        if (uiState.showGalleryOverlay) {
            InstaxGalleryOverlay(
                photos = uiState.photos,
                activeDevelopingId = activeSession?.photoItem?.id,
                activeDevelopingElapsedMs = activeSession?.effectiveElapsedMs ?: 0L,
                statusMessage = uiState.galleryStatusMessage,
                onDownloadPhoto = viewModel::downloadPhoto,
                onDeletePhoto = viewModel::deletePhoto,
                onDismiss = viewModel::closeGalleryOverlay
            )
        }
    }
}

@Composable
private fun InstaxMiniPortraitBody(
    uiState: CameraUiState,
    palette: InstaxCameraPalette,
    onAttachPreview: (androidx.camera.view.PreviewView) -> Unit,
    onToggleFlash: () -> Unit,
    onToggleFocalCrop: () -> Unit,
    onSelectFormat: (InstaxFormat) -> Unit,
    onSelectBodyColor: (InstaxBodyColor) -> Unit,
    onOpenGallery: () -> Unit,
    onCaptureClick: () -> Unit,
    onSwitchCamera: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top camera plate: film ejection slot + tricolor stripe + flash window + format/focal toggles
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            InstaxEjectionSlit(widthFraction = 0.56f)
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    InstaxFlashWindowButton(
                        isFlashEnabled = uiState.isFlashEnabled,
                        palette = palette,
                        onClick = onToggleFlash
                    )
                    FujiTricolorStripe(isVertical = true)
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilmFormatSelector(
                        filmFormat = uiState.filmFormat,
                        palette = palette,
                        onSelectFormat = onSelectFormat
                    )
                    FocalModeButton(
                        isClassic35mmCrop = uiState.isClassic35mmCrop,
                        equivFocalMm = uiState.opticalSpecs.equivFocalLengthMm,
                        palette = palette,
                        onClick = onToggleFocalCrop
                    )
                }
            }
        }

        // Center hero: Instax Mini 3:4 viewfinder inside realistic camera lens barrel bezel
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            InstaxOpticalViewfinder(
                filmFormat = uiState.filmFormat,
                cropFactor = uiState.cropFactor,
                isFrontCamera = uiState.useFrontCamera,
                palette = palette,
                onPreviewViewReady = onAttachPreview,
                modifier = Modifier.fillMaxWidth(0.90f)
            )

            uiState.cameraErrorMessage?.let { errorMsg ->
                CameraErrorToast(errorMsg, Modifier.align(Alignment.Center))
            }
        }

        // Camera body color swatches
        BodyColorSwatchBar(
            selectedColor = uiState.bodyColor,
            palette = palette,
            onSelectColor = onSelectBodyColor,
            compact = false
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Bottom control deck: Film Pack Stack + Physical Shutter Plunger + Front/Rear Switch
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StackedPhotoCornerButton(
                photos = uiState.photos,
                filmFormat = uiState.filmFormat,
                isDeveloping = uiState.developingSession?.isDeveloped == false,
                palette = palette,
                onClick = onOpenGallery
            )

            InstaxShutterButton(
                enabled = !uiState.isCapturing,
                palette = palette,
                onClick = onCaptureClick
            )

            CameraFlipButton(
                enabled = uiState.opticalSpecs.hasFrontCamera && uiState.opticalSpecs.hasBackCamera,
                palette = palette,
                onClick = onSwitchCamera
            )
        }
    }
}

@Composable
private fun InstaxWideLandscapeBody(
    uiState: CameraUiState,
    palette: InstaxCameraPalette,
    onAttachPreview: (androidx.camera.view.PreviewView) -> Unit,
    onToggleFlash: () -> Unit,
    onToggleFocalCrop: () -> Unit,
    onSelectFormat: (InstaxFormat) -> Unit,
    onSelectBodyColor: (InstaxBodyColor) -> Unit,
    onOpenGallery: () -> Unit,
    onCaptureClick: () -> Unit,
    onSwitchCamera: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Left camera chassis wing: Flash + Heritage stripe + Body Color Swatches + Wide Photo Stack
        Column(
            modifier = Modifier
                .width(148.dp)
                .fillMaxHeight()
                .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                InstaxFlashWindowButton(
                    isFlashEnabled = uiState.isFlashEnabled,
                    palette = palette,
                    onClick = onToggleFlash
                )
                FujiTricolorStripe(isVertical = false)
            }

            BodyColorSwatchBar(
                selectedColor = uiState.bodyColor,
                palette = palette,
                onSelectColor = onSelectBodyColor,
                compact = true
            )

            StackedPhotoCornerButton(
                photos = uiState.photos,
                filmFormat = uiState.filmFormat,
                isDeveloping = uiState.developingSession?.isDeveloped == false,
                palette = palette,
                onClick = onOpenGallery
            )
        }

        // Center hero: Wide ejection slot + 16:10 landscape optical viewfinder in lens barrel ring
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            InstaxEjectionSlit(widthFraction = 0.65f)
            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                InstaxOpticalViewfinder(
                    filmFormat = uiState.filmFormat,
                    cropFactor = uiState.cropFactor,
                    isFrontCamera = uiState.useFrontCamera,
                    palette = palette,
                    onPreviewViewReady = onAttachPreview,
                    modifier = Modifier.fillMaxHeight(0.95f)
                )

                uiState.cameraErrorMessage?.let { errorMsg ->
                    CameraErrorToast(errorMsg, Modifier.align(Alignment.Center))
                }
            }
        }

        // Right camera grip wing: Format switch + Focal crop + Large Shutter Button + Flip camera
        Column(
            modifier = Modifier
                .width(160.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(24.dp))
                .background(palette.chassisBottom.copy(alpha = 0.55f))
                .border(1.dp, palette.controlBorder.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
                .padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilmFormatSelector(
                    filmFormat = uiState.filmFormat,
                    palette = palette,
                    onSelectFormat = onSelectFormat
                )
                FocalModeButton(
                    isClassic35mmCrop = uiState.isClassic35mmCrop,
                    equivFocalMm = uiState.opticalSpecs.equivFocalLengthMm,
                    palette = palette,
                    onClick = onToggleFocalCrop
                )
            }

            InstaxShutterButton(
                enabled = !uiState.isCapturing,
                palette = palette,
                onClick = onCaptureClick
            )

            CameraFlipButton(
                enabled = uiState.opticalSpecs.hasFrontCamera && uiState.opticalSpecs.hasBackCamera,
                palette = palette,
                onClick = onSwitchCamera
            )
        }
    }
}

@Composable
private fun InstaxEjectionSlit(widthFraction: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth(widthFraction)
            .height(7.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xFF100F0E))
            .border(0.75.dp, Color(0xFF47423B), RoundedCornerShape(4.dp))
    )
}

@Composable
private fun FujiTricolorStripe(isVertical: Boolean) {
    if (isVertical) {
        Row(
            modifier = Modifier
                .height(22.dp)
                .clip(RoundedCornerShape(3.dp)),
            horizontalArrangement = Arrangement.spacedBy(1.5.dp)
        ) {
            Box(Modifier.width(3.5.dp).fillMaxHeight().background(InstaxRedAccent))
            Box(Modifier.width(3.5.dp).fillMaxHeight().background(InstaxAmberAccent))
            Box(Modifier.width(3.5.dp).fillMaxHeight().background(InstaxGreenAccent))
        }
    } else {
        Column(
            modifier = Modifier
                .width(30.dp)
                .clip(RoundedCornerShape(3.dp)),
            verticalArrangement = Arrangement.spacedBy(1.5.dp)
        ) {
            Box(Modifier.height(3.5.dp).fillMaxWidth().background(InstaxRedAccent))
            Box(Modifier.height(3.5.dp).fillMaxWidth().background(InstaxAmberAccent))
            Box(Modifier.height(3.5.dp).fillMaxWidth().background(InstaxGreenAccent))
        }
    }
}

@Composable
private fun InstaxFlashWindowButton(
    isFlashEnabled: Boolean,
    palette: InstaxCameraPalette,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (isFlashEnabled) InstaxAmberAccent else palette.controlSurface)
            .border(
                width = 1.dp,
                color = if (isFlashEnabled) Color(0xFFC27B18) else palette.controlBorder,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(role = Role.Switch, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = if (isFlashEnabled) "闪光灯强制开启" else "闪光灯关闭"
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Stylized physical xenon flash bulb glass window
        Box(
            modifier = Modifier
                .width(16.dp)
                .height(14.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(if (isFlashEnabled) Color(0xFFFFF5D4) else Color(0xFF33302B))
                .border(0.75.dp, Color(0xFF6B655B), RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isFlashEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                contentDescription = null,
                tint = if (isFlashEnabled) Color(0xFF7B4A04) else Color(0xFFA9A297),
                modifier = Modifier.size(11.dp)
            )
        }
        Text(
            text = if (isFlashEnabled) "闪光 ON" else "闪光 OFF",
            color = if (isFlashEnabled) Color(0xFF1F180D) else palette.onChassisText,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun FilmFormatSelector(
    filmFormat: InstaxFormat,
    palette: InstaxCameraPalette,
    onSelectFormat: (InstaxFormat) -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(palette.controlSurface)
            .border(1.dp, palette.controlBorder, RoundedCornerShape(16.dp))
            .padding(2.5.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FormatPillItem(
            label = "Mini",
            selected = filmFormat == InstaxFormat.MINI,
            palette = palette,
            contentDesc = "Mini 竖屏拍立得模式",
            onClick = { onSelectFormat(InstaxFormat.MINI) }
        )
        FormatPillItem(
            label = "SQ",
            selected = filmFormat == InstaxFormat.SQUARE,
            palette = palette,
            contentDesc = "SQUARE 正方形拍立得模式",
            onClick = { onSelectFormat(InstaxFormat.SQUARE) }
        )
        FormatPillItem(
            label = "宽幅",
            selected = filmFormat == InstaxFormat.WIDE,
            palette = palette,
            contentDesc = "宽幅横屏拍立得模式",
            onClick = { onSelectFormat(InstaxFormat.WIDE) }
        )
    }
}

@Composable
private fun FormatPillItem(
    label: String,
    selected: Boolean,
    palette: InstaxCameraPalette,
    contentDesc: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(13.dp))
            .background(if (selected) palette.pillActiveBg else Color.Transparent)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 7.5.dp, vertical = 5.dp)
            .semantics { contentDescription = contentDesc }
    ) {
        Text(
            text = label,
            color = if (selected) palette.pillActiveText else palette.onChassisSecondary,
            fontSize = 10.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun FocalModeButton(
    isClassic35mmCrop: Boolean,
    equivFocalMm: Float,
    palette: InstaxCameraPalette,
    onClick: () -> Unit
) {
    val nativeLabel = "${equivFocalMm.roundToInt()}mm"
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(palette.controlSurface)
            .border(
                width = 1.dp,
                color = if (isClassic35mmCrop) palette.onChassisText.copy(alpha = 0.45f) else palette.controlBorder,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(role = Role.Switch, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.5.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = if (isClassic35mmCrop) "35mm 经典裁切" else "原生不裁切"
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(if (isClassic35mmCrop) palette.onChassisText else palette.onChassisSecondary)
        )
        Text(
            text = if (isClassic35mmCrop) "35mm" else "原生 $nativeLabel",
            color = palette.onChassisText,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun BodyColorSwatchBar(
    selectedColor: InstaxBodyColor,
    palette: InstaxCameraPalette,
    onSelectColor: (InstaxBodyColor) -> Unit,
    compact: Boolean
) {
    val dotSize = if (compact) 20.dp else 24.dp
    val spacing = if (compact) 6.dp else 9.dp
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing)
    ) {
        InstaxBodyColor.entries.forEach { colorOption ->
            val swatchPalette = remember(colorOption) { InstaxPalettes.forBodyColor(colorOption) }
            val isSelected = colorOption == selectedColor
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(swatchPalette.swatchColor)
                    .border(
                        width = if (isSelected) 2.5.dp else 1.dp,
                        color = if (isSelected) palette.onChassisText else palette.controlBorder,
                        shape = CircleShape
                    )
                    .clickable(role = Role.RadioButton) { onSelectColor(colorOption) }
                    .semantics { contentDescription = "机身颜色 ${colorOption.displayName}" }
            )
        }
    }
}

@Composable
private fun InstaxShutterButton(
    enabled: Boolean,
    palette: InstaxCameraPalette,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1.0f,
        animationSpec = tween(durationMillis = 80),
        label = "shutter_scale"
    )

    Box(
        modifier = Modifier
            .size(78.dp)
            .scale(scale)
            .shadow(8.dp, CircleShape, clip = false)
            .clip(CircleShape)
            .background(palette.lensRingInner)
            .border(3.dp, palette.shutterBezel, CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics { contentDescription = "快门拍照" },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(CircleShape)
                .background(if (enabled) palette.shutterPlunger else Color(0xFF9E998E))
                .border(2.dp, palette.controlBorder, CircleShape)
        )
    }
}

@Composable
private fun CameraFlipButton(
    enabled: Boolean,
    palette: InstaxCameraPalette,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(50.dp)
            .clip(CircleShape)
            .background(palette.controlSurface)
            .border(1.2.dp, palette.controlBorder, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Cameraswitch,
            contentDescription = "切换前后摄像头",
            tint = if (enabled) palette.onChassisText else palette.onChassisSecondary.copy(alpha = 0.4f),
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun StackedPhotoCornerButton(
    photos: List<InstaxPhotoItem>,
    filmFormat: InstaxFormat,
    isDeveloping: Boolean,
    palette: InstaxCameraPalette,
    onClick: () -> Unit
) {
    val latest = photos.firstOrNull()
    var thumbBitmap by remember(latest?.id) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(latest?.file?.absolutePath) {
        if (latest == null) {
            thumbBitmap = null
        } else {
            thumbBitmap = withContext(Dispatchers.IO) {
                runCatching {
                    val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
                    BitmapFactory.decodeFile(latest.file.absolutePath, opts)
                }.getOrNull()
            }
        }
    }

    val (cardW, cardH) = when (filmFormat) {
        InstaxFormat.MINI -> 36.dp to 52.dp
        InstaxFormat.SQUARE -> 42.dp to 50.dp
        InstaxFormat.WIDE -> 50.dp to 40.dp
    }

    Box(
        modifier = Modifier
            .size(62.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "查看已拍摄相纸" },
        contentAlignment = Alignment.Center
    ) {
        if (photos.size >= 2) {
            Box(
                modifier = Modifier
                    .width(cardW - 2.dp)
                    .height(cardH - 2.dp)
                    .offset(x = (-4).dp, y = (-2).dp)
                    .rotate(-8f)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xFFDCD8CE))
                    .border(0.8.dp, palette.controlBorder, RoundedCornerShape(3.dp))
            )
        }

        Box(
            modifier = Modifier
                .width(cardW)
                .height(cardH)
                .rotate(if (photos.isEmpty()) 0f else 4f)
                .shadow(4.dp, RoundedCornerShape(3.dp), clip = false)
                .clip(RoundedCornerShape(3.dp))
                .background(if (photos.isEmpty()) palette.controlSurface else InstaxPaperCream)
                .border(1.dp, palette.controlBorder, RoundedCornerShape(3.dp)),
            contentAlignment = Alignment.Center
        ) {
            val loaded = thumbBitmap
            if (loaded != null) {
                Image(
                    bitmap = loaded.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.PhotoLibrary,
                    contentDescription = null,
                    tint = palette.onChassisSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (isDeveloping) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(InstaxAmberAccent)
                    .border(1.5.dp, palette.chassisBase, CircleShape)
            )
        }
    }
}

@Composable
private fun CameraErrorToast(errorMsg: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xCC1C1B19))
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(
            text = errorMsg,
            color = InstaxTextPrimary,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun CameraPermissionPrompt(
    palette: InstaxCameraPalette,
    onRequestPermission: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Siwing Instax",
                color = palette.onChassisText,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "需要相机权限以开启光学取景与拍立得显影功能",
                color = palette.onChassisSecondary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onRequestPermission,
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.pillActiveBg,
                    contentColor = palette.pillActiveText
                ),
                shape = RoundedCornerShape(24.dp)
            ) {
                Text(
                    text = "授予相机权限",
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
        }
    }
}

private fun currentDisplayRotation(activity: Activity?): Int {
    if (activity == null) return Surface.ROTATION_0
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        activity.display?.rotation ?: Surface.ROTATION_0
    } else {
        @Suppress("DEPRECATION")
        activity.windowManager.defaultDisplay?.rotation ?: Surface.ROTATION_0
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
