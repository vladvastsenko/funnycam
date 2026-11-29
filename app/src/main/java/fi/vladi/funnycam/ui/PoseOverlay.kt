package fi.vladi.funnycam.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import fi.vladi.funnycam.tracking.PoseFrame
import fi.vladi.funnycam.tracking.PoseGeometry

class PoseOverlay(context: Context) : View(context) {
    private var frame: PoseFrame? = null
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xffc7ff57.toInt(); strokeWidth = 5 * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xffffffff.toInt() }
    private val edges = arrayOf(
        0 to 1, 1 to 2, 2 to 3, 3 to 7, 0 to 4, 4 to 5, 5 to 6, 6 to 8, 9 to 10,
        11 to 12, 11 to 13, 13 to 15, 15 to 17, 15 to 19, 15 to 21, 17 to 19,
        12 to 14, 14 to 16, 16 to 18, 16 to 20, 16 to 22, 18 to 20,
        11 to 23, 12 to 24, 23 to 24, 23 to 25, 25 to 27, 27 to 29, 29 to 31, 27 to 31,
        24 to 26, 26 to 28, 28 to 30, 30 to 32, 28 to 32
    )
    fun show(value: PoseFrame?) { frame = value; invalidate() }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val f = frame ?: return
        if (f.joints.isEmpty() || f.width <= 0 || f.height <= 0) return
        val points = f.joints.map { PoseGeometry.screenPoint(it.x, it.y, f.width, f.height, width, height, f.mirrored) }
        fun visible(i: Int) = i in points.indices && f.joints[i].confidence >= .5f
        for ((a,b) in edges) if (visible(a) && visible(b)) {
            val p = points[a]; val q = points[b]
            canvas.drawLine(p.first, p.second, q.first, q.second, line)
        }
        points.forEachIndexed { i, p ->
            if (visible(i)) canvas.drawCircle(p.first, p.second, 3 * resources.displayMetrics.density, dot)
        }
    }
}
