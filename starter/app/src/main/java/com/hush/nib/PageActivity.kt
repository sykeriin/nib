package com.hush.nib

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/**
 * Stuck on paper: photograph a page, freeze it, show what was read so any line can be fixed,
 * circle the first line that doesn't follow, give a hint (never the answer), and tick a fixed page.
 * The ink goes on the still photo, not on the live camera.
 */
class PageActivity : androidx.fragment.app.FragmentActivity() {
    private class ReadLine(val text: String, val box: Rect)

    private lateinit var root: FrameLayout
    private var camera: ImageCapture? = null
    private var photo: Bitmap? = null
    private var readLines = emptyList<ReadLine>()
    private var tries = 0
    private var memory: MemoryStore? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        memory = MemoryStore(java.io.File(filesDir, "memory.json")) { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) }
        root = FrameLayout(this).apply { setBackgroundColor(Palette.WATER); clearOfSystemBars() }
        setContentView(root)
        showStart()
    }

    private var atStart = true

    private fun swap(v: View) {
        root.removeAllViews()
        val page = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            addView(backBar(getString(R.string.paper_title)) { if (atStart) finish() else showStart() }, android.widget.LinearLayout.LayoutParams(-1, -2))
            addView(v, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
        }
        root.addView(page, FrameLayout.LayoutParams(-1, -1))
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (atStart) super.onBackPressed() else showStart() }

    // ---- 1. Take a photo (camera asked for the first time it is used) ----
    private fun showStart() {
        atStart = true
        val preview = PreviewView(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16)) }
        col.addView(preview, LinearLayout.LayoutParams(-1, 0, 1f))
        col.addView(bigButton(getString(R.string.paper_take)) { capture() })
        col.addView(outlineButton(getString(R.string.paper_pick)) { pickFile() })
        swap(col)
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera(preview)
        else requestPermissions(arrayOf(Manifest.permission.CAMERA), 3)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (requestCode == 3 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) showStart()
    }

    private fun startCamera(preview: PreviewView) {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val capture = ImageCapture.Builder().build()
            val p = Preview.Builder().build().also { it.surfaceProvider = preview.surfaceProvider }
            runCatching {
                provider.unbindAll()
                provider.bindToLifecycle(this as LifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, p, capture)
                camera = capture
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun capture() {
        val c = camera ?: return pickFile()
        c.takePicture(ContextCompat.getMainExecutor(this), object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val raw = image.toBitmap()
                val m = Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }
                val upright = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
                image.close()
                read(upright)
            }
            override fun onError(exception: ImageCaptureException) { pickFile() }
        })
    }

    private fun pickFile() {
        startActivityForResult(android.content.Intent(android.content.Intent.ACTION_GET_CONTENT).setType("image/*"), 7)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri: Uri = data?.data ?: return
        if (requestCode == 7 && resultCode == RESULT_OK) runCatching {
            read(ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { d, _, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.setTargetSampleSize(2)
            })
        }
    }

    // ---- 2. Freeze it and read it ----
    private fun read(bitmap: Bitmap) {
        photo = bitmap
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result ->
                readLines = result.textBlocks.flatMap { it.lines }
                    .mapNotNull { l -> l.boundingBox?.let { ReadLine(l.text, it) } }
                    .sortedBy { it.box.top }
                if (readLines.isEmpty()) showMessage(getString(R.string.paper_no_text)) else showReview()
            }
            .addOnFailureListener { showMessage(getString(R.string.paper_no_text)) }
    }

    private fun showMessage(text: String) {
        atStart = false
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(24), dp(20), dp(24)) }
        col.addView(titleText(getString(R.string.paper_title))); col.addView(bodyText(text))
        col.addView(bigButton(getString(R.string.paper_another)) { showStart() })
        swap(col)
    }

    // ---- 3. "Did I read this right?" Any line can be fixed before checking. ----
    private fun showReview() {
        atStart = false
        val edits = readLines.map { field("", it.text.replace('×', 'x')) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(24)) }
        col.addView(titleText(getString(R.string.paper_did_i_read)))
        col.addView(bodyText(getString(R.string.paper_fix_any), grey = true))
        col.addView(photoWithInk(null).first)
        edits.forEach(col::addView)
        col.addView(bigButton(getString(R.string.paper_check)) { check(edits.map { it.text.toString() }) })
        swap(ScrollView(this).apply { addView(col) })
    }

    /** The photo with a see-through ink layer on top. Returns the frame and a function that maps image boxes to screen. */
    private fun photoWithInk(show: ((InkView, ImageView) -> Unit)?): Pair<FrameLayout, InkView> {
        val ink = InkView(this)
        val img = ImageView(this).apply { setImageBitmap(photo); adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER }
        val frame = FrameLayout(this).apply {
            addView(img, FrameLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(ink, FrameLayout.LayoutParams(-1, -1))
        }
        if (show != null) frame.post { show(ink, img) }
        return frame to ink
    }

    // ---- 4. Check, circle, hint ----
    private fun check(lines: List<String>) {
        atStart = false
        tries++
        val kept = lines.withIndex().filter { it.value.isNotBlank() }
        val slip = try { firstSlip(kept.map { it.value }) } catch (e: IllegalArgumentException) { return showMessage(getString(R.string.paper_cant_check)) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(24)) }
        col.addView(titleText(getString(R.string.paper_title)))
        val (frame, _) = photoWithInk { ink, img ->
            val bmp = photo ?: return@photoWithInk
            // Map a box in photo pixels to screen pixels, allowing for FIT_CENTER.
            val s = minOf(img.width.toFloat() / bmp.width, img.height.toFloat() / bmp.height)
            val dx = (img.width - bmp.width * s) / 2; val dy = (img.height - bmp.height * s) / 2
            val loc = IntArray(2).also { img.getLocationOnScreen(it) }
            fun box(i: Int, id: Int): Target {
                val r = readLines[kept[i].index].box
                return Target(id, "line", (loc[0] + dx + r.left * s).toInt(), (loc[1] + dy + r.top * s).toInt(), (loc[0] + dx + r.right * s).toInt(), (loc[1] + dy + r.bottom * s).toInt())
            }
            if (slip != null) ink.show(Plan("", listOf(Stroke(Ink.CIRCLE, 1))), listOf(box(slip, 1)))
            else if (kept.size > 1) ink.show(Plan("", listOf(Stroke(Ink.TICK, 1))), listOf(box(kept.size - 1, 1)))
        }
        col.addView(frame)
        if (slip == null) {
            col.addView(bodyText(getString(if (kept.size < 2) R.string.paper_cant_check else R.string.paper_all_good), bold = true))
            if (kept.size >= 2) memory?.add(Skill.FIX_MATHS.sentence(""), Skill.FIX_MATHS.key)
        } else {
            col.addView(bodyText(getString(R.string.paper_slip), bold = true))
            // The hint is a ready-made question about the circled line. It never contains the fix.
            col.addView(bodyText(getString(hintFor(slipKind(kept[slip - 1].value)))))
            if (tries >= 2) col.addView(bodyText(getString(R.string.paper_worked_example), grey = true))
        }
        col.addView(bigButton(getString(R.string.paper_another)) { showStart() })
        swap(ScrollView(this).apply { addView(col) })
    }
}
