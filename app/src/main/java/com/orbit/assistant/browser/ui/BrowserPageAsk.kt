package com.orbit.assistant.browser.ui

import com.orbit.assistant.R
import com.orbit.assistant.i18n.tr
import android.content.Context
import android.graphics.Rect
import android.util.Log
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.OrbitApp
import com.orbit.assistant.core.assembly.knownTools
import com.orbit.assistant.browser.PageAskMode
import com.orbit.assistant.browser.PageAskModel
import com.orbit.assistant.browser.PageConversations
import com.orbit.assistant.browser.UserBrowser
import com.orbit.assistant.capsule.CapsuleModel
import com.orbit.assistant.capsule.CapsuleRun
import com.orbit.assistant.capsule.CapsuleThreads
import com.orbit.assistant.capsule.CardActions
import com.orbit.assistant.capsule.CardContent
import com.orbit.assistant.capsule.CardRun
import com.orbit.assistant.capsule.CapsuleCards
import com.orbit.assistant.capsule.ChatThread
import com.orbit.assistant.capsule.PastTurn
import com.orbit.assistant.capsule.Pinned
import com.orbit.assistant.capsule.Steps
import com.orbit.assistant.capsule.StopKey
import com.orbit.assistant.capsule.ThreadList
import com.orbit.assistant.chat.ConversationStore
import com.orbit.assistant.task.ConfirmationNotifier
import com.orbit.assistant.core.agent.TaskState
import com.orbit.assistant.core.agent.AttachedPage
import com.orbit.assistant.core.run.record.RunEvent
import com.orbit.assistant.core.tool.PACKAGE_NAME_RE
import com.orbit.assistant.takeover.Takeover
import com.orbit.assistant.task.TaskRun
import com.orbit.assistant.task.TaskService
import com.orbit.assistant.task.TaskService.Companion.isActive
import com.orbit.assistant.ui.components.ButtonKind
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.floatShadow
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.ui.theme.OrbitRadius
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import com.orbit.assistant.chat.ui.ChatCopy
import com.orbit.assistant.chat.ui.ChatViewModel
import com.orbit.assistant.chat.ui.Exchange
import com.orbit.assistant.chat.ui.ExchangeStatus
import com.orbit.assistant.chat.ui.SITE_PREFIX
import com.orbit.assistant.chat.ui.draft
import com.orbit.assistant.chat.ui.exchange
import com.orbit.assistant.settings.ui.models.Page
import com.orbit.assistant.settings.ui.models.pick
import com.orbit.assistant.ui.ToolLabels

/** \u6d4f\u89c8\u5668\u9875\u4e0a\u300c\u95ee Orbit\u300d\u90a3\u4e00\u5757\u7684\u56fa\u5b9a\u8bf4\u6cd5\u3002 */
object PageAskCopy {
    val HINT: String get() = tr(R.string.browser_ask_hint)
    val FROM_PAGE: String get() = tr(R.string.browser_ask_from_page)
    val OPEN_CHAT: String get() = tr(R.string.browser_ask_open_chat)
    val MENU: String get() = tr(R.string.browser_ask_menu)
    val SELECTION: String get() = tr(R.string.browser_ask_selection)
    val DROP_SELECTION: String get() = tr(R.string.browser_ask_drop_selection)
    val PAUSED: String get() = tr(R.string.browser_ask_paused)
    val PAUSED_CARD: String get() = tr(R.string.browser_ask_paused_card)
    val PAUSED_HINT: String get() = tr(R.string.browser_ask_paused_hint)
    val EXPAND: String get() = tr(R.string.browser_ask_expand)
    val WEB: String get() = tr(R.string.browser_ask_web)
    val APP: String get() = tr(R.string.browser_ask_app)
    val HANDLING: String get() = tr(R.string.browser_ask_handling)
    fun continuing(title: String): String = tr(R.string.browser_ask_continuing, title)
}

/**
 * \u6d4f\u89c8\u5668\u9875\u4e0a\u5bf9\u7740\u8fd9\u4e00\u9875\u95ee Orbit \u7684\u72b6\u6001:\u8fd9\u4e00\u9875\u63a5\u7740\u54ea\u4e2a\u5bf9\u8bdd([conversationId],\u540c\u4e00\u9875\u6216\u540c\u4e00\u7f51\u7ad9\u6700\u8fd1\u95ee\u8fc7\u7684,\u89c1 [PageConversations];
 * \u9009\u4e86\u300c\u65b0\u5bf9\u8bdd\u300d\u65f6 [fresh])\u3001\u5e95\u90e8\u90a3\u4e00\u5757\u5f00\u7740\u6ca1\u6709([open])\u3001\u8f93\u5165\u6846\u91cc\u7684\u5b57\u548c\u5e26\u4e0a\u7684\u9009\u4e2d\u6587\u5b57;\u90a3\u4e2a\u5bf9\u8bdd\u91cc\u6b64\u523b\u7684\u4efb\u52a1([run]\u3001[card])
 * \u548c\u5bf9\u8bdd\u7684\u6765\u56de([thread],\u548c\u60ac\u6d6e\u80f6\u56ca\u7684\u5bf9\u8bdd\u5361\u7247\u540c\u4e00\u5957\u6392\u6cd5)\u3002
 * \u53d1\u51fa\u53bb\u7684\u7b2c\u4e00\u53e5\u5e26\u4e0a\u8fd9\u4e00\u9875\u7684\u8bf4\u660e([AttachedPage]),\u9875\u9762\u501f\u7ed9\u90a3\u4e2a\u4efb\u52a1([UserBrowser.lend]);\u4efb\u52a1\u5728\u8dd1\u65f6\u8bf4\u7684\u8bdd\u662f\u63d2\u8bdd(\u56de\u7b54\u63d0\u95ee\u65f6\u662f\u56de\u7b54),
 * \u90fd\u8d70\u4efb\u52a1\u670d\u52a1\u73b0\u6709\u7684\u5165\u53e3\u3002\u53ea\u5728\u4e3b\u7ebf\u7a0b\u7528\u3002
 */
