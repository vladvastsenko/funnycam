package fi.vladi.funnycam.tracking

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import java.util.concurrent.atomic.AtomicReference

/** Construct, submit and close on the same single-thread camera executor. */
class PoseTracker(context: Context, private val mirrored: Boolean,
                  private val onFrame: (PoseFrame) -> Unit,
                  private val onError: (Throwable) -> Unit) : AutoCloseable {
    private data class Pending(val image: MPImage, val width: Int, val height: Int, val time: Long)
    private val pending = AtomicReference<Pending?>(null)
    @Volatile private var closed = false
    private var lastTimestamp = -1L
    private val landmarker = PoseLandmarker.createFromOptions(context,
        PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("pose_landmarker_lite.task").build())
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setNumPoses(1)
            .setMinPoseDetectionConfidence(.5f)
            .setMinPosePresenceConfidence(.5f)
            .setMinTrackingConfidence(.5f)
            .setResultListener { result, _ ->
                val job = pending.getAndSet(null)
                if (job != null) {
                    try {
                        if (!closed) {
                            val joints = result.landmarks().firstOrNull().orEmpty().map {
                                Joint(it.x(), it.y(), it.z(), it.visibility().orElse(1f))
                            }
                            val world = result.worldLandmarks().firstOrNull().orEmpty().map {
                                Joint(it.x(), it.y(), it.z(), it.visibility().orElse(1f))
                            }
                            onFrame(PoseFrame(joints, world, job.width, job.height, job.time,
                                SystemClock.uptimeMillis() - job.time, mirrored))
                        }
                    } finally { job.image.close() }
                }
            }
            .setErrorListener { error ->
                pending.getAndSet(null)?.image?.close()
                if (!closed) onError(error)
            }.build())

    fun analyze(proxy: ImageProxy) {
        try {
            if (closed || pending.get() != null) return
            val crop = proxy.cropRect
            val rotation = proxy.imageInfo.rotationDegrees
            val raw = proxy.toBitmap()
            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
            val upright = Bitmap.createBitmap(raw, crop.left, crop.top, crop.width(), crop.height(), matrix, true)
            if (upright !== raw) raw.recycle()
            val image = BitmapImageBuilder(upright).build()
            val timestamp = maxOf(SystemClock.uptimeMillis(), lastTimestamp + 1)
            lastTimestamp = timestamp
            val job = Pending(image, upright.width, upright.height, timestamp)
            pending.set(job)
            try {
                landmarker.detectAsync(image, timestamp)
            } catch (e: Exception) {
                if (pending.compareAndSet(job, null)) image.close()
                throw e
            }
        } catch (e: Exception) {
            if (!closed) onError(e)
        } finally { proxy.close() }
    }

    override fun close() {
        closed = true
        try { landmarker.close() }
        finally { pending.getAndSet(null)?.image?.close() }
    }
}
