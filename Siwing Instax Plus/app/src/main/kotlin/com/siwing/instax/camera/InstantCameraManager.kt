package com.siwing.instax.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.util.Log
import android.util.Size
import android.view.Surface
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt
import kotlinx.coroutines.suspendCancellableCoroutine

data class CameraOpticalSpecs(
    val equivFocalLengthMm: Float = FocalLengthCalculator.FALLBACK_EQUIV_MM,
    val hasHardwareFlash: Boolean = false,
    val hasBackCamera: Boolean = true,
    val hasFrontCamera: Boolean = false,
    val isFrontCamera: Boolean = false
)

data class CapturedRawJpeg(
    val jpegBytes: ByteArray,
    val rotationDegrees: Int,
    val isFrontCamera: Boolean,
    val flashUsed: Boolean
)

/**
 * Manages CameraX lifecycle binding using global continuous autofocus for reliable sharpness
 * across all Android 8+ Qualcomm and MediaTek devices, while bypassing over-sharpening and
 * excessive denoising via Camera2Interop.
 */
class InstantCameraManager(private val context: Context) {

    private var cameraProvider: ProcessCameraProvider? = null
    private var previewUseCase: Preview? = null
    private var imageCaptureUseCase: ImageCapture? = null
    private var boundCamera: Camera? = null
    private var previewViewRef: PreviewView? = null
    private var currentSpecs: CameraOpticalSpecs = CameraOpticalSpecs()

    private val captureExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    fun attachPreviewView(previewView: PreviewView) {
        previewViewRef = previewView
        previewUseCase?.surfaceProvider = previewView.surfaceProvider
    }

    fun updateTargetRotation(rotation: Int) {
        previewUseCase?.targetRotation = rotation
        imageCaptureUseCase?.targetRotation = rotation
    }