@Stable
class PageChat(private val context: Context, private val browser: UserBrowser, private val scope: CoroutineScope) {
    private val app = context.applicationContext as OrbitApp
    private val store = ConversationStore.shared(context)
    private val model = CapsuleModel()
    private val toolLabels by lazy { ToolLabels(knownTools()) }
    private val appLabels = HashMap<String, String>()

    var conversationId by mutableStateOf<String?>(null)
        private set
    /** \u63a5\u7740\u7684\u90a3\u4e2a\u5bf9\u8bdd\u7684\u6807\u9898(\u7ed9\u300c\u63a5\u7740\u300c…\u300d\u300d\u90a3\u4e00\u884c)\u3002 */
    var title by mutableStateOf<String?>(null)
        private set
    /** \u8fd9\u4e00\u9875\u4e0a\u5df2\u7ecf\u95ee\u8fc7(\u8fd9\u4e2a\u5bf9\u8bdd\u662f\u8fd9\u6b21\u5728\u8fd9\u4e00\u9875\u4e0a\u5f00\u59cb\u6216\u63a5\u4e0a\u7684),\u4e0d\u518d\u663e\u793a\u300c\u63a5\u7740 · \u65b0\u5bf9\u8bdd\u300d\u3002 */
    var started by mutableStateOf(false)
        private set
    var fresh by mutableStateOf(false)
    var open by mutableStateOf(false)
    var draft by mutableStateOf("")
    var selection by mutableStateOf<String?>(null)
    /** \u70b9\u4e86\u6587\u5b57\u9009\u62e9\u83dc\u5355\u91cc\u7684\u300c\u95ee Orbit\u300d:\u8f93\u5165\u6846\u8981\u62ff\u7126\u70b9(\u6bcf\u6b21\u52a0\u4e00)\u3002 */
    var focusAsk by mutableIntStateOf(0)
        private set

    var card by mutableStateOf<CardRun?>(null)
        private set
    var thread by mutableStateOf<ChatThread?>(null)
        private set
    /** \u6b64\u523b\u90a3\u4ef6\u4e8b\u7684\u6b65\u9aa4\u5728\u54ea(\u300c\u7f51\u9875\u300d\u300cApp\u300d),\u548c [CardContent.Working] \u7684\u6b65\u9aa4\u4e00\u4e00\u5bf9\u5e94\u3002 */
    var stepTags by mutableStateOf<List<String?>>(emptyList())
        private set
    private var run: TaskRun? = null
    private var past: List<PastTurn>? = null
    private var shown = CapsuleThreads.PAGE
    private var watching: Job? = null
    private var loading: Job? = null
    private var lastState: TaskState? = null
    private var exchange: Exchange? = null

    val state: TaskState? get() = card?.run?.state
    val mode: PageAskMode get() = PageAskModel.mode(state?.takeIf { it.isActive() }, open)
    val target: String? get() = if (fresh) null else conversationId

    /** \u6253\u5f00\u4e86\u4e00\u9875(\u6216\u6362\u4e86\u4e00\u9875):\u8fd8\u6ca1\u5728\u8fd9\u4e00\u9875\u4e0a\u95ee\u8fc7\u65f6,\u6309\u8fd9\u4e00\u9875\u627e\u63a5\u7740\u7684\u5bf9\u8bdd\u3002 */
    fun onPage(url: String?) {
        if (url == null) {
            reset()
            return
        }
        if (started) return
        scope.launch {
            val pick = withContext(Dispatchers.IO) { runCatching { PageConversations.pick(store.list(), url, System.currentTimeMillis()) }.getOrNull() }
            if (started) return@launch
            follow(pick?.id, pick?.title)
        }
    }

    /** \u9875\u9762\u5173\u4e86:\u56de\u5230\u4ec0\u4e48\u90fd\u6ca1\u6709\u3002 */
    private fun reset() {
        started = false
        fresh = false
        open = false
        selection = null
        follow(null, null)
    }

    /** \u9009\u4e2d\u7684\u6587\u5b57\u8981\u95ee Orbit:\u5e26\u4e0a\u5b83,\u8f93\u5165\u6846\u62ff\u7126\u70b9\u3002 */
    fun askAbout(text: String) {
        selection = AttachedPage.clip(text)
        focusAsk++
    }

