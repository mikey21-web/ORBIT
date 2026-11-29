package com.orbit.assistant.settings.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.ui.components.EmptyNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.Hairline
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.SearchField
import com.orbit.assistant.ui.theme.OrbitSize
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.ui.theme.OrbitType

/** \u8bbe\u7f6e\u9996\u9875\u9876\u4e0a\u7684\u641c\u7d22\u6846\u3002 */
@Composable
internal fun SettingsSearchBar(query: String, onQuery: (String) -> Unit) {
    SearchField(
        query, onQuery, stringResource(R.string.settings_search_hint),
        Modifier.testTag("settings-search-input"),
        onClear = { onQuery("") }, clearTag = "settings-search-clear",
    )
}

/**
 * \u641c\u7d22\u7ed3\u679c:[available] \u662f\u6b64\u523b\u8bbe\u7f6e\u91cc\u770b\u5f97\u5230\u7684\u6761\u76ee,\u6309\u5f53\u524d\u754c\u9762\u8bed\u8a00\u53d6\u5b57\u540e\u5339\u914d [query]\u3002
 * \u6bcf\u884c\u5199\u6807\u9898\u548c\u5b83\u5728\u54ea(\u7ec4 › \u4e0a\u7ea7\u9875),\u547d\u4e2d\u7684\u5b57\u9ad8\u4eae;\u70b9\u4e00\u884c\u4ea4\u7ed9 [onOpen]\u3002
 */
@Composable
internal fun SettingsSearchResults(
    query: String,
    available: List<SettingsSearchEntry>,
    onOpen: (SettingsDestination) -> Unit,
) {
    val resources = LocalContext.current.resources
    val configuration = LocalConfiguration.current
    val items = remember(available, resources, configuration) { SettingsSearchIndex.resolve(available) { resources.getString(it) } }
    val hits = remember(items, query) { SettingsSearch.search(items, query) }
    if (hits.isEmpty()) {
        EmptyNote(stringResource(R.string.settings_search_empty), Modifier.testTag("settings-search-empty"))
        return
    }
    val accent = OrbitTheme.colors.accent
    GroupCard(Modifier.testTag("settings-search-results")) {
        hits.forEachIndexed { i, hit ->
            if (i > 0) Hairline(16.dp)
            SettingsSearchResultRow(hit, accent) { onOpen(hit.item.entry.destination) }
        }
    }
}

@Composable
private fun SettingsSearchResultRow(hit: SettingsSearchHit, accent: Color, onClick: () -> Unit) {
    val c = OrbitTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = OrbitSize.RowMin).padding(horizontal = 16.dp)
            .testTag("settings-search-${hit.item.entry.id}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f).padding(vertical = 11.dp)) {
            Text(highlighted(hit.item.title, hit.titleMatches, accent), style = OrbitType.Body, color = c.ink)
            if (hit.item.path.isNotEmpty()) {
                Text(highlighted(hit.item.path, hit.pathMatches, accent), Modifier.padding(top = 2.dp), style = OrbitType.Caption, color = c.ink3)
            }
        }
        RowChevron()
    }
}

/** \u628a [ranges] \u8fd9\u51e0\u6bb5\u6807\u6210\u5f3a\u8c03\u8272\u52a0\u7c97\u3002 */
internal fun highlighted(text: String, ranges: List<IntRange>, color: Color): AnnotatedString = buildAnnotatedString {
    append(text)
    val style = SpanStyle(color = color, fontWeight = FontWeight.SemiBold)
    for (r in ranges) addStyle(style, r.first, r.last + 1)
}
