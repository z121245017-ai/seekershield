package studio.novacraft.seekershield

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import studio.novacraft.seekershield.camera.qrLuminance
import studio.novacraft.seekershield.domain.SolanaPresets
import studio.novacraft.seekershield.domain.SolanaUriParser
import java.nio.ByteBuffer

class QrFrameTest {
    @Test fun cameraPaddingAndBufferOffsetAreExcludedFromTheImage() {
        val buffer = ByteBuffer.wrap(byteArrayOf(99, 1, 2, 0, 0, 3, 4))
        buffer.position(1)
        val image = qrLuminance(buffer, width = 2, height = 2, rowStride = 4)!!
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), image.matrix)
        assertEquals(1, buffer.position())
    }

    @Test fun truncatedEmptyAndOverflowingDimensionsDoNotAllocateOrDecode() {
        val plane = ByteBuffer.allocate(5)
        assertNull(qrLuminance(plane, 2, 2, 4))
        assertNull(qrLuminance(plane, 1, 0, 1))
        assertNull(qrLuminance(plane, 3, 1, 2))
        assertNull(qrLuminance(plane, 2, Int.MAX_VALUE, Int.MAX_VALUE))
    }

    @Test fun actualZxingDecodesTheSamePaymentFromPackedAndPaddedFrames() {
        val recipient = SolanaPresets.featured.first().mint
        val token = SolanaPresets.featured.last().mint
        val text = "solana:$recipient?spl-token=$token&amount=1.05"
        val qr = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 256, 256)
        for (stride in listOf(256, 288)) {
            val buffer = ByteBuffer.allocateDirect(stride * qr.height)
            for (y in 0 until qr.height) {
                for (x in 0 until qr.width) {
                    buffer.put(y * stride + x, if (qr[x, y]) 0 else -1)
                }
            }
            val image = qrLuminance(buffer, qr.width, qr.height, stride)!!
            val decoded = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(image))).text
            assertEquals(text, decoded)
            assertEquals(token, SolanaUriParser.parse(decoded)?.mint)
        }
    }
}
