package com.orbit.assistant.cap.phone.setup

import android.content.Context
import com.orbit.assistant.core.device.shell.HelperHandoff
import com.orbit.assistant.core.device.shell.RootGrant
import com.orbit.assistant.core.device.shell.RootStart
import com.orbit.assistant.core.device.shell.SuAnswer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

/**
 * \u624b\u673a\u5df2\u6709 root \u80fd\u529b\u65f6\u7684\u4e24\u9879\u6388\u6743\u3002\u68c0\u6d4b su \u53ea\u770b\u6587\u4ef6\u80fd\u529b,\u4e0d\u6267\u884c su,\u4e5f\u4e0d\u8bc6\u522b root \u5b9e\u73b0\u3002
 * \u624b\u673a\u52a9\u624b\u5728\u7528\u6237\u9996\u6b21\u660e\u786e\u6388\u6743\u540e\u81ea\u52a8\u4f18\u5148\u7ecf su \u4ee5 shell \u8eab\u4efd\u542f\u52a8,\u6ca1\u6709\u53ef\u89c1\u5f00\u5173;
 * root \u547d\u4ee4\u662f\u53e6\u4e00\u9879\u72ec\u7acb\u5f00\u5173,\u9ed8\u8ba4\u5173\u95ed\u3002\u62d2\u7edd\u6216\u4e0d\u56de\u5e94\u540e\u53ea\u7531\u7528\u6237\u7684\u660e\u786e\u52a8\u4f5c\u91cd\u65b0\u8bf7\u6c42\u3002
 */
