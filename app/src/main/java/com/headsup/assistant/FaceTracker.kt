package com.headsup.assistant

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import android.view.WindowManager
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker

/**
 * Watches the face with the front camera and reports which way the nose points, on the main thread.
 * Pictures stay in memory for one moment and are never saved.
 */
class FaceTracker(
    private val context: Context,
    private val onHead: (Point?) -> Unit,
    private val onFailed: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("face").apply { start() }
    private val worker = Handler(thread.looper)
    @Volatile private var stopped = false

    // Used only on the worker thread.
    private var camera: CameraDevice? = null
    private var pictures: ImageReader? = null
    private var landmarker: FaceLandmarker? = null
    private var gray = ByteArray(0)

    fun start() { worker.post { guarded { open() } } }

    fun stop() {
        stopped = true
        worker.post {
            // Closing can fail after an earlier error, and that must not end the whole app.
            for (part in listOf(camera, pictures, landmarker)) runCatching { part?.close() }
            thread.quitSafely()
        }
    }

    @SuppressLint("MissingPermission") // HeadCursor asks for the camera before it starts this.
    private fun open() {
        if (stopped) return
        landmarker = FaceLandmarker.createFromOptions(context, FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build())
            .setRunningMode(RunningMode.VIDEO)
            .setNumFaces(1)
            .setOutputFacialTransformationMatrixes(true)
            .build())
        val cameras = context.getSystemService(CameraManager::class.java)
        val front = cameras.cameraIdList.firstOrNull {
            cameras.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
        } ?: return fail(null)
        val about = cameras.getCameraCharacteristics(front)
        val size = about.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)!!.getOutputSizes(ImageFormat.YUV_420_888)
            .filter { it.width >= 640 && it.height >= 480 }.minByOrNull { it.width * it.height } ?: return fail(null)
        val sensorTurn = about.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 270
        val reader = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 2)
        pictures = reader
        reader.setOnImageAvailableListener({ guarded { it.acquireLatestImage()?.use { image -> look(image, sensorTurn) } } }, worker)
        cameras.openCamera(front, object : CameraDevice.StateCallback() {
            override fun onOpened(device: CameraDevice) {
                camera = device
                if (stopped) device.close() else guarded { stream(device, reader.surface) }
            }
            override fun onDisconnected(device: CameraDevice) = fail(null) // Another app took the camera.
            override fun onError(device: CameraDevice, error: Int) = fail(null)
        }, worker)
    }

    @Suppress("DEPRECATION") // The newer call does the same and needs more code.
    private fun stream(device: CameraDevice, surface: Surface) =
        device.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) = guarded {
                val request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply { addTarget(surface) }
                if (!stopped) session.setRepeatingRequest(request.build(), null, worker)
            }
            override fun onConfigureFailed(session: CameraCaptureSession) = fail(null)
        }, worker)

    private fun look(image: Image, sensorTurn: Int) {
        if (stopped) return
        val brightness = image.planes[0]
        val buffer = brightness.buffer
        if (gray.size < buffer.remaining()) gray = ByteArray(buffer.remaining())
        buffer.get(gray, 0, buffer.remaining())
        val degrees = (sensorTurn + screenTurn()) % 360
        val pixels = uprightGray(gray, brightness.rowStride, image.width, image.height, degrees)
        val sideways = degrees % 180 != 0
        val picture = Bitmap.createBitmap(pixels, if (sideways) image.height else image.width,
            if (sideways) image.width else image.height, Bitmap.Config.ARGB_8888)
        val result = landmarker!!.detectForVideo(BitmapImageBuilder(picture).build(), SystemClock.uptimeMillis())
        // The third column of the 4 by 4 matrix is the direction the nose points.
        val head = result.facialTransformationMatrixes().orElse(null)?.firstOrNull()?.let { Point(it[8], it[9]) }
        main.post { if (!stopped) onHead(head) }
    }

    @Suppress("DEPRECATION") // The newer call needs a window, and a service has none.
    private fun screenTurn() = when (context.getSystemService(WindowManager::class.java).defaultDisplay.rotation) {
        Surface.ROTATION_90 -> 90
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 270
        else -> 0
    }

    /** Camera and face problems end the cursor, never the whole app. */
    private fun guarded(action: () -> Unit) = try {
        action()
    } catch (e: CameraAccessException) {
        fail(e)
    } catch (e: RuntimeException) {
        fail(e)
    } catch (e: LinkageError) {
        fail(e)
    }

    private fun fail(cause: Throwable?) {
        Log.w("HeadsUp", "Head tracking stopped", cause)
        main.post { if (!stopped) onFailed() }
    }
}
