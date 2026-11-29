package fi.vladi.funnycam

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.TextureView
import android.util.Log
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.lifecycle.Lifecycle
import fi.vladi.funnycam.tracking.PoseTracker
import fi.vladi.funnycam.ui.PoseOverlay
import fi.vladi.funnycam.renderer.SkeletonRenderer
import fi.vladi.funnycam.tracking.PoseFrame
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private lateinit var preview: PreviewView
    private lateinit var overlay: PoseOverlay
    private var skeleton: SkeletonRenderer? = null
    private var diagnostic = false
    private lateinit var status: TextView
    private lateinit var switchButton: Button
    private lateinit var allowButton: Button
    private val executor = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var tracker: PoseTracker? = null // executor only
    private var front = false
    @Volatile private var generation = 0
    private var requestedProvider = false
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else permissionMissing()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        front = savedInstanceState?.getBoolean("front") ?: false
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        preview = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
        overlay = PoseOverlay(this)
        root.addView(preview, FrameLayout.LayoutParams(-1, -1))
        val characterLayer = TextureView(this).apply { isOpaque = false }
        root.addView(characterLayer, FrameLayout.LayoutParams(-1, -1))
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        try { skeleton = SkeletonRenderer(this, characterLayer) }
        catch (e: Exception) { Log.e("FunnyCam", "3D initialization failed", e); diagnostic = true }
        catch (e: LinkageError) { Log.e("FunnyCam", "3D native library unavailable", e); diagnostic = true }
        overlay.visibility = if (diagnostic) View.VISIBLE else View.INVISIBLE
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundColor(0xB0000000.toInt())
        }
        top.addView(TextView(this).apply { text = getString(R.string.app_name); textSize = 25f; setTextColor(Color.WHITE) })
        top.addView(TextView(this).apply { text = getString(R.string.prototype); textSize = 11f; setTextColor(0xffc7ff57.toInt()) })
        status = TextView(this).apply { text = getString(R.string.starting); setTextColor(Color.WHITE) }
        top.addView(status)
        root.addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(0xB0000000.toInt())
        }
        switchButton = Button(this).apply {
            text = getString(R.string.switch_camera); isEnabled = false
            setOnClickListener { front = !front; bindCamera() }
        }
        allowButton = Button(this).apply {
            text = getString(R.string.camera_permission); visibility = View.GONE
            setOnClickListener { permission.launch(Manifest.permission.CAMERA) }
        }
        val modeButton = Button(this).apply {
            isEnabled = skeleton != null
            setText(if (diagnostic) R.string.show_skeleton else R.string.show_points)
            setOnClickListener {
                diagnostic = !diagnostic
                skeleton?.setEnabled(!diagnostic)
                overlay.visibility = if (diagnostic) View.VISIBLE else View.INVISIBLE
                setText(if (diagnostic) R.string.show_skeleton else R.string.show_points)
            }
        }
        bottom.addView(modeButton)
        bottom.addView(switchButton); bottom.addView(allowButton)
        root.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom); insets
        }
        setContentView(root)
        if (hasPermission()) startCamera() else {
            permissionMissing(); permission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun hasPermission() = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    private fun permissionMissing() {
        status.setText(R.string.permission_required); allowButton.visibility = View.VISIBLE; switchButton.isEnabled = false
    }
    private fun startCamera() {
        allowButton.visibility = View.GONE
        if (requestedProvider) return
        requestedProvider = true
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (!isDestroyed) {
                try { provider = future.get(); preview.doOnLayout { bindCamera() } }
                catch (e: Exception) { requestedProvider = false; status.setText(R.string.camera_error) }
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCamera() {
        val p = provider ?: return
        if (isDestroyed || !hasPermission()) return
        val viewport = preview.viewPort ?: return
        val id = ++generation
        analysis?.clearAnalyzer()
        p.unbindAll()
        showPose(null)
        status.setText(R.string.starting)
        switchButton.isEnabled = false
        val rear = CameraSelector.DEFAULT_BACK_CAMERA
        val selfie = CameraSelector.DEFAULT_FRONT_CAMERA
        val selected = try {
            if (p.hasCamera(if (front) selfie else rear)) if (front) selfie else rear
            else if (p.hasCamera(if (front) rear else selfie)) { front = !front; if (front) selfie else rear }
            else throw IllegalStateException("No camera")
        } catch (e: Exception) { status.setText(R.string.camera_error); return }
        val mirror = front
        val canSwitch = try { p.hasCamera(rear) && p.hasCamera(selfie) } catch (e: Exception) { false }
        executor.execute {
            try {
                tracker?.close(); tracker = null
                if (id != generation) return@execute
                val session = PoseTracker(applicationContext, mirror, { frame ->
                    runOnUiThread {
                        if (id == generation && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                            showPose(frame)
                            status.text = if (frame.joints.isEmpty()) getString(R.string.searching)
                            else getString(R.string.tracked, frame.inferenceMs, frame.joints.size)
                        }
                    }
                }, {
                    runOnUiThread {
                        if (id == generation && !isDestroyed) { showPose(null); status.setText(R.string.tracking_error) }
                    }
                })
                tracker = session
                runOnUiThread {
                    if (id != generation || isDestroyed) return@runOnUiThread
                    try {
                        val rotation = preview.display.rotation
                        val live = Preview.Builder().setTargetRotation(rotation).build()
                        live.setSurfaceProvider(preview.surfaceProvider)
                        val frames = ImageAnalysis.Builder()
                            .setTargetRotation(rotation)
                            .setTargetResolution(android.util.Size(640, 480))
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                            .build()
                        frames.setAnalyzer(executor) { image ->
                            if (id == generation) session.analyze(image) else image.close()
                        }
                        analysis = frames
                        p.bindToLifecycle(this, selected, UseCaseGroup.Builder().setViewPort(viewport)
                            .addUseCase(live).addUseCase(frames).build())
                        status.setText(R.string.searching)
                        switchButton.isEnabled = canSwitch
                    } catch (e: Exception) {
                        analysis?.clearAnalyzer(); p.unbindAll()
                        status.setText(R.string.camera_error); switchButton.isEnabled = canSwitch
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (id == generation && !isDestroyed) {
                        status.setText(R.string.tracking_error); switchButton.isEnabled = canSwitch
                    }
                }
            }
        }
    }

    private fun showPose(frame: PoseFrame?) { overlay.show(frame); skeleton?.submit(frame) }
    override fun onStart() { super.onStart(); skeleton?.start() }
    override fun onStop() { showPose(null); skeleton?.stop(); super.onStop() }
    override fun onSaveInstanceState(outState: Bundle) { outState.putBoolean("front", front); super.onSaveInstanceState(outState) }
    override fun onDestroy() {
        generation++
        analysis?.clearAnalyzer(); provider?.unbindAll()
        executor.execute { tracker?.close(); tracker = null }
        executor.shutdown()
        skeleton?.close(); skeleton = null
        super.onDestroy()
    }
}
