package fi.vladi.funnycam.background

import fi.vladi.funnycam.segmentation.PersonMask
import kotlin.math.abs
import kotlin.math.roundToInt

object BackgroundMath {
    fun alpha(confidence:Float):Float {
        val t=((confidence-.12f)/.48f).coerceIn(0f,1f)
        return t*t*(3-2*t)
    }
    fun blend(current:Int,clean:Int,alpha:Float):Int{
        if(alpha<=0f)return current or (0xff shl 24)
        if(alpha>=1f)return clean or (0xff shl 24)
        fun channel(s:Int):Int{
            val a=current ushr s and 255;val b=clean ushr s and 255
            return (a+(b-a)*alpha).roundToInt().coerceIn(0,255)
        }
        return (0xff shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
    fun composite(current:IntArray,clean:IntArray,w:Int,h:Int,mask:PersonMask):IntArray {
        require(current.size==w*h && clean.size==current.size)
        return IntArray(current.size){i->blend(current[i],clean[i],alpha(mask.sample(i%w,i/w,w,h)))}
    }
    /** Coarse mismatch detector, not camera-motion estimation. Null means insufficient background visible. */
    fun sceneDifference(current:IntArray,clean:IntArray,w:Int,h:Int,mask:PersonMask?):Float?{
        var sum=0L;var count=0;var total=0
        val stride=maxOf(1,minOf(w,h)/40)
        for(y in 0 until h step stride)for(x in 0 until w step stride){
            total++
            if(mask!=null && mask.sample(x,y,w,h)>.08f)continue
            val a=current[y*w+x];val b=clean[y*w+x]
            sum+=abs((a ushr 16 and 255)-(b ushr 16 and 255))
            sum+=abs((a ushr 8 and 255)-(b ushr 8 and 255))
            sum+=abs((a and 255)-(b and 255))
            count++
        }
        return if(count<maxOf(1,total/5))null else sum.toFloat()/(count*3)
    }
}
