package com.orbit.assistant.cap.phone.a11y

import com.orbit.assistant.core.safety.gate.IrreversibleDetector
import com.orbit.assistant.core.screen.uistate.Hant
import kotlin.math.hypot

/**
 * \u70b9\u51fb\u901a\u9053\u515c\u5e95\u7684\u7eaf\u903b\u8f91\u5224\u636e:
 * - [mayBeOutward]:\u6309\u94ae\u6587\u5b57\u6216\u8d44\u6e90 ID \u50cf\u53d1\u9001\u3001\u63d0\u4ea4\u3001\u4ed8\u6b3e\u3001\u5220\u9664\u3001\u786e\u8ba4\u7b49\u5bf9\u5916\u6216\u4e0d\u53ef\u9006\u52a8\u4f5c\u65f6\u4e0d\u8865\u70b9\u7b2c\u4e8c\u6761\u901a\u9053,\u5b81\u53ef\u53ea\u8bd5\u4e00\u6b21;
 * - [pickTarget]:\u5750\u6807\u70b9\u51fb\u65e0\u53cd\u5e94\u65f6,\u5728\u5305\u542b (x, y) \u7684\u53ef\u70b9\u76ee\u6807\u91cc\u6311\u9762\u79ef\u6700\u5c0f\u4e14\u4e0d\u8d85\u8fc7\u6574\u5c4f\u6bd4\u4f8b\u4e0a\u9650\u7684\u4e00\u4e2a\u6539\u8d70\u8282\u70b9\u70b9\u51fb\u3002
 */
internal object ClickFallback {
    /** \u5750\u6807\u53cd\u67e5\u53ef\u70b9\u8282\u70b9\u65f6,\u76ee\u6807\u9762\u79ef\u4e0d\u8d85\u8fc7\u6574\u5c4f\u7684\u8fd9\u4e48\u591a,\u9ad8\u5ea6\u4e0d\u8d85\u8fc7\u5c4f\u9ad8\u7684\u8fd9\u4e48\u591a(\u6392\u9664\u6574\u5c4f\u6216\u534a\u5c4f\u80cc\u666f\u5bb9\u5668)\u3002 */
    const val MAX_AREA_SHARE = 0.35
    const val MAX_HEIGHT_SHARE = 0.50
    private const val MAX_BUTTON_LABEL_LEN = 24

    private val CONFIRM_WORDS = setOf(
        "\u786e\u8ba4", "\u786e\u5b9a", "\u5b8c\u6210", "\u597d", "\u597d\u7684", "\u5141\u8bb8", "\u540c\u610f",
        "ok", "okay", "confirm", "done", "yes", "allow", "agree",
    )
    private val OUTWARD_ID_WORDS = setOf(
        "send", "submit", "pay", "payment", "checkout", "order",
        "delete", "remove", "confirm", "post", "publish", "reply",
    )

    /**
     * \u5f00\u5173\u7c7b\u6309\u94ae:\u7b2c\u4e8c\u6761\u901a\u9053\u518d\u70b9\u4e00\u6b21\u4f1a\u628a\u521a\u6253\u5f00\u7684\u72b6\u6001\u5173\u56de\u53bb(\u6536\u85cf\u3001\u5173\u6ce8\u3001\u70b9\u8d5e\u3001\u9759\u97f3),
     * \u6216\u91cd\u590d\u53d1\u8d77(\u63a5\u542c\u3001\u62e8\u6253)\u3002\u81ea\u7ed8\u56fe\u6807\u53ea\u6362\u989c\u8272\u65f6\u753b\u9762\u5dee\u4e0d\u5230 3 \u683c,\u6811\u4e5f\u4e0d\u53d8,\u53ea\u80fd\u9760\u540d\u5b57\u62e6\u3002
     */
    private val STATEFUL_CJK = setOf("\u5173\u6ce8", "\u8ba2\u9605", "\u6536\u85cf", "\u70b9\u8d5e", "\u559c\u6b22", "\u9759\u97f3", "\u63a5\u542c", "\u62e8\u6253", "\u6302\u65ad")
    private val STATEFUL_EN = setOf(
        "follow", "following", "unfollow", "like", "liked", "favorite", "favourite",
        "subscribe", "subscribed", "mute", "muted",
    )
    private val ID_SPLIT = Regex("(?=[A-Z])|[/_\\-.:]+")

    /** \u5305\u542b\u4e00\u70b9\u7684\u53ef\u70b9\u5019\u9009:[item] \u8c03\u7528\u65b9\u5bf9\u8c61,[left]/[top]/[right]/[bottom] \u4e3a\u88c1\u526a\u5230\u5c4f\u5e55\u5185\u7684\u50cf\u7d20\u8fb9\u754c\u3002 */
    data class Candidate<T>(
        val item: T,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val label: String? = null,
        val resourceId: String? = null,
        val scrollable: Boolean = false,
        val webView: Boolean = false,
    ) {
        val width: Int get() = (right - left).coerceAtLeast(0)
        val height: Int get() = (bottom - top).coerceAtLeast(0)
        val area: Long get() = width.toLong() * height
        val centerX: Int get() = (left + right) / 2
        val centerY: Int get() = (top + bottom) / 2
        fun contains(x: Int, y: Int): Boolean = x in left until right && y in top until bottom
    }

