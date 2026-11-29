package com.orbit.assistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/**
 * App \u5185\u7edf\u4e00\u7684\u8f93\u5165\u6846:\u6d45\u7070\u5e95\u3001\u5706\u89d2\u3001\u4e0d\u63cf\u8fb9;\u6807\u7b7e\u5728\u6846\u4e0a\u65b9,\u8bf4\u660e\u548c\u51fa\u9519\u63d0\u793a\u5728\u6846\u4e0b\u65b9\u3002
 * \u53c2\u6570\u548c\u987a\u5e8f\u7167 Material \u7684 OutlinedTextField,\u8c03\u7528\u65b9\u76f4\u63a5\u6362\u540d\u5b57\u5373\u53ef\u3002
 */
@Composable
fun OrbitTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
) {
    var tfv by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(TextFieldValue(value)) }
    if (tfv.text != value) tfv = tfv.copy(text = value, selection = androidx.compose.ui.text.TextRange(value.length))
    OrbitTextField(tfv, { tfv = it; if (it.text != value) onValueChange(it.text) }, modifier, enabled, readOnly, textStyle, label, placeholder,
        leadingIcon, trailingIcon, prefix, suffix, supportingText, isError, visualTransformation, keyboardOptions, keyboardActions,
        singleLine, maxLines, minLines)
}

/** \u5e26\u5149\u6807\u4f4d\u7f6e\u7684\u7248\u672c(\u9700\u8981\u81ea\u5df1\u63a7\u5236\u9009\u533a\u65f6\u7528)\u3002 */
@Composable
fun OrbitTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
) {
    val c = OrbitTheme.colors
    val base = OrbitType.Body.merge(textStyle).let { it.copy(color = it.color.takeOrElse { c.ink }) }
    Column(Modifier.alpha(if (enabled) 1f else 0.5f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) {
            CompositionLocalProvider(LocalContentColor provides if (isError) c.bad else c.ink2, LocalTextStyle provides OrbitType.Label) {
                Box(Modifier.padding(start = 4.dp)) { label() }
            }
        }
        BasicTextField(
            value, onValueChange, modifier.fillMaxWidth(),
            enabled = enabled, readOnly = readOnly, textStyle = base,
            keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
            singleLine = singleLine, maxLines = maxLines, minLines = minLines,
            visualTransformation = visualTransformation, cursorBrush = SolidColor(c.accent),
            decorationBox = { inner ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .background(if (isError) c.badSoft else c.fill, OrbitShapes.Button)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val adorn: @Composable (@Composable () -> Unit) -> Unit = { slot ->
                        CompositionLocalProvider(LocalContentColor provides c.ink3, LocalTextStyle provides base.copy(color = c.ink3)) { slot() }
                    }
                    leadingIcon?.let { adorn(it) }
                    prefix?.let { adorn(it) }
                    Box(Modifier.weight(1f)) {
                        if (value.text.isEmpty() && placeholder != null) adorn(placeholder)
                        inner()
                    }
                    suffix?.let { adorn(it) }
                    trailingIcon?.let { adorn(it) }
                }
            },
        )
        if (supportingText != null) {
            CompositionLocalProvider(LocalContentColor provides if (isError) c.bad else c.ink3, LocalTextStyle provides OrbitType.Hint) {
                Box(Modifier.padding(start = 4.dp)) { supportingText() }
            }
        }
    }
}
