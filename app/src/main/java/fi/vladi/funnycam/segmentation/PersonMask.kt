package fi.vladi.funnycam.segmentation

data class PersonMask(val width:Int,val height:Int,val values:FloatArray) {
    init { require(width>0 && height>0 && values.size==width*height) }
    fun hasForeground()=values.any{it.isFinite()&&it>=.25f}

    /** Max filter at mask resolution, followed by bilinear sampling at image resolution. */
    fun expanded(radius:Int=3):PersonMask {
        require(radius>=0)
        val horizontal=FloatArray(values.size)
        val output=FloatArray(values.size)
        for(y in 0 until height) for(x in 0 until width){
            var v=0f
            for(i in maxOf(0,x-radius)..minOf(width-1,x+radius)) v=maxOf(v,clean(values[y*width+i]))
            horizontal[y*width+x]=v
        }
        for(y in 0 until height) for(x in 0 until width){
            var v=0f
            for(i in maxOf(0,y-radius)..minOf(height-1,y+radius))v=maxOf(v,horizontal[i*width+x])
            output[y*width+x]=v
        }
        return PersonMask(width,height,output)
    }
    fun sample(x:Int,y:Int,w:Int,h:Int):Float {
        val fx=((x+.5f)*width/w-.5f).coerceIn(0f,(width-1).toFloat())
        val fy=((y+.5f)*height/h-.5f).coerceIn(0f,(height-1).toFloat())
        val x0=fx.toInt();val x1=minOf(x0+1,width-1)
        val y0=fy.toInt();val y1=minOf(y0+1,height-1)
        val dx=fx-x0;val dy=fy-y0
        val a=clean(values[y0*width+x0])*(1-dx)+clean(values[y0*width+x1])*dx
        val b=clean(values[y1*width+x0])*(1-dx)+clean(values[y1*width+x1])*dx
        return a*(1-dy)+b*dy
    }
    private fun clean(v:Float)=if(v.isFinite())v.coerceIn(0f,1f) else 0f
}
