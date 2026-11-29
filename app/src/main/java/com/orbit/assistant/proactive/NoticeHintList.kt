package com.orbit.assistant.proactive

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.R
import com.orbit.assistant.core.proactive.NoticeHints
import com.orbit.assistant.settings.FeatureFlags
import com.orbit.assistant.task.TaskService
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.ListRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * \u300c\u503c\u5f97\u63d0\u9192\u300d\u7684\u5165\u53e3:\u80f6\u56ca\u4e0a\u7684\u6761\u6570\u4ece\u8fd9\u91cc\u53d6;\u70b9\u80f6\u56ca\u4e0a\u7684\u6570\u5b57\u3001\u6216\u4e3b\u52a8\u80fd\u529b\u9875\u90a3\u4e00\u884c,\u5c31\u628a\u90a3\u51e0\u6761\u5199\u6210\u5bf9\u8bdd\u91cc Orbit \u7684\u4e00\u6761\u6d88\u606f([openTalk])\u3002
 * \u4e0d\u8c03\u6a21\u578b\u3001\u4e0d\u89e6\u53d1\u901a\u77e5\u81ea\u5e26\u7684\u70b9\u51fb\u6216\u56de\u590d;\u5199\u8fdb\u5bf9\u8bdd\u4e4b\u540e\u7684\u4e8b(\u7528\u6237\u56de\u4e00\u53e5\u3001\u4efb\u52a1\u5f00\u59cb)\u548c\u522b\u7684\u5bf9\u8bdd\u4e00\u6837\u3002
 */
object NoticeHintList {
    /** \u8fd8\u6ca1\u770b\u7684\u6761\u6570;\u4e3b\u52a8\u80fd\u529b\u5f00\u5173\u5173\u7740\u65f6\u662f 0,\u4e5f\u4e0d\u53bb\u5efa\u4e3b\u52a8\u80fd\u529b(\u89c1 [FeatureFlags.proactiveChanges])\u3002\u4e0d\u8ba1\u65f6,\u53ea\u8ddf\u7740\u53d8\u5316\u3002 */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun unseenCount(context: Context): Flow<Int> = FeatureFlags.get(context).proactiveChanges().flatMapLatest { on ->
        if (on) (context.applicationContext as OrbitApp).proactive.hints.map { it.unseen } else flowOf(0)
    }.distinctUntilChanged()

    /**
     * \u7528\u6237\u70b9\u5f00\u4e86\u63d0\u9192:\u89c1 [ProactiveRuntime.openHintTalk]\u3002\u8fd4\u56de\u63d0\u9192\u5bf9\u8bdd\u7684 id(\u5df2\u8bbe\u4e3a\u5f53\u524d\u5bf9\u8bdd);\u6ca1\u6709\u53ef\u5f00\u7684\u3001\u51fa\u4e86\u9519\u4e3a null\u3002
     * \u53ea\u5728\u770b\u5f97\u5230\u63d0\u9192\u7684\u5730\u65b9\u8c03(\u90a3\u65f6\u4e3b\u52a8\u80fd\u529b\u5f00\u7740)\u3002
     */
    suspend fun openTalk(context: Context): String? = try {
        (context.applicationContext as OrbitApp).proactive.openHintTalk()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "could not open the notice talk: ${e.javaClass.simpleName}")
        null
    }

    private const val TAG = "OrbitNoticeHint"
}

/**
 * \u4e3b\u52a8\u80fd\u529b\u9875\u4e0a\u7684\u90a3\u4e00\u884c(\u80f6\u56ca\u663e\u793a\u4e0d\u4e86\u63d0\u9192\u65f6\u7684\u5165\u53e3:\u5f00\u5173\u4e0d\u662f\u300c\u4e00\u76f4\u663e\u793a\u300d\u3001\u6216\u4eba\u5728 Orbit \u91cc):\u300c\u503c\u5f97\u63d0\u9192 (N)\u300d,
 * \u4e0b\u9762\u4e24\u4e2a\u6570\u662f\u770b\u8fc7\u7684\u548c\u6ca1\u770b\u5c31\u5904\u7406\u4e86\u7684\u6761\u6570;\u70b9\u5f00\u662f\u540c\u4e00\u4e2a\u63d0\u9192\u5bf9\u8bdd,\u5728 Orbit \u91cc\u6253\u5f00\u3002
 */
@Composable
internal fun NoticeHintEntry(state: NoticeHints.State) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    GroupCard {
        ListRow(
            null, stringResource(R.string.notice_hint_entry, state.unseen),
            stringResource(R.string.notice_hint_feedback, state.seenTotal, state.dismissedUnseenTotal),
            first = true,
            onClick = {
                scope.launch {
                    val id = NoticeHintList.openTalk(context) ?: return@launch
                    runCatching { context.startActivity(TaskService.openAppIntent(context, id)) }
                }
            },
        )
    }
}
