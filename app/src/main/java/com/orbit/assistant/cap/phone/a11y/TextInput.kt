package com.orbit.assistant.cap.phone.a11y

import android.content.res.Resources
import android.graphics.Rect
import android.os.SystemClock
import android.view.KeyEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.orbit.assistant.core.cap.phone.GesturePacing
import com.orbit.assistant.core.screen.uistate.ActionResult
import com.orbit.assistant.core.screen.uistate.Verification
import com.orbit.assistant.core.screen.uistate.TextField
import com.orbit.assistant.core.screen.uistate.typeAndVerify
import com.orbit.assistant.core.screen.uistate.UnseenField
import com.orbit.assistant.core.screen.uistate.normalize
import com.orbit.assistant.cap.phone.shell.AsciiTextKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.min

/**
 * \u6253\u5b57 / \u7c98\u8d34 / \u6e05\u7a7a\u7684\u6574\u5757\u5904\u7406:\u5bf9\u7740\u8f93\u5165\u6846\u5199\u5165\u3001\u6216\u7ecf\u526a\u8d34\u677f/\u8f93\u5165\u6cd5\u964d\u7ea7\u7ed9\u81ea\u7ed8\u7f16\u8f91\u5668\u3002
 * \u5171\u4eab [AndroidScreen] \u7684\u5b57\u6bb5\u4e0e\u65b9\u6cd5\u7ecf [screen] \u540e\u5411\u5f15\u7528\u8bbf\u95ee\u3002
 */
internal class TextInput(private val screen: AndroidScreen) {

