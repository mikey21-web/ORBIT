package com.orbit.assistant.capsule

import com.orbit.assistant.R
import com.orbit.assistant.cap.web.KeptPage
import com.orbit.assistant.i18n.tr
import com.orbit.assistant.i18n.trPlural
import com.orbit.assistant.task.ConfirmationCopy
import com.orbit.assistant.settings.ui.StatusCopy
import com.orbit.assistant.core.agent.RunProgress
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.takeover.Takeover
import com.orbit.assistant.task.SteerNote
import com.orbit.assistant.chat.ui.Exchange
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** \u8bbe\u7f6e\u91cc\u300c\u60ac\u6d6e\u80f6\u56ca\u300d\u7684\u4e09\u9009\u4e00;\u5b58\u6210\u540d\u5b57,\u8ba4\u4e0d\u51fa(\u6ca1\u8bbe\u8fc7\u3001\u65e7\u7248\u672c)\u65f6\u662f\u9ed8\u8ba4\u7684\u300c\u4e00\u76f4\u663e\u793a\u300d(\u968f\u65f6\u80fd\u53cc\u51fb\u53d1\u8fd9\u4e00\u5c4f)\u3002 */
enum class CapsuleMode {
    Off, DuringTasks, Always;

    companion object {
        val DEFAULT = Always
        fun parse(name: String?): CapsuleMode = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** \u4e00\u9897\u80f6\u56ca\u9759\u7f6e\u540e\u7684\u4e0d\u900f\u660e\u5ea6;\u6ed1\u5757\u53ea\u505c\u5728\u8fd9\u56db\u6863,\u8bbe\u7f6e\u91cc\u5b58\u767e\u5206\u6bd4\u3002 */
enum class CapsuleIdleOpacity(val percent: Int) {
    P20(20), P40(40), P70(70), P100(100);

    val alpha: Float get() = percent / 100f

    companion object {
        val DEFAULT = P40
        fun snap(percent: Int): CapsuleIdleOpacity = entries.minBy { kotlin.math.abs(it.percent - percent) }
        fun parse(percent: Int): CapsuleIdleOpacity = entries.firstOrNull { it.percent == percent } ?: DEFAULT
    }
}

/** \u5c55\u5f00\u7684\u80f6\u56ca\u5361\u7247\u6574\u4f53\u7f29\u653e\u7684\u6863\u4f4d;\u6ed1\u5757\u53ea\u505c\u5728\u8fd9\u56db\u6863,\u8bbe\u7f6e\u91cc\u5b58\u767e\u5206\u6bd4(85 = 0.85×)\u3002\u53ea\u7f29\u653e\u5c55\u5f00\u7684\u5361\u7247,
 * \u6536\u8d77\u7684\u4e00\u9897\u3001\u80f6\u56ca\u6761\u548c\u6309\u4f4f\u8bf4\u8bdd\u9762\u677f\u4e0d\u8ddf\u7740\u53d8\u3002 */
enum class CapsuleCardScale(val percent: Int) {
    Small(85), Normal(100), Large(115), XLarge(130);

    val factor: Float get() = percent / 100f

    /**
     * \u5361\u7247\u5728\u7f29\u653e\u524d\u7528\u7684\u5bbd(\u6807\u51c6 dp):\u5361\u7247\u5185\u5bb9\u6309 [factor] \u653e\u5927\u6e32\u67d3,\u6240\u4ee5\u4e0a\u9650\u9664\u56de [factor],
     * \u4efb\u4f55\u6863\u4f4d\u6e32\u67d3\u51fa\u6765\u90fd\u4e0d\u8d85\u8fc7\u300c\u5c4f\u5bbd − 24dp\u300d\u3001\u4e0d\u5c0f\u4e8e 240dp,\u548c\u6807\u51c6\u6863\u540c\u4e00\u4e2a\u754c\u3002
     */
    fun width(screenWidthDp: Int): Dp = minOf(CardWidth, ((screenWidthDp - 24) / factor).coerceAtLeast(240f / factor).dp)

    companion object {
        val DEFAULT = Normal
        fun parse(percent: Int): CapsuleCardScale = entries.firstOrNull { it.percent == percent } ?: DEFAULT
    }
}

/** \u6807\u51c6\u6863\u4e0b\u5361\u7247\u7684\u5bbd;\u653e\u5927\u3001\u7f29\u5c0f\u6863\u89c1 [CapsuleCardScale.width]\u3002 */
val CardWidth = 322.dp

/**
 * \u4e00\u4e2a\u4efb\u52a1\u6b64\u523b\u7684\u6837\u5b50:\u7f16\u53f7([TaskRun.key])\u3001\u6240\u5728\u5bf9\u8bdd\u3001\u72b6\u6001\u3001\u63a5\u7ba1\u8d70\u5230\u54ea\u4e00\u6b65;
 * \u5361\u7247\u8fd8\u8981\u5b83\u7684\u76ee\u6807 [goal] \u548c\u8fd9\u4e00\u95ee\u4e00\u7b54\u6b64\u523b\u7684\u6837\u5b50 [exchange](\u6b65\u9aa4\u3001\u8981\u4f60\u505a\u7684\u4e8b\u3001\u7ed3\u679c,\u548c\u5bf9\u8bdd\u9875\u540c\u4e00\u5957\u63a8\u6cd5)\u3002
 * [queueAhead]/[queueBehind] \u662f\u5b83\u5728\u63a5\u7ba1\u961f\u91cc\u524d\u540e\u5404\u6709\u51e0\u4ef6(\u4e3b\u5c4f\u4e00\u6b21\u53ea\u4ea4\u4e00\u4e2a App);\u4e0d\u5728\u961f\u91cc\u6216\u4e0d\u77e5\u9053\u65f6 [queueAhead] \u4e3a -1,
 * \u8fd9\u65f6\u6309\u5b83\u5f00\u59cb\u7b49\u63a5\u7ba1\u7684\u5148\u540e\u7b97\u3002[runId] \u662f\u5b83\u7684\u8fd0\u884c\u8bb0\u5f55(\u5bf9\u8bdd\u91cc\u8bb0\u4e0b\u7684\u90a3\u4e00\u8f6e\u5e26\u7740\u540c\u4e00\u4e2a\u7f16\u53f7;\u8fd8\u6ca1\u5f00\u8d77\u8bb0\u5f55\u65f6\u4e3a null)\u3002
 * [onScreen] \u662f\u5b83\u6b64\u523b\u5728\u64cd\u4f5c\u4e00\u5757\u753b\u9762:\u6709\u81ea\u5df1\u7684\u865a\u62df\u5c4f([com.orbit.assistant.task.TaskRun.displayId] \u4e0d\u662f -1),
 * \u6216\u6b63\u5728\u7528\u5185\u7f6e\u6d4f\u89c8\u5668([com.orbit.assistant.task.TaskRun.webOpen]);\u5361\u7247\u636e\u6b64\u9009\u4efb\u52a1\u5361\u7247\u8fd8\u662f\u5bf9\u8bdd\u5361\u7247\u3002
 * [steers] \u662f\u5b83\u8fdb\u884c\u4e2d\u63d2\u7684\u8bdd\u548c\u53bb\u5411([com.orbit.assistant.task.TaskRun.steers]),\u5bf9\u8bdd\u5361\u7247\u7684\u6765\u56de\u91cc\u63a5\u5728\u539f\u8bdd\u540e\u9762\u3002
 */
data class CapsuleRun(
    val key: String,
    val conversationId: String,
    val state: TaskState,
    val stage: Takeover.Stage = Takeover.Stage.None,
    val goal: String = "",
    val exchange: Exchange? = null,
    val queueAhead: Int = -1,
    val queueBehind: Int = 0,
    val runId: String? = null,
    val onScreen: Boolean = false,
    val steers: List<SteerNote> = emptyList(),
)

/**
 * \u51b3\u5b9a\u80f6\u56ca\u663e\u793a\u4ec0\u4e48\u7684\u5168\u90e8\u8f93\u5165:\u5404\u4efb\u52a1([runs],\u542b\u521a\u7ed3\u675f\u3001\u72b6\u6001\u5df2\u662f\u7ec8\u6001\u7684)\u3001\u5f00\u5173\u3001Orbit \u81ea\u5df1\u7684\u754c\u9762\u5728\u4e0d\u5728\u524d\u53f0\u3001
 * \u5c4f\u5e55\u4eae\u7740\u4e14\u6ca1\u9501\u3001\u65e0\u969c\u788d\u670d\u52a1\u5728\u8fd0\u884c\u4e14\u6d6e\u5c42\u753b\u5f97\u51fa\u6765\u3001\u5361\u7247\u662f\u4e0d\u662f\u5c55\u5f00\u7740([cardOpen])\u3001\u4efb\u52a1\u7ed3\u675f\u540e\u7559\u5728\u540e\u53f0\u8fd0\u884c\u7684\u90a3\u4e00\u9875([kept])\u3002
 */
data class CapsuleInputs(
    val runs: List<CapsuleRun>,
    val mode: CapsuleMode,
    val orbitInForeground: Boolean,
    val screenInteractive: Boolean,
    val serviceAvailable: Boolean,
    val cardOpen: Boolean = false,
    val kept: KeptPage? = null,
    val fullscreen: Boolean = false,
    /** \u4e3b\u52a8\u80fd\u529b\u5224\u4e3a\u503c\u5f97\u63d0\u9192\u3001\u7528\u6237\u8fd8\u6ca1\u5728\u63d0\u9192\u5217\u8868\u91cc\u770b\u8fc7\u7684\u6761\u6570(\u53ea\u8981\u4e2a\u6570,\u4e0d\u5e26\u901a\u77e5\u91cc\u7684\u4efb\u4f55\u5b57)\u3002 */
    val notices: Int = 0,
)

/** \u80f6\u56ca\u7684\u72b6\u6001,\u6309\u4f18\u5148\u7ea7\u4ece\u9ad8\u5230\u4f4e\u6392([ordinal] \u5c0f\u7684\u5148\u663e\u793a);[Idle] \u662f\u300c\u4e00\u76f4\u663e\u793a\u300d\u65f6\u6ca1\u4efb\u52a1\u7684\u56fe\u6807\u3002 */
enum class CapsuleKind {
    HandedOver, NeedTakeover, NeedConfirm, NeedAnswer,
    /** \u8981\u4f60\u5728\u624b\u673a\u4e0a\u52a8\u4e00\u4e0b\u624b(\u5982\u5728\u7cfb\u7edf\u7684\u9009\u62e9\u6846\u91cc\u9009\u4e00\u4e2a),\u52a8\u5b8c\u81ea\u52a8\u63a5\u7740\u505a\u3002 */
    NeedStep,
    Held, Running, Done, Failed, Cancelled,
    /** \u6ca1\u6709\u4efb\u52a1\u5728\u8dd1,\u4efb\u52a1\u7ed3\u675f\u540e\u7559\u4e0b\u7684\u90a3\u4e00\u9875\u5728\u540e\u53f0\u8fd0\u884c(\u300c\u540e\u53f0\u7f51\u9875\u8fd0\u884c\u4e2d\u300d,\u7eff\u70b9)\u3002 */
    KeptPage,
    /** \u6ca1\u6709\u522b\u7684\u4e8b\u65f6,\u6709\u5224\u4e3a\u503c\u5f97\u63d0\u9192\u3001\u8fd8\u6ca1\u770b\u8fc7\u7684\u901a\u77e5:\u7a7a\u95f2\u56fe\u6807\u89d2\u4e0a\u4e00\u4e2a\u6570,\u70b9\u5f00\u662f\u63d0\u9192\u5217\u8868\u3002\u4e0d\u5c55\u5f00\u3001\u4e0d\u5199\u5b57\u3002 */
    Notice,
    Idle;

    /** \u8981\u4f60\u5904\u7406(\u80f6\u56ca\u53d8\u6a59)\u3002App \u5df2\u7ecf\u4ea4\u5230\u4f60\u624b\u4e0a([HandedOver])\u662f\u9876\u90e8\u90a3\u4e00\u6761,\u4e0d\u7b97\u5728\u5185\u3002 */
    val needsYou: Boolean get() = this == NeedTakeover || this == NeedConfirm || this == NeedAnswer || this == NeedStep

    /** \u8fd8\u6ca1\u7ed3\u675f(\u5728\u8dd1\u3001\u7b49\u4f60\u3001\u7b49\u6761\u4ef6);[KeptPage]\u3001[Notice]\u3001[Idle] \u4e0d\u7b97\u3002 */
    val active: Boolean get() = this != Done && this != Failed && this != Cancelled && this != KeptPage && this != Notice && this != Idle
}

sealed interface CapsuleView {
    data object Hidden : CapsuleView

    /**
     * \u663e\u793a\u80f6\u56ca(\u6216\u300c\u4f60\u5728\u5904\u7406\u300d\u90a3\u4e00\u6761):[text] \u662f\u90a3\u4e00\u884c\u5b57(\u5df2\u62fc\u597d\u300c\u5171 N \u4ef6\u300d),[detail] \u53ea\u5728 [CapsuleKind.HandedOver] \u65f6\u6709,
     * \u662f\u90a3\u6761\u4e0b\u9762\u7684\u5c0f\u5b57\u3002[count] \u662f\u8fdb\u884c\u4e2d\u7684\u4efb\u52a1\u6570([CapsuleKind.Notice] \u65f6\u662f\u8fd8\u6ca1\u770b\u7684\u63d0\u9192\u6761\u6570),[needCount] \u662f\u5176\u4e2d\u8981\u4f60\u5904\u7406\u7684\u4ef6\u6570\u3002
     * [runKey]/[conversationId] \u662f\u80f6\u56ca\u8bf4\u7684\u90a3\u4ef6\u4e8b\u3002\u5e73\u65f6\u662f\u4e00\u9897 Orbit \u56fe\u6807(\u72b6\u6001\u753b\u5728\u5708\u548c\u89d2\u6807\u4e0a),
     * [pill] \u65f6\u5c55\u5f00\u6210\u5e26\u8fd9\u4e00\u884c\u5b57\u7684\u80f6\u56ca(\u6709\u8981\u4f60\u5904\u7406\u7684\u3001\u521a\u529e\u5b8c\u65f6)\u3002[widthEpoch] \u4e0d\u53d8\u65f6\u80f6\u56ca\u53ea\u53d8\u5bbd\u4e0d\u53d8\u7a84,
     * \u53d8\u4e86(\u6362\u4e86\u72b6\u6001\u6216\u6362\u4e86\u4e00\u4ef6\u4e8b)\u91cd\u65b0\u5b9a\u5bbd\u3002
     */
    data class Shown(
        val kind: CapsuleKind,
        val text: String,
        val detail: String? = null,
        val count: Int = 0,
        val needCount: Int = 0,
        val runKey: String? = null,
        val conversationId: String? = null,
        val pill: Boolean = false,
        val widthEpoch: Int = 0,
    ) : CapsuleView
}

/**
 * \u80f6\u56ca\u7684\u7eaf\u903b\u8f91:\u6bcf\u6b21\u8f93\u5165\u53d8\u4e86(\u6216\u5230\u4e86 [nextChangeAt])\u8c03 [update],\u5f97\u5230\u6b64\u523b\u8be5\u663e\u793a\u4ec0\u4e48\u3002\u89c4\u5219:
 * - \u4e0d\u663e\u793a:\u5f00\u5173\u5173\u7740\u3001\u65e0\u969c\u788d\u670d\u52a1\u4e0d\u53ef\u7528\u3001Orbit \u81ea\u5df1\u7684\u754c\u9762\u5728\u524d\u53f0\u3001\u5c4f\u5e55\u5173\u7740\u6216\u9501\u7740;
 * - \u4e00\u6b21\u53ea\u663e\u793a\u6700\u8981\u7d27\u7684\u90a3\u4ef6\u4e8b,\u4f18\u5148\u7ea7\u89c1 [CapsuleKind];\u597d\u51e0\u4ef6\u4e8b\u65f6\u62fc\u4e0a\u300c\u5171 N \u4ef6\u300d,\u6709\u8981\u4f60\u5904\u7406\u7684\u53d8\u6a59:\u300c1 \u4ef6\u8981\u4f60\u5904\u7406 · \u5171 2 \u4ef6\u300d;
 * - \u5e73\u65f6\u662f\u4e00\u9897\u56fe\u6807:\u5728\u8dd1\u3001\u7b49\u6761\u4ef6\u65f6\u53ea\u5728\u5708\u548c\u89d2\u6807\u4e0a\u53d8,\u6362\u4e86\u4e00\u6b65\u4e0d\u5c55\u5f00;
 * - \u6709\u8981\u4f60\u5904\u7406\u7684\u3001\u800c\u7528\u6237\u8fd8\u6ca1\u5728\u5361\u7247\u91cc\u770b\u8fc7\u5b83\u65f6\u5c55\u5f00\u6210\u80f6\u56ca,\u4e00\u76f4\u505c\u7740,\u76f4\u5230\u6253\u5f00\u5361\u7247\u6216\u90a3\u4ef6\u4e8b\u4e0d\u518d\u8981\u4f60;
 *   \u6253\u5f00\u5361\u7247\u65f6\u770b\u5230\u7684\u90a3\u51e0\u4ef6(\u540c\u4e00\u4ef6\u4e8b\u3001\u540c\u4e00\u4e2a\u7b49\u5f85)\u8bb0\u4e3a\u770b\u8fc7,\u6536\u8d77\u540e\u56de\u5230\u4e00\u9897(\u6a59\u8272),\u6765\u4e86\u65b0\u7684\u624d\u518d\u5c55\u5f00;
 * - \u529e\u597d\u4e86 / \u6ca1\u529e\u6210 / \u5df2\u505c\u6b62\u5148\u5c55\u5f00 [PILL_MS],\u518d\u7f29\u56de\u4e00\u9897\u5e26\u7740\u7ed3\u679c\u89d2\u6807,\u5171\u505c [LINGER_MS] \u540e\u6d88\u5931(\u300c\u4e00\u76f4\u663e\u793a\u300d\u65f6\u56de\u5230\u56fe\u6807);
 *   \u5728\u5361\u7247\u91cc\u770b\u8fc7\u7684\u76f4\u63a5\u662f\u4e00\u9897;\u5361\u7247\u5c55\u5f00\u7740\u65f6\u8fd9\u6bb5\u65f6\u95f4\u505c\u8868:\u7528\u6237\u6b63\u770b\u7740\u7684\u7ed3\u679c\u4e0d\u4f1a\u88ab\u6536\u8d70,\u6536\u8d77\u5361\u7247\u540e\u63a5\u7740\u8d70\u5269\u4e0b\u7684\u65f6\u95f4;
 *   \u505c\u5b8c\u6d88\u5931\u7684\u4e0d\u518d\u56de\u6765(\u8c03\u7528\u65b9\u4e4b\u540e\u8fd8\u5217\u7740\u5b83\u4e5f\u4e0d\u7b97);\u5bf9\u8bdd\u5220\u6389\u4e86([forget])\u65f6\u5b83\u5df2\u7ed3\u675f\u7684\u4efb\u52a1\u9a6c\u4e0a\u6d88\u5931;
 * - \u6ca1\u6709\u4efb\u52a1\u3001\u7ed3\u679c\u4e5f\u505c\u5b8c\u4e86,\u800c\u4efb\u52a1\u7ed3\u675f\u540e\u7559\u4e0b\u7684\u90a3\u4e00\u9875\u8fd8\u5728\u540e\u53f0\u8fd0\u884c\u65f6,\u5c55\u5f00\u6210\u300c\u540e\u53f0\u7f51\u9875\u8fd0\u884c\u4e2d\u300d\u4e00\u76f4\u505c\u7740(\u5f00\u5173\u662f\u300c\u4ece\u4e0d\u663e\u793a\u300d\u65f6\u7167\u6837\u4e0d\u663e\u793a,
 *   \u53ea\u9760\u901a\u77e5);
 * - \u518d\u6ca1\u6709\u522b\u7684\u4e8b\u3001\u5f00\u5173\u662f\u300c\u4e00\u76f4\u663e\u793a\u300d\u65f6,\u6709\u5224\u4e3a\u503c\u5f97\u63d0\u9192\u3001\u8fd8\u6ca1\u770b\u8fc7\u7684\u901a\u77e5\u5c31\u5728\u56fe\u6807\u89d2\u4e0a\u5199\u4e2a\u6570([CapsuleKind.Notice]),\u4e0d\u5c55\u5f00\u3001\u4e0d\u8ba1\u65f6;
 * - \u540c\u4e00\u4ef6\u4e8b\u3001\u540c\u4e00\u4e2a\u72b6\u6001\u91cc\u6362\u53e5\u65f6\u6bcf\u53e5\u81f3\u5c11\u505c [MIN_SENTENCE_MS],\u8fd9\u671f\u95f4\u6765\u7684\u53ea\u7559\u6700\u540e\u4e00\u53e5;\u6362\u4e86\u72b6\u6001\u6216\u6362\u4e86\u4e00\u4ef6\u4e8b\u9a6c\u4e0a\u6362\u3002
 * \u5361\u7247\u6309\u4ec0\u4e48\u5148\u540e\u6311\u90a3\u4e00\u4ef6\u89c1 [cardRuns]\u3002
 * [reasonLabel] \u628a\u63a5\u7ba1\u539f\u56e0(login \u7b49)\u6362\u6210\u7ed9\u4eba\u770b\u7684\u540d\u5b57,\u8ba4\u4e0d\u51fa\u4e3a null\u3002\u65f6\u95f4\u7531\u8c03\u7528\u65b9\u7ed9,\u6d4b\u8bd5\u91cc\u7528\u5047\u65f6\u949f\u3002
 */
class CapsuleModel(private val reasonLabel: (String) -> String? = { null }) {
    private class Ended(val run: CapsuleRun, val at: Long)

    /** \u4e00\u4ef6\u4e8b\u6b64\u523b\u5728\u7b49\u7684\u90a3\u4e00\u4e0b:\u540c\u4e00\u4ef6\u3001\u540c\u4e00\u4e2a\u72b6\u6001\u3001\u540c\u4e00\u4e2a\u63a5\u7ba1\u9636\u6bb5\u7b97\u540c\u4e00\u4e2a\u3002 */
    private data class Mark(val key: String, val state: TaskState, val stage: Takeover.Stage)

    /** \u5404\u4efb\u52a1\u7b2c\u4e00\u6b21\u51fa\u73b0\u7684\u65f6\u523b:\u540c\u6837\u8981\u7d27\u65f6\u6309\u5148\u540e\u6392,\u5361\u7247\u4e0a\u663e\u793a\u7528\u65f6\u3002 */
    private val firstSeen = HashMap<String, Long>()
    private val ended = HashMap<String, Ended>()
    /** \u505c\u5b8c\u6216\u5bf9\u8bdd\u5220\u6389\u800c\u62ff\u6389\u7684\u5df2\u7ed3\u675f\u4efb\u52a1:\u8c03\u7528\u65b9\u8fd8\u5217\u7740\u65f6\u4e0d\u518d\u8bb0\u8fdb [ended];\u8c03\u7528\u65b9\u4e0d\u518d\u5217\u7684\u5c31\u5fd8\u6389\u3002 */
    private val dropped = HashSet<String>()
    /** \u5728\u7b49\u63a5\u7ba1\u6216\u5df2\u7ecf\u63a5\u624b\u7684\u4efb\u52a1,\u6309\u5f00\u59cb\u7b49\u7684\u5148\u540e:\u4e3b\u5c4f\u4e00\u6b21\u53ea\u4ea4\u4e00\u4e2a,\u6392\u5728\u524d\u9762\u7684\u5148\u5904\u7406\u3002 */
    private val takeoverSince = LinkedHashMap<String, Long>()
    /** \u7528\u6237\u5728\u5361\u7247\u91cc\u770b\u8fc7\u7684\u8981\u4f60\u5904\u7406\u548c\u7ed3\u679c:\u4e0d\u518d\u5c55\u5f00\u6210\u80f6\u56ca\u3002 */
    private val seen = HashSet<Mark>()
    /** \u5361\u7247\u5c55\u5f00\u8d77\u7684\u65f6\u523b;\u5c55\u5f00\u7740\u65f6\u7ed3\u675f\u7684\u4efb\u52a1\u4e0d\u5f80\u4e0b\u8ba1\u65f6\u3002 */
    private var frozenSince: Long? = null
    private var lastRuns: List<CapsuleRun> = emptyList()

    private var shownIdentity: Triple<CapsuleKind, String?, Boolean>? = null
    private var shownText: String? = null
    private var shownAt = 0L
    private var epoch = 0

    /** \u8f93\u5165\u4e0d\u53d8\u65f6\u8f93\u51fa\u4e0b\u4e00\u6b21\u4f1a\u53d8\u7684\u65f6\u523b(\u7b49\u7740\u6362\u7684\u90a3\u53e5\u8bdd\u3001\u529e\u5b8c\u540e\u7f29\u56de\u4e00\u9897\u548c\u6d88\u5931);\u6ca1\u6709\u4e3a null\u3002 */
    var nextChangeAt: Long? = null
        private set

    fun update(inputs: CapsuleInputs, now: Long): CapsuleView {
        nextChangeAt = null
        lastRuns = inputs.runs
        val keys = inputs.runs.map { it.key }.toSet()
        inputs.runs.forEach { firstSeen.getOrPut(it.key) { now } }
        if (inputs.cardOpen) {
            if (frozenSince == null) frozenSince = now
        } else frozenSince?.let { since ->
            // \u6536\u8d77\u5361\u7247:\u5c55\u5f00\u7684\u8fd9\u6bb5\u65f6\u95f4\u4e0d\u7b97,\u7ed3\u675f\u7684\u4efb\u52a1\u63a5\u7740\u8d70\u5269\u4e0b\u7684\u65f6\u95f4
            val paused = now - since
            ended.replaceAll { _, e -> Ended(e.run, e.at + paused) }
            frozenSince = null
        }
        dropped.retainAll(keys)
        inputs.runs.filter { it.state.ended() && it.key !in dropped }.forEach { ended.getOrPut(it.key) { Ended(it, frozenSince ?: now) } }
        if (frozenSince == null) drop(ended.filterValues { now - it.at >= LINGER_MS }.keys)
        firstSeen.keys.retainAll(keys + ended.keys)
        val waiting = inputs.runs.filter { it.state is TaskState.WaitingTakeover && it.stage != Takeover.Stage.None }.map { it.key }
        takeoverSince.keys.retainAll(waiting.toSet())
        waiting.forEach { takeoverSince.getOrPut(it) { now } }
        // \u770b\u8fc7\u7684\u53ea\u7559\u8fd8\u5728\u7684;\u5361\u7247\u5c55\u5f00\u7740\u65f6\u6b64\u523b\u7684\u8981\u4f60\u5904\u7406\u548c\u7ed3\u679c\u90fd\u7b97\u770b\u8fc7
        val marks = needMarks(inputs.runs) + ended.values.map { it.run.mark() }
        seen.retainAll(marks)
        if (inputs.cardOpen) seen += marks

        if (inputs.mode == CapsuleMode.Off || !inputs.serviceAvailable || inputs.fullscreen || inputs.orbitInForeground || !inputs.screenInteractive) {
            // \u518d\u51fa\u73b0\u65f6\u76f4\u63a5\u663e\u793a\u6700\u65b0\u7684\u90a3\u53e5,\u4e0d\u63a5\u7740\u4e0a\u6b21\u7684\u8282\u6d41
            shownIdentity = null
            shownText = null
            return CapsuleView.Hidden
        }
        val candidate = activeView(inputs.runs) ?: endedView(now) ?: keptView(inputs.kept) ?: noticeView(inputs) ?: idleView(inputs.mode) ?: run {
            shownIdentity = null
            shownText = null
            return CapsuleView.Hidden
        }
        return throttle(candidate, now)
    }

    /** \u5bf9\u8bdd [conversationId] \u5220\u6389\u4e86:\u5b83\u5df2\u7ed3\u675f\u7684\u4efb\u52a1\u9a6c\u4e0a\u4ece\u80f6\u56ca\u548c\u5361\u7247\u4e0a\u62ff\u6389,\u8fdb\u884c\u4e2d\u7684\u7167\u65e7\u3002 */
    fun forget(conversationId: String) = drop(ended.filterValues { it.run.conversationId == conversationId }.keys)

    private fun drop(keys: Set<String>) {
        ended.keys.removeAll(keys)
        dropped += keys
    }

    private fun needMarks(runs: List<CapsuleRun>): Set<Mark> =
        runs.filter { it.state != TaskState.Idle && !it.state.ended() && describe(it).kind.needsYou }.map { it.mark() }.toSet()

    private fun CapsuleRun.mark() = Mark(key, state, stage)

    private fun activeView(runs: List<CapsuleRun>): CapsuleView.Shown? {
        val active = runs.filter { it.state != TaskState.Idle && !it.state.ended() }
        if (active.isEmpty()) return null
        val described = active.map { it to describe(it) }
        // \u540c\u6837\u8981\u7d27\u7684\u51e0\u4ef6\u91cc\u5148\u8bf4\u63a5\u7ba1\u961f\u91cc\u6392\u5728\u524d\u9762\u7684,\u518d\u8bf4\u5148\u5f00\u59cb\u7684\u90a3\u4ef6
        val (top, line) = described.minWith(order)
        val count = active.size
        val needCount = described.count { it.second.kind.needsYou }
        var detail: String? = null
        val text = when {
            line.kind == CapsuleKind.HandedOver -> {
                val behind = spot(top)?.second ?: described.count { it.first !== top && it.second.kind == CapsuleKind.NeedTakeover }
                detail = if (behind > 0) trPlural(R.plurals.capsule_behind, behind)
                    else listOfNotNull(line.reason, tr(R.string.capsule_then_tap_right)).joinToString(" · ")
                line.text
            }
            count >= 2 && needCount > 0 -> tr(R.string.capsule_need_of_total, needCount, count)
            count >= 2 -> tr(R.string.capsule_of_total, line.text, count)
            else -> line.text
        }
        // \u6709\u8fd8\u6ca1\u5728\u5361\u7247\u91cc\u770b\u8fc7\u7684\u8981\u4f60\u5904\u7406:\u5c55\u5f00\u6210\u80f6\u56ca,\u4e00\u76f4\u505c\u7740
        val pill = line.kind.needsYou && described.any { (r, l) -> l.kind.needsYou && r.mark() !in seen }
        return CapsuleView.Shown(line.kind, text, detail, count, needCount, top.key, top.conversationId, pill = pill)
    }

    /** \u6700\u8fd1\u7ed3\u675f\u7684\u90a3\u4ef6:\u5148\u5c55\u5f00\u6210\u80f6\u56ca,\u518d\u7f29\u56de\u4e00\u9897\u5e26\u7740\u7ed3\u679c\u89d2\u6807;\u5728\u5361\u7247\u91cc\u770b\u8fc7\u7684\u76f4\u63a5\u662f\u4e00\u9897;\u5361\u7247\u5c55\u5f00\u7740\u65f6\u505c\u8868\u3002 */
    private fun endedView(now: Long): CapsuleView.Shown? {
        val last = ended.values.maxByOrNull { it.at } ?: return null
        val age = (frozenSince ?: now) - last.at
        val pill = age < PILL_MS && last.run.mark() !in seen
        if (frozenSince == null) later(last.at + if (pill) PILL_MS else LINGER_MS)
        val (kind, text) = endedLine(last.run.state)
        return CapsuleView.Shown(kind, text, runKey = last.run.key, conversationId = last.run.conversationId, pill = pill)
    }

    private fun endedLine(s: TaskState): Pair<CapsuleKind, String> = when (s) {
        is TaskState.Succeeded -> CapsuleKind.Done to tr(R.string.capsule_done_tap)
        is TaskState.Failed -> CapsuleKind.Failed to tr(R.string.capsule_failed_tap)
        else -> CapsuleKind.Cancelled to tr(R.string.capsule_stopped)
    }

    /**
     * \u5361\u7247\u4ece\u4e2d\u6311\u4e00\u4ef6\u7684\u51e0\u4ef6\u4e8b(\u4e0a\u4e00\u6b21 [update] \u7684\u8f93\u5165,\u89c1 [CapsuleCards.of]):\u8fdb\u884c\u4e2d\u7684\u6309\u8981\u7d27\u7a0b\u5ea6\u6392(\u540c\u6837\u8981\u7d27\u7684\u5148\u5f00\u59cb\u7684\u5728\u524d),
     * \u540e\u9762\u662f\u8fd8\u6ca1\u6d88\u5931\u7684\u5df2\u7ed3\u675f\u7684(\u6700\u8fd1\u7ed3\u675f\u7684\u5728\u524d)\u3002\u5728\u8dd1\u3001\u7b49\u6761\u4ef6\u65f6\u5e26\u5f00\u59cb\u7684\u65f6\u523b;\u7b49\u63a5\u7ba1\u7684\u5e26\u6392\u5728\u5b83\u524d\u540e\u7684\u4ef6\u6570\u3002
     */
    fun cardRuns(): List<CardRun> {
        val active = lastRuns.filter { it.state != TaskState.Idle && !it.state.ended() }
            .map { it to describe(it) }
            .sortedWith(order)
        val activeKeys = active.map { it.first.key }.toSet()
        return active.map { (r, line) ->
            val (ahead, behind) = spot(r) ?: (0 to 0)
            val timed = line.kind == CapsuleKind.Running || line.kind == CapsuleKind.Held
            CardRun(r, line.kind, line.text, startedAt = if (timed) firstSeen[r.key] else null, ahead = ahead, behind = behind)
        } + ended.values.filter { it.run.key !in activeKeys }.sortedByDescending { it.at }.map { e ->
            val (kind, text) = endedLine(e.run.state)
            CardRun(e.run, kind, text)
        }
    }

    /**
     * \u5355\u72ec\u4e00\u4ef6\u4e8b\u5728\u5361\u7247\u91cc\u7684\u6837\u5b50(\u4e0d\u7ecf [update]\u3001\u4e0d\u6392\u5148\u540e):\u522b\u5904\u53ea\u8ddf\u7740\u4e00\u4ef6\u4e8b\u65f6\u7528(\u6d4f\u89c8\u5668\u9875\u4e0a\u90a3\u4e00\u9875\u7684\u5bf9\u8bdd\u9762\u677f)\u3002
     * \u5df2\u7ed3\u675f\u7684\u6309\u7ed3\u675f\u7684\u8bf4\u6cd5;\u7b49\u63a5\u7ba1\u7684\u6392\u4f4d\u7528\u5b83\u81ea\u5e26\u7684\u961f\u5217\u4f4d\u7f6e\u3002
     */
    fun cardRunOf(r: CapsuleRun): CardRun {
        if (r.state.ended()) {
            val (kind, text) = endedLine(r.state)
            return CardRun(r, kind, text)
        }
        val line = describe(r)
        return CardRun(r, line.kind, line.text, ahead = r.queueAhead.coerceAtLeast(0), behind = r.queueBehind)
    }

    /** \u8981\u7d27\u7684\u5728\u524d;\u540c\u6837\u8981\u7d27\u7684,\u63a5\u7ba1\u961f\u91cc\u6392\u5728\u524d\u9762\u7684\u5728\u524d,\u518d\u6309\u5f00\u59cb\u7684\u5148\u540e\u3002 */
    private val order = compareBy<Pair<CapsuleRun, Line>>(
        { it.second.kind.ordinal }, { spot(it.first)?.first ?: Int.MAX_VALUE }, { firstSeen[it.first.key] ?: 0L },
    )

    /** \u5728\u63a5\u7ba1\u961f\u91cc\u524d\u540e\u5404\u6709\u51e0\u4ef6:\u6709\u771f\u5b9e\u7684\u961f\u5217\u4f4d\u7f6e\u7528\u5b83,\u6ca1\u6709\u65f6\u6309\u5f00\u59cb\u7b49\u63a5\u7ba1\u7684\u5148\u540e;\u4e0d\u5728\u7b49\u63a5\u7ba1\u4e3a null\u3002 */
    private fun spot(r: CapsuleRun): Pair<Int, Int>? {
        if (r.queueAhead >= 0) return r.queueAhead to r.queueBehind
        val queue = takeoverSince.keys.toList()
        val i = queue.indexOf(r.key)
        return if (i < 0) null else i to queue.size - 1 - i
    }

    /** \u7559\u5728\u540e\u53f0\u8fd0\u884c\u7684\u90a3\u4e00\u9875:\u5c55\u5f00\u6210\u80f6\u56ca,\u8bf4\u7684\u662f\u5b83\u6765\u81ea\u7684\u90a3\u4e2a\u5bf9\u8bdd\u3002 */
    private fun keptView(kept: KeptPage?): CapsuleView.Shown? =
        kept?.let { CapsuleView.Shown(CapsuleKind.KeptPage, KEPT, conversationId = it.conversationId, pill = true) }

    /**
     * \u503c\u5f97\u63d0\u9192\u7684\u6761\u6570:\u548c\u7a7a\u95f2\u56fe\u6807\u4e00\u6837\u53ea\u5728\u300c\u4e00\u76f4\u663e\u793a\u300d\u65f6\u6709(\u300c\u6709\u4efb\u52a1\u65f6\u663e\u793a\u300d\u53ea\u7ba1\u4efb\u52a1;\u90a3\u65f6\u4ece\u4e3b\u52a8\u80fd\u529b\u9875\u8fdb\u63d0\u9192\u5217\u8868)\u3002
     * \u53ea\u662f\u4e00\u9897\u56fe\u6807\u89d2\u4e0a\u7684\u6570,\u4e0d\u5c55\u5f00\u3001\u4e0d\u5199\u5b57:\u901a\u77e5\u91cc\u7684\u5b57(\u8c01\u90fd\u80fd\u53d1)\u4e0d\u4e0a\u80f6\u56ca\u3002
     */
    private fun noticeView(inputs: CapsuleInputs): CapsuleView.Shown? =
        if (inputs.mode == CapsuleMode.Always && inputs.notices > 0) CapsuleView.Shown(CapsuleKind.Notice, "", count = inputs.notices) else null

    private fun idleView(mode: CapsuleMode): CapsuleView.Shown? =
        if (mode == CapsuleMode.Always) CapsuleView.Shown(CapsuleKind.Idle, "") else null

    /**
     * \u540c\u4e00\u4ef6\u4e8b\u3001\u540c\u4e00\u4e2a\u72b6\u6001\u91cc\u6362\u53e5:\u79bb\u4e0a\u4e00\u53e5\u4e0d\u5230 [MIN_SENTENCE_MS] \u5c31\u5148\u7559\u7740\u4e0a\u4e00\u53e5,\u5230\u65f6\u5019\u518d\u6362\u6210\u90a3\u65f6\u6700\u65b0\u7684\u3002
     * \u5c55\u5f00\u3001\u7f29\u56de\u4e5f\u7b97\u6362\u4e86\u4e00\u6bb5,\u80f6\u56ca\u91cd\u65b0\u5b9a\u5bbd\u3002
     */
    private fun throttle(v: CapsuleView.Shown, now: Long): CapsuleView.Shown {
        val identity = Triple(v.kind, v.runKey, v.pill)
        if (identity != shownIdentity) {
            shownIdentity = identity
            shownText = v.text
            shownAt = now
            epoch++
            return v.copy(widthEpoch = epoch)
        }
        if (v.text != shownText) {
            if (now - shownAt >= MIN_SENTENCE_MS) {
                shownText = v.text
                shownAt = now
            } else {
                later(shownAt + MIN_SENTENCE_MS)
            }
        }
        return v.copy(text = shownText ?: v.text, widthEpoch = epoch)
    }

    private fun later(at: Long) {
        nextChangeAt = nextChangeAt?.coerceAtMost(at) ?: at
    }

    private class Line(val kind: CapsuleKind, val text: String, val reason: String? = null)

    private fun describe(r: CapsuleRun): Line = when (val s = r.state) {
        is TaskState.WaitingTakeover -> when (r.stage) {
            Takeover.Stage.HandedOver -> Line(CapsuleKind.HandedOver, HANDED_OVER, reasonLabel(s.reason))
            Takeover.Stage.Waiting -> Line(
                CapsuleKind.NeedTakeover,
                tr(R.string.capsule_needs_you, reasonLabel(s.reason) ?: oneLine(s.message).ifEmpty { tr(R.string.capsule_handle_it) }),
            )
            // \u5df2\u4ea4\u8fd8\u3001\u5faa\u73af\u8fd8\u6ca1\u5f80\u4e0b\u8d70\u7684\u90a3\u4e00\u5c0f\u6bb5
            Takeover.Stage.None -> Line(CapsuleKind.Running, CONTINUING)
        }
        is TaskState.WaitingConfirmation -> Line(CapsuleKind.NeedConfirm, tr(R.string.capsule_needs_ok, ConfirmationCopy.actionLabel(s.request.action)))
        is TaskState.WaitingInput -> Line(CapsuleKind.NeedAnswer, tr(R.string.capsule_asks, oneLine(s.prompt)))
        is TaskState.Held -> if (s.reason.needsYou) Line(CapsuleKind.NeedStep, tr(R.string.capsule_needs_you, oneLine(s.reason.why).ifEmpty { tr(R.string.capsule_handle_it) }))
        else Line(CapsuleKind.Held, oneLine(s.reason.why).let { if (it.isEmpty()) tr(R.string.capsule_hold) else tr(R.string.capsule_hold_why, it) })
        is TaskState.Running -> Line(CapsuleKind.Running, runningText(s))
        else -> Line(CapsuleKind.Running, THINKING)
    }

    companion object {
        const val MIN_SENTENCE_MS = 1_500L
        /** \u529e\u5b8c\u540e\u5c55\u5f00\u6210\u80f6\u56ca\u591a\u4e45\u3002 */
        const val PILL_MS = 4_000L
        /** \u529e\u5b8c\u540e\u4e00\u5171\u505c\u591a\u4e45(\u5c55\u5f00\u7684\u90a3\u6bb5\u52a0\u4e0a\u7f29\u56de\u4e00\u9897\u5e26\u89d2\u6807\u7684\u90a3\u6bb5)\u3002 */
        const val LINGER_MS = 10_000L
        val HANDED_OVER: String get() = tr(R.string.capsule_you_handle)
        val THINKING: String get() = tr(R.string.capsule_thinking)
        val PREPARING: String get() = tr(R.string.runtime_preparing)
        val CONTINUING: String get() = tr(R.string.capsule_continuing)
        val KEPT: String get() = tr(R.string.kept_capsule)

        /** \u6b64\u523b\u5728\u505a\u4ec0\u4e48:\u6b63\u5728\u8c03 MCP \u5148\u8bf4\u54ea\u4e2a\u8fde\u63a5\u5668;\u56de\u653e\u3001\u6279\u91cf\u6267\u884c\u5199\u8fdb\u5ea6;\u5426\u5219\u5148\u7528\u6a21\u578b\u968f\u8c03\u7528\u5199\u7684\u8bdd,\u518d\u7528\u8c03\u7528\u91cc\u7684\u7528\u610f,\u90fd\u6ca1\u6709\u7528\u56fa\u5b9a\u8bf4\u6cd5\u3002 */
        fun runningText(s: TaskState.Running): String {
            s.mcpConnector?.let { return StatusCopy.callingMcp(it) }
            s.progress?.let { return progressText(it) }
            val said = listOfNotNull(s.narration, s.reason).map(::oneLine).firstOrNull { it.isNotEmpty() }
            return said ?: if (s.step == 0) PREPARING else THINKING
        }

        fun progressText(p: RunProgress): String = when (p) {
            is RunProgress.Replay -> tr(R.string.capsule_replay, p.step, p.total)
            is RunProgress.Batch -> trPlural(R.plurals.capsule_batch, p.steps)
            is RunProgress.Task -> StatusCopy.progress(p)
            is RunProgress.WaitingForApp -> tr(R.string.progress_waiting_app, p.app)
        }

        /** \u6a21\u578b\u5199\u7684\u5b57\u538b\u6210\u4e00\u884c\u3002 */
        private fun oneLine(s: String) = s.replace(Regex("\\s+"), " ").trim()

        private fun TaskState.ended() = this is TaskState.Succeeded || this is TaskState.Failed || this == TaskState.Cancelled
    }
}

/**
 * \u80f6\u56ca\u7684\u900f\u660e\u5ea6:\u4e00\u9897\u56fe\u6807\u4e0d\u78b0\u5b83 [IDLE_MS] \u540e\u6de1\u5230 [BALL](\u5708\u548c\u89d2\u6807\u4fdd\u6301\u5b9e\u8272,\u7531\u754c\u9762\u7ba1);
 * \u78b0\u5230\u6216\u72b6\u6001\u53d8\u4e86\u9a6c\u4e0a\u6062\u590d(\u8c03\u7528\u65b9\u4ece\u90a3\u4e00\u523b\u91cd\u65b0\u8ba1\u65f6)\u3002\u5c55\u5f00\u6210\u80f6\u56ca\u65f6\u3001\u8981\u4f60\u5904\u7406\u65f6\u3001\u300c\u4f60\u6765\u5904\u7406\u300d\u90a3\u4e00\u6761\u4e0d\u6de1\u3002
 */
object CapsuleFade {
    const val IDLE_MS = 3_000L
    const val BALL = 0.4f

    /** [idleFor] \u662f\u79bb\u4e0a\u6b21\u78b0\u5230\u6216\u72b6\u6001\u53d8\u4e86\u8fc7\u4e86\u591a\u4e45\u3002 */
    fun alpha(kind: CapsuleKind, needCount: Int, pill: Boolean, idleFor: Long, idleAlpha: Float = BALL): Float = when {
        pill || kind.needsYou || needCount > 0 || kind == CapsuleKind.HandedOver -> 1f
        idleFor < IDLE_MS -> 1f
        else -> idleAlpha
    }
}
