package com.orbit.assistant.settings.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import com.orbit.assistant.ui.components.OrbitTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.core.model.usage.TokenBudgetLimits
import com.orbit.assistant.ui.components.OrbitDialog
import com.orbit.assistant.ui.components.RadioRow
import com.orbit.assistant.ui.theme.OrbitTheme
import java.text.NumberFormat

/** \u8bbe\u7f6e\u4e0e\u8fd0\u884c\u8bb0\u5f55\u91cc\u90fd\u663e\u793a\u5b8c\u6574\u6570\u5b57\uff0c\u907f\u514d\u7d27\u51d1\u683c\u5f0f\u628a\u9884\u7b97\u56db\u820d\u4e94\u5165\u6210\u53e6\u4e00\u4e2a\u503c\u3002 */
internal fun tokenBudgetNumber(value: Long): String = NumberFormat.getIntegerInstance().format(value)

/**
 * \u6bcf\u4efb\u52a1\u548c\u6bcf\u670d\u52a1\u5546\u5171\u7528\u7684\u9884\u7b97\u9009\u62e9\uff1a\u4e0d\u9650\u3001\u9884\u8bbe\uff0c\u6216\u8303\u56f4\u5185\u7684\u81ea\u5b9a\u4e49\u6574\u6570\u3002
 * \u4e3b\u52a8\u80fd\u529b\u7684\u6bcf\u65e5\u9884\u7b97\u6ca1\u6709\u300c\u4e0d\u9650\u300d([unlimited] \u4e3a false),\u9884\u8bbe\u6863\u4f4d\u53e6\u7ed9([presets])\u3002
 */
@Composable
internal fun TokenBudgetDialog(
    title: String,
    description: String,
    current: Long?,
    custom: String,
    onCustom: (String) -> Unit,
    onPick: (Long?) -> Unit,
    onDismiss: () -> Unit,
    saveError: String? = null,
    presets: List<Long> = TokenBudgetLimits.PRESETS,
    unlimited: Boolean = true,
) {
    val customValue = custom.toLongOrNull()?.takeIf(TokenBudgetLimits::valid)
    OrbitDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(description, Modifier.padding(bottom = 8.dp))
                if (unlimited) RadioRow(
                    stringResource(R.string.settings_token_budget_unlimited),
                    selected = current == null, onClick = { onPick(null) }, first = true,
                )
                presets.forEachIndexed { i, n ->
                    RadioRow(tokenBudgetNumber(n), selected = current == n, onClick = { onPick(n) }, first = !unlimited && i == 0)
                }
                OrbitTextField(
                    value = custom, onValueChange = onCustom, singleLine = true,
                    label = { Text(stringResource(R.string.settings_token_budget_custom)) },
                    isError = custom.isNotEmpty() && customValue == null,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                if (custom.isNotEmpty() && customValue == null) {
                    Text(
                        stringResource(
                            R.string.settings_token_budget_invalid,
                            tokenBudgetNumber(TokenBudgetLimits.MIN), tokenBudgetNumber(TokenBudgetLimits.MAX),
                        ),
                        Modifier.padding(top = 4.dp),
                    )
                }
                saveError?.let { Text(it, Modifier.padding(top = 4.dp), color = OrbitTheme.colors.bad) }
            }
        },
        confirmButton = {
            TextButton(onClick = { customValue?.let(onPick) }, enabled = customValue != null) {
                Text(stringResource(R.string.settings_token_budget_apply))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
