package com.autoenhance.cam

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var viewFinder: PreviewView
    private lateinit var resultImageView: ImageView
    private lateinit var tvStats: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var cameraControls: LinearLayout
    private lateinit var resultControls: LinearLayout
    private lateinit var btnCapture: Button
    private lateinit var btnRetake: Button
    private lateinit var btnCompare: Button
    private lateinit var btnSave: Button

    private var imageCapture: ImageCapture? = null
    private var originalBitmap: Bitmap? = null
    private var enhancedBitmap: Bitmap? = null
    private var showingEnhanced = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        viewFinder = findViewById(R.id.viewFinder)
        resultImageView = findViewById(R.id.resultImageView)
        tvStats = findViewById(R.id.tvStats)
        progressBar = findViewById(R.id.progressBar)
        cameraControls = findViewById(R.id.cameraControls)
        resultControls = findViewById(R.id.resultControls)
        btnCapture = findViewById(R.id.btnCapture)
        btnRetake = findViewById(R.id.btnRetake)
        btnCompare = findViewById(R.id.btnCompare)
        btnSave = findViewById(R.id.btnSave)

        if (allPermissionsGranted()) {
            startCamera()
        } else {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 10)
        }

        btnCapture.setOnClickListener { takePhoto() }
        btnRetake.setOnClickListener { resetToCamera() }

        btnCompare.setOnClickListener {
            showingEnhanced = !showingEnhanced
            if (showingEnhanced) {
                resultImageView.setImageBitmap(enhancedBitmap)
                btnCompare.text = "Show Original"
            } else {
                resultImageView.setImageBitmap(originalBitmap)
                btnCompare.text = "Show Enhanced"
            }
        }

        btnSave.setOnClickListener {
            enhancedBitmap?.let { saveToGallery(it) }
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(viewFinder.surfaceProvider)
            }
            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()
            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture
                )
            } catch (e: Exception) {
                Toast.makeText(this, "Camera failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun takePhoto() {
        val capture = imageCapture ?: return
        progressBar.visibility = View.VISIBLE
        btnCapture.isEnabled = false

        capture.takePicture(
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val bitmap = imageProxyToBitmap(image)
                    image.close()

                    // Resize slightly if huge so on-device enhancement stays super fast (< 1s)
                    val scaled = scaleBitmap(bitmap, 1600)
                    originalBitmap = scaled

                    lifecycleScope.launch {
                        val result = withContext(Dispatchers.Default) {
                            ImageEnhancer.enhance(scaled)
                        }
                        enhancedBitmap = result.enhancedBitmap
                        showingEnhanced = true

                        val totalSec = String.format(Locale.US, "%.2f", result.totalMs / 1000.0)
                        tvStats.text = "Enhanced in ${totalSec}s  (Color: ${result.colorMs}ms | Sharp: ${result.sharpMs}ms)"
                        tvStats.visibility = View.VISIBLE

                        resultImageView.setImageBitmap(result.enhancedBitmap)
                        resultImageView.visibility = View.VISIBLE
                        viewFinder.visibility = View.GONE
                        cameraControls.visibility = View.GONE
                        resultControls.visibility = View.VISIBLE
                        btnCompare.text = "Show Original"
                        progressBar.visibility = View.GONE
                        btnCapture.isEnabled = true
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    progressBar.visibility = View.GONE
                    btnCapture.isEnabled = true
                    Toast.makeText(this@MainActivity, "Capture error: ${exception.message}", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    private fun imageProxyToBitmap(image: ImageProxy): Bitmap {
        val buffer: ByteBuffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        val rotation = image.imageInfo.rotationDegrees
        return if (rotation != 0) {
            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        } else {
            raw
        }
    }

    private fun scaleBitmap(src: Bitmap, maxDim: Int): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= maxDim && h <= maxDim) return src
        val ratio = maxDim.toFloat() / maxOf(w, h)
        return Bitmap.createScaledBitmap(src, (w * ratio).toInt(), (h * ratio).toInt(), true)
    }

    private fun saveToGallery(bitmap: Bitmap) {
        val filename = "AutoEnhance_${System.currentTimeMillis()}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/AutoEnhanceCam")
            }
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
            }
            Toast.makeText(this, "Saved to Gallery!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun resetToCamera() {
        resultImageView.visibility = View.GONE
        tvStats.visibility = View.GONE
        resultControls.visibility = View.GONE
        viewFinder.visibility = View.VISIBLE
        cameraControls.visibility = View.VISIBLE
    }

    private fun allPermissionsGranted() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 10 && allPermissionsGranted()) {
            startCamera()
        } else {
            Toast.makeText(this, "Camera permission is required", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}
