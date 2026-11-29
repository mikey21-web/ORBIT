package com.orbit.assistant.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.ui.theme.OrbitShapes
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/** \u64cd\u4f5c\u9762\u677f\u91cc\u4e00\u884c\u884c\u5c3e\u7684\u5c0f\u6309\u94ae(\u4f8b\u5982\u8bd5\u542c):\u70b9\u5b83\u53ea\u505a\u8fd9\u4ef6\u4e8b,\u4e0d\u9009\u8fd9\u4e00\u884c\u3001\u4e0d\u5173\u9762\u677f\u3002[description] \u7ed9\u8bfb\u5c4f\u5ff5\u3002 */
class SheetTrailing(
    val icon: ImageVector,
    val description: String,
    val onClick: () -> Unit,
)

/**
 * \u64cd\u4f5c\u9762\u677f\u91cc\u7684\u4e00\u9879;[icon] \u653e\u5728\u6587\u5b57\u5de6\u8fb9;[destructive] \u4e3a\u771f\u65f6\u6587\u5b57\u7528\u51fa\u9519\u7ea2\u3002
 * [searchable] \u4e3a\u5047\u7684\u9879(\u300c\u624b\u52a8\u8f93\u5165\u300d\u300c\u9ed8\u8ba4\u300d\u8fd9\u7c7b)\u641c\u7d22\u65f6\u4e5f\u4e00\u76f4\u7559\u7740\u3002
 */
class SheetAction(
    val label: String,
    val icon: ImageVector? = null,
    val destructive: Boolean = false,
    val trailing: SheetTrailing? = null,
    val searchable: Boolean = true,
    val onClick: () -> Unit,
)

/** \u9879\u6570\u5230\u8fd9\u4e48\u591a\u65f6(\u4e14\u8c03\u7528\u65b9\u7ed9\u4e86 searchHint)\u9876\u4e0a\u51fa\u641c\u7d22\u6846\u3002 */
const val SHEET_SEARCH_MIN = 12

/** \u6309 [query] \u7559\u4e0b\u6587\u5b57\u91cc\u542b\u5b83\u7684\u9879(\u4e0d\u5206\u5927\u5c0f\u5199);\u4e0d\u53c2\u4e0e\u641c\u7d22\u7684\u9879\u4e00\u76f4\u7559\u7740\u3002 */
internal fun filterSheetActions(actions: List<SheetAction>, query: String): List<SheetAction> {
    val q = query.trim()
    if (q.isEmpty()) return actions
    return actions.filter { !it.searchable || it.label.contains(q, ignoreCase = true) }
}

/**
 * \u70b9\u4e00\u884c\u540e\u4ece\u5e95\u90e8\u5347\u8d77\u7684\u64cd\u4f5c\u9762\u677f:\u9876\u4e0a\u4e00\u884c\u8bf4\u660e\u662f\u5728\u5bf9\u4ec0\u4e48\u64cd\u4f5c,\u4e0b\u9762\u6bcf\u9879\u4e00\u884c\u3002
 * \u70b9\u4efb\u4f55\u4e00\u9879\u90fd\u4f1a\u5148\u6267\u884c\u5b83\u3001\u518d\u5173\u6389\u9762\u677f\u3002\u9879\u591a\u5230\u4e00\u5c4f\u653e\u4e0d\u4e0b\u65f6(\u4f8b\u5982\u5f15\u64ce\u7684\u51e0\u767e\u4e2a\u97f3\u8272)\u5217\u8868\u5728\u9762\u677f\u91cc\u4e0a\u4e0b\u6ed1,\u6807\u9898\u4e0d\u52a8\u3002
 * \u7ed9\u4e86 [searchHint] \u4e14\u9879\u6570\u4e0d\u5c11\u4e8e [SHEET_SEARCH_MIN] \u65f6,\u6807\u9898\u4e0b\u591a\u4e00\u4e2a\u641c\u7d22\u6846\u6309\u6587\u5b57\u7b5b\u9009\u3002
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionSheet(title: String?, actions: List<SheetAction>, searchHint: String? = null, onDismiss: () -> Unit) {
    val c = OrbitTheme.colors
    val searching = searchHint != null && actions.size >= SHEET_SEARCH_MIN
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(actions, query, searching) { if (searching) filterSheetActions(actions, query) else actions }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.surface,
        shape = OrbitShapes.SheetTop,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp)) {
            if (!title.isNullOrEmpty()) {
                Text(
                    title, Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = OrbitType.Caption, color = c.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            if (searching) {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    SearchField(
                        query, { query = it }, searchHint!!,
                        modifier = Modifier.testTag("sheet-search"),
                        onClear = { query = "" }, clearTag = "sheet-search-clear",
                    )
                }
            }
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                if (searching && shown.none { it.searchable }) {
                    EmptyNote(stringResource(R.string.sheet_no_matches))
                }
                shown.forEachIndexed { i, a ->
                    ListRow(
                        a.icon, a.label, first = i == 0,
                        titleColor = if (a.destructive) c.bad else c.ink,
                        onClick = { a.onClick(); onDismiss() },
                    ) {
                        a.trailing?.let { t ->
                            // IconButton \u81ea\u5e26 48dp \u89e6\u6478\u533a;\u56fe\u6807\u672c\u8eab\u4e0d\u5206\u5de6\u53f3,RTL \u4e0b\u968f\u884c\u4e00\u8d77\u955c\u50cf\u5230\u5de6\u8fb9
                            IconButton(onClick = t.onClick) {
                                Icon(t.icon, t.description, Modifier.size(20.dp), tint = c.accent)
                            }
                        }
                    }
                }
            }
        }
    }
}
