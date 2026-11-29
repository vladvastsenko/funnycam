package fi.vladi.funnycam.tracking

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import fi.vladi.funnycam.segmentation.PersonMask
import java.nio.ByteOrder

data class TrackingSample(val pose:PoseFrame,val pixels:IntArray,val mask:PersonMask?)

/** Synchronous VIDEO inference on the dedicated analysis executor, never the UI thread.
 * CameraX KEEP_ONLY_LATEST supplies backpressure. Mask, pixels and landmarks share one timestamp. */
class PoseTracker(context: Context, private val mirrored:Boolean,
                  private val onFrame:(TrackingSample)->Unit,
                  private val onError:(Throwable)->Unit):AutoCloseable {
    private var closed=false
    private var lastTimestamp=-1L
    private val landmarker=PoseLandmarker.createFromOptions(context,
        PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("pose_landmarker_lite.task").build())
            .setRunningMode(RunningMode.VIDEO)
            .setNumPoses(1)
            .setMinPoseDetectionConfidence(.5f)
            .setMinPosePresenceConfidence(.5f)
            .setMinTrackingConfidence(.5f)
            .setOutputSegmentationMasks(true)
            .build())

    fun analyze(proxy:ImageProxy){
        var raw:Bitmap?=null
        var upright:Bitmap?=null
        try{
            if(closed)return
            val started=SystemClock.uptimeMillis()
            val crop=proxy.cropRect
            val rotation=proxy.imageInfo.rotationDegrees
            val source=proxy.toBitmap()
            raw=source
            val matrix=Matrix().apply{postRotate(rotation.toFloat())}
            val bitmap=Bitmap.createBitmap(source,crop.left,crop.top,crop.width(),crop.height(),matrix,true)
            upright=bitmap
            val w=bitmap.width;val h=bitmap.height
            val pixels=IntArray(w*h)
            bitmap.getPixels(pixels,0,w,0,0,w,h)
            val timestamp=maxOf(started,lastTimestamp+1)
            lastTimestamp=timestamp
            val image=BitmapImageBuilder(bitmap).build()
            try{
                val result=landmarker.detectForVideo(image,timestamp)
                val masks=result.segmentationMasks().orElse(emptyList())
                val mask=try{
                    masks.firstOrNull()?.let{m->
                        val buffer=ByteBufferExtractor.extract(m).order(ByteOrder.nativeOrder()).asFloatBuffer()
                        val size=m.width*m.height
                        require(buffer.remaining()>=size){"Incomplete segmentation mask"}
                        val values=FloatArray(size);buffer.get(values)
                        PersonMask(m.width,m.height,values)
                    }
                }finally{masks.forEach{it.close()}}
                val joints=result.landmarks().firstOrNull().orEmpty().map{Joint(it.x(),it.y(),it.z(),it.visibility().orElse(1f))}
                val world=result.worldLandmarks().firstOrNull().orEmpty().map{Joint(it.x(),it.y(),it.z(),it.visibility().orElse(1f))}
                onFrame(TrackingSample(PoseFrame(joints,world,w,h,timestamp,SystemClock.uptimeMillis()-started,mirrored),pixels,mask))
            }finally{image.close()}
        }catch(e:Exception){if(!closed)onError(e)}
        finally{
            if(upright!==raw)upright?.recycle()
            raw?.recycle()
            proxy.close()
        }
    }

    override fun close(){if(!closed){closed=true;landmarker.close()}}
}
