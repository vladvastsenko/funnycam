package fi.vladi.funnycam.tracking

enum class ComputeMode { CPU, GPU }

/** Do not retry a failing GPU repeatedly during a session. */
class DelegatePolicy(val requested:ComputeMode){
    var active=requested
        private set
    fun fallback():Boolean{
        if(active!=ComputeMode.GPU)return false
        active=ComputeMode.CPU
        return true
    }
}
