package fi.vladi.funnycam.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import fi.vladi.funnycam.background.EffectFrame

/** The restored image replaces the entire analyzed camera viewport, not only a stale mask.
 * The 3D TextureView above uses the same dimensions, crop and mirror. */
class EffectLayer(context:Context):View(context){
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var frame:EffectFrame?=null
    private var diagnostic=false
    private val expire=Runnable{frame=null;invalidate()}
    fun show(f:EffectFrame?,maskMode:Boolean){
        removeCallbacks(expire)
        frame=f;diagnostic=maskMode
        if(f!=null)postDelayed(expire,(350L-(SystemClock.uptimeMillis()-f.pose.timestampMs)).coerceAtLeast(0L))
        invalidate()
    }
    override fun onDraw(canvas:Canvas){
        val f=frame?:return
        if(SystemClock.uptimeMillis()-f.pose.timestampMs>350L)return
        val bitmap=(if(diagnostic)f.diagnosticMask else f.image)?:return
        val p=f.pose
        if(p.width<=0||p.height<=0)return
        val scale=minOf(width.toFloat()/p.width,height.toFloat()/p.height)
        val w=p.width*scale;val h=p.height*scale
        val left=(width-w)/2;val top=(height-h)/2
        canvas.save()
        if(p.mirrored)canvas.scale(-1f,1f,width/2f,height/2f)
        canvas.drawBitmap(bitmap,null,RectF(left,top,left+w,top+h),paint)
        canvas.restore()
    }
    override fun onDetachedFromWindow(){show(null,false);super.onDetachedFromWindow()}
}
