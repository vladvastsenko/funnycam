package fi.vladi.funnycam.animation

import fi.vladi.funnycam.tracking.Joint
import fi.vladi.funnycam.tracking.PoseFrame
import fi.vladi.funnycam.tracking.PoseGeometry
import kotlin.math.*

data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(v: Vec3) = Vec3(x+v.x,y+v.y,z+v.z)
    operator fun minus(v: Vec3) = Vec3(x-v.x,y-v.y,z-v.z)
    operator fun times(s: Float) = Vec3(x*s,y*s,z*s)
    fun dot(v: Vec3) = x*v.x+y*v.y+z*v.z
    fun cross(v: Vec3) = Vec3(y*v.z-z*v.y,z*v.x-x*v.z,x*v.y-y*v.x)
    fun length() = sqrt(dot(this))
    fun unit() = length().let { if(it>1e-6f) this*(1f/it) else Vec3(0f,0f,0f) }
}

object SkeletonRig {
    val limbs = linkedMapOf("upperArmL" to (11 to 13), "forearmL" to (13 to 15),
        "upperArmR" to (12 to 14), "forearmR" to (14 to 16),
        "thighL" to (23 to 25), "shinL" to (25 to 27),
        "thighR" to (24 to 26), "shinR" to (26 to 28),
        "handL" to (15 to 19), "handR" to (16 to 20),
        "footL" to (27 to 31), "footR" to (28 to 32))
    val names = limbs.keys + listOf("torso","head")
    private val up = Vec3(0f,1f,0f)
    private val right = Vec3(1f,0f,0f)

    // Column-major transform: local +Y follows the tracked segment.
    fun matrix(origin: Vec3, y: Vec3, hint: Vec3, sx: Float, sy: Float, sz: Float): FloatArray {
        val yy = y.unit()
        var xx = (hint - yy * hint.dot(yy)).unit()
        if (xx.length() < .001f) {
            val alt = if(abs(yy.dot(right)) < .9f) right else up
            xx = (alt - yy*alt.dot(yy)).unit()
        }
        val zz = xx.cross(yy).unit()
        val a=xx*sx; val b=yy*sy; val c=zz*sz
        return floatArrayOf(a.x,a.y,a.z,0f,b.x,b.y,b.z,0f,c.x,c.y,c.z,0f,origin.x,origin.y,origin.z,1f)
    }

    fun transforms(frame: PoseFrame, vw: Int, vh: Int): Map<String, FloatArray> {
        if (frame.joints.size != 33 || vw <= 0 || vh <= 0 || frame.width <= 0 || frame.height <= 0) return emptyMap()
        val fit = minOf(vw.toFloat()/frame.width,vh.toFloat()/frame.height)
        val depthScale = frame.width*fit*2f/vh
        val hipZ = (frame.joints[23].z + frame.joints[24].z)*.5f
        fun valid(i:Int) = frame.joints[i].let { it.confidence >= .5f && it.x.isFinite() && it.y.isFinite() && it.z.isFinite() }
        fun point(i:Int):Vec3 {
            val p=frame.joints[i]
            val (x,y)=PoseGeometry.screenPoint(p.x,p.y,frame.width,frame.height,vw,vh,frame.mirrored)
            return Vec3((x-vw*.5f)*2f/vh,(vh*.5f-y)*2f/vh, (-(p.z-hipZ)*depthScale).coerceIn(-3f,3f))
        }
        if(!listOf(11,12,23,24).all(::valid)) return emptyMap()
        val shoulder=(point(11)+point(12))*.5f
        val hip=(point(23)+point(24))*.5f
        val axis=shoulder-hip
        val length=axis.length()
        val lateral=point(11)-point(12)
        val width=lateral.length()
        if(!length.isFinite() || !width.isFinite() || length < .025f || width < .015f) return emptyMap()
        // Reflection changes the lateral direction but must not reverse the skull face.
        val hint=if(frame.mirrored) lateral*(-1f) else lateral
        val result=linkedMapOf<String,FloatArray>()
        result["torso"]=matrix(hip,axis,hint,width,length,width)
        for((name,pair) in limbs){
            val (a,b)=pair
            if(!valid(a)||!valid(b)) continue
            val start=point(a);val d=point(b)-start;val l=d.length()
            if(l<.008f || !l.isFinite())continue
            val thickness=length*(if(name.startsWith("thigh")) 1.05f else .78f)
            result[name]=matrix(start,d,hint,thickness,l,thickness)
        }
        if(valid(7)&&valid(8)&&valid(0)){
            val ears=(point(7)+point(8))*.5f
            val earAxis=point(7)-point(8)
            val headHint=if(frame.mirrored) earAxis*(-1f) else earAxis
            val headUp=(ears-shoulder).let{if(it.length()>.015f) it else axis}
            val size=(length*.62f).coerceIn(width*.45f,width*1.35f)
            result["head"]=matrix(ears,headUp,headHint,size,size,size)
        }
        return result
    }
}

/** Time-based exponential smoothing; reset when tracking/camera is lost. */
class PoseSmoother(private val tauMs: Float = 65f) {
    private var last: PoseFrame?=null
    fun reset(){last=null}
    fun filter(frame:PoseFrame):PoseFrame {
        val old=last
        if(frame.joints.size!=33){reset();return frame}
        if(old==null || old.mirrored!=frame.mirrored || old.width!=frame.width || old.height!=frame.height ||
            frame.timestampMs<=old.timestampMs || frame.timestampMs-old.timestampMs>300L){
            last=frame;return frame
        }
        val alpha=(1.0-exp(-(frame.timestampMs-old.timestampMs).toDouble()/tauMs)).toFloat()
        fun blend(a:List<Joint>,b:List<Joint>):List<Joint>{
            if(a.size!=b.size)return b
            return b.mapIndexed{i,p->
                val q=a[i]
                if(p.confidence<.5f || q.confidence<.5f || !listOf(p.x,p.y,p.z,q.x,q.y,q.z).all{it.isFinite()})p
                else Joint(q.x+(p.x-q.x)*alpha,q.y+(p.y-q.y)*alpha,q.z+(p.z-q.z)*alpha,p.confidence)
            }
        }
        return frame.copy(joints=blend(old.joints,frame.joints),worldJoints=blend(old.worldJoints,frame.worldJoints)).also{last=it}
    }
}
