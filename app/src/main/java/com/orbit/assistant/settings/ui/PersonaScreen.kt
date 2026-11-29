package com.orbit.assistant.settings.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import com.orbit.assistant.ui.components.OrbitTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.core.agent.TokenEstimate
import com.orbit.assistant.core.prompt.PersonaPrompt
import com.orbit.assistant.core.prompt.PersonaStyle
import com.orbit.assistant.settings.Persona
import com.orbit.assistant.settings.PersonaStore
import com.orbit.assistant.settings.assistant
import com.orbit.assistant.settings.changesNothing
import com.orbit.assistant.ui.components.ButtonSize
import com.orbit.assistant.ui.components.ActionSheet
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.GroupLabel
import com.orbit.assistant.ui.components.InputRow
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.OrbitButton
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.components.PageScaffold
import com.orbit.assistant.ui.components.PillTone
import com.orbit.assistant.ui.components.RadioRow
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.RowValue
import com.orbit.assistant.ui.components.SheetAction
import com.orbit.assistant.ui.components.StatusPill
import com.orbit.assistant.ui.components.keepsKeyboard
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType
import com.orbit.assistant.settings.ui.models.pick

/**
 * \u8bbe\u7f6e › \u4eba\u683c\u3002\u6253\u5f00\u5c31\u662f\u73b0\u5728\u5728\u7528\u7684\u90a3\u4e00\u5957:\u5728\u9875\u9762\u4e0a\u968f\u4fbf\u6539,\u70b9\u5e95\u90e8\u7684\u300c\u4fdd\u5b58\u300d\u624d\u5199\u4e0b\u53bb,\u4ece\u4e0b\u4e00\u6761\u6d88\u606f\u8d77\u5bf9\u6240\u6709\u5bf9\u8bdd\u751f\u6548;
 * \u6709\u6ca1\u4fdd\u5b58\u7684\u6539\u52a8\u5c31\u79bb\u5f00\u4f1a\u5148\u95ee\u4e00\u53e5\u3002\u8fd8\u6ca1\u6709\u5728\u7528\u7684\u65f6\u9875\u9762\u663e\u793a\u5168\u9ed8\u8ba4,\u7b2c\u4e00\u6b21\u4fdd\u5b58\u624d\u5efa\u4e00\u5957(\u540d\u79f0\u300c\u6211\u7684\u98ce\u683c\u300d)\u5e76\u8bbe\u4e3a\u5728\u7528\u3002
 * \u591a\u5957\u4eba\u683c\u6536\u5728\u9875\u5e95\u7684\u300c\u7ba1\u7406\u4eba\u683c\u300d\u91cc,\u53ea\u7528\u4e00\u5957\u7684\u4eba\u4e0d\u7528\u8fdb\u53bb\u3002
 */
@Composable
fun PersonaScreen(store: PersonaStore, onBack: () -> Unit) {
    var managing by rememberSaveable { mutableStateOf(false) }
    if (managing) {
        // \u7cfb\u7edf\u8fd4\u56de\u952e\u548c\u5de6\u4e0a\u89d2\u8fd4\u56de\u4e00\u81f4:\u56de\u5230\u4eba\u683c\u9875,\u4e0d\u76f4\u63a5\u9000\u51fa
        BackHandler { managing = false }
        ManagePersonas(store, onBack = { managing = false })
    } else {
        PersonaPage(store, onBack, onManage = { managing = true })
    }
}

