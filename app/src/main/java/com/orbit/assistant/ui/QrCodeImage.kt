package com.orbit.assistant.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** \u672c\u673a\u751f\u6210\u7684\u4e8c\u7ef4\u7801\u77e9\u9635\uff0c\u5305\u542b\u56db\u5468\u9759\u533a\u3002 */
internal data class QrMatrix(val size: Int, private val cells: BooleanArray) {
    operator fun get(x: Int, y: Int): Boolean = cells[y * size + x]
}

internal fun encodeQr(content: String): QrMatrix {
    require(content.isNotBlank()) { "QR content is empty" }
    val matrix = QRCodeWriter().encode(
        content, BarcodeFormat.QR_CODE, 1, 1,
        mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 4,
        ),
    )
    require(matrix.width == matrix.height) { "QR matrix is not square" }
    return QrMatrix(matrix.width, BooleanArray(matrix.width * matrix.height) { i ->
        matrix.get(i % matrix.width, i / matrix.width)
    })
}

/** \u6309\u8bbe\u5907\u50cf\u7d20\u5bf9\u9f50\u6a21\u5757\u8fb9\u7f18\uff0c\u907f\u514d\u7f29\u653e\u540e\u5728\u6a21\u5757\u4e4b\u95f4\u51fa\u73b0\u7070\u7ebf\u3002 */
@Composable
internal fun QrCodeImage(content: String, description: String, modifier: Modifier = Modifier) {
    val matrix = remember(content) { encodeQr(content) }
    Canvas(modifier.semantics { contentDescription = description }) {
        val module = size.minDimension / matrix.size
        drawRect(Color.White)
        for (y in 0 until matrix.size) {
            var x = 0
            while (x < matrix.size) {
                if (!matrix[x, y]) {
                    x++
                    continue
                }
                val start = x
                while (x < matrix.size && matrix[x, y]) x++
                drawRect(
                    Color.Black,
                    Offset((start * module).toInt().toFloat(), (y * module).toInt().toFloat()),
                    Size((x * module).toInt() - (start * module).toInt().toFloat(),
                        ((y + 1) * module).toInt() - (y * module).toInt().toFloat()),
                )
            }
        }
    }
}
