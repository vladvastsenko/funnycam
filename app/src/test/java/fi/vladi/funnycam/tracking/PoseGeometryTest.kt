package fi.vladi.funnycam.tracking

import org.junit.Assert.assertEquals
import org.junit.Test

class PoseGeometryTest {
    @Test fun centersLetterboxedFrame() {
        val p = PoseGeometry.screenPoint(0f, 0f, 640, 480, 1080, 1920, false)
        assertEquals(0f, p.first, 0.01f)
        assertEquals(555f, p.second, 0.01f)
    }
    @Test fun mirrorsOnlyX() {
        val p = PoseGeometry.screenPoint(.25f, .75f, 100, 100, 200, 200, true)
        assertEquals(150f, p.first, 0.01f)
        assertEquals(150f, p.second, 0.01f)
    }
}
