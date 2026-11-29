package com.orbit.assistant.cap.phone.a11y

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** \u5728\u5b89\u88c5\u540e\u7684 APK \u4e2d\u5b9e\u9645\u52a0\u8f7d\u4e24\u5957\u672c\u5730\u6a21\u578b\u8bc6\u522b\u4e2d\u82f1\u6587\u3002 */
@RunWith(AndroidJUnit4::class)
class PhoneOcrTest {
    @Test fun bundledModelsRecognizeChineseAndEnglish() = runBlocking {
        val bitmap = Bitmap.createBitmap(1080, 480, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 96f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        canvas.drawText("\u4e2d\u6587\u6d4b\u8bd5", 80f, 170f, paint)
        canvas.drawText("HELLO OCR", 80f, 350f, paint)

        val lines = PhoneOcr.read(bitmap)
        assertTrue(lines.toString(), lines.any { "\u4e2d\u6587" in it.text })
        assertTrue(lines.toString(), lines.any { "HELLO" in it.text.uppercase() })
    }
}