    /** \u53d1\u51fa\u8f93\u5165\u6846\u91cc\u7684\u8bdd:\u90a3\u4ef6\u4e8b\u5728\u8dd1\u65f6\u662f\u63d2\u8bdd(\u5728\u95ee\u4f60\u65f6\u662f\u56de\u7b54),\u5426\u5219\u5728\u8fd9\u4e00\u9875\u4e0a\u5f00\u59cb(\u5e26\u4e0a\u9875\u9762\u8bf4\u660e,\u501f\u51fa\u9875\u9762)\u3002 */
    fun send() {
        val words = draft.trim()
        val sel = selection
        val live = run?.takeIf { it.state.value.isActive() && it.conversationId == target }
        if (live != null) {
            if (words.isEmpty() && sel == null) return
            if (live.state.value is TaskState.WaitingInput) TaskService.answer(context, words.ifEmpty { sel.orEmpty() }, live.key)
            else {
                // \u63d2\u8bdd\u91cc\u5e26\u7740\u65b0\u9009\u4e2d\u7684\u5b57:\u548c\u5f00\u5934\u4e00\u6837\u5199\u6210\u9875\u9762\u8bf4\u660e(\u8fd9\u4e00\u9875\u6b64\u523b\u7684\u6837\u5b50)
                val text = sel?.let { browser.pageInfo()?.let { p -> AttachedPage.compose(p.copy(selection = it), words) } } ?: words
                TaskService.start(context, text, live.conversationId, messageId = UUID.randomUUID().toString())
            }
            draft = ""
            selection = null
            return
        }
        if (words.isEmpty() && sel == null) return
        val page = browser.pageInfo() ?: return
        val id = target ?: store.newConversation()
        val origin = PageConversations.origin(page.url, page.title)
        browser.lend(id)
        TaskService.start(context, AttachedPage.compose(page.copy(selection = sel), words), id)
        if (origin != null) scope.launch(Dispatchers.IO) { runCatching { store.setPageOrigin(id, origin) } }
        draft = ""
        selection = null
        fresh = false
        started = true
        open = true
        follow(id, title.takeIf { id == conversationId })
    }

