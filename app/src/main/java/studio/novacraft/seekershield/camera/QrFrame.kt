package studio.novacraft.seekershield.camera

import com.google.zxing.PlanarYUVLuminanceSource
import java.nio.ByteBuffer

/** CameraX Y rows can have padding, including buffers without padding after the last row. */
internal fun qrLuminance(
    plane: ByteBuffer,
    width: Int,
    height: Int,
    rowStride: Int
): PlanarYUVLuminanceSource? {
    if (width <= 0 || height <= 0 || rowStride < width) return null
    val required = (height - 1L) * rowStride + width
    if (required > plane.remaining()) return null
    val bytes = ByteArray(required.toInt())
    plane.duplicate().get(bytes)
    return PlanarYUVLuminanceSource(bytes, rowStride, height, 0, 0, width, height, false)
}
