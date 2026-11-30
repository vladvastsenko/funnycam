package fi.vladi.funnycam.background

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Small working image, in camera coordinates (not mirrored).
 * History stores only observed background, never synthetic pixels.
 * Translation is an approximation, not 3D camera tracking.
 */
class LiveScene {
    data class Result(val pixels:IntArray,val width:Int,val height:Int,val historical:Int,val invented:Int)
    data class Shift(val dx:Int,val dy:Int)
    private var w=0
    private var h=0
    private var history=IntArray(0)
    private var ages=IntArray(0)
    private var previous=IntArray(0)
    private var previousValid=BooleanArray(0)
    private var lastTime=-1L

    fun reset(){w=0;h=0;history=IntArray(0);ages=IntArray(0);previous=IntArray(0);previousValid=BooleanArray(0);lastTime=-1L}

    fun process(pixels:IntArray,width:Int,height:Int,mask:fi.vladi.funnycam.segmentation.PersonMask?,
                time:Long,style:Boolean=true):Result?{
        require(width>0&&height>0&&pixels.size==width*height)
        val scale=min(1f,320f/max(width,height))
        val nw=max(1,(width*scale).toInt());val nh=max(1,(height*scale).toInt())
        if(nw!=w||nh!=h||lastTime<0||time<=lastTime||time-lastTime>500L){
            reset();w=nw;h=nh
        }
        lastTime=time
        val n=w*h
        val live=IntArray(n)
        val valid=BooleanArray(n)
        val expanded=mask?.expanded(3)
        for(y in 0 until h)for(x in 0 until w){
            val sx=((x+.5f)*width/w).toInt().coerceIn(0,width-1)
            val sy=((y+.5f)*height/h).toInt().coerceIn(0,height-1)
            val i=y*w+x
            live[i]=pixels[sy*width+sx] or (0xff shl 24)
            valid[i]=expanded==null||expanded.sample(x,y,w,h)<.10f
        }
        if(valid.count{it} < max(1,n/20)){
            // No reliable color source: show original preview rather than fabricate an entire scene.
            reset();return null
        }
        val shift=if(previous.size==n) estimateShift(previous,previousValid,live,valid,w,h) else null
        val nextHistory=IntArray(n)
        val nextAge=IntArray(n){-1}
        if(shift!=null&&history.size==n){
            for(y in 0 until h)for(x in 0 until w){
                val px=x-shift.dx;val py=y-shift.dy
                if(px !in 0 until w||py !in 0 until h)continue
                val j=py*w+px;val i=y*w+x
                if(ages[j] in 0..11){
                    nextHistory[i]=history[j];nextAge[i]=ages[j]+1
                }
            }
        }
        val filled=IntArray(n)
        val known=BooleanArray(n)
        var historical=0;var invented=0
        for(i in 0 until n){
            if(valid[i]){
                nextHistory[i]=live[i];nextAge[i]=0;filled[i]=live[i];known[i]=true
            }else if(nextAge[i]>=0){
                filled[i]=nextHistory[i];known[i]=true;historical++
            }else invented++
        }
        history=nextHistory;ages=nextAge;previous=live;previousValid=valid
        fillHoles(filled,known,w,h)
        // Smooth only inferred pixels before posterizing the entire actual scene.
        val softened=filled.copyOf()
        for(y in 0 until h)for(x in 0 until w){
            val i=y*w+x
            if(!known[i])softened[i]=localAverage(filled,w,h,x,y)
        }
        return Result(if(style)cartoon(softened,w,h) else softened,w,h,historical,invented)
    }