    /** \u6362\u6210\u8ddf\u7740\u5bf9\u8bdd [id]:\u8bfb\u5b83\u8bb0\u4e0b\u7684\u8f6e\u6b21,\u76ef\u7740\u5b83\u6b64\u523b\u7684\u4efb\u52a1\u3002 */
    private fun follow(id: String?, title: String?) {
        this.title = title
        if (id == conversationId && watching != null) return
        conversationId = id
        past = null
        shown = CapsuleThreads.PAGE
        card = null
        thread = null
        run = null
        exchange = null
        lastState = null
        watching?.cancel()
        if (id == null) {
            watching = null
            return
        }
        loadPast(id)
        watching = scope.launch {
            launch { store.changes.collect { if (it == id) loadPast(id) } }
            watch(id)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun watch(id: String) {
        app.taskState.runs.map { runs -> runs.firstOrNull { it.conversationId == id } }.flatMapLatest { r ->
            if (r == null) flowOf(null)
            else combine(r.state, r.takeoverStage, r.activities, r.steers) { s, st, acts, steers ->
                r to CapsuleRun(r.key, r.conversationId, s, st, r.goal, exchangeOf(r, s, acts), runId = r.runId.value, onScreen = true, steers = steers)
            }
        }.collect { pair ->
            val r = pair?.first
            if (r != null) run = r
            val c = pair?.second ?: card?.run?.takeIf { !it.state.isActive() } ?: run?.let { gone ->
                // \u4efb\u52a1\u5df2\u4ece\u5217\u8868\u91cc\u62ff\u6389:\u6309\u5b83\u6700\u540e\u7684\u72b6\u6001\u7559\u7740,\u7b49\u8fd9\u4e00\u8f6e\u8bb0\u8fdb\u5bf9\u8bdd
                CapsuleRun(gone.key, gone.conversationId, gone.state.value, Takeover.Stage.None, gone.goal, exchange, runId = gone.runId.value)
            }
            val next = c?.let(model::cardRunOf)
            val before = lastState
            lastState = next?.run?.state
            card = next
            stepTags = tagsOf(next)
            PageAskModel.follow(before, lastState)?.let { open = it }
            if (before?.isActive() == true && lastState?.isActive() != true) loadPast(id)
            rebuild()
        }
    }

    private fun exchangeOf(r: TaskRun, s: TaskState, acts: List<RunEvent.Activity>): Exchange {
        val before = exchange?.takeIf { it.goal == r.goal } ?: Exchange(r.goal, emptyList(), ExchangeStatus.Working, live = true)
        return ChatViewModel.reduce(before.copy(activities = acts), s, ::appLabel, toolLabels::label).also { exchange = it }
    }

    // \u6bcf\u4e00\u6b65\u5728\u54ea:\u90a3\u4e00\u6b65\u7684\u6d3b\u52a8\u5bf9\u8c61\u662f\u300c\u7f51\u7ad9 …\u300d\u7684\u662f\u7f51\u9875,\u662f\u5305\u540d\u7684\u662f App
    private fun tagsOf(c: CardRun?): List<String?> {
        val ex = c?.run?.exchange ?: return emptyList()
        val content = CapsuleCards.content(c) as? CardContent.Working ?: return emptyList()
        val rows = ex.steps
        return content.steps.mapIndexed { i, _ ->
            val row = rows.getOrNull(i) ?: return@mapIndexed null
            val target = ex.activities.lastOrNull { it.step == row.step }?.target?.trim().orEmpty()
            when {
                target.startsWith(SITE_PREFIX) -> PageAskCopy.WEB
                PACKAGE_NAME_RE.matches(target) -> PageAskCopy.APP
                else -> null
            }
        }
    }

    private fun loadPast(id: String) {
        loading?.cancel()
        val n = shown
        loading = scope.launch {
            val (turns, name) = withContext(Dispatchers.IO) {
                runCatching { store.turns(id) to store.title(id) }.getOrDefault(emptyList<com.orbit.assistant.core.agent.Turn>() to null)
            }
            if (conversationId != id) return@launch
            if (name != null && title == null) title = name
            past = turns.takeLast(n.coerceAtLeast(turns.size)).map { PastTurn(it) }
            rebuild()
        }
    }

    private fun rebuild() {
        val id = conversationId ?: return
        val p = past ?: return
        val live = listOfNotNull(card).let { CapsuleThreads.liveTail(it, id, p.mapNotNull { t -> t.turn.runId }.toSet()) }
        thread = CapsuleThreads.build(p, shown, live, app.taskState.summarizing.value) { r ->
            CapsuleThreads.places(r.run.exchange?.activities.orEmpty(), ::appLabel)
        }
    }

    private fun appLabel(pkg: String): String = appLabels.getOrPut(pkg) { ConfirmationNotifier.appLabel(context, pkg) }

    /** \u9762\u677f\u3001\u5c0f\u5361\u7247\u4e0a\u7684\u6309\u94ae:\u90fd\u8d70\u4efb\u52a1\u670d\u52a1\u73b0\u6709\u7684\u52a8\u4f5c,\u5e26\u7740\u90a3\u4ef6\u4e8b\u7684\u7f16\u53f7\u3002 */
    val actions = object : CardActions {
        override fun collapse() { open = false }
        override fun stop(runKey: String) = TaskService.cancel(context, runKey)
        override fun takeOver(runKey: String) = TaskService.takeOver(context, waitKey = run?.takeover?.waitKey, runKey = runKey)
        override fun resume(runKey: String) = TaskService.resume(context, runKey)
        override fun answer(runKey: String, text: String) = TaskService.answer(context, text, runKey)
        override fun approve(runKey: String, requestKey: Int) = TaskService.approve(context, requestKey, runKey)
        override fun decline(runKey: String, requestKey: Int) = TaskService.decline(context, requestKey, runKey)
        override fun openOrbit(conversationId: String) {
            runCatching { context.startActivity(TaskService.openAppIntent(context, conversationId)) }
                .onFailure { Log.w(TAG, "could not open the conversation", it) }
        }
        override fun zoom(on: Boolean) = Unit
        override fun openInput() = Unit
        override fun draft(text: String) { draft = text }
        override fun send() = this@PageChat.send()
        override fun freshChat(fresh: Boolean) { this@PageChat.fresh = fresh }
        override fun loadEarlier() {
            val id = conversationId ?: return
            if ((past?.size ?: 0) < shown) return
            shown += CapsuleThreads.PAGE
            loadPast(id)
        }
        override fun captureScreen() = Unit
        override fun dropScreen() = Unit
    }

    /** \u754c\u9762\u6d4b\u8bd5\u7528:\u4e0d\u8ddf\u4efb\u4f55\u4efb\u52a1,\u76f4\u63a5\u663e\u793a [card] \u548c [thread](\u5bf9\u8bdd [id])\u3002 */
    @androidx.annotation.VisibleForTesting
    internal fun show(id: String?, card: CardRun?, thread: ChatThread?) {
        watching?.cancel()
        watching = null
        conversationId = id
        this.card = card
        this.thread = thread
        PageAskModel.follow(lastState, card?.run?.state)?.let { open = it }
        lastState = card?.run?.state
    }

    /** \u4ea4\u8fd8\u63a5\u624b\u7684\u9875\u9762(\u300c\u5904\u7406\u597d\u4e86\u300d)\u3002 */
    fun handBack() {
        val r = run ?: return
        TaskService.handBack(context, waitKey = r.takeover?.waitKey, runKey = r.key)
    }

    /** \u7528\u6237\u4eb2\u624b\u6478\u4e86\u9875\u9762\u3002 */
    fun touched() = browser.userTouched()

    private companion object {
        const val TAG = "OrbitPageChat"
        /** \u8fd0\u884c\u8bb0\u5f55\u91cc\u7f51\u9875\u90a3\u4e00\u5c4f\u7684\u5bf9\u8c61\u5199\u6210\u300c\u7f51\u7ad9 <\u57df\u540d>\u300d\u3002 */
        const val SITE_PREFIX = "\u7f51\u7ad9 "
    }
}

/**
 * \u7f51\u9875\u89c6\u56fe\u7684\u5bb9\u5668:\u624b\u6307\u4e00\u6309\u4e0b\u5c31\u544a\u8bc9 [onTouch]\u3002\u53ea\u6709\u7ecf\u7a97\u53e3\u9001\u6765\u7684\u771f\u5b9e\u89e6\u6478\u4f1a\u7ecf\u8fc7\u8fd9\u91cc;Orbit \u81ea\u5df1\u7684\u8f93\u5165(DevTools \u7684\u9f20\u6807\u952e\u76d8\u76f4\u63a5\u8fdb\u9875\u9762,
 * \u539f\u751f\u89e6\u6478\u76f4\u63a5\u53d1\u7ed9\u7f51\u9875\u89c6\u56fe)\u4e0d\u7ecf\u8fc7\u5b83,\u6240\u4ee5\u4e0d\u4f1a\u628a\u81ea\u5df1\u7684\u52a8\u4f5c\u5f53\u6210\u7528\u6237\u5728\u64cd\u4f5c\u3002
 * \u7f51\u9875\u7684\u6587\u5b57\u9009\u62e9\u83dc\u5355\u91cc\u52a0\u4e00\u9879\u300c\u95ee Orbit\u300d([onAsk]),\u70b9\u4e86\u5148\u8bfb\u51fa\u9009\u4e2d\u7684\u5b57,\u8bfb\u5b8c\u8c03\u5b83\u7ed9\u7684 done \u6536\u8d77\u83dc\u5355\u3002
 */
class PageFrame(context: Context, private val onTouch: () -> Unit, private val onAsk: (done: () -> Unit) -> Unit) : FrameLayout(context) {
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) onTouch()
        return super.dispatchTouchEvent(ev)
    }

