package io.github.mohanvishe.plainscan

import android.Manifest
import android.annotation.TargetApi
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.os.ext.SdkExtensions
import android.provider.MediaStore
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.HapticFeedbackConstants
import android.view.TextureView
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import com.google.zxing.BarcodeFormat
import com.google.zxing.Result
import kotlin.math.max

class MainActivity : Activity() {

    private lateinit var scanner: CameraScanner
    private lateinit var status: TextView
    private lateinit var allowCamera: Button
    private lateinit var torch: ImageButton
    private lateinit var viewfinder: View
    private lateinit var result: View
    private lateinit var resultKind: TextView
    private lateinit var resultText: TextView
    private lateinit var resultHost: TextView
    private lateinit var open: Button

    private var shown: Scan? = null
    private var shownFormat: BarcodeFormat? = null
    private var torchOn = false
    private var cameraLive = false
    private var askedForCamera = false
    private var backCallback: Any? = null

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayChanged(displayId: Int) = scanner.displayRotated()
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        drawBehindSystemBars()

        status = findViewById(R.id.status)
        allowCamera = findViewById(R.id.allow_camera)
        torch = findViewById(R.id.torch)
        viewfinder = findViewById(R.id.viewfinder)
        result = findViewById(R.id.result)
        resultKind = findViewById(R.id.result_kind)
        resultText = findViewById(R.id.result_text)
        resultHost = findViewById(R.id.result_host)
        open = findViewById(R.id.open)

        scanner = CameraScanner(
            view = findViewById<TextureView>(R.id.preview),
            onCode = { code ->
                window.decorView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                show(code)
            },
            onReady = { hasTorch ->
                status.setText(R.string.hint)
                torch.visibility = if (hasTorch) View.VISIBLE else View.GONE
                setCameraLive(true)
            },
            onFail = {
                status.setText(R.string.no_camera)
                setTorch(false)
                torch.visibility = View.GONE
                setCameraLive(false)
            },
        )

        allowCamera.setOnClickListener {
            if (askedForCamera && Build.VERSION.SDK_INT >= 23 &&
                !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
            ) {
                // "Don't ask again": only the app's settings page can turn it back on.
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            } else {
                askForCamera()
            }
        }
        findViewById<View>(R.id.pick_image).setOnClickListener { pickImage() }
        torch.setOnClickListener { setTorch(!torchOn) }
        open.setOnClickListener { openLink() }
        findViewById<View>(R.id.copy).setOnClickListener { copy() }
        findViewById<View>(R.id.share).setOnClickListener { share() }
        findViewById<View>(R.id.scan_again).setOnClickListener { hideResult() }

