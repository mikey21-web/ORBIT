package com.orbit.assistant.export

import com.orbit.assistant.core.export.ExportWarning
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** \u6587\u672c\u9884\u89c8\u76f4\u63a5\u8fd4\u56de\u5185\u5bb9\uff1bHTML \u9884\u89c8\u628a\u672c\u6b21\u6682\u5b58\u76ee\u5f55\u7684\u6240\u6709\u6743\u4ea4\u7ed9\u8c03\u7528\u65b9\u3002 */
sealed interface ExportPreview {
    val warnings: List<ExportWarning>

    data class Text(
        val formatId: String,
        val text: String,
        override val warnings: List<ExportWarning>,
        val truncated: Boolean = false,
    ) : ExportPreview

    data class Html(
        val directory: File,
        val entry: String,
        override val warnings: List<ExportWarning>,
    ) : ExportPreview {
        private val released = AtomicBoolean(false)

        /** \u5173\u95ed\u9884\u89c8\u6216\u79bb\u5f00\u9762\u677f\u65f6\u8c03\u7528\uff1b\u91cd\u590d\u91ca\u653e\u4e0d\u4f1a\u8bef\u5220\u540e\u7eed\u9884\u89c8\u7684\u76ee\u5f55\u3002 */
        fun release() {
            if (released.compareAndSet(false, true)) directory.deleteRecursively()
        }
    }
}
