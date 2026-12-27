package com.example.sudokusolver

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.util.Size
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Shows the camera, and reads a Sudoku puzzle from a photo.  Start it with the ScanPuzzle contract. */
class ScanActivity : AppCompatActivity() {

    /** For registerForActivityResult(): Returns the scanned puzzle, or null if the user went back. */
    class ScanPuzzle : ActivityResultContract<Unit, ScannedPuzzle?>() {
        override fun createIntent(context: Context, input: Unit) = Intent(context, ScanActivity::class.java)

        override fun parseResult(resultCode: Int, intent: Intent?): ScannedPuzzle? {
            val values = intent?.getIntArrayExtra(EXTRA_VALUES)
            val uncertainCells = intent?.getIntArrayExtra(EXTRA_UNCERTAIN_CELLS)
            if (resultCode != RESULT_OK || values == null || uncertainCells == null)
                return null
            return ScannedPuzzle(values, uncertainCells.toList())
        }
    }

    private lateinit var mPreviewView: PreviewView
    private lateinit var mMessage: TextView
    private lateinit var mBtnCapture: Button
    private lateinit var mProgress: View
    private lateinit var mScanExecutor: ExecutorService
    private var mCamera: Camera? = null

    private val mImageCapture = ImageCapture.Builder()
        // The full resolution would only use more memory & time
        .setResolutionSelector(ResolutionSelector.Builder()
            .setResolutionStrategy(ResolutionStrategy(Size(2048, 1536),
                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
            .build())
        .build()

    private val mRequestPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted)
                startCamera()
            else
                closeWithMessage(R.string.scan_no_permission)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_scan)
        mPreviewView = findViewById(R.id.preview_view)
        mMessage = findViewById(R.id.camera_message)
        mBtnCapture = findViewById(R.id.btn_capture)
        mProgress = findViewById(R.id.scan_progress)
        mScanExecutor = Executors.newSingleThreadExecutor()

        // Keep the controls clear of the system bars & camera cutout
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.scan_controls)) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        mBtnCapture.isEnabled = false // Until the camera is ready
        mBtnCapture.setOnClickListener { takePhoto() }
        mPreviewView.setOnTouchListener { view, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                view.performClick()
                val point = mPreviewView.meteringPointFactory.createPoint(event.x, event.y)
                mCamera?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
            }
            true
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
            startCamera()
        else if (savedInstanceState == null) // Otherwise the request is already on the screen
            mRequestPermission.launch(Manifest.permission.CAMERA)
    }

    override fun onDestroy() {
        super.onDestroy()
        mScanExecutor.shutdown()
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            if (isDestroyed)
                return@addListener
            try {
                val provider = providerFuture.get()
                val camera = if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA))
                    CameraSelector.DEFAULT_BACK_CAMERA
                else
                    CameraSelector.DEFAULT_FRONT_CAMERA
                val preview = Preview.Builder().build()
                preview.surfaceProvider = mPreviewView.surfaceProvider
                provider.unbindAll()
                mCamera = provider.bindToLifecycle(this, camera, preview, mImageCapture)
                mBtnCapture.isEnabled = true
            }
            catch (e: Exception) {
                Log.e(TAG, "Can't start the camera", e)
                closeWithMessage(R.string.scan_no_camera)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun takePhoto() {
        setBusy(true)
        // Use the orientation of the screen (what the user sees) rather than the one from the tilt
        // sensor, which is unreliable when holding the phone over a puzzle that's lying on a table
        mPreviewView.display?.let { mImageCapture.targetRotation = it.rotation }
        mImageCapture.takePicture(mScanExecutor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val puzzle = try {
                    image.use { photo ->
                        PuzzleScanner().use { it.scan(photo.toBitmap(), photo.imageInfo.rotationDegrees) }
                    }
                }
                catch (e: Exception) {
                    Log.e(TAG, "Can't read the photo", e)
                    null
                }
                runOnUiThread { showResult(puzzle) }
            }

            override fun onError(exception: ImageCaptureException) {
                Log.e(TAG, "Can't take a photo", exception)
                runOnUiThread { showResult(null) }
            }
        })
    }

    private fun showResult(puzzle: ScannedPuzzle?) {
        if (isFinishing || isDestroyed)
            return
        if (puzzle == null) {
            setBusy(false)
            mMessage.setText(R.string.scan_not_found)
            return
        }
        setResult(Activity.RESULT_OK, Intent()
            .putExtra(EXTRA_VALUES, puzzle.values)
            .putExtra(EXTRA_UNCERTAIN_CELLS, puzzle.uncertainCells.toIntArray()))
        finish()
    }

    private fun setBusy(busy: Boolean) {
        mBtnCapture.isEnabled = !busy
        mProgress.visibility = if (busy) View.VISIBLE else View.GONE
        mMessage.setText(if (busy) R.string.scan_reading else R.string.scan_instructions)
    }

    private fun closeWithMessage(message: Int) {
        Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
        finish()
    }

    companion object {
        private const val TAG = "ScanActivity"
        private const val EXTRA_VALUES = "values"
        private const val EXTRA_UNCERTAIN_CELLS = "uncertainCells"
    }
}
