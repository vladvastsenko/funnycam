package fi.vladi.funnycam

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import fi.vladi.funnycam.diagnostics.PerformanceMeter
import fi.vladi.funnycam.diagnostics.DeviceVitals
import fi.vladi.funnycam.tracking.ComputeMode
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicBoolean
import fi.vladi.funnycam.background.BackgroundSession
import fi.vladi.funnycam.background.BackgroundState
import fi.vladi.funnycam.background.EffectFrame
import fi.vladi.funnycam.background.EffectMode
import fi.vladi.funnycam.ui.EffectLayer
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
    private lateinit var delegateButton: Button
    private lateinit var metrics: TextView
    private val meter=PerformanceMeter()
    private val main=Handler(Looper.getMainLooper())
    private var requested=ComputeMode.CPU
    private var activeCompute=ComputeMode.CPU
    private var fellBack=false
    @Volatile private var minIntervalMs=33L
    private var cameraBound=false
    private var lastFrameAt=0L
    private val resize=Runnable { if(acceptingFrames && provider!=null) bindCamera() }
    private val tick=object:Runnable{
        override fun run(){
            if(!acceptingFrames)return
            val now=SystemClock.uptimeMillis()
            if(lastFrameAt!=0L && now-lastFrameAt>400L){clearEffect();lastFrameAt=0L}
            val s=meter.sample(now)
            if(s!=null){
                val v=DeviceVitals.read(this@MainActivity)
                val hot=(v.thermal?:0)>=3
                minIntervalMs=if(hot)66L else 33L
                skeleton?.minRenderIntervalNs=if(hot)66_000_000L else 32_000_000L
                fun fmt(n:Float?)=n?.let{String.format(java.util.Locale.forLanguageTag("ru"),"%.1f",it)}?:"—"
                val thermal=v.thermal?.let{getString(when(it){
                    0->R.string.thermal_none
                    1->R.string.thermal_light
                    2->R.string.thermal_moderate
                    3->R.string.thermal_severe
                    4->R.string.thermal_critical
                    5->R.string.thermal_emergency
                    else->R.string.thermal_shutdown
                })}?:"—"
                metrics.text=getString(R.string.metrics,activeCompute.name,
                    if(fellBack)getString(R.string.cpu_fallback) else "",
                    fmt(s.analysisFps),fmt(s.renderFps),fmt(s.inferenceMs),fmt(s.deliveryMs),
                    v.heapMb,v.nativeMb,fmt(v.batteryC),thermal)
            }
            main.postDelayed(this,500L)
        }
    }
    private val expirePose=Runnable {
        if(acceptingFrames && SystemClock.uptimeMillis()-lastFrameAt>=350L)clearEffect()
    }
    @Volatile private var diagnostic = false
    private lateinit var effect: EffectLayer
    private lateinit var bgStatus: TextView
    private var background: BackgroundSession? = null
    private var effectMode=EffectMode.LIVE
    private lateinit var studioControls:LinearLayout
    @Volatile private var acceptingFrames = false
    private data class UiFrame(val generation: Int, val source: BackgroundSession, val frame: EffectFrame)
    private val mailbox = AtomicReference<UiFrame?>(null)
    private val uiQueued = AtomicBoolean(false)
    private val drain = object : Runnable {
        override fun run() {
            val item = mailbox.getAndSet(null)
            if (item != null && item.generation == generation && acceptingFrames &&
                background === item.source && item.frame.revision == item.source.currentRevision() &&
                SystemClock.uptimeMillis() - item.frame.pose.timestampMs <= 350L) {
                val frame = item.frame.pose
                lastFrameAt=SystemClock.uptimeMillis()
                meter.analysis(frame.inferenceMs,lastFrameAt-frame.timestampMs)
                main.removeCallbacks(expirePose);main.postDelayed(expirePose,350L)
                effect.show(item.frame, diagnostic)
                val unsafe=item.frame.state==BackgroundState.MASK_MISSING||item.frame.state==BackgroundState.TOO_CLOSE
                showPose(if(unsafe&&!diagnostic)null else frame)
                status.text = if (frame.joints.isEmpty()) getString(R.string.searching)
                    else getString(R.string.tracked, frame.inferenceMs, frame.joints.size)
                bgStatus.setText(when(item.frame.state) {
                    BackgroundState.EMPTY -> R.string.bg_empty
                    BackgroundState.WAITING -> R.string.bg_waiting
                    BackgroundState.READY -> R.string.bg_ready
                    BackgroundState.REMOVING -> R.string.bg_removing
                    BackgroundState.MASK_MISSING -> R.string.bg_mask_missing
                    BackgroundState.SCENE_CHANGED -> R.string.bg_changed
                    BackgroundState.TOO_CLOSE -> R.string.bg_too_close
                    BackgroundState.LIVE_READY -> R.string.live_ready
                    BackgroundState.LIVE_RESTORED -> R.string.live_restored
                    BackgroundState.LIVE_ESTIMATED -> R.string.live_estimated
                })
            }
            uiQueued.set(false)
            if (mailbox.get() != null && uiQueued.compareAndSet(false,true)) main.post(this)
        }
    }
    private fun publish(item:UiFrame) {
        if (!acceptingFrames || item.generation != generation) return
        mailbox.set(item)
        if (uiQueued.compareAndSet(false,true)) main.post(drain)
    }
    private fun clearEffect() {
        mailbox.set(null);effect.show(null,diagnostic);showPose(null)
    }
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
        effectMode=if(savedInstanceState?.getBoolean("studio")==true)EffectMode.STUDIO else EffectMode.LIVE
        requested=if(savedInstanceState?.getBoolean("gpu")==true)ComputeMode.GPU else ComputeMode.CPU
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        preview = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
        overlay = PoseOverlay(this)
        root.addView(preview, FrameLayout.LayoutParams(-1, -1))
        effect = EffectLayer(this)
        root.addView(effect, FrameLayout.LayoutParams(-1,-1))
        val characterLayer = TextureView(this).apply { isOpaque = false }
        root.addView(characterLayer, FrameLayout.LayoutParams(-1, -1))
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        try { skeleton = SkeletonRenderer(this, characterLayer) { meter.render() } }
        catch (e: Exception) { Log.e("FunnyCam", "3D initialization failed", e); diagnostic = true }
        catch (e: LinkageError) { Log.e("FunnyCam", "3D native library unavailable", e); diagnostic = true }
        this@MainActivity.overlay.visibility = if (diagnostic) View.VISIBLE else View.INVISIBLE
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundColor(0xB0000000.toInt())
        }
        top.addView(TextView(this).apply { text = getString(R.string.app_name); textSize = 25f; setTextColor(Color.WHITE) })
        top.addView(TextView(this).apply { text = getString(R.string.prototype); textSize = 11f; setTextColor(0xffc7ff57.toInt()) })
        status = TextView(this).apply { text = getString(R.string.starting); setTextColor(Color.WHITE) }
        top.addView(status)
        bgStatus = TextView(this).apply { setText(if(effectMode==EffectMode.LIVE) R.string.live_ready else R.string.bg_empty); setTextColor(Color.WHITE) }
        top.addView(bgStatus)
        metrics=TextView(this).apply{setTextColor(Color.WHITE);textSize=11f;setText(R.string.metrics_waiting)}
        top.addView(metrics)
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
                effect.show(null,diagnostic)
                skeleton?.setEnabled(!diagnostic)
                this@MainActivity.overlay.visibility = if (diagnostic) View.VISIBLE else View.INVISIBLE
                setText(if (diagnostic) R.string.show_skeleton else R.string.show_points)
            }
        }
        val capture = Button(this).apply {
            setText(R.string.capture_background)
            setOnClickListener {
                if(this@MainActivity.background==null)return@setOnClickListener
                this@MainActivity.background?.capture(SystemClock.uptimeMillis())
                clearEffect();bgStatus.setText(R.string.bg_waiting)
            }
        }
        val reset = Button(this).apply {
            setText(R.string.reset_background)
            setOnClickListener {
                this@MainActivity.background?.reset();clearEffect();bgStatus.setText(if(effectMode==EffectMode.LIVE)R.string.live_ready else R.string.bg_empty)
            }
        }
        val backgroundButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(capture, LinearLayout.LayoutParams(0,-2,1f))
            addView(reset, LinearLayout.LayoutParams(0,-2,1f))
        }
        studioControls=backgroundButtons
        studioControls.visibility=if(effectMode==EffectMode.STUDIO)View.VISIBLE else View.GONE
        val effectModeButton=Button(this).apply{
            setText(if(effectMode==EffectMode.LIVE)R.string.mode_live else R.string.mode_studio)
            setOnClickListener{
                effectMode=if(effectMode==EffectMode.LIVE)EffectMode.STUDIO else EffectMode.LIVE
                this@MainActivity.background?.setMode(effectMode)
                clearEffect()
                studioControls.visibility=if(effectMode==EffectMode.STUDIO)View.VISIBLE else View.GONE
                setText(if(effectMode==EffectMode.LIVE)R.string.mode_live else R.string.mode_studio)
                bgStatus.setText(if(effectMode==EffectMode.LIVE)R.string.live_ready else R.string.bg_empty)
            }
        }
        bottom.addView(effectModeButton)
        bottom.addView(backgroundButtons)
        delegateButton=Button(this).apply{
            setText(if(requested==ComputeMode.GPU)R.string.use_cpu else R.string.use_gpu)
            isEnabled=false
            setOnClickListener {
                requested=if(requested==ComputeMode.CPU)ComputeMode.GPU else ComputeMode.CPU
                setText(if(requested==ComputeMode.GPU)R.string.use_cpu else R.string.use_gpu)
                bindCamera()
            }
        }
        bottom.addView(modeButton)
        bottom.addView(delegateButton)
        bottom.addView(switchButton); bottom.addView(allowButton)
        root.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom); insets
        }
        setContentView(root)
        preview.addOnLayoutChangeListener { _,l,t,r,b,ol,ot,orr,ob ->
            if(r-l!=orr-ol || b-t!=ob-ot){main.removeCallbacks(resize);if(cameraBound)main.postDelayed(resize,180L)}
        }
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
                try { provider = future.get(); preview.doOnLayout { if(acceptingFrames&&!cameraBound)bindCamera() } }
                catch (e: Exception) { requestedProvider = false; status.setText(R.string.camera_error) }
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCamera() {
        val p = provider ?: return
        if (isDestroyed || !hasPermission() || !acceptingFrames) return
        val viewport = preview.viewPort ?: return
        val id = ++generation
        cameraBound=true
        meter.reset(SystemClock.uptimeMillis())
        val bg = BackgroundSession(effectMode)
        background = bg
        clearEffect()
        bgStatus.setText(if(effectMode==EffectMode.LIVE)R.string.live_ready else R.string.bg_empty)
        analysis?.clearAnalyzer()
        p.unbindAll()
        showPose(null)
        status.setText(R.string.starting)
        switchButton.isEnabled = false
        delegateButton.isEnabled=false
        val requestedMode=requested
        val rear = CameraSelector.DEFAULT_BACK_CAMERA
        val selfie = CameraSelector.DEFAULT_FRONT_CAMERA
        val selected = try {
            if (p.hasCamera(if (front) selfie else rear)) if (front) selfie else rear
            else if (p.hasCamera(if (front) rear else selfie)) { front = !front; if (front) selfie else rear }
            else throw IllegalStateException("No camera")
        } catch (e: Exception) { cameraBound=false;status.setText(R.string.camera_error);delegateButton.isEnabled=true;return }
        val mirror = front
        val canSwitch = try { p.hasCamera(rear) && p.hasCamera(selfie) } catch (e: Exception) { false }
        executor.execute {
            try {
                tracker?.close(); tracker = null
                if (id != generation) return@execute
                val session = PoseTracker(applicationContext, mirror, requestedMode, { mode, fallback ->
                    main.post {
                        if(id==generation && acceptingFrames){
                            activeCompute=mode;fellBack=fallback
                        }
                    }
                }, { frame ->
                    if (id == generation && acceptingFrames) {
                        val composed = bg.process(frame,diagnostic)
                        publish(UiFrame(id,bg,composed))
                    }
                }, {
                    runOnUiThread {
                        if (id == generation && !isDestroyed && acceptingFrames) { clearEffect(); status.setText(R.string.tracking_error) }
                    }
                })
                tracker = session
                runOnUiThread {
                    if (id != generation || isDestroyed || !acceptingFrames) return@runOnUiThread
                    try {
                        val rotation = preview.display.rotation
                        val live = Preview.Builder().setTargetRotation(rotation).build()
                        live.setSurfaceProvider(preview.surfaceProvider)
                        val frames = ImageAnalysis.Builder()
                            .setTargetRotation(rotation)
                            .setResolutionSelector(ResolutionSelector.Builder()
                                .setResolutionStrategy(ResolutionStrategy(android.util.Size(640,480),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build())
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                            .build()
                        frames.setAnalyzer(executor) { image ->
                            if (id == generation && acceptingFrames) session.analyze(image,minIntervalMs) else image.close()
                        }
                        analysis = frames
                        p.bindToLifecycle(this, selected, UseCaseGroup.Builder().setViewPort(viewport)
                            .addUseCase(live).addUseCase(frames).build())
                        status.setText(R.string.searching)
                        switchButton.isEnabled = canSwitch
                        delegateButton.isEnabled=true
                    } catch (e: Exception) {
                        cameraBound=false;analysis?.clearAnalyzer(); p.unbindAll()
                        status.setText(R.string.camera_error); switchButton.isEnabled = canSwitch;delegateButton.isEnabled=true
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (id == generation && !isDestroyed) {
                        cameraBound=false;status.setText(R.string.tracking_error); switchButton.isEnabled = canSwitch;delegateButton.isEnabled=true
                    }
                }
            }
        }
    }

    private fun showPose(frame: PoseFrame?) { overlay.show(frame); skeleton?.submit(frame) }
    override fun onStart() { super.onStart(); acceptingFrames = true; meter.reset(SystemClock.uptimeMillis());main.post(tick);skeleton?.start();if(provider!=null)preview.doOnLayout{if(acceptingFrames&&!cameraBound)bindCamera()} }
    override fun onStop() {
        acceptingFrames=false;generation++;cameraBound=false
        main.removeCallbacks(tick);main.removeCallbacks(resize);main.removeCallbacks(expirePose)
        background=null;clearEffect();lastFrameAt=0
        analysis?.clearAnalyzer();analysis=null;provider?.unbindAll()
        executor.execute { tracker?.close();tracker=null }
        bgStatus.setText(if(effectMode==EffectMode.LIVE)R.string.live_ready else R.string.bg_empty);skeleton?.stop();super.onStop()
    }
    override fun onSaveInstanceState(outState: Bundle) { outState.putBoolean("front", front);outState.putBoolean("gpu",requested==ComputeMode.GPU);outState.putBoolean("studio",effectMode==EffectMode.STUDIO); super.onSaveInstanceState(outState) }
    override fun onDestroy() {
        acceptingFrames = false
        generation++
        background = null
        clearEffect(); main.removeCallbacksAndMessages(null)
        analysis?.clearAnalyzer(); provider?.unbindAll()
        executor.execute { tracker?.close(); tracker = null }
        executor.shutdown()
        skeleton?.close(); skeleton = null
        super.onDestroy()
    }
}
