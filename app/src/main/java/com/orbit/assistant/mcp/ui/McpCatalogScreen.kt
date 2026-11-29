package com.orbit.assistant.mcp.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.orbit.assistant.R
import com.orbit.assistant.core.cap.mcp.McpCatalog
import com.orbit.assistant.core.cap.mcp.McpPreset
import com.orbit.assistant.i18n.AppLanguage
import com.orbit.assistant.ui.components.EmptyNote
import com.orbit.assistant.ui.components.FooterNote
import com.orbit.assistant.ui.components.GroupCard
import com.orbit.assistant.ui.components.ListRow
import com.orbit.assistant.ui.components.PageBackground
import com.orbit.assistant.ui.components.RowChevron
import com.orbit.assistant.ui.components.SearchField
import com.orbit.assistant.ui.components.SelectChip
import com.orbit.assistant.ui.components.TileTone
import com.orbit.assistant.ui.components.TopBar
import com.orbit.assistant.ui.theme.OrbitIcons
import com.orbit.assistant.ui.theme.OrbitRadius
import com.orbit.assistant.ui.theme.OrbitTheme
import com.orbit.assistant.memory.ui.Link
import com.orbit.assistant.ui.Route

/**
 * \u76ee\u5f55\u7684\u7c97\u5206\u7c7b:25 \u4e2a\u7ec6\u5206 key \u5f52\u5e76\u6210\u7ea6 10 \u4e2a\u7c97\u7c7b,stdio(\u5728\u672c\u673a\u8fd0\u884c)\u5355\u72ec\u4e00\u7c7b\u3002
 * \u7c97\u7c7b\u53ea\u51b3\u5b9a\u300c\u670d\u52a1\u653e\u54ea\u4e2a\u5206\u7c7b\u9875\u300d;\u7ec6\u5206 key \u4ecd\u7559\u5728\u76ee\u5f55\u6570\u636e\u91cc,\u4e0d\u5f71\u54cd\u8fde\u63a5\u3002
 */
internal object McpCategory {
    const val ALL = "all"
    const val AI = "ai"
    const val DATA = "data"
    const val DEV = "dev"
    const val COMM = "comm"
    const val PROD = "prod"
    const val DESIGN = "design"
    const val CLOUD = "cloud"
    const val WEB = "web"
    const val MAPS = "maps"
    const val LOCAL = "local"

    /** \u5206\u7c7b\u80f6\u56ca\u987a\u5e8f(\u4e0d\u542b\u300c\u5168\u90e8\u300d,\u5b83\u56fa\u5b9a\u5728\u6700\u524d)\u3002 */
    val order = listOf(AI, DATA, DEV, COMM, PROD, DESIGN, CLOUD, WEB, MAPS, LOCAL)

    private val fineToCoarse = mapOf(
        "llm" to AI, "vector" to AI, "memory" to AI,
        "database" to DATA, "analytics" to DATA, "files" to DATA,
        "code" to DEV, "git" to DEV, "ci" to DEV, "security" to DEV,
        "chat" to COMM, "email" to COMM, "crm" to COMM,
        "tasks" to PROD, "docs" to PROD, "calendar" to PROD, "time" to PROD, "payments" to PROD,
        "design" to DESIGN, "media" to DESIGN,
        "cloud" to CLOUD,
        "search" to WEB, "browser" to WEB, "web" to WEB,
        "maps" to MAPS,
    )

    fun of(preset: McpPreset): String =
        if (preset.transport == "stdio") LOCAL else (fineToCoarse[preset.category] ?: PROD)

    fun icon(category: String): ImageVector = when (category) {
        AI -> OrbitIcons.Spark
        DATA -> OrbitIcons.Chart
        DEV -> OrbitIcons.Code
        COMM -> OrbitIcons.Chats
        PROD -> OrbitIcons.ListChecks
        DESIGN -> OrbitIcons.Photo
        CLOUD -> OrbitIcons.Globe
        WEB -> OrbitIcons.Search
        MAPS -> OrbitIcons.Route
        LOCAL -> OrbitIcons.Terminal
        else -> OrbitIcons.Link
    }