    internal suspend fun typeText(ref: String?, snapshotId: String?, text: String): ActionResult = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) return@withContext AndroidScreen.NO_APP_OPEN
        val found = when (val f = screen.findField(ref, snapshotId)) {
            is AndroidScreen.Field.Found -> f
            is AndroidScreen.Field.Missing -> return@withContext when {
                f.reason == "not_editable" -> {
                    if (ref != null && snapshotId != null) {
                        contextPasteAnchor(ref, snapshotId)?.let { anchor ->
                            pasteFromContextMenu(anchor, text)?.let { return@withContext it }
                        }
                    }
                    ActionResult.Failed(f.reason, "The referenced control did not expose an editor or a verified Paste menu.")
                }
                f.reason != AndroidScreen.NO_FOCUS -> ActionResult.Failed(f.reason)
                // \u5c4f\u4e0a\u4ec0\u4e48\u90fd\u6ca1\u62ff\u7740\u8f93\u5165\u7126\u70b9\u3001\u4e5f\u6ca1\u5f39\u8f93\u5165\u6cd5:\u6ca1\u6709\u6846\u63a5\u5f97\u4f4f\u7c98\u8d34,\u4e0d\u53bb\u7c98(\u7c98\u4e86\u754c\u9762\u522b\u5904\u4e00\u52a8\u5c31\u4f1a\u88ab\u5f53\u6210\u300c\u53ef\u80fd\u6253\u8fdb\u53bb\u4e86\u300d)
                !screen.somethingHoldsInputFocus() -> ActionResult.Failed(AndroidScreen.NO_FOCUS)
                else -> typeUnseen(text)
            }
        }
        typeField(found, text)
    }
    internal suspend fun typeField(found: AndroidScreen.Field.Found, text: String): ActionResult {
        var field = found.node
        var original = AndroidScreen.FieldShape.of(field)
        var focusUncertain = false
        var replaced = false
        if (!field.isFocused) {
            field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            field.refresh()
            // ACTION_FOCUS \u7684\u8fd4\u56de\u503c\u548c\u7126\u70b9\u6807\u5fd7\u90fd\u53ef\u80fd\u4e0d\u53ef\u9760:\u6ca1\u786e\u8ba4\u62ff\u5230\u7126\u70b9\u65f6,\u518d\u6309\u666e\u901a\u8f93\u5165\u6846\u70b9\u4e00\u4e0b\u3002
            if (!field.isFocused) {
                val focusedBefore = screen.focusedEditable()
                screen.withEventClock { clock ->
                    clock.mark()
                    screen.click(field).also { if (it) clock.awaitQuiet(AndroidScreen.QUIET_MS, AndroidScreen.FOCUS_WAIT_MS) }
                }
                val now = screen.focusedEditable()
                when {
                    now == null -> Unit
                    screen.sameField(original, now) -> field = now
                    // \u70b9\u4e86\u4ee5\u540e\u539f\u6846\u4e0d\u5728\u4e86,\u540c\u4e00 App \u91cc\u65b0\u5192\u51fa\u4e00\u4e2a\u62ff\u7740\u7126\u70b9\u7684\u6846(\u641c\u7d22\u680f\u70b9\u4e00\u4e0b\u8df3\u5230\u72ec\u7acb\u641c\u7d22\u9875\u5c31\u662f\u8fd9\u6837):
                    // \u548c\u70b9\u8f93\u5165\u5165\u53e3\u4e00\u6837\u6539\u5199\u8fd9\u4e2a\u65b0\u6846;\u539f\u6846\u8fd8\u5728\u5c4f\u4e0a\u65f6\u4e0d\u6362,\u514d\u5f97\u5199\u8fdb\u522b\u7684\u6846
                    now != focusedBefore && now.packageName == field.packageName &&
                        !(field.refresh() && screen.visibleInputTarget(field)) -> {
                        field = now
                        original = AndroidScreen.FieldShape.of(now)
                        replaced = true
                    }
                }
            }
            // SET_TEXT \u4e0d\u8981\u6c42\u7126\u70b9,\u4ecd\u53ef\u4ee5\u5c1d\u8bd5;\u6700\u540e\u4ee5\u8bfb\u56de\u6838\u5bf9\u4e3a\u51c6,\u4f46\u628a\u7126\u70b9\u672a\u786e\u8ba4\u5982\u5b9e\u5e26\u7ed9\u8c03\u7528\u65b9\u3002
            focusUncertain = !field.isFocused
        }
        val web = screen.inWebView(field)
        // \u7f51\u9875\u7f16\u8f91\u533a\u8981\u7c98\u8d34\u624d\u6536\u5f97\u5230\u8f93\u5165;\u5bc6\u7801\u6846\u4e0d\u7ecf\u526a\u8d34\u677f
        var pasteUnavailable = web && field.isPassword
        var inputUncertain = false
        val placeholder = ScreenReader.placeholderOf(field)
        fun writeByInput(value: String): Boolean = when (val r = screen.inputText(field, value)) {
            null -> { pasteUnavailable = true; screen.setText(field, value) }
            AsciiTextKeys.NOT_SENT -> false
            AsciiTextKeys.DISPATCHED -> true
            else -> {
                // \u52a8\u4f5c\u7ed3\u679c\u4e0d\u786e\u5b9a\u65f6\u4e5f\u53ef\u80fd\u5df2\u7ecf\u5199\u5165:\u8ba9\u8bfb\u56de\u6838\u5bf9\u505c\u5728 UNKNOWN,\u4e0d\u80fd\u518d\u6362\u4e00\u79cd\u65b9\u5f0f\u91cd\u5199\u3002
                inputUncertain = true
                true
            }
        }
        val io = object : TextField {
            override fun read(): String? {
                if (inputUncertain) return null
                if (field.refresh() && screen.visibleInputTarget(field)) return ScreenReader.fieldText(field, placeholder, text)
                // \u6709\u7684 App \u5185\u5bb9\u4e00\u53d8\u5c31\u6362\u6389\u8f93\u5165\u63a7\u4ef6:\u5f53\u524d\u62ff\u7740\u8f93\u5165\u7126\u70b9\u7684\u90a3\u4e2a\u548c\u539f\u6765\u7684\u7c7b\u578b\u3001\u8d44\u6e90 ID\u3001\u4f4d\u7f6e\u90fd\u5bf9\u5f97\u4e0a\u624d\u6539\u8bfb\u5b83,
                // \u5426\u5219\u7b97\u8bfb\u4e0d\u56de,\u4e5f\u4e0d\u5f80\u522b\u7684\u6846\u91cc\u5199
                val now = screen.focusedEditable()?.takeIf { screen.sameField(original, it) } ?: return null
                field = now
                return ScreenReader.fieldText(now, placeholder, text)
            }
            override fun write(text: String): Boolean {
                if (!web || pasteUnavailable) return screen.setText(field, text)
                return writeByInput(text)
            }
            override fun retry(text: String): Boolean {
                if (web || pasteUnavailable) return write(text)
                // \u539f\u751f\u6846\u7b2c\u4e00\u6b21 SET_TEXT \u6ca1\u843d\u5730\u65f6,\u7b2c\u4e8c\u6b21\u6539\u8d70\u9009\u62e9\u52a0\u7c98\u8d34,\u8ba9\u7f16\u8f91\u5668\u6536\u5230\u771f\u5b9e\u8f93\u5165\u3002
                return writeByInput(text)
            }
        }
        val textsBefore = screen.read().texts.toSet()
        // \u50cf\u4eba\u4e00\u6837\u4e00\u6bb5\u4e00\u6bb5\u6253\u51fa\u6765(\u89c1 TypingPacing);\u5bc6\u7801\u6846\u3001\u8981\u7c98\u8d34\u624d\u6536\u5f97\u5230\u7684\u7f51\u9875\u6846\u7167\u65e7\u4e00\u6b21\u5199\u5165\u3002
        // \u5199\u4e0d\u8fdb\u3001\u6846\u4e0d\u63a5\u53d7\u534a\u622a\u5b57\u65f6\u505c\u4e0b,\u4e0b\u9762\u7167\u65e7\u6574\u6bb5\u5199\u5165\u5e76\u8bfb\u56de\u6838\u5bf9
        screen.typing(field.packageName?.toString()).forField(web, field.isPassword).leadIn(io, text)
        var frozen = false
        val verification = typeAndVerify(
            io, text, AndroidScreen.TYPE_ATTEMPTS,
            settle = { screen.withEventClock { clock -> clock.awaitQuiet(AndroidScreen.READBACK_QUIET_MS, AndroidScreen.READBACK_CAP_MS) } },
            // \u8bfb\u56de\u4e00\u76f4\u4e0d\u53d8\u65f6,\u770b\u754c\u9762\u4e0a\u6709\u6ca1\u6709\u5192\u51fa\u542b\u6240\u8f93\u6587\u5b57\u7684\u65b0\u6587\u5b57(\u8054\u60f3\u8bcd\u7b49)
            reacted = {
                val typed = text.filterNot { it.isWhitespace() }
                (screen.read().texts.toSet() - textsBefore).any { typed in it.filterNot { c -> c.isWhitespace() } }.also { frozen = it }
            },
            secret = field.isPassword,
        )
        val hint = listOfNotNull(
            AndroidScreen.HINT_TAPPED_TO_FOCUS.takeIf { found.tapped },
            AndroidScreen.HINT_FIELD_REPLACED.takeIf { replaced },
            AndroidScreen.HINT_FOCUS_UNCONFIRMED.takeIf { focusUncertain },
            AndroidScreen.HINT_READBACK_FROZEN.takeIf { frozen },
            AndroidScreen.HINT_PASTE_UNAVAILABLE.takeIf { pasteUnavailable },
        ).joinToString(" ").ifEmpty { null }
        // \u5b57\u53ef\u80fd\u53ea\u662f\u663e\u793a\u51fa\u6765\u3001App \u5e76\u6ca1\u6536\u5230:\u4e0d\u80fd\u62a5\u300c\u4e00\u81f4\u300d
        val reported = if (pasteUnavailable && verification != Verification.MISMATCH) Verification.UNKNOWN else verification
        return screen.ok(verification = reported, hint = hint, secret = field.isPassword, relocatedTo = found.relocatedTo)
    }

    internal suspend fun clearText(ref: String?, snapshotId: String?): ActionResult = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) return@withContext AndroidScreen.NO_APP_OPEN
        val found = when (val f = screen.findField(ref, snapshotId, tapToFocus = false)) {
            is AndroidScreen.Field.Found -> f
            is AndroidScreen.Field.Missing -> return@withContext when {
                f.reason != AndroidScreen.NO_FOCUS -> ActionResult.Failed(f.reason)
                !screen.somethingHoldsInputFocus() -> ActionResult.Failed(AndroidScreen.NO_FOCUS)
                else -> clearUnseen()
            }
        }
        clearField(found)
    }

    internal suspend fun clearField(found: AndroidScreen.Field.Found): ActionResult {
        val field = found.node
        val cleared = if (screen.inWebView(field)) screen.inputText(field, "") else {
            if (screen.setText(field, "")) AsciiTextKeys.DISPATCHED else AsciiTextKeys.NOT_SENT
        }
        return when (cleared) {
            null -> ActionResult.Failed(AndroidScreen.PASTE_UNAVAILABLE, AndroidScreen.HINT_PASTE_BLOCKED)
            AsciiTextKeys.NOT_SENT -> ActionResult.Failed("action_failed")
            else -> {
                val result = screen.verified(relocatedTo = found.relocatedTo) { true }
                if (cleared == AsciiTextKeys.UNCONFIRMED && result is ActionResult.Ok) result.copy(
                    verification = Verification.UNKNOWN,
                    hint = "The clear action did not confirm delivery. Read the field before trying again.",
                ) else result
            }
        }
    }

    // ---------- \u6811\u91cc\u770b\u4e0d\u5230\u7684\u8f93\u5165\u6846 ----------

    /**
     * \u5f80\u8fd9\u4e00\u70b9\u4e0a\u7684\u8f93\u5165\u6846\u91cc\u6253\u5b57:\u5148\u70b9\u5b83,\u7b49\u754c\u9762\u5b89\u9759;\u70b9\u51fa\u4e86\u6811\u91cc\u770b\u5f97\u5230\u3001\u62ff\u7740\u7126\u70b9\u7684\u8f93\u5165\u6846\u5c31\u7167\u5e38\u5bf9\u7740\u5b83\u6253,
     * \u5426\u5219\u6309 [typeUnseen] \u7c98\u8d34\u5e76\u6838\u5bf9,\u7c98\u8d34\u524d\u7684\u5c4f\u4e0a\u6587\u5b57\u5728\u70b9\u5b8c\u4e4b\u540e\u8bfb(\u70b9\u51fa\u7684\u5149\u6807\u3001\u952e\u76d8\u4e0d\u7b97\u6253\u8fdb\u53bb\u7684\u5b57)\u3002
     * \u70b9\u4e86\u5c31\u6362\u5230\u522b\u7684 App(\u70b9\u5230\u4e86\u94fe\u63a5\u3001\u6309\u94ae)\u65f6\u4e0d\u6253\u5b57\u3002
     */
    internal suspend fun typeAt(x: Int, y: Int, text: String): ActionResult = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) return@withContext AndroidScreen.NO_APP_OPEN
        val hit = pointHit(x, y)
        val anchor = hit?.contextPasteAnchor()
        val target = hit?.node?.takeIf(ScreenReader::canSetText) ?: anchor
        val original = anchor?.let(AndroidScreen.FieldShape::of)
        val keyTask = if (anchor != null && AsciiTextKeys.supports(text)) {
            runCatching { screen.shell.topTaskId(screen.displayId) }.getOrDefault(-1)
        } else -1
        val tapped = screen.verified { screen.tapAt(x, y) }
        if (tapped !is ActionResult.Ok) return@withContext tapped
        // \u70b9\u4e86\u5f00\u51fa\u4e86\u522b\u7684 App(\u5f00\u5230\u7528\u6237\u4e3b\u5c4f\u4e0a\u53c8\u632a\u56de\u6765\u7684\u4e5f\u662f):\u4e0d\u6253\u5b57,\u7167\u5b9e\u62a5\u8fd9\u4e00\u4e0b\u70b9\u7684\u7ed3\u679c
        if (tapped.opened != null) return@withContext tapped
        tapped.appSwitched?.takeIf { !tapped.switchedByTarget }?.let { return@withContext UnseenField.tapSwitched(it) }
        when (val focused = screen.focusedField()) {
            is AndroidScreen.Field.Missing -> if (focused.reason == AndroidScreen.EDITOR_NOT_VISIBLE) {
                return@withContext ActionResult.Failed(AndroidScreen.EDITOR_NOT_VISIBLE)
            }
            is AndroidScreen.Field.Found -> {
                if (target != null && !samePointFocus(target, focused.node)) {
                    return@withContext ActionResult.Failed(
                        AndroidScreen.INPUT_NOT_SENT, "The tapped editor did not take input focus; no text was sent.",
                    )
                }
                return@withContext typeField(focused, text)
            }
        }
        val typed = if (target != null && pointEditorFocusMismatch(target)) {
            // \u70b9\u51fb\u6ca1\u6709\u8ba9\u76ee\u6807\u62ff\u5230\u7126\u70b9,\u53e6\u4e00\u4e2a\u9690\u85cf\u7f16\u8f91\u6846\u8fd8\u62ff\u7740\u7126\u70b9\u65f6,\u6309\u952e\u4f1a\u5199\u8fdb\u90a3\u4e2a\u6846;\u8fd9\u6b21\u6b63\u6587\u5c1a\u672a\u53d1\u9001\u3002
            ActionResult.Failed(AndroidScreen.INPUT_NOT_SENT, "The tapped editor did not take input focus; no text was sent.")
        } else {
            typeUnseen(text, atPoint = true)
        }
        if (typed is ActionResult.Failed && anchor != null && original != null && tapped.appSwitched == null) {
            // \u53ea\u6709\u7c98\u8d34\u952e\u6309\u4e0b\u786e\u5b9a\u6ca1\u53d1\u51fa,\u6216\u526a\u8d34\u677f\u5728\u6539\u52a8\u524d\u5c31\u88ab\u62d2\u7edd,\u624d\u6362\u8f93\u5165\u901a\u9053\u3002
            // \u300c\u5df2\u7ecf\u53d1\u51fa\u4f46\u6ca1\u89c2\u5bdf\u5230\u53d8\u5316\u300d\u53ef\u80fd\u5df2\u5199\u5165,\u4e0d\u80fd\u518d\u8d70\u4e00\u6761\u4f1a\u5b9e\u9645\u8f93\u5165\u7684\u8def\u5f84\u3002
            if (keyTask >= 0 && (typed.reason == AndroidScreen.INPUT_NOT_SENT || typed.reason == AndroidScreen.PASTE_UNAVAILABLE)) {
                typeWithKeys(anchor, original, keyTask, text)?.let { return@withContext it }
            }
            if (ContextPastePolicy.canRetry(typed.reason)) {
                val sameEditorFocused = pointEditorHasFocus(anchor, original)
                // The local Paste command itself confirms that the custom control can accept text.
                pasteFromContextMenu(anchor, text)?.let { return@withContext it }
                if (sameEditorFocused && keyTask < 0) {
                    return@withContext typed.copy(hint = "The editor did not accept clipboard input. Call hand_to_user to enter the text.")
                }
            }
        }
        typed
    }

    /** \u663e\u5f0f\u70b9\u4e2d\u7684\u81ea\u7ed8\u7f16\u8f91\u5668\u7684\u786c\u4ef6\u6309\u952e\u964d\u7ea7:\u5148\u786e\u8ba4\u5168\u9009\u5df2\u6295\u9012,\u518d\u8f93\u5165 ASCII,\u4e0d\u5728\u7c98\u8d34\u4e4b\u540e\u91cd\u653e\u3002 */
    internal suspend fun typeWithKeys(
        anchor: AccessibilityNodeInfo, original: AndroidScreen.FieldShape, taskId: Int, text: String,
    ): ActionResult? {
        if (screen.blockedFocusedEditor()) return ActionResult.Failed(AndroidScreen.EDITOR_NOT_VISIBLE)
        if (imeBounds() != null || screen.focusedEditable() != null || !pointEditorHasFocus(anchor, original)) return null
        val pkg = anchor.packageName?.toString() ?: return null
        currentCoroutineContext().ensureActive()
        when (ctrlKey(KeyEvent.KEYCODE_A)) {
            AsciiTextKeys.NOT_SENT -> return null
            AsciiTextKeys.UNCONFIRMED -> return ActionResult.Failed(
                "key_input_unconfirmed", "Select-all may have reached the field. Check it before entering text again.",
            )
        }
        if (screen.blockedFocusedEditor()) return ActionResult.Failed(AndroidScreen.EDITOR_NOT_VISIBLE)
        val sent = runCatching { screen.shell.injectAsciiText(screen.displayId, taskId, pkg, text) }.getOrDefault(AsciiTextKeys.UNCONFIRMED)
        return when (sent) {
            AsciiTextKeys.NOT_SENT -> null
            AsciiTextKeys.DISPATCHED -> screen.ok(
                verification = Verification.UNKNOWN,
                hint = "Sent keyboard events after select-all. Check the field before retrying or submitting.",
            )
            else -> ActionResult.Failed("key_input_unconfirmed", "Some keys may have reached the field. Check it before retrying.")
        }
    }

    /** \u7126\u70b9\u660e\u786e\u843d\u5728\u70b9\u4f4d\u4e4b\u5916\u7684\u8282\u70b9\u65f6\u4e3a true;\u8bfb\u4e0d\u5230\u7126\u70b9\u65f6\u4fdd\u7559\u539f\u6765\u7684\u9690\u85cf\u7f16\u8f91\u5668\u8f93\u5165\u8def\u5f84\u3002 */
    internal fun pointEditorFocusMismatch(anchor: AccessibilityNodeInfo): Boolean {
        val window = ScreenReader.contentWindows(screen.windows()).firstOrNull {
            it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused
        } ?: return false
        if (window.id != anchor.windowId) return true
        val focus = window.root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return !samePointFocus(anchor, focus)
    }

    internal fun samePointFocus(target: AccessibilityNodeInfo, focus: AccessibilityNodeInfo): Boolean =
        target.windowId == focus.windowId && (within(target, focus) || within(focus, target))

    internal fun pointEditorHasFocus(anchor: AccessibilityNodeInfo, original: AndroidScreen.FieldShape): Boolean {
        if (anchor.isCheckable || anchor.isScrollable) return false
        val window = contextPasteScope(anchor, original)?.second?.singleOrNull()?.takeIf { it.isFocused } ?: return false
        if (anchor.isFocused) return true
        val root = window.root ?: return false
        val focus = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return !focus.isPassword && (within(anchor, focus) || within(focus, anchor))
    }

    /** [node] \u662f\u4e0d\u662f [possibleAncestor] \u81ea\u5df1\u6216\u5b83\u4e0b\u9762\u7684\u8282\u70b9\u3002 */
    internal fun within(node: AccessibilityNodeInfo, possibleAncestor: AccessibilityNodeInfo): Boolean =
        screen.ancestorOrSelf(node) { it == possibleAncestor } != null

    /** \u6e05\u7a7a\u8fd9\u4e00\u70b9\u4e0a\u7684\u8f93\u5165\u6846,\u505a\u6cd5\u540c [typeAt]\u3002 */
    internal suspend fun clearAt(x: Int, y: Int): ActionResult = withContext(Dispatchers.IO) {
        if (!screen.hasDisplay) return@withContext AndroidScreen.NO_APP_OPEN
        val hit = pointHit(x, y)
        val target = hit?.node?.takeIf(ScreenReader::canSetText) ?: hit?.contextPasteAnchor()
        val tapped = screen.verified { screen.tapAt(x, y) }
        if (tapped !is ActionResult.Ok) return@withContext tapped
        // \u70b9\u4e86\u5f00\u51fa\u4e86\u522b\u7684 App(\u5f00\u5230\u7528\u6237\u4e3b\u5c4f\u4e0a\u53c8\u632a\u56de\u6765\u7684\u4e5f\u662f):\u4e0d\u6e05\u7a7a,\u7167\u5b9e\u62a5\u8fd9\u4e00\u4e0b\u70b9\u7684\u7ed3\u679c
        if (tapped.opened != null) return@withContext tapped
        tapped.appSwitched?.takeIf { !tapped.switchedByTarget }?.let { return@withContext UnseenField.tapSwitched(it) }
        when (val focused = screen.focusedField()) {
            is AndroidScreen.Field.Missing -> if (focused.reason == AndroidScreen.EDITOR_NOT_VISIBLE) {
                return@withContext ActionResult.Failed(AndroidScreen.EDITOR_NOT_VISIBLE)
            }
            is AndroidScreen.Field.Found -> {
                if (target != null && !samePointFocus(target, focused.node)) {
                    return@withContext ActionResult.Failed(
                        AndroidScreen.INPUT_NOT_SENT, "The tapped editor did not take input focus; no text was cleared.",
                    )
                }
                return@withContext clearField(focused)
            }
        }
        if (target != null && pointEditorFocusMismatch(target)) {
            return@withContext ActionResult.Failed(
                AndroidScreen.INPUT_NOT_SENT, "The tapped editor did not take input focus; no text was cleared.",
            )
        }
        clearUnseen(atPoint = true)
    }

    /**
     * \u6811\u91cc\u6ca1\u6709\u62ff\u7740\u7126\u70b9\u7684\u8f93\u5165\u6846:\u8f93\u5165\u6846\u53ef\u80fd\u5728 App \u81ea\u5df1\u753b\u7684\u754c\u9762\u91cc,\u6811\u8bfb\u4e0d\u5230\u5b83,\u7126\u70b9\u5728\u5b83\u4e0a\u9762\u3002
     * \u5148\u5168\u9009(\u66ff\u6362\u539f\u6709\u7684\u5b57,\u548c\u5bf9\u7740\u8282\u70b9\u8bbe\u5b57\u4e00\u6837),\u518d\u7ecf\u526a\u8d34\u677f\u7c98\u8d34,\u6309\u952e\u53ea\u53d1\u5230 Orbit \u7684\u5c4f;\u4e4b\u540e\u6bd4\u6253\u5b57\u524d\u540e\u5c4f\u4e0a\u8bfb\u5230\u7684\u6587\u5b57
     * \u6838\u5bf9([UnseenField.typed])\u3002\u4e0d\u8981\u6c42\u5f39\u7740\u8f93\u5165\u6cd5:\u6309\u952e\u53d1\u5230\u8fd9\u5757\u5c4f\u62ff\u7740\u7126\u70b9\u7684\u7a97\u53e3,\u6846\u4e0d\u7ecf\u8f93\u5165\u6cd5\u4e5f\u6536\u5f97\u5230;
     * \u6ca1\u5f39\u8f93\u5165\u6cd5\u800c\u524d\u540e\u4e00\u70b9\u6ca1\u53d8,\u5c31\u8bf7\u6a21\u578b\u5148\u70b9\u8f93\u5165\u6846\u3002\u5f39\u7740\u8f93\u5165\u6cd5\u65f6\u952e\u76d8\u4e0a\u7684\u5b57\u4e0d\u7b97\u5c4f\u4e0a\u7684\u5b57\u3002
     */
    internal suspend fun typeUnseen(text: String, atPoint: Boolean = false): ActionResult {
        if (screen.blockedFocusedEditor()) return ActionResult.Failed(AndroidScreen.EDITOR_NOT_VISIBLE)
        val ime = imeBox()
        val before = screen.readVisibleText()?.let { UnseenField.outside(it, ime) }
        val beforeTree = screen.treeHash()
        val beforeFrame = screen.frameSignature()
        var pasted: Int? = null
        val changed = screen.withEventClock { clock ->
            clock.mark()
            if (screen.blockedFocusedEditor()) return@withEventClock null
            pasted = pasteUnseen(text)
            pasted != null && pasted != AsciiTextKeys.NOT_SENT && screen.awaitChange(clock, beforeTree, beforeFrame)
        } ?: return ActionResult.Failed(AndroidScreen.EDITOR_NOT_VISIBLE)
        when (pasted) {
            null -> return ActionResult.Failed(AndroidScreen.PASTE_UNAVAILABLE, AndroidScreen.HINT_PASTE_BLOCKED)
            AsciiTextKeys.NOT_SENT -> return ActionResult.Failed(
                AndroidScreen.INPUT_NOT_SENT, "The input shortcut was not delivered; no text was sent by this attempt.",
            )
            AsciiTextKeys.UNCONFIRMED -> return screen.ok(
                changed = changed, verification = Verification.UNKNOWN,
                hint = "The paste shortcut may have been partially delivered. Check the field before retrying.",
            )
        }
        val after = screen.readVisibleText()?.let { UnseenField.outside(it, imeBox() ?: ime) }
        return when (val r = UnseenField.typed(text, before, after, changed, keyboardUp = ime != null, atPoint = atPoint)) {
            is ActionResult.Ok -> screen.ok(changed = r.changed, verification = r.verification, hint = r.hint)
            else -> r
        }
    }

    /**
     * \u526a\u8d34\u677f\u6362\u6210 [text]\u3001\u5168\u9009\u3001\u7c98\u8d34,\u7ed9 App \u7559\u51fa\u5f02\u6b65\u8bfb\u53d6\u65f6\u95f4\u518d\u8fd8\u539f\u3002\u8fd4\u56de null:\u526a\u8d34\u677f\u4e0d\u80fd\u5b89\u5168\u4f7f\u7528(\u8bfb\u4e0d\u5230\u7528\u6237\u539f\u6765\u7684\u5185\u5bb9),
     * \u4ec0\u4e48\u90fd\u6ca1\u52a8\u3002\u6309\u952e\u7ed3\u679c\u6cbf\u7528 [AsciiTextKeys] \u4e09\u6001;\u53ea\u6709\u6b63\u6587\u6309\u4e0b\u786e\u5b9a\u6ca1\u6295\u9012\u624d\u662f NOT_SENT\u3002
     * \u6807\u51c6\u7c98\u8d34\u52a8\u4f5c\u5b58\u5728\u65f6\u53ea\u8c03\u5b83\u4e00\u6b21,\u8fd4\u56de false \u4e5f\u6309\u4e0d\u786e\u5b9a\u5904\u7406,\u4e0d\u518d\u8865\u53d1 Ctrl+V\u3002
     */
    internal fun pasteUnseen(text: String): Int? =
        screen.withClipboardText(text) {
            if (screen.blockedFocusedEditor()) return@withClipboardText AsciiTextKeys.NOT_SENT
            when (ctrlKey(KeyEvent.KEYCODE_A)) {
                AsciiTextKeys.NOT_SENT -> return@withClipboardText AsciiTextKeys.NOT_SENT
                AsciiTextKeys.UNCONFIRMED -> return@withClipboardText AsciiTextKeys.UNCONFIRMED
            }
            if (screen.blockedFocusedEditor()) return@withClipboardText AsciiTextKeys.NOT_SENT
            val focus = ScreenReader.contentWindows(screen.windows()).firstOrNull { it.isFocused }?.root
                ?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isVisibleToUser && it.isEnabled && !it.isPassword }
            val sent = if (focus?.actionList?.any { it.id == AccessibilityNodeInfo.ACTION_PASTE } == true) {
                if (focus.performAction(AccessibilityNodeInfo.ACTION_PASTE)) AsciiTextKeys.DISPATCHED else AsciiTextKeys.UNCONFIRMED
            } else {
                ctrlKey(KeyEvent.KEYCODE_V)
            }
            // \u9009\u533a\u6216\u5149\u6807\u53ef\u80fd\u5148\u91cd\u7ed8,App \u968f\u540e\u624d\u5f02\u6b65\u8bfb\u53d6\u526a\u8d34\u677f\u3002
            Thread.sleep(AndroidScreen.PASTE_WAIT_MS)
            sent
        }

    /** Retain the node at an explicit point independently of context-menu eligibility. */
    internal fun pointHit(x: Int, y: Int): NodeEntry? {
        if (screen.handedOver() || imeBounds()?.contains(x, y) == true) return null
        val window = ScreenReader.contentWindows(screen.windows()).firstOrNull()
            ?.takeIf { it.type == AccessibilityWindowInfo.TYPE_APPLICATION } ?: return null
        val entries = ScreenReader.read(listOf(window), screen.screenWidth, screen.screenHeight).entries
        return entries.mapNotNull { entry ->
            val bounds = Rect().also(entry.node::getBoundsInScreen)
            if (bounds.contains(x, y)) entry to bounds.width().toLong() * bounds.height() else null
        }.minByOrNull { it.second }?.first
    }

    internal fun NodeEntry.contextPasteAnchor(): AccessibilityNodeInfo? = node.takeIf { contextPasteCandidate(this) }

    internal fun contextPasteAnchor(ref: String, snapshotId: String): AccessibilityNodeInfo? {
        if (screen.handedOver()) return null
        val node = screen.resolve(ref, snapshotId)?.first ?: return null
        val entry = screen.read().entries.firstOrNull { it.node == node } ?: return null
        return node.takeIf { contextPasteCandidate(entry) }
    }

    internal fun contextPasteCandidate(entry: NodeEntry): Boolean = ContextPastePolicy.canProbe(
        entry.node.isEnabled, entry.node.isPassword, entry.locator.inList, entry.element.role,
    )

    /** The editor must still be present, with only its own app's windows above it. */
    internal fun contextPasteScope(
        anchor: AccessibilityNodeInfo, original: AndroidScreen.FieldShape,
    ): Pair<Rect, List<AccessibilityWindowInfo>>? {
        if (!screen.hasDisplay || screen.handedOver() || !anchor.refresh() || !screen.visibleInputTarget(anchor) || screen.blockedFocusedEditor() ||
            anchor.isPassword || (anchor.textSelectionStart >= 0 && anchor.textSelectionEnd >= 0 &&
                anchor.textSelectionStart != anchor.textSelectionEnd)) return null
        val current = AndroidScreen.FieldShape.of(anchor)
        val bounds = current.rect
        val ime = imeBounds()
        // Focusing an editor can resize or move it, even when there is no IME.
        // A changed rectangle must still belong to the original, focused node.
        val sameSize = bounds.width() == original.rect.width() && bounds.height() == original.rect.height()
        if (current.cls != original.cls || current.rid != original.rid ||
            (bounds != original.rect && !anchor.isFocused && (ime == null || !sameSize)) ||
            ime?.contains(bounds.centerX(), bounds.centerY()) == true ||
            !Rect(0, 0, screen.screenWidth, screen.screenHeight).contains(bounds)) return null
        val pkg = anchor.packageName?.toString() ?: return null
        val content = ScreenReader.contentWindows(screen.windows())
        val index = content.indexOfFirst { it.id == anchor.windowId }
        if (index < 0) return null
        val scoped = content.take(index + 1)
        if (scoped.any { it.type != AccessibilityWindowInfo.TYPE_APPLICATION || it.root?.packageName?.toString() != pkg }) return null
        return bounds to scoped
    }

    /** Confirm a newly opened editor menu before using its local Paste command. */
    internal suspend fun pasteFromContextMenu(anchor: AccessibilityNodeInfo, text: String): ActionResult? {
        if (!anchor.refresh()) return null
        val original = AndroidScreen.FieldShape.of(anchor)
        if (contextPasteScope(anchor, original) == null) return null
        val beforeText = screen.readVisibleText()?.let { UnseenField.outside(it, imeBox()) }
        val beforeTree = screen.treeHash()
        val beforeFrame = screen.frameSignature()
        val menu = ContextEditMenu(Resources.getSystem().getString(android.R.string.paste))
        fun isPaste(node: AccessibilityNodeInfo): Boolean {
            val label = ScreenReader.ownLabel(node)
            return menu.isPaste(node.viewIdResourceName, node.className?.toString()?.substringAfterLast('.'), label)
        }
        fun controls(scoped: List<AccessibilityWindowInfo>) =
            ScreenReader.read(scoped, screen.screenWidth, screen.screenHeight).entries.filter { it.node.isClickable && it.node.isEnabled }
        fun near(bounds: Rect, controls: List<NodeEntry>): List<AccessibilityNodeInfo> {
            val margin = min(screen.screenWidth, screen.screenHeight) / 5
            val vicinity = Rect(bounds).apply { inset(-margin, -margin) }
            val ime = imeBounds()
            return controls.filter { entry ->
                val x = entry.element.centerX
                val y = entry.element.centerY
                vicinity.contains(x, y) && ime?.contains(x, y) != true
            }.map { it.node }
        }
        val context = currentCoroutineContext()
        val pasted = screen.withClipboardText(text) {
            context.ensureActive()
            val (startBounds, scoped) = contextPasteScope(anchor, original) ?: return@withClipboardText AsciiTextKeys.NOT_SENT
            val before = controls(scoped)
            if (near(startBounds, before).any(::isPaste)) return@withClipboardText AsciiTextKeys.NOT_SENT
            val existing = before.map { it.node }.toSet()
            // \u81ea\u7ed8\u7f16\u8f91\u5668\u7684\u957f\u6309\u9608\u503c\u53ef\u80fd\u6bd4\u7cfb\u7edf\u8bbe\u7f6e\u66f4\u957f\u3002
            val hold = maxOf(AndroidScreen.PASTE_MENU_MIN_HOLD_MS, ViewConfiguration.getLongPressTimeout().toLong() + 2 * AndroidScreen.POLL_MS)
            for (attempt in 0..1) {
                context.ensureActive()
                val (bounds, windows) = contextPasteScope(anchor, original) ?: return@withClipboardText AsciiTextKeys.NOT_SENT
                if (attempt > 0 && (!anchor.isFocused || windows.singleOrNull()?.isFocused != true ||
                        controls(windows).any { it.node !in existing })) {
                    return@withClipboardText AsciiTextKeys.NOT_SENT
                }
                val point = GesturePacing.Point(bounds.centerX().toDouble(), bounds.centerY().toDouble(), 0)
                if (!screen.injectStroke(listOf(point, point.copy(t = hold)))) return@withClipboardText AsciiTextKeys.NOT_SENT
                val deadline = SystemClock.uptimeMillis() + AndroidScreen.PASTE_MENU_WAIT_MS
                var previous: AccessibilityNodeInfo? = null
                var sawNewControl = false
                do {
                    context.ensureActive()
                    val (currentBounds, currentWindows) = contextPasteScope(anchor, original) ?: return@withClipboardText AsciiTextKeys.NOT_SENT
                    val current = controls(currentWindows)
                    sawNewControl = sawNewControl || current.any { it.node !in existing }
                    // Some editors add a clickable backdrop around the existing field.
                    // Its ancestors are containers, not newly offered edit commands.
                    val containers = generateSequence(anchor) { it.parent }.toSet()
                    val paste = menu.freshPaste(existing, near(currentBounds, current), ::isPaste, containers)
                    if (paste != null && paste == previous) {
                        if (!paste.refresh() || !paste.isVisibleToUser || !paste.isEnabled || !paste.isClickable || !isPaste(paste) || screen.handedOver()) {
                            return@withClipboardText AsciiTextKeys.NOT_SENT
                        }
                        context.ensureActive()
                        // performAction=false \u4e0d\u80fd\u8bc1\u660e\u70b9\u51fb\u6ca1\u843d\u5230\u83dc\u5355\u4e0a;\u6309\u4e0d\u786e\u5b9a\u6536\u5c3e,\u4e0d\u8865\u53d1\u522b\u7684\u8f93\u5165\u3002
                        if (!paste.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return@withClipboardText AsciiTextKeys.UNCONFIRMED
                        Thread.sleep(AndroidScreen.PASTE_WAIT_MS)
                        return@withClipboardText AsciiTextKeys.DISPATCHED
                    }
                    previous = paste
                    Thread.sleep(AndroidScreen.POLL_MS)
                } while (SystemClock.uptimeMillis() < deadline)
                // \u7f16\u8f91\u5668\u53ef\u80fd\u5ffd\u7565\u7b2c\u4e00\u6b21\u957f\u6309;\u53ea\u6709\u6ca1\u5192\u51fa\u83dc\u5355\u63a7\u4ef6\u65f6\u624d\u518d\u6309\u4e00\u6b21\u3002
                if (sawNewControl) return@withClipboardText AsciiTextKeys.NOT_SENT
            }
            AsciiTextKeys.NOT_SENT
        }
        return when (pasted) {
            null -> ActionResult.Failed(AndroidScreen.PASTE_UNAVAILABLE, AndroidScreen.HINT_PASTE_BLOCKED)
            AsciiTextKeys.NOT_SENT -> null
            AsciiTextKeys.DISPATCHED -> {
                val afterText = screen.readVisibleText()?.let { UnseenField.outside(it, imeBox()) }
                val changed = beforeTree != screen.treeHash() || !beforeFrame.contentEquals(screen.frameSignature())
                val verification = UnseenField.verify(text, beforeText, afterText, changed)
                screen.ok(changed = changed, verification = verification, hint = "Used and checked the editor's Paste menu.")
            }
            else -> screen.ok(
                verification = Verification.UNKNOWN,
                hint = "The Paste menu click did not confirm delivery. Check the field before retrying.",
            )
        }
    }

    /** \u548c [typeUnseen] \u540c\u6837\u7684\u524d\u63d0;\u5168\u9009\u786e\u8ba4\u6295\u9012\u540e\u624d\u6309\u5220\u9664,\u4e0d\u786e\u5b9a\u65f6\u505c\u6b62,\u4e0d\u6362\u8def\u5f84\u91cd\u8bd5\u3002 */
    internal suspend fun clearUnseen(atPoint: Boolean = false): ActionResult {
        if (screen.blockedFocusedEditor()) return ActionResult.Failed(AndroidScreen.EDITOR_NOT_VISIBLE)
        val keyboardUp = imeBox() != null
        when (ctrlKey(KeyEvent.KEYCODE_A)) {
            AsciiTextKeys.NOT_SENT -> return ActionResult.Failed(
                AndroidScreen.INPUT_NOT_SENT, "The select-all key-down was not delivered; delete was not sent.",
            )
            AsciiTextKeys.UNCONFIRMED -> return screen.ok(
                verification = Verification.UNKNOWN,
                hint = "Select-all may have been partially delivered; delete was not sent. Check the field before retrying.",
            )
        }
        if (screen.blockedFocusedEditor()) return ActionResult.Failed(AndroidScreen.EDITOR_NOT_VISIBLE)
        if (!screen.shell.injectKey(screen.displayId, KeyEvent.KEYCODE_DEL)) return screen.ok(
            verification = Verification.UNKNOWN,
            hint = "Delete did not confirm delivery. Check the field before trying to clear it again.",
        )
        return UnseenField.cleared(screen.verified { true }, keyboardUp, atPoint)
    }

    internal fun ctrlKey(keyCode: Int): Int =
        runCatching { screen.shell.injectCtrlKey(screen.displayId, keyCode) }.getOrDefault(AsciiTextKeys.UNCONFIRMED)

    /** \u8fd9\u5757\u5c4f\u4e0a\u5f39\u7740\u8f93\u5165\u6cd5(\u8fd9\u65f6\u6309\u8fd4\u56de,\u5b89\u5353\u5148\u6536\u8d77\u8f93\u5165\u6cd5)\u3002 */
    fun keyboardUp(): Boolean = screen.hasDisplay && imeBox() != null

    /** \u8fd9\u5757\u5c4f\u4e0a\u8f93\u5165\u6cd5\u7a97\u53e3\u7684\u8303\u56f4(0–999 \u7684 [l,t,r,b]);\u6ca1\u5f39\u8f93\u5165\u6cd5\u4e3a null\u3002\u5f39\u7740\u65f6\u5b83\u4e0a\u9762\u7684\u5b57\u4e0d\u7b97\u5c4f\u4e0a\u7684\u5b57\u3002 */
    internal fun imeBox(): List<Int>? {
        val r = imeBounds() ?: return null
        return listOf(normalize(r.left, screen.screenWidth), normalize(r.top, screen.screenHeight), normalize(r.right, screen.screenWidth), normalize(r.bottom, screen.screenHeight))
    }

    internal fun imeBounds(): Rect? {
        val w = screen.windows().firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } ?: return null
        return Rect().also(w::getBoundsInScreen).takeUnless { it.isEmpty }
    }
}