    /**
     * \u540d\u5b57\u6216\u8d44\u6e90 ID \u50cf\u53d1\u9001\u3001\u63d0\u4ea4\u3001\u652f\u4ed8\u3001\u5220\u9664\u3001\u786e\u8ba4\u6309\u94ae,\u6216\u662f\u5f00\u5173\u7c7b\u6309\u94ae\u65f6\u8fd4\u56de true,
     * \u4e0d\u81ea\u52a8\u8865\u70b9\u7b2c\u4e8c\u6761\u901a\u9053:\u5b81\u53ef\u8fd9\u6b21\u70b9\u4e0d\u52a8,\u4e5f\u4e0d\u80fd\u628a\u521a\u6253\u5f00\u7684\u72b6\u6001\u70b9\u56de\u53bb\u6216\u91cd\u590d\u53d1\u8d77\u3002
     * [clickable] \u4e3a true(\u9ed8\u8ba4)\u65f6,[label] \u548c\u70b9\u4e4b\u524d\u7684\u4e0d\u53ef\u9006\u5224\u5b9a(IrreversibleDetector \u7684 elementHit)\u67e5\u7684\u662f\u540c\u4e00\u7c7b\u540d\u5b57:
     * \u70b9\u7684\u8282\u70b9\u3001\u5b83\u7684\u53ef\u70b9\u7956\u5148\u3001\u5019\u9009,\u6ca1\u540d\u5b57\u7684\u53ef\u70b9\u5bb9\u5668\u662f\u5b50\u8282\u70b9\u7684\u5b57\u8fde\u8d77\u6765\u7684\u3002\u8fd9\u65f6\u4e0d\u53ef\u9006\u8bcd\u548c\u90a3\u8fb9\u4e00\u6837\u4e0d\u770b\u603b\u957f:
     * \u82f1\u6587\u6309\u94ae\u5e38\u5e26\u5bf9\u8c61(\u300cSend message to …\u300d),\u5bb9\u5668\u7684\u540d\u5b57\u5e38\u5e26\u91d1\u989d(\u300c\u7acb\u5373\u652f\u4ed8 ¥1,299.00 (\u542b\u8fd0\u8d39…)\u300d)\u3002
     * \u4f20 false \u7684\u662f\u70b9\u4e0b\u90a3\u7247\u91cc\u4e0d\u53ef\u70b9\u7684\u6b63\u6587,\u53ea\u67e5 [MAX_BUTTON_LABEL_LEN] \u5b57\u4ee5\u5185\u7684\u3002
     */
    fun mayBeOutward(label: String?, resourceId: String?, clickable: Boolean = true): Boolean {
        val trimmed = label?.trim().orEmpty()
        val short = trimmed.isNotEmpty() && trimmed.length <= MAX_BUTTON_LABEL_LEN
        if ((short || (clickable && trimmed.isNotEmpty())) && IrreversibleDetector.matchName(trimmed) != null) return true
        // \u786e\u8ba4\u8bcd\u3001\u82f1\u6587\u5f00\u5173\u8bcd\u6574\u4e32\u6bd4,\u4e2d\u6587\u5f00\u5173\u8bcd\u6309\u5305\u542b\u6bd4(\u300c\u70b9\u8d5e(12)\u300d),\u957f\u6bb5\u6b63\u6587\u91cc\u5bb9\u6613\u51fa\u73b0,\u90fd\u53ea\u67e5\u77ed\u7684
        if (short) {
            val norm = Hant.fold(trimmed).filterNot(Char::isWhitespace).lowercase().trimEnd { !it.isLetterOrDigit() }
            if (norm in CONFIRM_WORDS) return true
            if (STATEFUL_CJK.any { it in norm } || norm in STATEFUL_EN) return true
        }
        if (!resourceId.isNullOrBlank()) {
            val tail = resourceId.substringAfterLast('/')
            val words = tail.split(ID_SPLIT).map { it.lowercase() }.filter { it.isNotEmpty() }
            if (words.any { it in OUTWARD_ID_WORDS || it in STATEFUL_EN }) return true
        }
        return false
    }

    /**
     * \u4ece\u5019\u9009\u91cc\u6311\u51fa\u5305\u542b ([x], [y])\u3001\u975e\u6eda\u52a8\u5bb9\u5668\u3001\u975e WebView\u3001\u975e\u5bf9\u5916\u52a8\u4f5c\u4e14\u5c3a\u5bf8\u4e0d\u8fc7\u5927\u7684\u6700\u5c0f\u53ef\u70b9\u76ee\u6807;
     * \u9762\u79ef\u76f8\u540c\u65f6\u9009\u4e2d\u5fc3\u79bb ([x], [y]) \u6700\u8fd1\u7684\u3002
     */
    fun <T> pickTarget(
        x: Int,
        y: Int,
        screenWidth: Int,
        screenHeight: Int,
        candidates: Iterable<Candidate<T>>,
    ): T? {
        if (screenWidth <= 0 || screenHeight <= 0) return null
        val maxArea = (screenWidth.toLong() * screenHeight * MAX_AREA_SHARE).toLong()
        val maxHeight = (screenHeight * MAX_HEIGHT_SHARE).toInt()
        return candidates
            .filter { c ->
                !c.scrollable && !c.webView &&
                    c.width > 0 && c.height in 1..maxHeight &&
                    c.area in 1..maxArea &&
                    c.contains(x, y) &&
                    !mayBeOutward(c.label, c.resourceId)
            }
            .minWithOrNull(
                compareBy<Candidate<T>> { it.area }
                    .thenBy { hypot((it.centerX - x).toDouble(), (it.centerY - y).toDouble()) }
            )?.item
    }
}
