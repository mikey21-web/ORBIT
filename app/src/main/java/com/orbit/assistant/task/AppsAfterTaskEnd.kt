package com.orbit.assistant.task

import android.util.Log
import com.orbit.assistant.cap.phone.shell.AppsAfterTask
import com.orbit.assistant.core.screen.uistate.AfterTaskMarks
import com.orbit.assistant.shell.IOrbitShell

/**
 * \u4efb\u52a1\u6536\u5c3e\u65f6 Orbit \u5c4f\u4e0a\u7684 App \u600e\u4e48\u529e:\u628a\u6a21\u578b\u6807\u4e0b\u7684\u53bb\u7559\u4ea4\u7ed9\u5185\u7f6e\u52a9\u624b([IOrbitShell.finishDisplay]),
 * \u7531\u5b83\u6309\u89c4\u5219([AppsAfterTask])\u7559\u4e0b\u6216\u5173\u6389\u3001\u518d\u91ca\u653e\u865a\u62df\u5c4f\u3002\u8981\u5728\u8fd8\u539f\u9759\u97f3\u4e4b\u524d\u8c03:\u6b63\u5728\u51fa\u58f0\u7684\u5148\u5173\u6389,\u7559\u4e0b\u7684\u4e0d\u4f1a\u5728\u8fd8\u539f\u65f6\u7a81\u7136\u54cd\u3002
 * \u52a9\u624b\u6ca1\u505a\u6210(\u51fa\u9519\u3001\u4e0d\u8ba4\u5f97\u8fd9\u5757\u5c4f)\u65f6\u5c4f\u7167\u65e7\u5728\u6536\u5c3e\u65f6\u91ca\u653e,\u4e0a\u9762\u7684 App \u968f\u5c4f\u5173\u6389\u3002
 */
internal object AppsAfterTaskEnd {
    private const val TAG = "AppsAfterTask"

    /** \u8fd9\u4e2a\u8fdb\u7a0b\u91cc\u6700\u8fd1\u4e00\u6b21\u4efb\u52a1\u7ed3\u675f\u65f6\u7684\u7ed3\u679c(\u7ed9\u8bca\u65ad\u4fe1\u606f\u7684\u4e00\u884c,\u53ea\u6709\u4e2a\u6570);\u8fd8\u6ca1\u6709\u8fc7\u4e3a null\u3002 */
    @Volatile var lastLine: String? = null
        private set

    data class Outcome(val kept: List<String>, val closed: List<String>, val note: String?) {
        /** \u8fd0\u884c\u8bb0\u5f55\u91cc\u7684\u4e00\u53e5:\u7559\u4e0b\u3001\u5173\u6389\u7684\u952e\u548c\u539f\u56e0\u3002 */
        val detail: String
            get() = listOfNotNull(
                "kept ${kept.joinToString(",").ifEmpty { "-" }}",
                "closed ${closed.joinToString(",").ifEmpty { "-" }}",
                note,
            ).joinToString("; ")

        val diagnostics: String get() = AppsAfterTask.diagnosticsLine(kept.size, closed, note)
    }

    fun finish(shell: IOrbitShell, displayId: Int, marks: AfterTaskMarks?): Outcome {
        val keep = marks?.keepKeys().orEmpty().toTypedArray()
        val close = marks?.closeKeys().orEmpty().toTypedArray()
        val result = try {
            shell.finishDisplay(displayId, keep, close)
        } catch (t: Throwable) {
            Log.w(TAG, "finishDisplay failed; apps close with the display", t)
            null
        }
        val outcome = if (result == null) Outcome(emptyList(), emptyList(), "closed with the display (helper did not sort them)")
        else Outcome(
            result.getStringArray(AppsAfterTask.KEY_KEPT)?.toList().orEmpty(),
            result.getStringArray(AppsAfterTask.KEY_CLOSED)?.toList().orEmpty(),
            result.getString(AppsAfterTask.KEY_NOTE),
        )
        lastLine = outcome.diagnostics
        return outcome
    }
}