class RootControl(context: Context, private val scope: CoroutineScope, private val changed: () -> Unit) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** [startRequested] \u53ea\u8bb0\u5f55\u7528\u6237\u662f\u5426\u70b9\u8fc7\u52a9\u624b\u6388\u6743;\u771f\u6b63\u81ea\u52a8\u542f\u52a8\u8fd8\u8981\u6c42 [startGrant] \u4e3a [RootGrant.Granted]\u3002 */
    data class State(
        val suPresent: Boolean = false,
        val startRequested: Boolean = false,
        val startGrant: RootGrant = RootGrant.Unknown,
        val commands: Boolean = false,
        val commandsGrant: RootGrant = RootGrant.Unknown,
    )

    private val _state = MutableStateFlow(
        State(
            suPresent = false,
            startRequested = prefs.getBoolean(KEY_START, false),
            startGrant = RootGrant.of(answer(KEY_START_ANSWER)),
            commands = prefs.getBoolean(KEY_COMMANDS, false),
            commandsGrant = RootGrant.of(answer(KEY_COMMANDS_ANSWER)),
        ),
    )
    val state: StateFlow<State> = _state.asStateFlow()

    /** su \u5728\u4e0d\u5728:\u7b2c\u4e00\u6b21\u7528\u65f6\u5f53\u573a\u770b\u4e00\u773c(\u53ea\u662f\u51e0\u4e2a\u6587\u4ef6\u5728\u4e0d\u5728),\u4e4b\u540e\u7531 [refresh] \u66f4\u65b0\u3002 */
    @Volatile private var suFound: Boolean? = null
    /** \u6bcf\u6b21\u65b0\u7684\u6388\u6743\u52a8\u4f5c\u4f5c\u5e9f\u65e7\u8bf7\u6c42;\u89e3\u9664\u914d\u5bf9\u540e,\u8fdf\u5230\u7684 su \u7b54\u590d\u4e5f\u4e0d\u80fd\u628a\u81ea\u52a8\u542f\u52a8\u91cd\u65b0\u6253\u5f00\u3002 */
    private val startRequest = AtomicInteger(0)
    private val commandsRequest = AtomicInteger(0)

    private fun suPresent(): Boolean = suFound ?: (RootShell.su() != null).also { found ->
        suFound = found
        _state.update { it.copy(suPresent = found) }
    }

    /** \u91cd\u65b0\u627e\u4e00\u6b21 su(App \u542f\u52a8\u3001\u6253\u5f00\u8bbe\u7f6e\u9875\u65f6)\u3002\u8fd9\u91cc\u53ea\u68c0\u6d4b\u6587\u4ef6,\u7edd\u4e0d\u4f1a\u8bf7\u6c42 root \u6388\u6743\u3002 */
    fun refresh() {
        scope.launch(Dispatchers.IO) {
            val before = suFound
            val found = RootShell.su() != null
            suFound = found
            _state.update { it.copy(suPresent = found) }
            if (before != null && before != found && _state.value.startRequested) changed()
        }
    }

    /** \u770b\u95e8\u72d7\u770b\u7684:\u53ea\u6709\u7528\u6237\u8bf7\u6c42\u8fc7\u5e76\u4e14 su \u5df2\u786e\u8ba4\u8fc7 shell \u8eab\u4efd,Root \u542f\u52a8\u624d\u662f Ready\u3002 */
    fun rootStart(): RootStart = RootStart.of(_state.value.startRequested, suPresent(), answer(KEY_START_ANSWER))

    /** \u770b\u95e8\u72d7\u8d77\u52a9\u624b\u65f6 su \u7684\u7b54\u590d;null \u662f\u7528\u6237\u660e\u786e\u91cd\u8bd5\u540e\u5fd8\u6389\u4e0a\u4e00\u6b21\u7b54\u590d\u3002 */
    fun setStartAnswer(a: SuAnswer?) {
        if (a == null) prefs.edit().remove(KEY_START_ANSWER).apply()
        else prefs.edit().putString(KEY_START_ANSWER, a.name).apply()
        _state.update { it.copy(startGrant = RootGrant.of(a)) }
    }

    /** \u7ecf su \u8d77\u52a9\u624b\u6216\u6267\u884c\u547d\u4ee4\u65f6\u53d1\u73b0 su \u6ca1\u4e86\u3002 */
    fun suGone() {
        if (suFound == false) return
        suFound = false
        _state.update { it.copy(suPresent = false) }
    }

    /**
     * \u7528\u6237\u70b9\u300c\u81ea\u52a8\u542f\u52a8\u624b\u673a\u52a9\u624b\u300d\u6216\u5931\u8d25\u540e\u7684\u91cd\u8bd5:\u8fd9\u662f\u9996\u6b21\u548c\u518d\u6b21\u8bf7\u6c42 su \u7684\u552f\u4e00\u5165\u53e3\u3002
     * \u5df2\u6388\u6743\u6216\u6b63\u5728\u8be2\u95ee\u65f6\u91cd\u590d\u70b9\u51fb\u4e0d\u505a\u4e8b;\u62d2\u7edd\u3001\u4e0d\u56de\u8bdd\u3001\u8eab\u4efd\u4e0d\u5bf9\u90fd\u7559\u5728\u8bbe\u7f6e\u91cc\u8bf4\u660e\u3002
     */
    fun requestStart() {
        val current = _state.value
        if (current.startGrant == RootGrant.Granted || current.startGrant == RootGrant.Pending) return
        val request = startRequest.incrementAndGet()
        prefs.edit().putBoolean(KEY_START, true).remove(KEY_START_ANSWER).apply()
        _state.update { it.copy(startRequested = true, startGrant = RootGrant.Pending) }
        scope.launch {
            val a = withContext(Dispatchers.IO) { RootShell.ask(HelperHandoff.SHELL_UID, ASK_TIMEOUT_MS) }
            if (request != startRequest.get()) return@launch
            if (a == null) {
                // su \u5728\u6388\u6743\u671f\u95f4\u6d88\u5931:\u4e0d\u80fd\u4e00\u76f4\u505c\u5728 Pending,\u5426\u5219 su \u6062\u590d\u540e\u4e5f\u65e0\u6cd5\u518d\u6b21\u70b9\u6388\u6743
                setStartAnswer(null)
                suGone()
            } else setStartAnswer(a)
            changed()
        }
    }

    /** \u89e3\u9664\u914d\u5bf9\u4f1a\u505c\u6b62\u624b\u673a\u64cd\u4f5c:\u6e05\u6389\u81ea\u52a8\u542f\u52a8\u8bf7\u6c42,\u907f\u514d\u770b\u95e8\u72d7\u518d\u628a\u52a9\u624b\u8d77\u56de\u6765\u3002 */
    fun turnOffStart() {
        startRequest.incrementAndGet()
        prefs.edit().putBoolean(KEY_START, false).remove(KEY_START_ANSWER).apply()
        _state.update { it.copy(startRequested = false, startGrant = RootGrant.Unknown) }
    }

    /** Agent \u80fd\u7528 root \u5de5\u5177:\u7528\u6237\u6253\u5f00\u4e86\u3001su \u7b54\u5e94\u8fc7\u3001su \u8fd8\u5728\u3002 */
    fun commandsAllowed(): Boolean = _state.value.commands && answer(KEY_COMMANDS_ANSWER) == SuAnswer.Granted && suPresent()

    /** \u6253\u5f00\u6216\u5173\u6389\u300c\u5141\u8bb8 Orbit \u6267\u884c root \u547d\u4ee4\u300d\u3002\u6253\u5f00\u65f6\u4ee5 root \u95ee su \u4e00\u6b21,\u7b54\u5e94\u4e86\u624d\u6253\u5f00\u3002 */
    fun setCommands(on: Boolean) {
        if (!on) {
            commandsRequest.incrementAndGet()
            prefs.edit().putBoolean(KEY_COMMANDS, false).apply()
            _state.update { it.copy(commands = false, commandsGrant = RootGrant.Unknown) }
            return
        }
        if (_state.value.commandsGrant == RootGrant.Pending) return
        val request = commandsRequest.incrementAndGet()
        _state.update { it.copy(commandsGrant = RootGrant.Pending) }
        scope.launch {
            val a = withContext(Dispatchers.IO) { RootShell.ask(0, ASK_TIMEOUT_MS) }
            if (request != commandsRequest.get()) return@launch
            if (a == null) suGone()
            val ok = a == SuAnswer.Granted
            prefs.edit().putBoolean(KEY_COMMANDS, ok).putString(KEY_COMMANDS_ANSWER, a?.name).apply()
            _state.update { it.copy(commands = ok, commandsGrant = RootGrant.of(a)) }
        }
    }

    /** \u6267\u884c root \u547d\u4ee4\u65f6 su \u62d2\u7edd\u4e86:\u5173\u6389\u8fd9\u4e00\u9879\u5e76\u8bb0\u4e0b(\u4e0b\u6b21\u6253\u5f00\u65f6\u518d\u95ee)\u3002 */
    fun commandsDenied(a: SuAnswer) {
        commandsRequest.incrementAndGet()
        prefs.edit().putBoolean(KEY_COMMANDS, false).putString(KEY_COMMANDS_ANSWER, a.name).apply()
        _state.update { it.copy(commands = false, commandsGrant = RootGrant.of(a)) }
    }

    private fun answer(key: String): SuAnswer? = prefs.getString(key, null)?.let { n -> SuAnswer.entries.firstOrNull { it.name == n } }

    private companion object {
        const val PREFS = "root"
        const val KEY_START = "start"
        const val KEY_START_ANSWER = "startAnswer"
        const val KEY_COMMANDS = "commands"
        const val KEY_COMMANDS_ANSWER = "commandsAnswer"
        /** \u7528\u6237\u660e\u786e\u8bf7\u6c42\u6388\u6743\u65f6\u7b49\u5f85\u7cfb\u7edf\u6388\u6743\u6846,\u7ed9\u770b\u6e05\u5e76\u70b9\u4e00\u4e0b\u7684\u65f6\u95f4\u3002 */
        const val ASK_TIMEOUT_MS = 60_000L
    }
}
