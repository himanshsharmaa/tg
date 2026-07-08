package com.astr.uncle.core.camera

import android.content.Context
import androidx.camera.core.AspectRatio
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import timber.log.Timber
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages the CameraX lifecycle: binds Preview + ImageAnalysis use cases.
 *
 * Only rear camera is used. Preview targets 30 FPS.
 * Frame analysis is dispatched on a dedicated single-thread executor to
 * avoid blocking the main thread.
 */
@Singleton
class CameraManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val frameAnalyzer: FrameAnalyzer,
) {
    private var cameraProvider: ProcessCameraProvider? = null
    private var cameraExecutor: ExecutorService? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning

    private val _cameraError = MutableStateFlow<String?>(null)
    val cameraError: StateFlow<String?> = _cameraError

    /**
     * Starts CameraX bound to the given [lifecycleOwner].
     * [previewView] is the Compose-hosted PreviewView surface.
     */
    fun startCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        config: CameraConfig = CameraConfig.highQuality(),
    ) {
        if (cameraExecutor == null || cameraExecutor!!.isShutdown) {
            cameraExecutor = Executors.newSingleThreadExecutor()
        }
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener(
            {
                try {
                    val provider = cameraProviderFuture.get()
                    cameraProvider = provider
                    bindUseCases(provider, lifecycleOwner, previewView, config)
                } catch (e: Exception) {
                    Timber.e(e, "CameraManager: Failed to get CameraProvider")
                    _cameraError.value = e.message
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    private fun bindUseCases(
        provider: ProcessCameraProvider,
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        config: CameraConfig,
    ) {
        try {
            val resolutionSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(
                        android.util.Size(config.previewWidth, config.previewHeight),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                    )
                )
                .build()

            // Preview use case (for display)
            val preview = Preview.Builder()
                .setResolutionSelector(resolutionSelector)
                .build()
                .also { it.surfaceProvider = previewView.surfaceProvider }

            // Analysis use case (for frame upload)
            val imageAnalysis = ImageAnalysis.Builder()
                .setResolutionSelector(resolutionSelector)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                .build()
                .also { it.setAnalyzer(cameraExecutor ?: Executors.newSingleThreadExecutor().also { cameraExecutor = it }, frameAnalyzer) }

            // Rear camera only
            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

            provider.unbindAll()
            val camera = provider.bindToLifecycle(
                lifecycleOwner,
                cameraSelector,
                preview,
                imageAnalysis,
            )

            // Enable continuous auto-focus
            val meteringPointFactory = previewView.meteringPointFactory
            val centerPoint = meteringPointFactory.createPoint(
                previewView.width / 2f,
                previewView.height / 2f,
            )
            val action = FocusMeteringAction.Builder(centerPoint)
                .setAutoCancelDuration(3, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            camera.cameraControl.startFocusAndMetering(action)

            _isRunning.value = true
            _cameraError.value = null
            Timber.i("CameraManager: Camera started — ${config.previewWidth}×${config.previewHeight}")
        } catch (e: Exception) {
            Timber.e(e, "CameraManager: Failed to bind use cases")
            _isRunning.value = false
            _cameraError.value = e.message
        }
    }

    fun stopCamera() {
        cameraProvider?.unbindAll()
        cameraExecutor?.shutdown()
        cameraExecutor = null
        _isRunning.value = false
        Timber.i("CameraManager: Camera stopped")
    }

    fun updateConfig(config: CameraConfig) {
        frameAnalyzer.updateConfig(config)
    }

    fun release() {
        stopCamera()
    }
}
