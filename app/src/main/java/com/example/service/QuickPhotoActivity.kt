package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.provider.MediaStore
import android.util.Size
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.AppLanguageManager
import com.example.data.PowerSettingsRepository
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight instant-capture Activity using Camera2 API to take a single photo
 * and save it straight to the device's Pictures/QinPower folder.
 */
class QuickPhotoActivity : Activity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null
    private var previewSurface: Surface? = null
    private var sensorOrientation: Int = 90
    private val finished = AtomicBoolean(false)

    private lateinit var textureView: TextureView

    private val timeoutRunnable = Runnable {
        finishWithMessage(R.string.quick_photo_failed, recordFailure = true)
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        if (
            ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            finishWithMessage(R.string.camera_permission_required, recordFailure = false)
            return
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }
        textureView = TextureView(this).apply {
            alpha = 0.08f
        }
        val statusText = TextView(this).apply {
            text = getString(R.string.quick_photo_capturing)
            setTextColor(Color.WHITE)
            textSize = 15f
            gravity = Gravity.CENTER
        }
        root.addView(
            textureView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        root.addView(
            statusText,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        setContentView(root)

        startBackgroundThread()
        mainHandler.postDelayed(timeoutRunnable, 5500L)

        if (textureView.isAvailable) {
            openCameraAndSnap(textureView.surfaceTexture)
        } else {
            textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(
                    surface: SurfaceTexture,
                    width: Int,
                    height: Int,
                ) {
                    openCameraAndSnap(surface)
                }

                override fun onSurfaceTextureSizeChanged(
                    surface: SurfaceTexture,
                    width: Int,
                    height: Int,
                ) = Unit

                override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true

                override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun openCameraAndSnap(surfaceTexture: SurfaceTexture?) {
        if (surfaceTexture == null || finished.get()) {
            finishWithMessage(R.string.quick_photo_failed, recordFailure = true)
            return
        }
        val manager = getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        if (manager == null) {
            finishWithMessage(R.string.quick_photo_failed, recordFailure = true)
            return
        }

        val cameraId = selectCameraId(manager)
        if (cameraId == null) {
            finishWithMessage(R.string.quick_photo_failed, recordFailure = true)
            return
        }

        val characteristics = runCatching { manager.getCameraCharacteristics(cameraId) }.getOrNull()
        sensorOrientation = characteristics?.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        val map = characteristics?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val jpegSize = map?.getOutputSizes(ImageFormat.JPEG)
            ?.sortedByDescending { it.width.toLong() * it.height.toLong() }
            ?.firstOrNull { it.width <= 2560 && it.height <= 2560 }
            ?: map?.getOutputSizes(ImageFormat.JPEG)?.firstOrNull()
            ?: Size(1280, 960)

        surfaceTexture.setDefaultBufferSize(640, 480)
        previewSurface = Surface(surfaceTexture)

        imageReader = ImageReader.newInstance(
            jpegSize.width,
            jpegSize.height,
            ImageFormat.JPEG,
            1,
        ).apply {
            setOnImageAvailableListener({ reader ->
                val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                val bytes = try {
                    val buffer = image.planes[0].buffer
                    ByteArray(buffer.remaining()).also { buffer.get(it) }
                } finally {
                    image.close()
                }
                val saved = saveJpegToGallery(bytes)
                if (saved) {
                    PowerActionController.vibrateConfirmation(this@QuickPhotoActivity, heavy = false)
                    val localized = AppLanguageManager.localizedContext(this@QuickPhotoActivity)
                    PowerSettingsRepository.getInstance(this@QuickPhotoActivity)
                        .recordAction(localized.getString(R.string.quick_photo_saved))
                    finishWithMessage(R.string.quick_photo_saved, recordFailure = false)
                } else {
                    finishWithMessage(R.string.quick_photo_failed, recordFailure = true)
                }
            }, backgroundHandler)
        }

        runCatching {
            manager.openCamera(
                cameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        if (finished.get()) {
                            camera.close()
                            return
                        }
                        cameraDevice = camera
                        createSessionAndCapture(camera)
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        camera.close()
                        finishWithMessage(R.string.quick_photo_failed, recordFailure = true)
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        camera.close()
                        finishWithMessage(R.string.quick_photo_failed, recordFailure = true)
                    }
                },
                backgroundHandler,
            )
        }.onFailure {
            finishWithMessage(R.string.quick_photo_failed, recordFailure = true)
        }
    }

    @Suppress("DEPRECATION")
    private fun createSessionAndCapture(camera: CameraDevice) {
        val preview = previewSurface ?: return
        val readerSurface = imageReader?.surface ?: return

        runCatching {
            camera.createCaptureSession(
                listOf(preview, readerSurface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (finished.get()) return
                        captureSession = session
                        runCatching {
                            val previewRequest = camera.createCaptureRequest(
                                CameraDevice.TEMPLATE_PREVIEW
                            ).apply {
                                addTarget(preview)
                                set(
                                    CaptureRequest.CONTROL_AF_MODE,
                                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
                                )
                                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                            }.build()
                            session.setRepeatingRequest(previewRequest, null, backgroundHandler)

                            // Allow brief AE/AWB convergence before capturing still JPEG
                            backgroundHandler?.postDelayed({
                                if (finished.get()) return@postDelayed
                                runCatching {
                                    val captureRequest = camera.createCaptureRequest(
                                        CameraDevice.TEMPLATE_STILL_CAPTURE
                                    ).apply {
                                        addTarget(readerSurface)
                                        set(
                                            CaptureRequest.CONTROL_AF_MODE,
                                            CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE,
                                        )
                                        set(
                                            CaptureRequest.CONTROL_AE_MODE,
                                            CaptureRequest.CONTROL_AE_MODE_ON,
                                        )
                                        set(CaptureRequest.JPEG_ORIENTATION, sensorOrientation)
                                    }.build()
                                    session.stopRepeating()
                                    session.capture(captureRequest, null, backgroundHandler)
                                }.onFailure {
                                    finishWithMessage(
                                        R.string.quick_photo_failed,
                                        recordFailure = true,
                                    )
                                }
                            }, 450L)
                        }.onFailure {
                            finishWithMessage(R.string.quick_photo_failed, recordFailure = true)
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        finishWithMessage(R.string.quick_photo_failed, recordFailure = true)
                    }
                },
                backgroundHandler,
            )
        }.onFailure {
            finishWithMessage(R.string.quick_photo_failed, recordFailure = true)
        }
    }

    private fun selectCameraId(manager: CameraManager): String? {
        return runCatching {
            val ids = manager.cameraIdList
            ids.firstOrNull { id ->
                manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: ids.firstOrNull()
        }.getOrNull()
    }

    private fun saveJpegToGallery(bytes: ByteArray): Boolean {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val filename = "QinPower_$timestamp.jpg"

        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/QinPower",
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    values,
                ) ?: return false
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return false
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
                true
            } else {
                val dir = getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: filesDir
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, filename)
                FileOutputStream(file).use { it.write(bytes) }
                true
            }
        }.getOrDefault(false)
    }

    private fun finishWithMessage(messageRes: Int, recordFailure: Boolean) {
        if (!finished.compareAndSet(false, true)) return
        mainHandler.removeCallbacks(timeoutRunnable)
        releaseCamera()
        mainHandler.post {
            val localized = AppLanguageManager.localizedContext(this)
            if (recordFailure) {
                PowerSettingsRepository.getInstance(this)
                    .recordAction(localized.getString(messageRes))
            }
            Toast.makeText(this, localized.getString(messageRes), Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun startBackgroundThread() {
        backgroundThread = HandlerThread("QinQuickPhoto").also {
            it.start()
            backgroundHandler = Handler(it.looper)
        }
    }

    private fun releaseCamera() {
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { previewSurface?.release() }
        previewSurface = null
        backgroundThread?.quitSafely()
        backgroundThread = null
        backgroundHandler = null
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(timeoutRunnable)
        releaseCamera()
        super.onDestroy()
    }
}
