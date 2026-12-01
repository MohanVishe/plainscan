@file:Suppress("DEPRECATION")

package io.github.mohanvishe.plainscan

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.Camera
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import com.google.zxing.Result
import kotlin.math.abs
import kotlin.math.max

/**
 * Shows the camera in [view] and reads codes from its frames.
 *
 * Uses android.hardware.Camera: deprecated, but it behaves the same on every
 * Android version from 5.0 to today, where Camera2 is unreliable on the many
 * older phones that only emulate it. All camera calls run on one background
 * thread, which also decodes. While a frame is being decoded the camera drops
 * new ones, so decoding never queues up.
 */
class CameraScanner(
    private val view: TextureView,
    private val onCode: (Result) -> Unit,
    private val onReady: (hasTorch: Boolean) -> Unit,
    private val onFail: () -> Unit,
) : TextureView.SurfaceTextureListener, Camera.PreviewCallback {

    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("camera").apply { start() }
    private val worker = Handler(thread.looper)

    // Main thread only.
    private var wanted = false

    // Camera thread only.
    private var camera: Camera? = null
    private var facingFront = false
    private var sensorDegrees = 0
    private var width = 0
    private var height = 0
    private var frames = 0
    private var rotated = ByteArray(0)
    private val decoder = FrameDecoder()

    /** True while a result is on screen; frames are skipped. */
    @Volatile
    var paused = false

    init {
        view.surfaceTextureListener = this
    }

    fun start() {
        wanted = true
        view.surfaceTexture?.takeIf { view.isAvailable }?.let { open(it) }
    }

    fun stop() {
        wanted = false
        worker.post { close() }
    }

    fun destroy() {
        stop()
        thread.quitSafely()
    }

    fun setTorch(on: Boolean) = worker.post {
        val cam = camera ?: return@post
        try {
            cam.parameters = cam.parameters.apply {
                flashMode = if (on) Camera.Parameters.FLASH_MODE_TORCH else Camera.Parameters.FLASH_MODE_OFF
            }
        } catch (_: RuntimeException) {
        }
    }

    /** The screen turned (including the 180-degree turns that don't recreate the activity). */
    fun displayRotated() {
        val degrees = displayDegrees()
        worker.post {
            val cam = camera ?: return@post
            try {
                cam.setDisplayOrientation(previewDegrees(degrees))
            } catch (_: RuntimeException) {
            }
            main.post { fitPreview(previewDegrees(degrees)) }
        }
    }

    private fun open(texture: SurfaceTexture) {
        val degrees = displayDegrees()
        worker.post { openOnWorker(texture, degrees) }
    }

    private fun openOnWorker(texture: SurfaceTexture, displayDegrees: Int) {
        if (camera != null) return
        val cam = try {
            val count = Camera.getNumberOfCameras()
            if (count == 0) throw RuntimeException("no camera")
            val info = Camera.CameraInfo()
            // A back camera if there is one; laptops and some tablets only have a front one.
            val id = (0 until count).firstOrNull {
                Camera.getCameraInfo(it, info)
                info.facing == Camera.CameraInfo.CAMERA_FACING_BACK
            } ?: 0
            Camera.getCameraInfo(id, info)
            facingFront = info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT
            sensorDegrees = info.orientation
            Camera.open(id)
        } catch (_: RuntimeException) {
            // In use by another app, blocked by policy, or missing.
            main.post(onFail)
            return
        }
        try {
            val params = cam.parameters
            val size = pickSize(params.supportedPreviewSizes)
            params.setPreviewSize(size.width, size.height)
            val modes = params.supportedFocusModes.orEmpty()
            val focus = listOf(
                Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE,
                Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO,
                Camera.Parameters.FOCUS_MODE_AUTO,
            ).firstOrNull { it in modes }
            if (focus != null) params.focusMode = focus
            cam.parameters = params
            width = size.width
            height = size.height
            cam.setDisplayOrientation(previewDegrees(displayDegrees))
            cam.setPreviewTexture(texture)
            cam.addCallbackBuffer(ByteArray(width * height * 3 / 2))
            cam.setPreviewCallbackWithBuffer(this)
            // The camera service died, or another app took the camera (split screen).
            cam.setErrorCallback { _, _ ->
                close()
                main.post(onFail)
            }
            cam.startPreview()
            camera = cam
            if (focus == Camera.Parameters.FOCUS_MODE_AUTO) keepFocusing()
            val torch = Camera.Parameters.FLASH_MODE_TORCH in params.supportedFlashModes.orEmpty()
            val degrees = previewDegrees(displayDegrees)
            main.post {
                fitPreview(degrees)
                onReady(torch)
            }
        } catch (_: Exception) {
            cam.release()
            main.post(onFail)
        }
    }

    // Phones without continuous focus need a nudge now and then.
    private fun keepFocusing() {
        val cam = camera ?: return
        try {
            cam.autoFocus { _, _ -> }
        } catch (_: RuntimeException) {
        }
        worker.postDelayed({ if (camera === cam) keepFocusing() }, 2500)
    }

    private fun close() {
        val cam = camera ?: return
        camera = null
        cam.setPreviewCallbackWithBuffer(null)
        cam.stopPreview()
        cam.release()
    }

    override fun onPreviewFrame(data: ByteArray, cam: Camera) {
        if (camera !== cam) return
        if (!paused) {
            // Every other frame is turned, so 1D barcodes read whichever way the phone is held.
            val result = if (frames++ % 2 == 0) {
                decoder.decode(data, width, height)
            } else {
                if (rotated.size != width * height) rotated = ByteArray(width * height)
                decoder.decode(rotate(data, width, height, rotated), height, width)
            }
            if (result != null) {
                paused = true
                main.post { onCode(result) }
            }
        }
        cam.addCallbackBuffer(data)
    }

    // The preview size closest to 1280x720 in pixels: sharp enough for small
    // codes, small enough to decode quickly on old phones.
    private fun pickSize(sizes: List<Camera.Size>): Camera.Size =
        sizes.filter { it.width >= 640 && it.height >= 480 }.ifEmpty { sizes }
            .minBy { abs(it.width * it.height - 1280 * 720) }

    private fun displayDegrees(): Int = when (view.display?.rotation) {
        Surface.ROTATION_90 -> 90
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 270
        else -> 0
    }

    // From the Camera.setDisplayOrientation documentation.
    private fun previewDegrees(displayDegrees: Int): Int = if (facingFront) {
        (360 - (sensorDegrees + displayDegrees) % 360) % 360
    } else {
        (sensorDegrees - displayDegrees + 360) % 360
    }

    // Fills the view with the preview without stretching it; the edges that
    // don't fit are cut off, like the system camera app does.
    private fun fitPreview(degrees: Int) {
        val w = view.width.toFloat()
        val h = view.height.toFloat()
        if (w == 0f || h == 0f || width == 0) return
        val (pw, ph) = if (degrees % 180 == 90) height to width else width to height
        val scale = max(w / pw, h / ph)
        view.setTransform(Matrix().apply { setScale(pw * scale / w, ph * scale / h, w / 2, h / 2) })
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, w: Int, h: Int) {
        if (wanted) open(surface)
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, w: Int, h: Int) = displayRotated()

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        worker.post { close() }
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
}
