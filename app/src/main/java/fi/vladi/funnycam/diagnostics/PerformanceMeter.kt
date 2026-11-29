package fi.vladi.funnycam.diagnostics

/** Counts completed frames, not camera sensor FPS or display refresh. Main-thread only. */
class PerformanceMeter {
    data class Sample(val analysisFps:Float,val renderFps:Float,val inferenceMs:Float?,val deliveryMs:Float?)
    private var start=0L
    private var analyzed=0
    private var rendered=0
    private var inference=0L
    private var delivery=0L
    fun reset(now:Long){start=now;analyzed=0;rendered=0;inference=0;delivery=0}
    fun analysis(inferenceMs:Long,deliveryMs:Long){analyzed++;inference+=inferenceMs;delivery+=deliveryMs}
    fun render(){rendered++}
    fun sample(now:Long):Sample?{
        val dt=now-start
        if(dt<1000)return null
        return Sample(analyzed*1000f/dt,rendered*1000f/dt,
            if(analyzed>0)inference.toFloat()/analyzed else null,
            if(analyzed>0)delivery.toFloat()/analyzed else null).also{reset(now)}
    }
}