    fun labelRes(category: String): Int = when (category) {
        AI -> R.string.mcp_category_ai
        DATA -> R.string.mcp_category_data
        DEV -> R.string.mcp_category_dev
        COMM -> R.string.mcp_category_comm
        PROD -> R.string.mcp_category_prod
        DESIGN -> R.string.mcp_category_design
        CLOUD -> R.string.mcp_category_cloud
        WEB -> R.string.mcp_category_web
        MAPS -> R.string.mcp_category_maps
        LOCAL -> R.string.mcp_category_local
        else -> R.string.mcp_category_all
    }
}

/** \u8bbe\u7f6e › MCP \u670d\u52a1\u5668 › \u670d\u52a1\u76ee\u5f55:\u641c\u7d22\u3001\u6309\u7c97\u5206\u7c7b\u7b5b\u9009\u3001\u70b9\u5f00\u4e00\u6761\u8fdb\u5f15\u5bfc\u5f0f\u8fde\u63a5;\u81ea\u5b9a\u4e49\u5165\u53e3\u59cb\u7ec8\u53ef\u89c1\u3002 */
@Composable
fun McpCatalogScreen(
    catalog: McpCatalog,
    onOpenPreset: (String) -> Unit,
    onCustomServer: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val langTag = remember(context) { AppLanguage.resolved(context).tag ?: "en" }
    val logos = remember(context) { McpLogos.load(context) }
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(McpCategory.ALL) }
    val c = OrbitTheme.colors

    val q = query.trim()
    val filtered = remember(catalog, q, category, langTag) {
        catalog.presets.filter { p ->
            val cat = McpCategory.of(p)
            (category == McpCategory.ALL || cat == category) &&
                (q.isEmpty() || p.name.contains(q, ignoreCase = true) ||
                    p.summary.resolve(langTag).contains(q, ignoreCase = true))
        }
    }

    PageBackground {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).windowInsetsPadding(WindowInsets.ime)) {
            TopBar(stringResource(R.string.mcp_catalog_title), OrbitIcons.Back, onBack, stringResource(R.string.back))
            Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp)) {
                SearchField(query, { query = it }, stringResource(R.string.mcp_catalog_search_hint), Modifier.testTag("mcp-catalog-search"))
            }
            CategoryChips(category) { category = it }
            GroupCard(Modifier.padding(top = 12.dp)) {
                ListRow(
                    OrbitIcons.Link, stringResource(R.string.mcp_catalog_custom), first = true,
                    titleColor = c.accent, tone = TileTone.Accent, onClick = onCustomServer,
                    modifier = Modifier.testTag("mcp-catalog-custom"),
                ) { RowChevron() }
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            ) {
                if (filtered.isEmpty()) {
                    item {
                        Column {
                            EmptyNote(stringResource(R.string.mcp_catalog_no_results))
                            FooterNote(stringResource(R.string.mcp_catalog_no_results_sub))
                        }
                    }
                } else {
                    itemsIndexed(filtered, key = { _, p -> p.id }) { i, p ->
                        val logo = logos.logo(p.id)
                        Box(
                            Modifier.fillMaxWidth().clip(rowShape(i, filtered.size)).background(c.surface),
                        ) {
                            ListRow(
                                logo ?: McpCategory.icon(McpCategory.of(p)), p.name,
                                subtitle = p.summary.resolve(langTag),
                                first = i == 0,
                                brandTile = logos.tile(p.id),
                                onClick = { onOpenPreset(p.id) },
                                modifier = Modifier.testTag("mcp-preset-${p.id}"),
                            ) { RowChevron() }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryChips(selected: String, onSelect: (String) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        SelectChip(stringResource(R.string.mcp_category_all), selected == McpCategory.ALL, { onSelect(McpCategory.ALL) }, small = true)
        McpCategory.order.forEach { cat ->
            SelectChip(stringResource(McpCategory.labelRes(cat)), selected == cat, { onSelect(cat) }, small = true)
        }
    }
}

/** \u4e00\u5f20\u5361\u62c6\u6210\u61d2\u52a0\u8f7d\u7684\u884c\u65f6,\u6bcf\u884c\u7684\u5706\u89d2:\u9996\u884c\u4e0a\u5706\u3001\u672b\u884c\u4e0b\u5706\u3002 */
private fun rowShape(i: Int, n: Int): RoundedCornerShape {
    val r = OrbitRadius.Card
    return RoundedCornerShape(
        topStart = if (i == 0) r else 0.dp, topEnd = if (i == 0) r else 0.dp,
        bottomStart = if (i == n - 1) r else 0.dp, bottomEnd = if (i == n - 1) r else 0.dp,
    )
}
