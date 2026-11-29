package com.orbit.assistant.chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.orbit.assistant.R
import androidx.compose.ui.semantics.Role
import com.orbit.assistant.ui.components.SegmentedControl
import com.orbit.assistant.ui.components.keepsKeyboard
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/** \u641c\u7d22\u65f6\u6309\u5f52\u6863\u72b6\u6001\u7b5b\u9009:[All] \u5168\u90e8(\u5f52\u6863\u7684\u5e26\u4e0a\u6807\u8bb0)\u3001[Active] \u53ea\u770b\u672a\u5f52\u6863\u3001[Archived] \u53ea\u770b\u5df2\u5f52\u6863\u3002 */
enum class SearchArchiveFilter { All, Active, Archived }

/** \u4fa7\u680f\u641c\u7d22\u7ed3\u679c:\u6807\u9898\u548c\u547d\u4e2d\u7247\u6bb5\u5df2\u7ecf\u6362\u6210\u884c\u8981\u663e\u793a\u7684\u6837\u5b50;\u6ca1\u641c\u5b8c\u65f6 [searching] \u4e3a\u771f\u3002 */
data class DrawerSearch(
    val hits: List<DrawerConversation>,
    val searching: Boolean,
    val truncated: Boolean = false,
)

/** \u4fa7\u680f\u9876\u90e8\u7684\u641c\u7d22\u6846:38 \u9ad8\u7684\u6d45\u5e95\u5706\u89d2\u6761,\u805a\u7126\u65f6\u4e00\u5708\u5f3a\u8c03\u8272;\u952e\u76d8\u4e0a\u662f\u300c\u641c\u7d22\u300d\u3002 */
@Composable
internal fun DrawerSearchField(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = OrbitTheme.colors
    val clear = stringResource(R.string.drawer_search_clear)
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier
            .height(38.dp)
            .keepsKeyboard()
            .clip(NavShape)
            // \u53ea\u63cf\u8fb9\u4e0d\u586b\u8272,\u548c\u4e0a\u9762\u7684\u6d45\u7070\u5165\u53e3\u5361\u533a\u5206\u5f00
            .border(1.dp, if (focused) c.accent else c.hair, NavShape)
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(OrbitIcons.Search, null, Modifier.size(16.dp), tint = c.ink3)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(stringResource(R.string.drawer_search_hint), style = SearchText, color = c.ink3, maxLines = 1)
            }
            BasicTextField(
                query, onQueryChange,
                Modifier.fillMaxWidth().testTag("drawer-search")
                    .onFocusChanged { focused = it.isFocused },
                singleLine = true,
                textStyle = SearchText.copy(color = c.ink),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            )
        }
        if (query.isNotEmpty()) {
            Box(
                Modifier.size(30.dp).clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = clear) { onQueryChange("") }
                    .testTag("drawer-search-clear"),
                contentAlignment = Alignment.Center,
            ) { Icon(OrbitIcons.Close, clear, Modifier.size(14.dp), tint = c.ink3) }
        }
    }
}

/** \u641c\u7d22\u6846\u4e0b\u9762\u6309\u5f52\u6863\u72b6\u6001\u7b5b\u9009\u7684\u4e09\u6bb5;\u53ea\u5728\u6709\u641c\u7d22\u8bcd\u65f6\u663e\u793a\u3002 */
@Composable
internal fun SearchArchiveFilterRow(selected: SearchArchiveFilter, onSelect: (SearchArchiveFilter) -> Unit) {
    SegmentedControl(
        options = listOf(
            stringResource(R.string.drawer_search_filter_all),
            stringResource(R.string.drawer_search_filter_active),
            stringResource(R.string.drawer_search_filter_archived),
        ),
        selected = SearchArchiveFilter.entries.indexOf(selected),
        onSelect = { onSelect(SearchArchiveFilter.entries[it]) },
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
        tags = listOf("drawer-search-filter-all", "drawer-search-filter-active", "drawer-search-filter-archived"),
    )
}

/** \u641c\u7d22\u7ed3\u679c\u91cc\u7684\u4e00\u884c\u63d0\u793a:\u641c\u7d22\u4e2d\u3001\u7ed3\u679c\u592a\u591a\u53ea\u663e\u793a\u524d\u82e5\u5e72\u6761\u3002 */
@Composable
internal fun SearchHint(text: String) {
    Text(
        text, Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 4.dp),
        style = OrbitType.Hint, color = OrbitTheme.colors.ink3,
    )
}

/** \u4e00\u4e2a\u5bf9\u8bdd\u90fd\u6ca1\u641c\u5230:\u8bf4\u6e05\u695a\u641c\u4e86\u54ea\u513f,\u522b\u8ba9\u4eba\u4ee5\u4e3a\u662f\u529f\u80fd\u574f\u4e86\u3002 */
@Composable
internal fun SearchEmpty(query: String) {
    val c = OrbitTheme.colors
    Column(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(OrbitIcons.Search, null, Modifier.size(22.dp), tint = c.ink3)
        Text(
            stringResource(R.string.drawer_search_empty, query), style = OrbitType.Body, color = c.ink2,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.drawer_search_empty_hint), style = OrbitType.Hint, color = c.ink3,
            textAlign = TextAlign.Center,
        )
    }
}

/** \u628a [text] \u91cc\u51fa\u73b0\u5728 [terms] \u4e2d\u7684\u90e8\u5206\u6807\u6210\u5f3a\u8c03\u8272;\u6ca1\u6709\u547d\u4e2d\u65f6\u539f\u6837\u8fd4\u56de\u3002 */
internal fun highlighted(text: String, terms: List<String>, color: Color): AnnotatedString {
    val ranges = matchRanges(text, terms)
    if (ranges.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        ranges.forEach { addStyle(SpanStyle(color = color, fontWeight = FontWeight.Medium), it.first, it.last + 1) }
    }
}

/** [terms] \u5728 [text] \u91cc\u6240\u6709\u51fa\u73b0\u7684\u4f4d\u7f6e(\u4e0d\u533a\u5206\u5927\u5c0f\u5199),\u91cd\u53e0\u6216\u76f8\u63a5\u7684\u5408\u5e76\u3002 */
internal fun matchRanges(text: String, terms: List<String>): List<IntRange> {
    if (text.isEmpty() || terms.isEmpty()) return emptyList()
    val found = ArrayList<IntRange>()
    for (term in terms) {
        if (term.isEmpty()) continue
        var from = 0
        while (from <= text.length - term.length) {
            val i = text.indexOf(term, from, ignoreCase = true)
            if (i < 0) break
            found += i until i + term.length
            from = i + term.length
        }
    }
    if (found.isEmpty()) return emptyList()
    found.sortBy { it.first }
    val merged = ArrayList<IntRange>(found.size)
    for (range in found) {
        val last = merged.lastOrNull()
        if (last != null && range.first <= last.last + 1) {
            merged[merged.lastIndex] = last.first..maxOf(last.last, range.last)
        } else {
            merged += range
        }
    }
    return merged
}

private val SearchText = OrbitType.Body