    override fun startActionModeForChild(originalView: View, callback: ActionMode.Callback, type: Int): ActionMode? =
        super.startActionModeForChild(originalView, AskCallback(callback), type)

    private inner class AskCallback(private val inner: ActionMode.Callback) : ActionMode.Callback2() {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean = inner.onCreateActionMode(mode, menu).also { if (it) addAsk(menu) }

        // \u7f51\u9875\u5185\u6838\u51c6\u5907\u83dc\u5355\u65f6\u4f1a\u6e05\u7a7a\u91cd\u6392:\u6392\u5b8c\u518d\u52a0
        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = inner.onPrepareActionMode(mode, menu).also { addAsk(menu) }

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            if (item.itemId != ASK_ID) return inner.onActionItemClicked(mode, item)
            // \u8bfb\u51fa\u9009\u4e2d\u7684\u5b57\u4e4b\u540e\u518d\u6536\u8d77\u83dc\u5355(\u6536\u8d77\u65f6\u9009\u4e2d\u7684\u5b57\u53ef\u80fd\u968f\u4e4b\u53d6\u6d88)
            onAsk { mode.finish() }
            return true
        }

        override fun onDestroyActionMode(mode: ActionMode) = inner.onDestroyActionMode(mode)

        override fun onGetContentRect(mode: ActionMode, view: View, outRect: Rect) {
            (inner as? ActionMode.Callback2)?.onGetContentRect(mode, view, outRect) ?: super.onGetContentRect(mode, view, outRect)
        }

        private fun addAsk(menu: Menu) {
            if (menu.findItem(ASK_ID) == null) menu.add(Menu.NONE, ASK_ID, 0, PageAskCopy.MENU).setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        }
    }

    private companion object {
        val ASK_ID = View.generateViewId()
    }
}

/**
 * \u76d6\u5728\u7f51\u9875\u4e0a\u7684\u90a3\u51e0\u6837(\u653e\u5728\u7f51\u9875\u533a\u57df\u7684 Box \u91cc):\u5e72\u6d3b\u65f6\u56db\u5468\u7684\u5149\u8fb9;\u4f60\u5728\u9875\u9762\u4e0a\u52a8\u624b\u3001Orbit \u6682\u505c\u65f6\u9876\u4e0a\u4e00\u6761\u300c\u7ee7\u7eed\u300d;
 * \u9762\u677f\u5f00\u7740\u65f6\u4e0b\u534a\u622a\u7684\u5bf9\u8bdd\u9762\u677f([PagePanel]),\u6536\u7740\u3001\u90a3\u4ef6\u4e8b\u8fd8\u6ca1\u7ed3\u675f\u65f6\u5e95\u90e8\u7684\u5c0f\u5361\u7247([PageCard])\u3002\u5e73\u65f6\u7684\u8f93\u5165\u6761\u4e0d\u5728\u8fd9\u91cc(\u5728\u7f51\u9875\u4e0b\u9762)\u3002
 */
@Composable
fun BoxScope.PageAskOverlay(chat: PageChat, site: String, pageTitle: String) {
    val state = chat.state
    if (PageAskModel.glow(state)) PageGlow()
    if (PageAskModel.pausedForUser(state)) {
        PausedBanner({ chat.card?.run?.key?.let(chat.actions::resume) }, Modifier.align(Alignment.TopCenter).padding(10.dp))
    }
    when (chat.mode) {
        PageAskMode.Panel -> PagePanel(chat, site, pageTitle, Modifier.align(Alignment.BottomCenter).fillMaxHeight(PANEL_SHARE).imePadding())
        PageAskMode.Card -> PageCard(chat, Modifier.align(Alignment.BottomCenter).padding(10.dp))
        PageAskMode.Bar -> Unit
    }
}

/** \u5bf9\u8bdd\u9762\u677f\u5360\u7f51\u9875\u533a\u57df\u7684\u9ad8\u5ea6\u6bd4\u4f8b:\u4e0a\u9762\u9732\u51fa\u6765\u7684\u7f51\u9875\u5c31\u662f Orbit \u5728\u64cd\u4f5c\u7684\u90a3\u4e00\u9875\u3002 */
private const val PANEL_SHARE = 0.58f

/** \u9875\u9762\u56db\u5468\u7684\u4e00\u5708\u6de1\u7d2b\u5149\u8fb9:Orbit \u6b63\u5728\u8fd9\u4e00\u9875\u4e0a\u5e72\u6d3b\u3002\u4e0d\u6321\u89e6\u6478\u3002 */
@Composable
fun PageGlow(modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxSize().testTag("page-glow").drawBehind {
            val w = 2.dp.toPx()
            for (i in 0 until GLOW_LAYERS) {
                val inset = w / 2 + i * w * 2
                drawRoundRect(
                    GlowColor.copy(alpha = 0.7f / (i + 1)), topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2),
                    cornerRadius = CornerRadius(6.dp.toPx()), style = Stroke(w),
                )
            }
        },
    )
}

private const val GLOW_LAYERS = 4
/** Orbit \u5728\u9875\u9762\u4e0a\u5e72\u6d3b\u65f6\u5149\u8fb9\u7684\u989c\u8272(\u6de1\u7d2b,\u548c\u9875\u9762\u672c\u8eab\u7684\u989c\u8272\u5206\u5f97\u5f00)\u3002 */
private val GlowColor = Color(0xFF7B5CFF)

