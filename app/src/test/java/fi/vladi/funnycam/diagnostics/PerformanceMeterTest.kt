package fi.vladi.funnycam.diagnostics
import org.junit.Assert.*
import org.junit.Test
import fi.vladi.funnycam.tracking.ComputeMode
import fi.vladi.funnycam.tracking.DelegatePolicy

class PerformanceMeterTest {
    @Test fun ratesAndLatency(){
        val m=PerformanceMeter();m.reset(100)
        repeat(20){m.analysis(35,65)}
        repeat(30){m.render()}
        assertNull(m.sample(900))
        val s=m.sample(1100)!!
        assertEquals(20f,s.analysisFps,.01f)
        assertEquals(30f,s.renderFps,.01f)
        assertEquals(35f,s.inferenceMs!!,.01f)
        assertEquals(65f,s.deliveryMs!!,.01f)
        assertEquals(0f,m.sample(2100)!!.analysisFps,.01f)
    }
    @Test fun fallbackOnlyOnce(){
        val d=DelegatePolicy(ComputeMode.GPU)
        assertTrue(d.fallback())
        assertEquals(ComputeMode.CPU,d.active)
        assertFalse(d.fallback())
        assertFalse(DelegatePolicy(ComputeMode.CPU).fallback())
    }
}