        askedForCamera = savedInstanceState?.getBoolean(KEY_ASKED) ?: false
        val savedText = savedInstanceState?.getString(KEY_TEXT)
        val savedFormat = savedInstanceState?.getString(KEY_FORMAT)
        if (savedText != null && savedFormat != null) {
            show(Result(savedText, null, null, BarcodeFormat.valueOf(savedFormat)))
        } else if (savedInstanceState == null && !hasCamera()) {
            askForCamera()
        }
    }

    override fun onResume() {
        super.onResume()
        val camera = hasCamera()
        allowCamera.visibility = if (camera) View.GONE else View.VISIBLE
        if (camera) {
            scanner.start()
            (getSystemService(DISPLAY_SERVICE) as DisplayManager).registerDisplayListener(displayListener, null)
        } else {
            torch.visibility = View.GONE
            status.setText(R.string.no_permission)
        }
    }

    override fun onPause() {
        super.onPause()
        (getSystemService(DISPLAY_SERVICE) as DisplayManager).unregisterDisplayListener(displayListener)
        scanner.stop()
        setTorch(false)
        setCameraLive(false)
    }

    private fun setTorch(on: Boolean) {
        torchOn = on
        scanner.setTorch(on)
        // On: an amber button with a dark icon, like the other primary actions.
        torch.setBackgroundResource(if (on) R.drawable.button_round_on else R.drawable.button_round)
        torch.imageTintList = ColorStateList.valueOf(color(if (on) R.color.on_accent else R.color.text))
        torch.contentDescription = getString(if (on) R.string.torch_off else R.string.torch_on)
    }

    /** The corner marks show only while the camera picture is live and nothing covers it. */
    private fun setCameraLive(live: Boolean) {
        cameraLive = live
        viewfinder.visibility = if (live && shown == null) View.VISIBLE else View.INVISIBLE
    }

    override fun onDestroy() {
        super.onDestroy()
        scanner.destroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_ASKED, askedForCamera)
        shown?.let {
            outState.putString(KEY_TEXT, it.raw)
            outState.putString(KEY_FORMAT, shownFormat?.name)
        }
    }

    private fun hasCamera() = Build.VERSION.SDK_INT < 23 ||
        checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun askForCamera() {
        if (Build.VERSION.SDK_INT < 23) return
        askedForCamera = true
        requestPermissions(arrayOf(Manifest.permission.CAMERA), REQUEST_CAMERA)
    }

    // onResume runs after the permission dialog closes and picks up the answer.

    // ---- Scanning a saved image ----

    private fun pickImage() {
        val photoPicker = Build.VERSION.SDK_INT >= 33 ||
            (Build.VERSION.SDK_INT >= 30 && SdkExtensions.getExtensionVersion(Build.VERSION_CODES.R) >= 2)
        val intent = if (photoPicker) {
            Intent(MediaStore.ACTION_PICK_IMAGES)
        } else {
            Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
        }
        try {
            startActivityForResult(intent, REQUEST_IMAGE)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_picker, Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Activity result API without AndroidX")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != REQUEST_IMAGE || resultCode != RESULT_OK || uri == null) return
        scanner.paused = true
        val before = status.text
        status.setText(R.string.reading_image)
        Thread {
            val code = try {
                readImage(uri)
            } catch (_: Exception) {
                null // unreadable file, or too big for memory
            } catch (_: OutOfMemoryError) {
                null
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                status.text = before
                if (code != null) {
                    show(code)
                } else {
                    scanner.paused = shown != null
                    Toast.makeText(this, R.string.nothing_found, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun readImage(uri: Uri): Result? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        // Large photos are scaled down to about 2000 pixels on the long side: plenty
        // for a code, and safe for memory on old phones.
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_IMAGE_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: return null
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        bitmap.recycle()
        return decodeImage(luminance(pixels), width, height)
    }

    // ---- The result ----

    private fun show(code: Result) {
        val scan = describe(code)
        shown = scan
        shownFormat = code.barcodeFormat
        scanner.paused = true
        resultKind.text = getString(R.string.kind, scan.format, scan.kind)
        resultText.text = scan.text
        // Addresses in monospace, so look-alike characters are easier to tell apart.
        resultText.typeface = if (scan.link != null) Typeface.MONOSPACE else Typeface.DEFAULT
        // Links show the exact address and its site before anything can open them.
        resultHost.visibility = if (scan.host != null) View.VISIBLE else View.GONE
        resultHost.text = scan.host?.let { opens(it) }
        open.visibility = if (scan.link != null) View.VISIBLE else View.GONE
        viewfinder.visibility = View.INVISIBLE
        status.visibility = View.GONE
        findViewById<View>(R.id.actions).visibility = View.GONE
        result.visibility = View.VISIBLE
        if (Build.VERSION.SDK_INT >= 33 && backCallback == null) {
            backCallback = registerBack()
        }
    }

    private fun hideResult() {
        shown = null
        shownFormat = null
        result.visibility = View.GONE
        status.visibility = View.VISIBLE
        findViewById<View>(R.id.actions).visibility = View.VISIBLE
        if (Build.VERSION.SDK_INT >= 33) {
            backCallback?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it as OnBackInvokedCallback) }
        }
        backCallback = null
        scanner.paused = false
        setCameraLive(cameraLive)
    }

    // Context.getColor is Android 6.0 and later.
    @Suppress("DEPRECATION")
    private fun color(id: Int): Int = resources.getColor(id)

    /** "Opens example.org", with the site in bright bold text. */
    private fun opens(host: String): CharSequence {
        val text = SpannableStringBuilder(getString(R.string.opens, host))
        val start = text.indexOf(host)
        if (start >= 0) {
            val end = start + host.length
            text.setSpan(ForegroundColorSpan(color(R.color.text)), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return text
    }

    // Back closes the result. Android 13 and later only call this callback
    // (enableOnBackInvokedCallback in the manifest); older versions call onBackPressed.
    @TargetApi(33)
    private fun registerBack(): OnBackInvokedCallback {
        val callback = OnBackInvokedCallback { hideResult() }
        onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
        return callback
    }

    @Deprecated("Used below Android 13; newer versions use registerBack")
    @Suppress("GestureBackNavigation")
    override fun onBackPressed() {
        if (shown != null) hideResult() else super.onBackPressed()
    }

    private fun openLink() {
        val link = shown?.link ?: return
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link)).addCategory(Intent.CATEGORY_BROWSABLE)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_browser, Toast.LENGTH_LONG).show()
        }
    }

    private fun copy() {
        val scan = shown ?: return
        val clip = ClipData.newPlainText(getString(R.string.app_name), scan.raw)
        if (scan.sensitive && Build.VERSION.SDK_INT >= 33) {
            // Keeps Wi-Fi passwords out of the clipboard preview.
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
        // Android 13 and later confirm copies themselves.
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
    }

    private fun share() {
        val scan = shown ?: return
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, scan.raw)
        startActivity(Intent.createChooser(send, null))
    }

    // ---- Edge to edge: the camera fills the screen, the controls stay clear of bars and cutouts ----

    private fun drawBehindSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val controls = findViewById<View>(R.id.controls)
        val gap = (16 * resources.displayMetrics.density).toInt()
        findViewById<View>(R.id.root).setOnApplyWindowInsetsListener { _, insets ->
            val edges = safeEdges(insets)
            controls.setPadding(edges[0] + gap, edges[1] + gap, edges[2] + gap, edges[3] + gap)
            insets
        }
    }

    /** Left, top, right, bottom space taken by system bars and display cutouts. */
    private fun safeEdges(insets: WindowInsets): IntArray {
        if (Build.VERSION.SDK_INT >= 30) {
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            return intArrayOf(i.left, i.top, i.right, i.bottom)
        }
        @Suppress("DEPRECATION")
        val edges = intArrayOf(
            insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
            insets.systemWindowInsetRight, insets.systemWindowInsetBottom,
        )
        if (Build.VERSION.SDK_INT >= 28) {
            insets.displayCutout?.let {
                edges[0] = max(edges[0], it.safeInsetLeft)
                edges[1] = max(edges[1], it.safeInsetTop)
                edges[2] = max(edges[2], it.safeInsetRight)
                edges[3] = max(edges[3], it.safeInsetBottom)
            }
        }
        return edges
    }

    private companion object {
        const val REQUEST_CAMERA = 1
        const val REQUEST_IMAGE = 2
        const val MAX_IMAGE_SIDE = 2048
        const val KEY_TEXT = "text"
        const val KEY_FORMAT = "format"
        const val KEY_ASKED = "asked"
    }
}