/**
 * \u5e73\u65f6\u6d4f\u89c8\u5668\u9875\u5e95\u90e8\u90a3\u4e00\u6761:\u300c✦ \u95ee\u95ee Orbit…\u300d\u8f93\u5165\u6846;\u8fd9\u4e00\u9875\u6709\u63a5\u7740\u7684\u5bf9\u8bdd\u65f6\u4e0a\u9762\u4e00\u884c\u300c\u63a5\u7740\u300c…\u300d · \u65b0\u5bf9\u8bdd\u300d;
 * \u9009\u4e2d\u6587\u5b57\u95ee\u7684\u65f6\u5019\u4e0a\u9762\u4e00\u6761\u300c\u9009\u4e2d\u7684\u6587\u5b57\u300d\u548c ×\u3002
 */
@Composable
fun PageAskBar(chat: PageChat, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    Column(modifier.fillMaxWidth().background(c.bg).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 6.dp).testTag("page-ask-bar")) {
        val continuing = chat.conversationId
        if (continuing != null && !chat.started) {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (chat.fresh) CardCopyText.NEW_CHAT else PageAskCopy.continuing(ChatCopy.plainTitle(AttachedPage.words(chat.title.orEmpty())).take(TITLE_MAX)),
                    Modifier.weight(1f, fill = false), style = OrbitType.Hint, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(" · ", style = OrbitType.Hint, color = c.ink3)
                Text(
                    if (chat.fresh) CardCopyText.CONTINUE_LAST else CardCopyText.NEW_CHAT,
                    Modifier.clip(OrbitShapes.Pill).clickable(role = Role.Button) { chat.fresh = !chat.fresh }.padding(horizontal = 4.dp, vertical = 2.dp)
                        .testTag("page-ask-fresh"),
                    style = OrbitType.Hint, color = c.accent,
                )
            }
        }
        chat.selection?.let { SelectionChip(it) { chat.selection = null } }
        AskField(chat, PageAskCopy.HINT, stop = null)
    }
}

private const val TITLE_MAX = 16

/** \u5361\u7247\u91cc\u300c\u65b0\u5bf9\u8bdd\u300d\u300c\u63a5\u7740\u4e0a\u6b21\u804a\u300d\u7684\u8bf4\u6cd5(\u548c\u60ac\u6d6e\u80f6\u56ca\u540c\u4e00\u5957\u5b57)\u3002 */
private object CardCopyText {
    val NEW_CHAT: String get() = tr(R.string.chat_new)
    val CONTINUE_LAST: String get() = tr(R.string.card_continue_last)
}

