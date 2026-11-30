package fi.vladi.funnycam.background

import android.graphics.Bitmap
import fi.vladi.funnycam.segmentation.PersonMask
import fi.vladi.funnycam.tracking.PoseFrame
import fi.vladi.funnycam.tracking.TrackingSample

enum class BackgroundState { EMPTY, WAITING, READY, REMOVING, MASK_MISSING, SCENE_CHANGED, TOO_CLOSE, LIVE_READY, LIVE_RESTORED, LIVE_ESTIMATED }
enum class EffectMode { LIVE, STUDIO }
data class EffectFrame(val pose:PoseFrame,val image:Bitmap?,val diagnosticMask:Bitmap?,
                       val state:BackgroundState,val revision:Long,
                       val historical:Int=0,val invented:Int=0)

/** One instance per camera binding. Clean pixels exist in RAM only. */
class BackgroundSession(private var mode:EffectMode=EffectMode.LIVE) {
    private val live=LiveScene()
    @Synchronized fun setMode(value:EffectMode){if(mode!=value){mode=value;resetInternal()}}
    private var clean:IntArray?=null
    private var width=0
    private var height=0
    private var waiting=false
    private var emptySince=-1L
    private var emptyFrames=0
    private var revision=0L
    private var requestAfter=0L
    private var changedFrames=0
    @Synchronized fun capture(afterMs:Long):Long{
        resetInternal();if(mode==EffectMode.STUDIO){waiting=true;requestAfter=afterMs};return revision
    }
    @Synchronized fun reset():Long{resetInternal();return revision}
    @Synchronized fun currentRevision()=revision
    private fun resetInternal(){
        live.reset();clean=null;waiting=false;emptySince=-1;emptyFrames=0
        width=0;height=0;changedFrames=0;revision++
    }

    @Synchronized fun process(sample:TrackingSample,diagnostic:Boolean):EffectFrame{
        val p=sample.pose;val w=p.width;val h=p.height
        val mask=sample.mask
        val detected=p.joints.isNotEmpty()
        val maskBitmap=if(diagnostic && mask!=null){
            val pixels=IntArray(mask.values.size){i->
                val a=(mask.values[i].takeIf{it.isFinite()}?.coerceIn(0f,1f)?:0f)
                ((a*175).toInt() shl 24) or 0x00ff42
            }
            Bitmap.createBitmap(pixels,mask.width,mask.height,Bitmap.Config.ARGB_8888)
        }else null
        fun result(state:BackgroundState,image:Bitmap?=null)=EffectFrame(p,image,maskBitmap,state,revision)
        if(mode==EffectMode.LIVE){
            if(detected && (mask==null||!mask.hasForeground())){
                live.reset();return result(BackgroundState.MASK_MISSING)
            }
            if(!detected && mask?.hasForeground()==true){
                live.reset();return result(BackgroundState.MASK_MISSING)
            }
            val scene=live.process(sample.pixels,w,h,mask,p.timestampMs)
                ?:return result(BackgroundState.TOO_CLOSE)
            val state=if(!detected)BackgroundState.LIVE_READY
                else if(scene.invented>0)BackgroundState.LIVE_ESTIMATED else BackgroundState.LIVE_RESTORED
            val image=if(diagnostic)null else Bitmap.createBitmap(scene.pixels,scene.width,scene.height,Bitmap.Config.ARGB_8888)
            return EffectFrame(p,image,maskBitmap,state,revision,scene.historical,scene.invented)
        }
        if(waiting && p.timestampMs>=requestAfter){
            if(!detected && mask?.hasForeground()!=true){
                if(emptySince<0)emptySince=p.timestampMs
                emptyFrames++
                if(emptyFrames>=3 && p.timestampMs-emptySince>=400L){
                    clean=sample.pixels.copyOf();width=w;height=h;waiting=false
                }
            }else{emptySince=-1;emptyFrames=0}
        }
        if(waiting)return result(BackgroundState.WAITING)
        if(!detected && mask?.hasForeground()==true)return result(BackgroundState.MASK_MISSING)
        val bg=clean?:return result(BackgroundState.EMPTY)
        if(w!=width||h!=height){resetInternal();return result(BackgroundState.SCENE_CHANGED)}
        if(detected && (mask==null||!mask.hasForeground()))return result(BackgroundState.MASK_MISSING)
        val expanded=mask?.expanded()
        val diff=BackgroundMath.sceneDifference(sample.pixels,bg,w,h,expanded)
        if(diff==null)return result(BackgroundState.TOO_CLOSE)
        if(diff>26f){
            changedFrames++
            if(changedFrames>=3){resetInternal();return result(BackgroundState.SCENE_CHANGED)}
            // Do not display mismatched background even during debounce.
            return result(BackgroundState.SCENE_CHANGED)
        }
        changedFrames=0
        if(!detected||expanded==null)return result(BackgroundState.READY)
        if(diagnostic)return result(BackgroundState.REMOVING)
        val pixels=BackgroundMath.composite(sample.pixels,bg,w,h,expanded)
        return result(BackgroundState.REMOVING,Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888))
    }
}
