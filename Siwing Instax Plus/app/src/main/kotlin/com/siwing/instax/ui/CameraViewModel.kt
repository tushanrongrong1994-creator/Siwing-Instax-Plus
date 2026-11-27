package com.siwing.instax.ui

import android.app.Application
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import androidx.camera.view.PreviewView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.siwing.instax.camera.CameraOpticalSpecs
import com.siwing.instax.camera.FocalLengthCalculator
import com.siwing.instax.camera.InstantCameraManager
import com.siwing.instax.data.InstaxBodyColor
import com.siwing.instax.data.InstaxFormat
import com.siwing.instax.data.InstaxPhotoItem
import com.siwing.instax.data.InstaxPhotoRepository
import com.siwing.instax.data.InstaxPreferences
import com.siwing.instax.feedback.InstaxFeedbackController
import com.siwing.instax.imaging.ChemicalDevelopmentCurve
import com.siwing.instax.imaging.InstaxImageProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DevelopingPhotoSession(
    val photoItem: InstaxPhotoItem,
    val cardBitmap: Bitmap,
    val effectiveElapsedMs: Long = 0L,
    val isDeveloped: Boolean = false,
    val isShakingBoostActive: Boolean = false,
    val savedToGallery: Boolean = false
)

data class CameraUiState(
    val isFlashEnabled: Boolean = false,
    val isClassic35mmCrop: Boolean = true,
    val useFrontCamera: Boolean = false,
    val filmFormat: InstaxFormat = InstaxFormat.MINI,
    val bodyColor: InstaxBodyColor = InstaxBodyColor.CREAM_WHITE,
    val opticalSpecs: CameraOpticalSpecs = CameraOpticalSpecs(),
    val cropFactor: Float = FocalLengthCalculator.computeCropFactor(
        FocalLengthCalculator.FALLBACK_EQUIV_MM,
        true
    ),
    val isCapturing: Boolean = false,
    val screenFlashActive: Boolean = false,
    val photos: List<InstaxPhotoItem> = emptyList(),
    val developingSession: DevelopingPhotoSession? = null,
    val showDevelopingOverlay: Boolean = false,
    val showGalleryOverlay: Boolean = false,
    val galleryStatusMessage: String? = null,
    val cameraErrorMessage: String? = null
)

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = InstaxPreferences(application)
    private val repository = InstaxPhotoRepository(application)
    private val cameraManager = InstantCameraManager(application)
    private val feedback = InstaxFeedbackController(application)

    private val _uiState = MutableStateFlow(
        CameraUiState(
            isFlashEnabled = prefs.isFlashEnabled,
            isClassic35mmCrop = prefs.isClassic35mmCrop,
            useFrontCamera = prefs.useFrontCamera,
            filmFormat = prefs.filmFormat,
            bodyColor = prefs.bodyColor
        )
    )
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private var developmentTickerJob: Job? = null
    private var shakeBoostUntilMs: Long = 0L
    private var lastBoundLifecycleOwner: LifecycleOwner? = null
    private var lastTargetRotation: Int = Surface.ROTATION_0

    init {
        refreshSavedPhotos()
    }

    fun refreshSavedPhotos() {
        viewModelScope.launch {
            val activeId = _uiState.value.developingSession
                ?.takeIf { !it.isDeveloped }
                ?.photoItem
                ?.id
            val saved = repository.loadSavedPhotos(activeDevelopingId = activeId)
            _uiState.update { it.copy(photos = saved) }
        }
    }

    fun attachPreviewView(previewView: PreviewView) {
        cameraManager.attachPreviewView(previewView)
    }

    fun updateDisplayRotation(rotation: Int) {
        lastTargetRotation = rotation
        cameraManager.updateTargetRotation(rotation)
    }

    fun bindCamera(lifecycleOwner: LifecycleOwner, targetRotation: Int) {
        lastBoundLifecycleOwner = lifecycleOwner
        lastTargetRotation = targetRotation
        val current = _uiState.value

        viewModelScope.launch {
            runCatching {
                cameraManager.bindCamera(
                    lifecycleOwner = lifecycleOwner,
                    useFrontCamera = current.useFrontCamera,
                    flashEnabled = current.isFlashEnabled,
                    targetRotation = targetRotation
                )
            }.onSuccess { specs ->
                prefs.useFrontCamera = specs.isFrontCamera
                val cropFactor = FocalLengthCalculator.computeCropFactor(
                    specs.equivFocalLengthMm,
                    _uiState.value.isClassic35mmCrop
                )
                _uiState.update {
                    it.copy(
                        useFrontCamera = specs.isFrontCamera,
                        opticalSpecs = specs,
                        cropFactor = cropFactor,
                        cameraErrorMessage = null
                    )
                }
            }.onFailure { error ->
                Log.e(TAG, "Failed to bind camera", error)
                _uiState.update {
                    it.copy(cameraErrorMessage = error.localizedMessage ?: "无法启动相机")
                }
            }
        }
    }

    fun toggleFlash() {
        val next = !_uiState.value.isFlashEnabled
        prefs.isFlashEnabled = next
        cameraManager.updateFlashMode(next)
        _uiState.update { it.copy(isFlashEnabled = next) }
    }

    fun toggleFocalCropMode() {
        val next = !_uiState.value.isClassic35mmCrop
        prefs.isClassic35mmCrop = next
        val cropFactor = FocalLengthCalculator.computeCropFactor(
            _uiState.value.opticalSpecs.equivFocalLengthMm,
            next
        )
        _uiState.update {
            it.copy(
                isClassic35mmCrop = next,
                cropFactor = cropFactor
            )
        }
    }

    fun setFilmFormat(format: InstaxFormat) {
        if (_uiState.value.filmFormat == format) return
        prefs.filmFormat = format
        _uiState.update { it.copy(filmFormat = format) }
    }

    fun setBodyColor(color: InstaxBodyColor) {
        if (_uiState.value.bodyColor == color) return
        prefs.bodyColor = color
        _uiState.update { it.copy(bodyColor = color) }
    }

    fun toggleFrontBackCamera() {
        val specs = _uiState.value.opticalSpecs
        if (!specs.hasFrontCamera || !specs.hasBackCamera) return
        val nextFront = !_uiState.value.useFrontCamera
        prefs.useFrontCamera = nextFront
        _uiState.update { it.copy(useFrontCamera = nextFront) }
        lastBoundLifecycleOwner?.let { owner ->
            bindCamera(owner, lastTargetRotation)
        }
    }

    fun capturePhoto() {
        val state = _uiState.value
        if (state.isCapturing) return

        viewModelScope.launch {
            finalizePendingDevelopingSession(cancelTicker = true)

            _uiState.update { it.copy(isCapturing = true) }
            val useScreenFlash = state.isFlashEnabled && !state.opticalSpecs.hasHardwareFlash
            if (useScreenFlash) {
                _uiState.update { it.copy(screenFlashActive = true) }
                delay(140L)
            }

            feedback.playShutterFeedback()

            val activeFormat = state.filmFormat
            val captureResult = runCatching {
                val raw = cameraManager.captureJpeg(flashEnabled = state.isFlashEnabled)
                if (useScreenFlash) {
                    _uiState.update { it.copy(screenFlashActive = false) }
                }
                val cardBitmap = withContext(Dispatchers.Default) {
                    InstaxImageProcessor.processJpegToInstaxCard(
                        jpegBytes = raw.jpegBytes,
                        rotationDegrees = raw.rotationDegrees,
                        cropFactor = _uiState.value.cropFactor,
                        flashUsed = raw.flashUsed,
                        filmFormat = activeFormat
                    )
                }
                val item = repository.writeLocalPreviewCopy(cardBitmap)
                item to cardBitmap
            }

            _uiState.update { it.copy(screenFlashActive = false, isCapturing = false) }

            captureResult.onSuccess { (photoItem, cardBitmap) ->
                val session = DevelopingPhotoSession(
                    photoItem = photoItem,
                    cardBitmap = cardBitmap,
                    effectiveElapsedMs = 0L,
                    isDeveloped = false
                )
                _uiState.update { current ->
                    current.copy(
                        photos = listOf(photoItem) + current.photos,
                        developingSession = session,
                        showDevelopingOverlay = true,
                        showGalleryOverlay = false
                    )
                }
                startDevelopmentTicker()
            }.onFailure { error ->
                Log.e(TAG, "Photo capture failed", error)
            }
        }
    }

    fun notifyEjectionAnimationStarted() {
        feedback.playMotorEjectFeedback()
    }

    fun notifyShakeDetected() {
        val session = _uiState.value.developingSession ?: return
        if (session.isDeveloped) return
        shakeBoostUntilMs = SystemClock.elapsedRealtime() + 450L
        feedback.triggerShakeBoostTick()
    }

    fun dismissDevelopingOverlay() {
        _uiState.update { it.copy(showDevelopingOverlay = false) }
    }

    fun openGalleryOverlay() {
        _uiState.update { it.copy(showGalleryOverlay = true, galleryStatusMessage = null) }
        refreshSavedPhotos()
    }

    fun closeGalleryOverlay() {
        _uiState.update { it.copy(showGalleryOverlay = false, galleryStatusMessage = null) }
    }

    fun downloadPhoto(item: InstaxPhotoItem) {
        viewModelScope.launch {
            val uri = repository.downloadToSystemGallery(item)
            val msg = if (uri != null) "已保存到系统相册" else "保存失败，请检查存储权限"
            _uiState.update { current ->
                val updatedPhotos = if (uri != null && item.mediaStoreUri == null) {
                    current.photos.map {
                        if (it.id == item.id) it.copy(mediaStoreUri = uri) else it
                    }
                } else {
                    current.photos
                }
                current.copy(photos = updatedPhotos, galleryStatusMessage = msg)
            }
            delay(2200L)
            _uiState.update { current ->
                if (current.galleryStatusMessage == msg) {
                    current.copy(galleryStatusMessage = null)
                } else {
                    current
                }
            }
        }
    }

    fun deletePhoto(item: InstaxPhotoItem) {
        viewModelScope.launch {
            repository.deletePhoto(item)
            _uiState.update { current ->
                val updatedList = current.photos.filterNot { it.id == item.id }
                val updatedSession = if (current.developingSession?.photoItem?.id == item.id) {
                    developmentTickerJob?.cancel()
                    null
                } else {
                    current.developingSession
                }
                current.copy(
                    photos = updatedList,
                    developingSession = updatedSession,
                    showDevelopingOverlay = if (updatedSession == null) false else current.showDevelopingOverlay
                )
            }
        }
    }

    private fun startDevelopmentTicker() {
        developmentTickerJob?.cancel()
        shakeBoostUntilMs = 0L

        developmentTickerJob = viewModelScope.launch {
            var lastTickMs = SystemClock.elapsedRealtime()
            while (true) {
                delay(33L)
                val now = SystemClock.elapsedRealtime()
                val dt = (now - lastTickMs).coerceIn(0L, 250L)
                lastTickMs = now

                val boosting = now < shakeBoostUntilMs
                val speed = if (boosting) 2.35f else 1.0f
                val current = _uiState.value.developingSession ?: break

                val nextElapsed = (current.effectiveElapsedMs + (dt * speed).toLong())
                    .coerceAtMost(ChemicalDevelopmentCurve.TOTAL_DURATION_MS)
                val done = nextElapsed >= ChemicalDevelopmentCurve.TOTAL_DURATION_MS

                _uiState.update { state ->
                    val s = state.developingSession ?: return@update state
                    state.copy(
                        developingSession = s.copy(
                            effectiveElapsedMs = nextElapsed,
                            isDeveloped = done,
                            isShakingBoostActive = boosting && !done
                        )
                    )
                }

                if (done) {
                    finalizePendingDevelopingSession(cancelTicker = false)
                    break
                }
            }
        }
    }

    private suspend fun finalizePendingDevelopingSession(cancelTicker: Boolean) {
        val session = _uiState.value.developingSession ?: return
        if (cancelTicker) {
            developmentTickerJob?.cancel()
        }
        if (!session.savedToGallery) {
            val savedUri = repository.exportToSystemGallery(session.photoItem)
            _uiState.update { state ->
                val updatedItem = session.photoItem.copy(
                    mediaStoreUri = savedUri,
                    isDeveloped = true
                )
                val updatedPhotos = state.photos.map {
                    if (it.id == updatedItem.id) updatedItem else it
                }
                val updatedSession = state.developingSession?.let {
                    if (it.photoItem.id == updatedItem.id) {
                        it.copy(
                            photoItem = updatedItem,
                            effectiveElapsedMs = ChemicalDevelopmentCurve.TOTAL_DURATION_MS,
                            isDeveloped = true,
                            isShakingBoostActive = false,
                            savedToGallery = savedUri != null
                        )
                    } else it
                }
                state.copy(
                    photos = updatedPhotos,
                    developingSession = updatedSession
                )
            }
        }
    }

    override fun onCleared() {
        developmentTickerJob?.cancel()
        val pendingSession = _uiState.value.developingSession
        if (pendingSession != null && !pendingSession.savedToGallery) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                runCatching { repository.exportToSystemGallery(pendingSession.photoItem) }
            }
        }
        cameraManager.release()
        feedback.release()
        super.onCleared()
    }

    private companion object {
        const val TAG = "CameraViewModel"
    }
}