/** \u8f93\u5165\u6846\u4e0a\u9762\u5e26\u7740\u7684\u9009\u4e2d\u6587\u5b57:\u6de1\u8272\u4e00\u6761,\u53f3\u8fb9 × \u4e0d\u5e26\u5b83\u3002 */
@Composable
private fun SelectionChip(text: String, onRemove: () -> Unit) {
    val c = OrbitTheme.colors
    Row(
        Modifier.padding(bottom = 6.dp).fillMaxWidth().clip(OrbitShapes.Chip).background(c.ink.copy(alpha = 0.05f))
            .padding(start = 10.dp, top = 6.dp, bottom = 6.dp, end = 4.dp).testTag("page-ask-selection"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(PageAskCopy.SELECTION, style = OrbitType.Hint, color = c.ink3)
            Text(text, style = OrbitType.Caption, color = c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Box(
            Modifier.size(28.dp).clip(OrbitShapes.Pill).clickable(role = Role.Button, onClick = onRemove)
                .semantics { contentDescription = PageAskCopy.DROP_SELECTION },
            contentAlignment = Alignment.Center,
        ) { Icon(OrbitIcons.Close, null, Modifier.size(15.dp), tint = c.ink3) }
    }
}

/** \u8f93\u5165\u6846:\u5de6\u8fb9 ✦,\u5199\u4e86\u5b57(\u6216\u5e26\u7740\u9009\u4e2d\u7684\u5b57)\u53f3\u8fb9\u662f\u53d1\u9001;\u6709 [stop] \u65f6\u53f3\u8fb9\u4e00\u76f4\u6709\u505c\u6b62\u952e\u3002 */
@Composable
private fun AskField(chat: PageChat, hint: String, stop: (() -> Unit)?) {
    val c = OrbitTheme.colors
    val shape = OrbitShapes.Card
    val focus = remember { FocusRequester() }
    LaunchedEffect(chat.focusAsk) { if (chat.focusAsk > 0) runCatching { focus.requestFocus() } }
    val canSend = chat.draft.isNotBlank() || chat.selection != null
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(shape).background(c.fill).padding(start = 12.dp, end = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(OrbitIcons.Spark, null, Modifier.size(17.dp), tint = GlowColor)
        Box(Modifier.weight(1f).padding(vertical = 11.dp)) {
            if (chat.draft.isEmpty()) Text(hint, style = OrbitType.Body, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicTextField(
                chat.draft, { chat.draft = it },
                Modifier.fillMaxWidth().focusRequester(focus).testTag("page-ask-field").semantics { contentDescription = hint },
                textStyle = OrbitType.Body.copy(color = c.ink, textDirection = androidx.compose.ui.text.style.TextDirection.Content), maxLines = 4, cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (canSend) chat.send() }),
            )
        }
        stop?.let { StopKey(it) }
        if (stop == null || canSend) {
            Box(
                Modifier.testTag("page-ask-send").size(32.dp).clip(OrbitShapes.Pill).background(if (canSend) c.ink else c.ink3.copy(alpha = 0.3f))
                    .clickable(enabled = canSend, role = Role.Button, onClick = chat::send)
                    .semantics { contentDescription = tr(R.string.chat_send) },
                contentAlignment = Alignment.Center,
            ) { Icon(OrbitIcons.Up, null, Modifier.size(16.dp), tint = c.bg) }
        }
    }
}

private val PanelShape = OrbitShapes.SheetTop
private val CardShape = OrbitShapes.Card

/**
 * \u534a\u5c4f\u5bf9\u8bdd\u9762\u677f:\u76d6\u5728\u7f51\u9875\u4e0b\u534a\u622a,\u4e0a\u9762\u9732\u51fa\u6765\u7684\u7f51\u9875\u5c31\u662f Orbit \u6b63\u5728\u64cd\u4f5c\u7684\u90a3\u4e00\u9875\u3002\u9876\u4e0a\u662f\u7f51\u7ad9\u540d\u3001\u300c\u4ece\u8fd9\u4e00\u9875\u5f00\u59cb · \u9875\u9762\u6807\u9898\u300d\u3001
 * \u300c\u5728\u804a\u5929\u4e2d\u6253\u5f00\u300d\u548c\u6536\u8d77;\u4e2d\u95f4\u662f\u8fd9\u4e2a\u5bf9\u8bdd\u7684\u6765\u56de(\u548c\u60ac\u6d6e\u80f6\u56ca\u7684\u5bf9\u8bdd\u5361\u7247\u540c\u4e00\u5957\u6392\u6cd5);\u5e72\u6d3b\u4e2d\u4e0b\u9762\u662f\u6b65\u9aa4,\u6807\u51fa\u90a3\u4e00\u6b65\u5728\u7f51\u9875\u8fd8\u662f App \u4e0a;
 * \u8981\u4f60\u70b9\u7684\u6309\u94ae(\u56de\u7b54\u7684\u9009\u9879\u3001\u540c\u610f\u3001\u63a5\u624b\u3001\u7ee7\u7eed)\u56fa\u5b9a\u5728\u4e0b\u9762;\u6700\u4e0b\u9762\u662f\u8f93\u5165\u6846:\u5728\u8dd1\u65f6\u8bf4\u7684\u8bdd\u662f\u63d2\u8bdd(\u53f3\u8fb9\u505c\u6b62\u952e),Orbit \u95ee\u4f60\u65f6\u662f\u56de\u7b54,
 * \u7ed3\u675f\u540e\u662f\u5728\u8fd9\u4e00\u9875\u4e0a\u63a5\u7740\u95ee\u3002\u9875\u9762\u5728\u4f60\u624b\u4e0a(\u63a5\u624b\u4e2d)\u65f6\u662f\u300c\u5904\u7406\u597d\u4e86\u300d\u3002
 */
@Composable
fun PagePanel(chat: PageChat, site: String, pageTitle: String, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    val card = chat.card
    val content = card?.let(CapsuleCards::content)
    val live = card?.run?.state?.isActive() == true
    Column(
        modifier.fillMaxWidth().clip(PanelShape).background(c.bg).border(0.5.dp, c.hair, PanelShape)
            .padding(horizontal = 14.dp).testTag("page-panel"),
    ) {
        Box(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = tr(R.string.collapse)) { chat.open = false }.padding(vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.width(36.dp).height(4.dp).clip(OrbitShapes.Pill).background(c.hair)) }
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(site, style = OrbitType.Label.copy(fontWeight = FontWeight.SemiBold), color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(PageAskCopy.FROM_PAGE, pageTitle).filter(String::isNotBlank).joinToString(" · "),
                    style = OrbitType.Hint, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            chat.conversationId?.let { id ->
                Row(
                    Modifier.clip(OrbitShapes.Pill).clickable(role = Role.Button) { chat.actions.openOrbit(id) }.padding(horizontal = 6.dp, vertical = 6.dp)
                        .testTag("page-panel-open-chat"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(PageAskCopy.OPEN_CHAT, style = OrbitType.Hint, color = c.accent)
                    Icon(OrbitIcons.External, null, Modifier.size(13.dp), tint = c.accent)
                }
            }
            Box(
                Modifier.size(30.dp).clip(OrbitShapes.Pill).clickable(role = Role.Button, onClick = chat.actions::collapse)
                    .semantics { contentDescription = tr(R.string.collapse) }.testTag("page-panel-collapse"),
                contentAlignment = Alignment.Center,
            ) { Icon(OrbitIcons.Close, null, Modifier.size(17.dp), tint = c.ink3) }
        }
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.hair))
        // \u6b65\u9aa4\u7d27\u63a5\u5728\u5bf9\u8bdd\u6765\u56de\u7684\u6700\u540e\u4e00\u6761(\u300c\u7f51\u7ad9 · \u5728\u5e72\u6d3b\u300d\u90a3\u4e00\u884c)\u4e0b\u9762,\u548c\u5bf9\u8bdd\u9875\u4e00\u6837\u8ddf\u7740\u5f80\u4e0b\u957f,\u4e0d\u538b\u5230\u9762\u677f\u5e95\u90e8
        val steps: (@Composable () -> Unit)? = if (content is CardContent.Working && content.steps.isNotEmpty()) {
            { Box(Modifier.padding(bottom = 6.dp)) { Steps(content.steps, StepsMax, chat.stepTags) } }
        } else null
        Box(Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp)) {
            chat.thread?.let { t -> androidx.compose.runtime.key(chat.conversationId) { ThreadList(t, chat.conversationId, chat.actions, footer = steps) } }
        }
        if (card != null && card.run.stage == Takeover.Stage.HandedOver) {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(PageAskCopy.HANDLING, style = OrbitType.Caption, color = c.ink2)
                OrbitButton(tr(R.string.action_hand_back), chat::handBack, Modifier.fillMaxWidth().testTag("page-panel-hand-back"), kind = ButtonKind.Primary, size = ButtonSize.Medium)
            }
        } else if (card != null && content != null && live) {
            Box(Modifier.padding(top = 4.dp)) { Pinned(content, card.run.key, chat.actions) }
        }
        val hint = when (content) {
            is CardContent.Takeover, is CardContent.Confirm -> null
            is CardContent.Question -> CapsuleCards.HINT_ANSWER
            is CardContent.Working, is CardContent.Held -> CapsuleCards.HINT_STEER
            else -> CapsuleCards.HINT_CONTINUE
        }
        val stoppable = live && (content is CardContent.Working || content is CardContent.Question || content is CardContent.Held)
        if (hint != null) Column(Modifier.padding(top = 8.dp, bottom = 10.dp)) {
            chat.selection?.let { SelectionChip(it) { chat.selection = null } }
            AskField(chat, hint, stop = if (stoppable) ({ card?.run?.key?.let(chat.actions::stop) }) else null)
        } else Box(Modifier.height(10.dp))
    }
}