@Composable
private fun PersonaPage(store: PersonaStore, onBack: () -> Unit, onManage: () -> Unit) {
    val c = OrbitTheme.colors
    val personas by store.personas.collectAsState()
    val activeId by store.activeId.collectAsState()
    val active = personas.firstOrNull { it.id == activeId }
    val savedStyle = active?.style ?: PersonaStyle.DEFAULT
    val savedPrompt = active?.prompt.orEmpty()
    val savedNickname = active?.nickname.orEmpty()
    val context = LocalContext.current
    val myStyle = stringResource(R.string.persona_my_style)
    val saveFailed = stringResource(R.string.persona_save_failed)

    // \u8fd9\u4e00\u9875\u6539\u7684\u662f\u8349\u7a3f,\u70b9\u300c\u4fdd\u5b58\u300d\u624d\u5199\u4e0b\u53bb;\u5728\u7528\u7684\u90a3\u4e00\u5957\u6362\u4e86\u6216\u88ab\u522b\u5904\u6539\u4e86,\u8349\u7a3f\u8ddf\u7740\u91cd\u53d6
    var style by remember(active?.id, active?.revision) { mutableStateOf(savedStyle) }
    var prompt by remember(active?.id, active?.revision) { mutableStateOf(savedPrompt) }
    var nickname by remember(active?.id, active?.revision) { mutableStateOf(savedNickname) }
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    // \u6709\u6ca1\u4fdd\u5b58\u7684\u6539\u52a8\u65f6,\u79bb\u5f00(\u8fd4\u56de\u3001\u53bb\u7ba1\u7406\u4eba\u683c)\u5148\u95ee\u4e00\u53e5;\u8fd9\u91cc\u8bb0\u7740\u95ee\u5b8c\u8981\u53bb\u54ea
    var leaving by remember { mutableStateOf<(() -> Unit)?>(null) }

    val dirty = style != savedStyle || prompt.trim() != savedPrompt || nickname.trim() != savedNickname
    val tooLong = prompt.length > PersonaPrompt.MAX_PROMPT_CHARS
    val nicknameOk = PersonaPrompt.nicknameAccepted(nickname)
    fun leave(go: () -> Unit) { if (dirty) leaving = go else go() }
    BackHandler(enabled = dirty) { leaving = onBack }

    PageScaffold(stringResource(R.string.persona_title), onBack = { leave(onBack) }) {
        // \u5b58\u4e86\u4e0d\u6b62\u4e00\u5957\u65f6\u8bf4\u6e05\u695a\u8fd9\u4e00\u9875\u6539\u7684\u662f\u54ea\u4e00\u5957
        if (active != null && personas.size > 1) FooterNote(stringResource(R.string.persona_editing, active.name))

        // \u79f0\u547c:Orbit \u7684\u81ea\u79f0,\u7a7a\u7740\u5c31\u662f Orbit;\u53ea\u63a5\u53d7\u540d\u5b57\u91cc\u8be5\u6709\u7684\u5b57\u7b26,\u522b\u7684\u5f53\u573a\u63d0\u793a,\u4e0d\u6084\u6084\u5220
        GroupCard {
            InputRow(
                stringResource(R.string.persona_nickname), nickname, { nickname = it.replace('\n', ' ') },
                placeholder = PersonaPrompt.DEFAULT_NICKNAME, first = true, modifier = Modifier.testTag("persona-nickname"),
            )
        }
        if (nicknameOk) FooterNote(stringResource(R.string.persona_nickname_about))
        else FooterNote(stringResource(R.string.persona_nickname_invalid, PersonaPrompt.MAX_NICKNAME), color = c.bad)

        GroupLabel(stringResource(R.string.persona_style_base))
        GroupCard {
            PersonaStyle.Base.entries.forEachIndexed { i, base ->
                RadioRow(
                    title = stringResource(baseLabel(base)), selected = style.base == base,
                    onClick = { style = style.copy(base = base) },
                    note = stringResource(baseAbout(base)), first = i == 0,
                )
            }
        }

        GroupCard {
            levelOptions(style).forEachIndexed { i, o ->
                ListRow(
                    null, stringResource(o.title), first = i == 0,
                    onClick = { picking = o.tag }, modifier = Modifier.testTag("persona-opt-${o.tag}"),
                ) {
                    RowValue(stringResource(o.choices[o.selected]))
                    RowChevron()
                }
            }
            if (!style.isDefault) {
                ListRow(
                    null, stringResource(R.string.persona_style_reset),
                    onClick = { style = PersonaStyle.DEFAULT }, modifier = Modifier.testTag("persona-style-reset"),
                )
            }
        }

        GroupLabel(stringResource(R.string.persona_prompt))
        // \u5361\u7247\u672c\u8eab\u5c31\u662f\u8f93\u5165\u6846\u7684\u5916\u5f62:\u91cc\u9762\u662f\u4e0d\u5e26\u63cf\u8fb9\u7684\u8f93\u5165\u533a(\u540c\u5361\u7247\u91cc\u7684\u8f93\u5165\u884c),\u4e0d\u518d\u5957\u4e00\u5c42\u76f4\u89d2\u7684\u6846
        GroupCard {
            Box(Modifier.fillMaxWidth().heightIn(min = 132.dp).padding(horizontal = 16.dp, vertical = 14.dp)) {
                if (prompt.isEmpty()) Text(stringResource(R.string.persona_prompt_hint), style = OrbitType.Body, color = c.ink3)
                BasicTextField(
                    prompt, { prompt = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 104.dp).keepsKeyboard().testTag("persona-prompt"),
                    textStyle = OrbitType.Body.copy(color = c.ink, textDirection = TextDirection.Content),
                    cursorBrush = SolidColor(c.accent),
                )
            }
        }
        // \u5b57\u6570\u548c\u4e0a\u9650\u63d0\u793a\u653e\u5728\u5361\u7247\u4e0b\u9762,\u548c\u522b\u5904\u7684\u9875\u811a\u5c0f\u5b57\u4e00\u4e2a\u6837\u5b50
        if (tooLong) FooterNote(stringResource(R.string.persona_prompt_too_long, PersonaPrompt.MAX_PROMPT_CHARS), color = c.bad)
        else FooterNote(stringResource(R.string.persona_counter, prompt.length, TokenEstimate.of(prompt)))
        FooterNote(stringResource(R.string.persona_empty_sub))
        FooterNote(stringResource(R.string.persona_applies_note))

        // \u6ca1\u6539\u8fc7\u3001\u6216\u6307\u4ee4\u592a\u957f\u65f6\u70b9\u4e0d\u4e86;\u4fdd\u5b58\u6210\u529f\u5c31\u56de\u4e0a\u4e00\u9875
        OrbitButton(
            stringResource(R.string.save),
            {
                val saved = store.editActive(myStyle) { it.copy(style = style, prompt = prompt.trim(), nickname = nickname.trim()) }
                if (saved.isSuccess) onBack() else Toast.makeText(context, saveFailed, Toast.LENGTH_SHORT).show()
            },
            size = ButtonSize.Medium, enabled = dirty && !tooLong && nicknameOk,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp).testTag("persona-save"),
        )

        GroupCard {
            ListRow(
                null, stringResource(R.string.persona_manage), first = true,
                onClick = { leave(onManage) }, modifier = Modifier.testTag("persona-manage"),
            ) { RowChevron() }
        }
    }

    levelOptions(style).firstOrNull { it.tag == picking }?.let { open ->
        OrbitDialog(
            onDismissRequest = { picking = null },
            title = { Text(stringResource(open.title)) },
            text = {
                Column {
                    open.about?.let { Text(stringResource(it), Modifier.padding(bottom = 8.dp)) }
                    open.choices.forEachIndexed { i, label ->
                        RadioRow(
                            title = stringResource(label), selected = i == open.selected,
                            onClick = { style = open.pick(style, i); picking = null }, first = i == 0,
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    leaving?.let { go ->
        OrbitDialog(
            onDismissRequest = { leaving = null },
            title = { Text(stringResource(R.string.persona_discard_title)) },
            text = { Text(stringResource(R.string.persona_discard_body)) },
            confirmButton = {
                TextButton({ leaving = null; go() }, Modifier.testTag("persona-discard")) {
                    Text(stringResource(R.string.teach_discard), color = c.bad)
                }
            },
            dismissButton = { TextButton({ leaving = null }) { Text(stringResource(R.string.persona_keep_editing)) } },
        )
    }
}

/** \u8d77\u540d\u5b57\u7684\u5bf9\u8bdd\u6846\u5728\u505a\u54ea\u4ef6\u4e8b:\u65b0\u5efa\u4e00\u5957,\u8fd8\u662f\u7ed9\u5df2\u6709\u7684\u4e00\u5957\u6539\u540d\u3002 */
private sealed interface Naming {
    data object New : Naming
    data class Rename(val persona: Persona) : Naming
}

/**
 * \u7ba1\u7406\u4eba\u683c:\u5b58\u4e0b\u6765\u7684\u5404\u5957,\u70b9\u4e00\u884c\u5f39\u64cd\u4f5c\u9762\u677f(\u7528\u8fd9\u4e00\u5957\u3001\u6539\u540d\u3001\u590d\u5236\u4e00\u4efd\u3001\u5220\u9664),\u5728\u7528\u7684\u90a3\u4e00\u5957\u5e26\u300c\u5728\u7528\u300d\u3002
 * \u8981\u6539\u5185\u5bb9\u5f97\u5148\u9009\u7528\u5b83,\u518d\u56de\u4eba\u683c\u9875\u8c03\u6574;\u8fd9\u91cc\u53ea\u7ba1\u300c\u6709\u54ea\u51e0\u5957\u3001\u7528\u54ea\u4e00\u5957\u300d\u3002
 */
@Composable
private fun ManagePersonas(store: PersonaStore, onBack: () -> Unit) {
    val personas by store.personas.collectAsState()
    val activeId by store.activeId.collectAsState()
    val active = personas.firstOrNull { it.id == activeId }
    val context = LocalContext.current
    val saveFailed = stringResource(R.string.persona_save_failed)
    // \u5404\u8bed\u8a00\u300c\u526f\u672c\u300d\u7684\u5199\u6cd5\u548c\u4f4d\u7f6e\u4e0d\u4e00\u6837:\u5148\u7528\u5360\u4f4d\u7b26\u62ff\u5230\u683c\u5f0f,\u590d\u5236\u65f6\u518d\u628a\u540d\u79f0\u653e\u8fdb\u53bb
    val copyName = stringResource(R.string.persona_copy_name, NAME_SLOT)
    var acting by remember { mutableStateOf<Persona?>(null) }
    var deleting by remember { mutableStateOf<Persona?>(null) }
    var naming by remember { mutableStateOf<Naming?>(null) }
    var preview by rememberSaveable { mutableStateOf(false) }
    val full = personas.size >= PersonaStore.MAX_PERSONAS

    fun done(result: Result<*>) {
        if (result.isFailure) Toast.makeText(context, saveFailed, Toast.LENGTH_SHORT).show()
    }

    PageScaffold(stringResource(R.string.persona_manage), onBack) {
        GroupCard {
            if (personas.isEmpty()) {
                ListRow(OrbitIcons.Spark, stringResource(R.string.persona_empty), subtitle = stringResource(R.string.persona_empty_sub), first = true)
            }
            personas.forEachIndexed { i, p ->
                ListRow(
                    null, p.name, subtitle = summary(p).takeIf { it.isNotEmpty() }, first = i == 0,
                    onClick = { acting = p }, modifier = Modifier.testTag("persona-row"),
                ) { if (p.id == activeId) StatusPill(stringResource(R.string.persona_in_use), PillTone.Accent) }
            }
            if (!full) {
                ListRow(
                    OrbitIcons.Plus, stringResource(R.string.persona_new), first = false,
                    onClick = { naming = Naming.New }, modifier = Modifier.testTag("persona-new"),
                )
            }
        }
        if (full) FooterNote(stringResource(R.string.persona_limit, PersonaStore.MAX_PERSONAS))
        FooterNote(stringResource(R.string.persona_manage_note))

        // \u5728\u7528\u7684\u90a3\u4e00\u5957\u786e\u5b9e\u62fc\u51fa\u4e86\u63d0\u793a\u8bcd\u65f6,\u624d\u6709\u300c\u9884\u89c8\u5b8c\u6574\u63d0\u793a\u8bcd\u300d;\u70b9\u4e00\u4e0b\u5c55\u5f00,\u518d\u70b9\u6536\u8d77
        val layer = active?.let { PersonaPrompt.layer(it.name, it.prompt, it.style, it.assistant) }
        if (layer != null) {
            GroupCard {
                ListRow(
                    null, stringResource(R.string.persona_preview), first = true,
                    onClick = { preview = !preview }, modifier = Modifier.testTag("persona-preview"),
                ) { RowChevron() }
                if (preview) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
                        Text(stringResource(R.string.persona_preview_note), style = OrbitType.Hint, color = OrbitTheme.colors.ink3)
                        Text(previewText(layer, PersonaPrompt.content(active.prompt, active.style)), Modifier.padding(top = 8.dp), style = OrbitType.Caption)
                    }
                }
            }
        }
    }

    acting?.let { p ->
        ActionSheet(
            p.name,
            listOfNotNull(
                if (p.id != activeId) SheetAction(stringResource(R.string.persona_use)) { store.setActive(p.id) } else null,
                SheetAction(stringResource(R.string.drawer_rename)) { naming = Naming.Rename(p) },
                if (!full) SheetAction(stringResource(R.string.persona_copy)) {
                    done(store.duplicate(p.id) { name -> copyName.replace(NAME_SLOT, name) })
                } else null,
                // \u5220\u9664\u5148\u786e\u8ba4:\u5220\u6389\u5728\u7528\u7684\u90a3\u4e00\u5957,Orbit \u5c31\u56de\u5230\u9ed8\u8ba4\u7684\u8bf4\u8bdd\u65b9\u5f0f
                SheetAction(stringResource(R.string.confirm_delete), destructive = true) { deleting = p },
            ),
            onDismiss = { acting = null },
        )
    }

    naming?.let { n ->
        NameDialog(
            initial = (n as? Naming.Rename)?.persona?.name.orEmpty(),
            note = if (n is Naming.New) stringResource(R.string.persona_new_note) else null,
            title = stringResource(if (n is Naming.New) R.string.persona_new else R.string.drawer_rename),
            onSave = { name ->
                when (n) {
                    // \u65b0\u5efa\u7684\u4e00\u5957\u76f4\u63a5\u5728\u7528,\u56de\u4eba\u683c\u9875\u53bb\u8c03
                    is Naming.New -> store.create(name).also(::done).onSuccess { onBack() }
                    is Naming.Rename -> done(store.rename(n.persona.id, name))
                }
                naming = null
            },
            onDismiss = { naming = null },
        )
    }

    deleting?.let { p ->
        OrbitDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.persona_delete_title, p.name)) },
            text = { Text(stringResource(R.string.persona_delete_body)) },
            confirmButton = {
                TextButton({ store.delete(p.id); deleting = null }, Modifier.testTag("persona-delete-confirm")) {
                    Text(stringResource(R.string.confirm_delete), color = OrbitTheme.colors.bad)
                }
            },
            dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** \u8d77\u540d\u5b57:\u5355\u884c\u8f93\u5165\u6846,\u7a7a\u6216\u592a\u957f\u65f6\u8bf4\u660e\u539f\u56e0\u5e76\u7981\u7528\u4fdd\u5b58\u3002 */
@Composable
private fun NameDialog(initial: String, note: String?, title: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    var touched by remember { mutableStateOf(false) }
    val trimmed = name.trim()
    val problem = when {
        trimmed.isEmpty() -> stringResource(R.string.persona_name_required)
        trimmed.length > PersonaPrompt.MAX_NAME -> stringResource(R.string.persona_name_too_long)
        else -> null
    }
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                note?.let { Text(it, style = OrbitType.Hint, color = OrbitTheme.colors.ink3) }
                OrbitTextField(
                    name, { name = it; touched = true }, singleLine = true,
                    label = { Text(stringResource(R.string.persona_name)) },
                    isError = touched && problem != null,
                    supportingText = if (touched && problem != null) ({ Text(problem) }) else null,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("persona-name"),
                )
            }
        },
        confirmButton = {
            TextButton({ onSave(trimmed) }, enabled = problem == null, modifier = Modifier.testTag("persona-name-save")) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * \u5b8c\u6574\u63d0\u793a\u8bcd\u7684\u9884\u89c8:\u56fa\u5b9a\u89c4\u5219\u7528\u7070\u8272,\u8fd9\u4e00\u5957\u4eba\u683c\u81ea\u5df1\u7684\u5185\u5bb9([own]:\u9009\u9879\u7684\u53e5\u5b50\u548c\u7528\u6237\u5199\u7684\u6307\u4ee4)\u7528\u6b63\u6587\u8272,
 * \u4e00\u773c\u5206\u5f97\u51fa\u54ea\u4e9b\u662f\u6539\u5f97\u52a8\u7684\u3002[own] \u5728 [layer] \u91cc\u627e\u4e0d\u5230(\u4e0d\u8be5\u53d1\u751f)\u65f6\u6574\u6bb5\u6309\u7070\u8272\u663e\u793a\u3002
 */
@Composable
private fun previewText(layer: String, own: String): AnnotatedString {
    val fixed = SpanStyle(color = OrbitTheme.colors.ink3)
    val mine = SpanStyle(color = OrbitTheme.colors.ink)
    val at = if (own.isEmpty()) -1 else layer.lastIndexOf(own)
    return buildAnnotatedString {
        if (at < 0) {
            withStyle(fixed) { append(layer) }
        } else {
            withStyle(fixed) { append(reflow(layer.substring(0, at))) }
            withStyle(mine) { append(own) }
            withStyle(fixed) { append(layer.substring(at + own.length)) }
        }
    }
}

/**
 * \u56fa\u5b9a\u89c4\u5219\u5728\u63d0\u793a\u8bcd\u6587\u4ef6\u91cc\u662f\u6309\u56fa\u5b9a\u5217\u5bbd\u6298\u597d\u884c\u7684,\u539f\u6837\u663e\u793a\u5728\u624b\u673a\u4e0a\u6bcf\u884c\u90fd\u65ad\u5728\u534a\u53e5\u3002\u9884\u89c8\u65f6\u628a\u6bb5\u5185\u7684\u6362\u884c\u63a5\u6210\u7a7a\u683c,
 * \u8ba9\u6587\u5b57\u6309\u5c4f\u5e55\u5bbd\u5ea6\u81ea\u5df1\u6298;\u6bb5\u4e0e\u6bb5\u4e4b\u95f4\u7684\u7a7a\u884c\u3001\u4ee5\u53ca `<persona …>` \u8fd9\u6837\u5355\u72ec\u6210\u884c\u7684\u6807\u7b7e\u4e0d\u52a8\u3002
 */
private fun reflow(fixed: String): String = fixed.split("\n\n").joinToString("\n\n") { para ->
    if (para.trimStart().startsWith("<")) para else para.replace("\n", " ")
}

/** \u5217\u8868\u91cc\u4e00\u5957\u4eba\u683c\u4e0b\u9762\u90a3\u884c\u5c0f\u5b57:\u6709\u7b80\u77ed\u8bf4\u660e\u7528\u5b83(\u5bfc\u5165\u7684\u53ef\u80fd\u5e26),\u5426\u5219\u628a\u4e0d\u662f\u9ed8\u8ba4\u7684\u51e0\u9879\u62fc\u8d77\u6765\u3002 */
@Composable
private fun summary(p: Persona): String {
    if (p.description.isNotBlank()) return oneLine(p.description)
    val parts = mutableListOf<String>()
    if (p.assistant != PersonaPrompt.DEFAULT_NICKNAME) parts += stringResource(R.string.persona_nickname) + " " + p.assistant
    if (p.style.base != PersonaStyle.Base.Default) parts += stringResource(baseLabel(p.style.base))
    levelOptions(p.style).filter { it.selected != DEFAULT_LEVEL }.forEach { o ->
        parts += stringResource(o.title) + " " + stringResource(o.choices[o.selected])
    }
    if (p.prompt.isNotBlank()) parts += stringResource(R.string.persona_prompt)
    return oneLine(parts.joinToString(" · "))
}

/** \u8bbe\u7f6e\u9996\u9875\u300c\u4eba\u683c\u300d\u4e00\u884c\u884c\u5c3e\u7684\u503c:\u9ed8\u8ba4 / \u5b58\u4e86\u591a\u5957\u65f6\u5728\u7528\u90a3\u4e00\u5957\u7684\u540d\u79f0 / \u57fa\u7840\u98ce\u683c\u7684\u53eb\u6cd5 / \u5df2\u8c03\u6574\u3002 */
@Composable
internal fun personaSummaryValue(store: PersonaStore): String {
    val personas by store.personas.collectAsState()
    val activeId by store.activeId.collectAsState()
    val active = personas.firstOrNull { it.id == activeId }
    return when {
        active == null || active.changesNothing -> stringResource(R.string.persona_default)
        personas.size > 1 -> clip(active.name, 6)
        active.style.base != PersonaStyle.Base.Default -> stringResource(baseLabel(active.style.base))
        else -> stringResource(R.string.persona_adjusted)
    }
}

/** \u4e00\u4e2a\u4e09\u6863\u9009\u9879\u5728\u754c\u9762\u4e0a\u7684\u6837\u5b50:\u6807\u9898\u3001(\u53ef\u9009)\u4e00\u53e5\u8bf4\u660e\u3001\u4e09\u6863\u7684\u53eb\u6cd5\u3001\u73b0\u5728\u9009\u7684\u662f\u7b2c\u51e0\u6863,\u4ee5\u53ca\u9009\u4e86\u7b2c i \u6863\u4e4b\u540e\u7684 [PersonaStyle]\u3002 */
private class StyleOption(
    val tag: String,
    val title: Int,
    val about: Int?,
    val choices: List<Int>,
    val selected: Int,
    val pick: (PersonaStyle, Int) -> PersonaStyle,
)

/** \u4e09\u6863\u91cc\u300c\u9ed8\u8ba4\u300d\u6392\u5728\u4e2d\u95f4\u3002 */
private const val DEFAULT_LEVEL = 1

/** \u53d6\u300c\u526f\u672c\u300d\u683c\u5f0f\u65f6\u5360\u540d\u79f0\u4f4d\u7f6e\u7684\u5b57\u7b26;\u540d\u79f0\u91cc\u4e0d\u4f1a\u6709\u5b83(\u63a7\u5236\u5b57\u7b26\u5b58\u4e0d\u8fdb\u53bb)\u3002 */
private const val NAME_SLOT = "\u0001"

/** \u4e09\u4e2a\u4e09\u6863\u9009\u9879:\u8868\u60c5\u7b26\u53f7\u3001\u56de\u7b54\u7bc7\u5e45\u3001\u8fdb\u5ea6\u8bf4\u660e,\u653e\u5728\u4e00\u5f20\u5361\u7247\u91cc\u3002 */
private fun levelOptions(style: PersonaStyle): List<StyleOption> {
    val levels = PersonaStyle.Level.entries
    val scale = listOf(R.string.persona_level_less, R.string.persona_level_default, R.string.persona_level_more)
    fun level(
        tag: String, title: Int, about: Int?, value: PersonaStyle.Level, labels: List<Int> = scale,
        set: (PersonaStyle, PersonaStyle.Level) -> PersonaStyle,
    ) = StyleOption(tag, title, about, labels, levels.indexOf(value)) { s, i -> set(s, levels[i]) }
    return listOf(
        level("emoji", R.string.persona_opt_emoji, null, style.emoji) { s, v -> s.copy(emoji = v) },
        level(
            "length", R.string.persona_opt_length, R.string.persona_opt_length_about, style.length,
            listOf(R.string.persona_length_less, R.string.persona_level_default, R.string.persona_length_more),
        ) { s, v -> s.copy(length = v) },
        level(
            "progress", R.string.persona_opt_progress, R.string.persona_opt_progress_about, style.progress,
            listOf(R.string.persona_progress_less, R.string.persona_level_default, R.string.persona_progress_more),
        ) { s, v -> s.copy(progress = v) },
    )
}

private fun baseLabel(base: PersonaStyle.Base): Int = when (base) {
    PersonaStyle.Base.Default -> R.string.persona_level_default
    PersonaStyle.Base.Crisp -> R.string.persona_base_crisp
    PersonaStyle.Base.Warm -> R.string.persona_base_warm
    PersonaStyle.Base.Playful -> R.string.persona_base_playful
}

/** \u57fa\u7840\u98ce\u683c\u6bcf\u4e00\u9879\u4e0b\u9762\u90a3\u53e5\u8bf4\u660e,\u7167 style.md \u91cc\u6a21\u578b\u5b9e\u9645\u6536\u5230\u7684\u90a3\u53e5\u5199\u7684\u3002 */
private fun baseAbout(base: PersonaStyle.Base): Int = when (base) {
    PersonaStyle.Base.Default -> R.string.persona_default_sub
    PersonaStyle.Base.Crisp -> R.string.persona_base_crisp_sub
    PersonaStyle.Base.Warm -> R.string.persona_base_warm_sub
    PersonaStyle.Base.Playful -> R.string.persona_base_playful_sub
}

/** \u5217\u8868\u91cc\u53ea\u9732\u4e00\u884c:\u538b\u6210\u4e00\u884c,\u592a\u957f\u622a\u65ad\u52a0\u7701\u7565\u53f7,\u514d\u5f97\u4e00\u6bb5\u957f\u6307\u4ee4\u628a\u6574\u9875\u6491\u5f00\u3002 */
private fun oneLine(text: String): String = clip(text.replace(Regex("\\s+"), " ").trim(), 60)

/** \u6309\u7801\u70b9\u622a\u5230 [max] \u4e2a\u5b57,\u622a\u4e86\u5c31\u52a0\u7701\u7565\u53f7(\u4e0d\u628a\u4e00\u4e2a\u8868\u60c5\u5288\u6210\u4e24\u534a)\u3002 */
private fun clip(text: String, max: Int): String {
    if (text.codePointCount(0, text.length) <= max) return text
    return text.substring(0, text.offsetByCodePoints(0, max)) + "…"
}