    companion object{
        private fun luma(c:Int)=((c ushr 16 and 255)*77+(c ushr 8 and 255)*150+(c and 255)*29) ushr 8
        private fun distance(a:Int,b:Int)=abs((a ushr 16 and 255)-(b ushr 16 and 255))+
            abs((a ushr 8 and 255)-(b ushr 8 and 255))+abs((a and 255)-(b and 255))

        /** Coarse-to-fine bounded translation search; reject low overlap, mismatch or ambiguous motion. */
        fun estimateShift(old:IntArray,oldValid:BooleanArray,now:IntArray,valid:BooleanArray,w:Int,h:Int):Shift?{
            require(old.size==w*h&&now.size==old.size&&oldValid.size==old.size&&valid.size==old.size)
            val radius=min(24,max(1,min(w,h)/6))
            val stride=max(2,min(w,h)/25)
            fun score(dx:Int,dy:Int,step:Int=stride):Float{
                val required=max(4,((w+step-1)/step)*((h+step-1)/step)/5)
                var sum=0;var count=0
                for(y in 0 until h step step)for(x in 0 until w step step){
                    val xx=x-dx;val yy=y-dy
                    if(xx !in 0 until w||yy !in 0 until h)continue
                    val i=y*w+x;val j=yy*w+xx
                    if(!valid[i]||!oldValid[j])continue
                    sum+=distance(now[i],old[j]);count++
                }
                return if(count<required)Float.POSITIVE_INFINITY else sum/(count*3f)
            }
            var bx=0;var by=0;var best=score(0,0)
            fun check(dx:Int,dy:Int){
                if(abs(dx)>radius||abs(dy)>radius)return
                val s=score(dx,dy)
                if(s+.10f<best){best=s;bx=dx;by=dy}
            }
            for(dy in -radius..radius step 4)for(dx in -radius..radius step 4)check(dx,dy)
            val cx=bx;val cy=by
            for(dy in cy-3..cy+3)for(dx in cx-3..cx+3)check(dx,dy)
            if(!best.isFinite()||best>24f){
                // High-frequency textures can defeat coarse displacement sampling.
                // Search integer offsets on a sparser image grid, then verify at normal density.
                var sparseBest=Float.POSITIVE_INFINITY
                var sx=0;var sy=0
                for(dy in -radius..radius)for(dx in -radius..radius){
                    val s=score(dx,dy,stride*3)
                    if(s<sparseBest){sparseBest=s;sx=dx;sy=dy}
                }
                for(dy in sy-2..sy+2)for(dx in sx-2..sx+2)check(dx,dy)
            }
            if(!best.isFinite()||best>24f)return null
            val zero=score(0,0)
            if(bx!=0||by!=0){
                if(zero<=best+1.5f)return if(zero<=24f)Shift(0,0)else null
                // Repeated textures can make alignment ambiguous. Prefer dropping history.
                for(dy in -radius..radius step 4)for(dx in -radius..radius step 4){
                    if(abs(dx-bx)+abs(dy-by)>=8 && score(dx,dy)<best+.5f)return null
                }
            }
            return Shift(bx,by)
        }

        /** Multi-source flood from observed/reprojected pixels. Does not read original person pixels. */
        fun fillHoles(pixels:IntArray,known:BooleanArray,w:Int,h:Int){
            require(pixels.size==w*h&&known.size==pixels.size)
            val queue=IntArray(pixels.size)
            val reached=known.copyOf()
            var head=0;var tail=0
            for(i in pixels.indices)if(reached[i])queue[tail++]=i
            if(tail==0){pixels.fill(0xff303030.toInt());return}
            fun visit(i:Int,j:Int){
                if(!reached[j]){pixels[j]=pixels[i];reached[j]=true;queue[tail++]=j}
            }
            while(head<tail){
                val i=queue[head++];val x=i%w;val y=i/w
                if(x>0)visit(i,i-1);if(x+1<w)visit(i,i+1)
                if(y>0)visit(i,i-w);if(y+1<h)visit(i,i+w)
            }
        }

        private fun localAverage(p:IntArray,w:Int,h:Int,x:Int,y:Int):Int{
            var r=0;var g=0;var b=0;var n=0
            for(yy in max(0,y-1)..min(h-1,y+1))for(xx in max(0,x-1)..min(w-1,x+1)){
                val c=p[yy*w+xx];r+=c ushr 16 and 255;g+=c ushr 8 and 255;b+=c and 255;n++
            }
            return (0xff shl 24) or (r/n shl 16) or (g/n shl 8) or b/n
        }

        /** Edge-preserving local color smoothing, palette quantization and subtle ink contours. */
        fun cartoon(p:IntArray,w:Int,h:Int):IntArray{
            require(p.size==w*h)
            val smooth=IntArray(p.size)
            for(y in 0 until h)for(x in 0 until w){
                val i=y*w+x;val c=p[i]
                var r=0;var g=0;var b=0;var n=0
                for(yy in max(0,y-1)..min(h-1,y+1))for(xx in max(0,x-1)..min(w-1,x+1)){
                    val a=p[yy*w+xx]
                    if(distance(c,a)>96)continue
                    r+=a ushr 16 and 255;g+=a ushr 8 and 255;b+=a and 255;n++
                }
                smooth[i]=(0xff shl 24) or (r/n shl 16) or (g/n shl 8) or b/n
            }
            fun quant(v:Int)=((v+16)/32*32).coerceIn(0,255)
            return IntArray(p.size){i->
                val x=i%w;val y=i/w
                val c=smooth[i];val l=luma(c)
                val edge=max(abs(l-luma(smooth[y*w+min(w-1,x+1)])),
                    abs(l-luma(smooth[min(h-1,y+1)*w+x])))
                val k=if(edge>48) 72 else if(edge>28) 88 else 100
                val r=quant(c ushr 16 and 255)*k/100
                val g=quant(c ushr 8 and 255)*k/100
                val b=quant(c and 255)*k/100
                (0xff shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }
}