private val StepsMax = 132.dp

/**
 * \u9762\u677f\u6536\u8d77\u65f6\u5e95\u90e8\u7684\u5c0f\u5361\u7247:\u90a3\u4ef6\u4e8b\u6b64\u523b\u5728\u505a\u4ec0\u4e48,\u70b9\u4e00\u4e0b\u5c55\u5f00\u3002\u4f60\u5728\u9875\u9762\u4e0a\u52a8\u624b\u800c\u6682\u505c\u65f6\u5199\u300c\u5df2\u6682\u505c\u300d\u548c\u300c\u7ee7\u7eed\u300d\u3002
 */
@Composable
fun PageCard(chat: PageChat, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    val card = chat.card ?: return
    val paused = PageAskModel.pausedForUser(card.run.state)
    val warn = paused || card.kind.needsYou
    Row(
        modifier.fillMaxWidth().floatShadow(c, CardShape).clip(CardShape).background(c.bg).border(0.5.dp, c.hair, CardShape)
            .clickable(role = Role.Button, onClickLabel = PageAskCopy.EXPAND) { chat.open = true }
            .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp).testTag("page-card"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(8.dp).clip(OrbitShapes.Pill).background(if (warn) c.warnSolid else GlowColor))
        Column(Modifier.weight(1f)) {
            Text(
                if (paused) PageAskCopy.PAUSED_CARD else card.line.ifBlank { CapsuleCards.status(card.kind) },
                style = OrbitType.Label, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (paused) Text(PageAskCopy.PAUSED_HINT, style = OrbitType.Hint, color = c.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (paused) OrbitButton(tr(R.string.chat_continue), { chat.actions.resume(card.run.key) }, Modifier.testTag("page-card-resume"), kind = ButtonKind.Primary, size = ButtonSize.Small)
        Icon(OrbitIcons.Up, PageAskCopy.EXPAND, Modifier.size(18.dp), tint = c.ink3)
    }
}

/** \u4f60\u5728\u9875\u9762\u4e0a\u52a8\u624b\u3001Orbit \u505c\u4e0b\u65f6\u9876\u4e0a\u90a3\u4e00\u6761:\u300c\u4f60\u5728\u64cd\u4f5c\uff0cOrbit \u5df2\u6682\u505c · \u7ee7\u7eed\u300d\u3002 */
@Composable
fun PausedBanner(onResume: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(OrbitShapes.Chip).background(Color(0xFF1D1F24))
            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp).testTag("page-paused-banner"),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(OrbitIcons.Hand, null, Modifier.size(16.dp), tint = Color.White)
        Text(PageAskCopy.PAUSED, Modifier.weight(1f), style = OrbitType.Caption, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            tr(R.string.chat_continue),
            Modifier.clip(OrbitShapes.Tile).background(Color.White).clickable(role = Role.Button, onClick = onResume)
                .padding(horizontal = 12.dp, vertical = 5.dp).testTag("page-paused-resume"),
            style = OrbitType.Label.copy(fontWeight = FontWeight.SemiBold), color = Color(0xFF111111),
        )
    }
}

/** \u5bf9\u8bdd\u9875\u4e0a\u90a3\u53e5\u8bdd\u662f\u5728\u6d4f\u89c8\u5668\u9875\u4e0a\u5bf9\u7740\u4e00\u9875\u95ee\u7684:\u6c14\u6ce1\u4e0a\u9762\u4e00\u5c0f\u5757\u300c\u7f51\u9875 · \u7f51\u7ad9\u300d,\u5e26\u7740\u9009\u4e2d\u7684\u5b57\u65f6\u4e0b\u9762\u662f\u90a3\u6bb5\u5b57\u3002 */
@Composable
internal fun SentPage(page: AttachedPage.Page, maxWidth: androidx.compose.ui.unit.Dp) {
    val c = OrbitTheme.colors
    val host = com.orbit.assistant.core.cap.web.WebUrlPolicy.host(page.url) ?: page.url
    Column(
        Modifier.padding(bottom = 4.dp).widthIn(max = maxWidth).background(c.ink.copy(alpha = 0.05f), OrbitShapes.Chip)
            .padding(horizontal = 10.dp, vertical = 6.dp).testTag("sent-page"),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(OrbitIcons.Globe, null, Modifier.size(13.dp), tint = c.ink3)
            Text("${PageAskCopy.WEB} · $host", style = OrbitType.Hint, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        page.selection?.let { Text(it, style = OrbitType.Caption, color = c.ink2, maxLines = 3, overflow = TextOverflow.Ellipsis) }
    }
}
