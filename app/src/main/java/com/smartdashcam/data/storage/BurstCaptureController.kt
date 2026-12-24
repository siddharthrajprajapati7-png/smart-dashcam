package com.smartdashcam.camera

import android.content.Context
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class BurstCaptureController(private val context: Context) {
    private var imageCapture: ImageCapture? = null
    private var cameraProvider: ProcessCameraProvider? = null

    suspend fun bindRearCamera(lifecycleOwner: LifecycleOwner, jpegQuality: Int) {
        val provider = suspendCancellableCoroutine<ProcessCameraProvider> { cont ->
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                try {
                    cont.resume(future.get())
                } catch (e: Exception) {
                    cont.resumeWithException(e)
                }
            }, ContextCompat.getMainExecutor(context))
        }
        cameraProvider = provider

        val capture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setJpegQuality(jpegQuality)
            .build()

        provider.unbindAll()
        provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, capture)
        imageCapture = capture
    }

    suspend fun captureBurst(
        count: Int,
        outputDir: File,
        timestampMs: Long,
        interShotDelayMs: Long = 220L
    ): List<Pair<Int, File>> {
        val capture = imageCapture ?: return emptyList()
        val results = mutableListOf<Pair<Int, File>>()

        for (i in 1..count) {
            val file = File(outputDir, "IMG_${timestampMs}_b$i.jpg")
            if (captureSingle(capture, file)) {
                results.add(i to file)
            }
            if (i < count) delay(interShotDelayMs)
        }
        return results
    }

    private suspend fun captureSingle(capture: ImageCapture, outFile: File): Boolean =
        suspendCancellableCoroutine { cont ->
            val options = ImageCapture.OutputFileOptions.Builder(outFile).build()
            capture.takePicture(
                options,
                ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onError(exception: ImageCaptureException) {
                        if (cont.isActive) cont.resume(false)
                    }
                }
            )
        }

    fun unbind() {
        cameraProvider?.unbindAll()
        imageCapture = null
    }
}
