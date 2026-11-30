package fi.vladi.funnycam.background

import fi.vladi.funnycam.segmentation.PersonMask
import org.junit.Assert.*
import org.junit.Test

class LiveSceneTest {
    private val red=0xffff0000.toInt()
    private val green=0xff00ff00.toInt()
    private val blue=0xff0000ff.toInt()

    @Test fun fillNeverUsesPersonColor(){
        val p=intArrayOf(green,red,red,blue)
        LiveScene.fillHoles(p,booleanArrayOf(true,false,false,true),4,1)
        assertFalse(p.contains(red));assertEquals(green,p[0]);assertEquals(blue,p[3])
    }
    @Test fun noMaskPreservesSceneGeometryWithoutStyle(){
        val p=IntArray(64){if(it%8<4)green else blue}
        val result=LiveScene().process(p,8,8,null,100,false)!!
        assertArrayEquals(p,result.pixels)
        assertEquals(0,result.invented)
    }
    @Test fun fullyOccludedSceneFailsSafely(){
        val mask=PersonMask(8,8,FloatArray(64){1f})
        assertNull(LiveScene().process(IntArray(64){red},8,8,mask,100))
    }
    @Test fun estimateTranslationOnTexturedScene(){
        val w=80;val h=60
        val old=IntArray(w*h){i-> val x=i%w;val y=i/w
            val v=(x*31+y*73+x*y*3) and 255
            (0xff shl 24) or (v shl 16) or ((v*7 and 255) shl 8) or (v*13 and 255)
        }
        val now=IntArray(w*h){i->val x=i%w;val y=i/w
            if(x>=4&&y>=2)old[(y-2)*w+x-4]else 0xff000000.toInt()
        }
        val valid=BooleanArray(w*h){it%w>=4&&it/w>=2}
        val result=LiveScene.estimateShift(old,BooleanArray(w*h){true},now,valid,w,h)
        assertEquals(LiveScene.Shift(4,2),result)
    }
    @Test fun maskedPixelsUseObservedHistoryAndResetDiscardsIt(){
        val w=80;val h=60
        val scene=LiveScene()
        val background=IntArray(w*h){i->if(i%w<40)green else blue}
        scene.process(background,w,h,null,100,false)
        val person=FloatArray(w*h){i->if(i%w in 30..49 && i/w in 20..39)1f else 0f}
        val current=IntArray(w*h){i->if(person[i]>0)red else background[i]}
        val mask=PersonMask(w,h,person)
        val restored=scene.process(current,w,h,mask,133,false)!!
        assertTrue(restored.historical>0);assertFalse(restored.pixels.contains(red))
        scene.reset()
        val approximate=scene.process(current,w,h,mask,166,false)!!
        assertEquals(0,approximate.historical);assertTrue(approximate.invented>0)
        assertFalse(approximate.pixels.contains(red))
    }
    @Test fun cartoonUsesActualSpatialLayout(){
        val p=IntArray(64){if(it%8<4)green else blue}
        val styled=LiveScene.cartoon(p,8,8)
        assertEquals(64,styled.size)
        assertTrue((styled[0] ushr 8 and 255)>(styled[0] and 255))
        assertTrue((styled[7] and 255)>(styled[7] ushr 8 and 255))
    }
}
