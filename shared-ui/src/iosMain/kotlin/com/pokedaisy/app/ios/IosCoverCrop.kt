package com.pokedaisy.app.ios

/**
 * The square cover in original image pixels. A full image can be fitted into the
 * square or enlarged until the crop is tight. Its centre is clamped on each axis.
 */
internal data class IosCoverCrop(
    val width: Int,
    val height: Int,
    val zoom: Float = 1f,
    val centerX: Float = width / 2f,
    val centerY: Float = height / 2f,
) {
    val minZoom = minOf(width, height).toFloat() / maxOf(width, height)
    val maxZoom = 6f
    val edge = minOf(width, height) / zoom
    val left = centerX - edge / 2f
    val top = centerY - edge / 2f

    /** Pan and anchor are in frame widths. The pinch anchor stays under the fingers. */
    fun adjust(factor: Float, panX: Float, panY: Float, anchorX: Float = 0f, anchorY: Float = 0f): IosCoverCrop {
        val nextZoom = (zoom * factor).coerceIn(minZoom, maxZoom)
        val nextEdge = minOf(width, height) / nextZoom

        fun center(at: Float, anchor: Float, pan: Float, length: Int): Float {
            val inset = minOf(nextEdge, length.toFloat()) / 2f
            return (at + anchor * (edge - nextEdge) - pan * nextEdge).coerceIn(inset, length - inset)
        }

        return copy(zoom = nextZoom, centerX = center(centerX, anchorX, panX, width),
            centerY = center(centerY, anchorY, panY, height))
    }
}
