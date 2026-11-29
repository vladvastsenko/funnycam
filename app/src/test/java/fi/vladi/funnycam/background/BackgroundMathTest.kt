package fi.vladi.funnycam.background
import fi.vladi.funnycam.segmentation.PersonMask
import org.junit.Assert.*
import org.junit.Test

class BackgroundMathTest{
    @Test fun fullyMaskedPixelUsesCleanBackground(){
        val live=intArrayOf(0xffff0000.toInt(),0xff00ff00.toInt())
        val bg=intArrayOf(0xff112233.toInt(),0xff445566.toInt())
        val result=BackgroundMath.composite(live,bg,2,1,PersonMask(2,1,floatArrayOf(1f,0f)))
        assertEquals(bg[0],result[0]);assertEquals(live[1],result[1])
    }
    @Test fun dilationExpandsSilhouette(){
        val m=PersonMask(5,1,floatArrayOf(0f,0f,1f,0f,0f)).expanded(1)
        assertArrayEquals(floatArrayOf(0f,1f,1f,1f,0f),m.values,.001f)
    }
    @Test fun maskCoordinatesScaleToImage(){
        val m=PersonMask(2,1,floatArrayOf(0f,1f))
        assertEquals(0f,m.sample(0,0,4,1),.001f)
        assertEquals(1f,m.sample(3,0,4,1),.001f)
    }
    @Test fun excludesForegroundFromSceneCheck(){
        val live=intArrayOf(-1,0xff000000.toInt())
        val bg=intArrayOf(0xff000000.toInt(),0xff000000.toInt())
        assertEquals(0f,BackgroundMath.sceneDifference(live,bg,2,1,PersonMask(2,1,floatArrayOf(1f,0f)))!!,.001f)
    }
    @Test fun detectsLargeSceneChange(){
        assertEquals(255f,BackgroundMath.sceneDifference(intArrayOf(-1),intArrayOf(0xff000000.toInt()),1,1,null)!!,.001f)
    }
    @Test fun refusesInsufficientVisibleBackground(){
        assertNull(BackgroundMath.sceneDifference(intArrayOf(-1),intArrayOf(-1),1,1,PersonMask(1,1,floatArrayOf(1f))))
    }
}
