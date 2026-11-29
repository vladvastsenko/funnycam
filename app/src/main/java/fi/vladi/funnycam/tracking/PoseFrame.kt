package fi.vladi.funnycam.tracking

data class Joint(val x: Float, val y: Float, val z: Float, val confidence: Float)
data class PoseFrame(
    val joints: List<Joint>,
    val worldJoints: List<Joint>,
    val width: Int,
    val height: Int,
    val timestampMs: Long,
    val inferenceMs: Long,
    val mirrored: Boolean
)

object PoseGeometry {
    // Scale a rotated, viewport-cropped image into a centered FIT_CENTER preview.
    fun screenPoint(x: Float, y: Float, imageWidth: Int, imageHeight: Int,
                    viewWidth: Int, viewHeight: Int, mirrored: Boolean): Pair<Float, Float> {
        val scale = minOf(viewWidth.toFloat() / imageWidth, viewHeight.toFloat() / imageHeight)
        val w = imageWidth * scale
        val h = imageHeight * scale
        return Pair((viewWidth - w) / 2 + (if (mirrored) 1f - x else x) * w,
            (viewHeight - h) / 2 + y * h)
    }
}