    @OptIn(ExperimentalCamera2Interop::class)
    suspend fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        useFrontCamera: Boolean,
        flashEnabled: Boolean,
        targetRotation: Int = Surface.ROTATION_0
    ): CameraOpticalSpecs {
        val provider = getOrLoadCameraProvider()
        val hasBack = runCatching { provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }.getOrDefault(false)
        val hasFront = runCatching { provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) }.getOrDefault(false)

        val actualFront = when {
            useFrontCamera && hasFront -> true
            !useFrontCamera && hasBack -> false
            hasBack -> false
            hasFront -> true
            else -> throw IllegalStateException("No camera hardware available on this device")
        }

        val selector = if (actualFront) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }

        val targetCameraInfo = selector.filter(provider.availableCameraInfos).firstOrNull()
        val capabilities = readHardwareCapabilities(targetCameraInfo)

        val previewResolutionSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .build()

        val captureResolutionSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(2880, 2160),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
            .build()

        val previewBuilder = Preview.Builder()
            .setResolutionSelector(previewResolutionSelector)
            .setTargetRotation(targetRotation)

        val captureBuilder = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setOutputFormat(ImageCapture.OUTPUT_FORMAT_JPEG)
            .setResolutionSelector(captureResolutionSelector)
            .setTargetRotation(targetRotation)
            .setFlashMode(
                if (flashEnabled && capabilities.hasHardwareFlash) {
                    ImageCapture.FLASH_MODE_ON
                } else {
                    ImageCapture.FLASH_MODE_OFF
                }
            )

        // Disable excessive computational edge-sharpening & noise reduction while keeping global AF active
        applyOpticalTextureOverrides(
            previewExtender = Camera2Interop.Extender(previewBuilder),
            captureExtender = Camera2Interop.Extender(captureBuilder),
            capabilities = capabilities
        )

        val preview = previewBuilder.build()
        val imageCapture = captureBuilder.build()

        previewViewRef?.let { pv ->
            preview.surfaceProvider = pv.surfaceProvider
        }

        provider.unbindAll()
        val camera = provider.bindToLifecycle(
            lifecycleOwner,
            selector,
            preview,
            imageCapture
        )

        // Enforce -0.5 EV highlight protection through CameraX ExposureControl so bright sunny scenes don't clip
        val exposureState = camera.cameraInfo.exposureState
        if (exposureState.isExposureCompensationSupported) {
            val step = exposureState.exposureCompensationStep.toFloat()
            if (step > 0f) {
                val range = exposureState.exposureCompensationRange
                val evIndex = (-0.5f / step).roundToInt().coerceIn(range.lower, range.upper)
                camera.cameraControl.setExposureCompensationIndex(evIndex)
            }
        }

        previewUseCase = preview
        imageCaptureUseCase = imageCapture
        boundCamera = camera

        val specs = CameraOpticalSpecs(
            equivFocalLengthMm = capabilities.equivFocalLengthMm,
            hasHardwareFlash = capabilities.hasHardwareFlash,
            hasBackCamera = hasBack,
            hasFrontCamera = hasFront,
            isFrontCamera = actualFront
        )
        currentSpecs = specs
        return specs
    }

    fun updateFlashMode(flashEnabled: Boolean) {
        val capture = imageCaptureUseCase ?: return
        capture.flashMode = if (flashEnabled && currentSpecs.hasHardwareFlash) {
            ImageCapture.FLASH_MODE_ON
        } else {
            ImageCapture.FLASH_MODE_OFF
        }
    }

    suspend fun captureJpeg(flashEnabled: Boolean): CapturedRawJpeg =
        suspendCancellableCoroutine { continuation ->
            val capture = imageCaptureUseCase
            if (capture == null) {
                continuation.resumeWithException(IllegalStateException("Camera is not bound yet"))
                return@suspendCancellableCoroutine
            }

            capture.takePicture(
                captureExecutor,
                object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) {
                        try {
                            val plane = image.planes.firstOrNull()
                            if (plane == null) {
                                continuation.resumeWithException(
                                    IllegalStateException("Captured image contains no JPEG buffer")
                                )
                                return
                            }
                            val buffer = plane.buffer
                            buffer.rewind()
                            val bytes = ByteArray(buffer.remaining())
                            buffer.get(bytes)
                            val rotation = image.imageInfo.rotationDegrees
                            if (continuation.isActive) {
                                continuation.resume(
                                    CapturedRawJpeg(
                                        jpegBytes = bytes,
                                        rotationDegrees = rotation,
                                        isFrontCamera = currentSpecs.isFrontCamera,
                                        flashUsed = flashEnabled
                                    )
                                )
                            }
                        } catch (t: Throwable) {
                            if (continuation.isActive) {
                                continuation.resumeWithException(t)
                            }
                        } finally {
                            image.close()
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(exception)
                        }
                    }
                }
            )
        }

    fun release() {
        runCatching { cameraProvider?.unbindAll() }
        captureExecutor.shutdown()
    }

    private suspend fun getOrLoadCameraProvider(): ProcessCameraProvider {
        cameraProvider?.let { return it }
        return suspendCancellableCoroutine { continuation ->
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener(
                {
                    try {
                        val provider = future.get()
                        cameraProvider = provider
                        if (continuation.isActive) continuation.resume(provider)
                    } catch (t: Throwable) {
                        if (continuation.isActive) continuation.resumeWithException(t)
                    }
                },
                ContextCompat.getMainExecutor(context)
            )
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun readHardwareCapabilities(cameraInfo: CameraInfo?): HardwareCapabilities {
        if (cameraInfo == null) return HardwareCapabilities()
        return try {
            val c2 = Camera2CameraInfo.from(cameraInfo)
            val focalLengths = c2.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
            val sensorSize = c2.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
            val equivMm = FocalLengthCalculator.computeEquivalent35mm(
                physicalFocalLengthMm = focalLengths?.firstOrNull(),
                sensorWidthMm = sensorSize?.width,
                sensorHeightMm = sensorSize?.height
            )
            val hasFlash = c2.getCameraCharacteristic(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            val afModes = c2.getCameraCharacteristic(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)
            val supportsContinuousAf = afModes?.contains(CameraCharacteristics.CONTROL_AF_MODE_CONTINUOUS_PICTURE) == true
            val edgeModes = c2.getCameraCharacteristic(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES)
            val supportsEdgeOff = edgeModes?.contains(CameraCharacteristics.EDGE_MODE_OFF) == true
            val nrModes = c2.getCameraCharacteristic(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES)
            val supportsNrOff = nrModes?.contains(CameraCharacteristics.NOISE_REDUCTION_MODE_OFF) == true
            val supportsNrMinimal = nrModes?.contains(CameraCharacteristics.NOISE_REDUCTION_MODE_MINIMAL) == true

            HardwareCapabilities(
                equivFocalLengthMm = equivMm,
                hasHardwareFlash = hasFlash,
                supportsContinuousAf = supportsContinuousAf,
                supportsEdgeOff = supportsEdgeOff,
                supportsNrOff = supportsNrOff,
                supportsNrMinimal = supportsNrMinimal
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Falling back to safe default camera capabilities", t)
            HardwareCapabilities()
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun applyOpticalTextureOverrides(
        previewExtender: Camera2Interop.Extender<Preview>,
        captureExtender: Camera2Interop.Extender<ImageCapture>,
        capabilities: HardwareCapabilities
    ) {
        if (capabilities.supportsContinuousAf) {
            previewExtender.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            )
            captureExtender.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            )
        }

        if (capabilities.supportsEdgeOff) {
            captureExtender.setCaptureRequestOption(
                CaptureRequest.EDGE_MODE,
                CaptureRequest.EDGE_MODE_OFF
            )
        }

        when {
            capabilities.supportsNrOff -> {
                captureExtender.setCaptureRequestOption(
                    CaptureRequest.NOISE_REDUCTION_MODE,
                    CaptureRequest.NOISE_REDUCTION_MODE_OFF
                )
            }
            capabilities.supportsNrMinimal -> {
                captureExtender.setCaptureRequestOption(
                    CaptureRequest.NOISE_REDUCTION_MODE,
                    CaptureRequest.NOISE_REDUCTION_MODE_MINIMAL
                )
            }
        }
    }

    private data class HardwareCapabilities(
        val equivFocalLengthMm: Float = FocalLengthCalculator.FALLBACK_EQUIV_MM,
        val hasHardwareFlash: Boolean = false,
        val supportsContinuousAf: Boolean = true,
        val supportsEdgeOff: Boolean = false,
        val supportsNrOff: Boolean = false,
        val supportsNrMinimal: Boolean = false
    )

    private companion object {
        const val TAG = "InstantCameraManager"
    }
}
