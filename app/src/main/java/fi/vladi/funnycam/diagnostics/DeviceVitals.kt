package fi.vladi.funnycam.diagnostics

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager

data class DeviceVitals(val heapMb:Long,val nativeMb:Long,val batteryC:Float?,val thermal:Int?) {
    companion object{
        fun read(context:Context):DeviceVitals{
            val rt=Runtime.getRuntime()
            val battery=context.registerReceiver(null,IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val tenths=battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,Int.MIN_VALUE)
            val temp=tenths?.takeIf{it!=Int.MIN_VALUE && it in -500..1500}?.div(10f)
            val thermal=if(Build.VERSION.SDK_INT>=29)
                context.getSystemService(PowerManager::class.java)?.currentThermalStatus else null
            return DeviceVitals((rt.totalMemory()-rt.freeMemory())/1048576,
                Debug.getNativeHeapAllocatedSize()/1048576,temp,thermal)
        }
    }
}
