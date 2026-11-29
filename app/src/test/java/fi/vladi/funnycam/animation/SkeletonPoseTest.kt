package fi.vladi.funnycam.animation
import fi.vladi.funnycam.tracking.Joint
import fi.vladi.funnycam.tracking.PoseFrame
import org.junit.Assert.*
import org.junit.Test

class SkeletonPoseTest {
    private fun frame(x:Float,time:Long,mirror:Boolean=false):PoseFrame {
        val j=MutableList(33){Joint(x,.5f,0f,1f)}
        j[11]=Joint(x+.1f,.3f,0f,1f);j[12]=Joint(x-.1f,.3f,0f,1f)
        j[23]=Joint(x+.07f,.6f,0f,1f);j[24]=Joint(x-.07f,.6f,0f,1f)
        j[13]=Joint(x+.2f,.4f,0f,1f)
        return PoseFrame(j,j,640,480,time,10L,mirror)
    }
    @Test fun boneEndpointMatchesTarget(){
        val m=SkeletonRig.matrix(Vec3(1f,2f,3f),Vec3(0f,3f,4f),Vec3(1f,0f,0f),.2f,5f,.2f)
        assertEquals(1f,m[12]+m[4],.0001f)
        assertEquals(5f,m[13]+m[5],.0001f)
        assertEquals(7f,m[14]+m[6],.0001f)
    }
    @Test fun torsoMirrorsPosition(){
        val a=SkeletonRig.transforms(frame(.6f,100L),640,480).getValue("torso")
        val b=SkeletonRig.transforms(frame(.6f,100L,true),640,480).getValue("torso")
        assertEquals(-a[12],b[12],.0001f)
        assertEquals(a[13],b[13],.0001f)
    }
    @Test fun smootherResetsAfterLostPose(){
        val s=PoseSmoother()
        s.filter(frame(.3f,100L))
        val next=s.filter(frame(.7f,133L))
        assertTrue(next.joints[0].x in .3f.. .69f)
        s.reset()
        assertEquals(.7f,s.filter(frame(.7f,166L)).joints[0].x,.001f)
    }
    @Test fun lowConfidenceLimbHidden(){
        val f=frame(.5f,100L)
        val j=f.joints.toMutableList()
        j[13]=j[13].copy(confidence=.1f)
        val m=SkeletonRig.transforms(f.copy(joints=j),640,480)
        assertTrue(m.containsKey("torso"))
        assertFalse(m.containsKey("upperArmL"))
    }
}
